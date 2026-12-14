package com.memora.app;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.json.*;

/** Immutable appDataFolder snapshots. Never updates or deletes another device's file. */
final class DriveSnapshots {
  static final int MAX_BYTES = 8 * 1024 * 1024;
  private static final String FIELDS = "id,version,size,md5Checksum,spaces,appProperties,trashed";

  interface Http {
    Response execute(String method, String path, String contentType, byte[] body, int limit)
        throws IOException;
  }

  static final class Response {
    final int status;
    final byte[] body;

    Response(int status, byte[] body) {
      this.status = status;
      this.body = body;
    }
  }

  static final class Failure extends IOException {
    final int status;

    Failure(int status) {
      super("Drive no confirmó la operación (HTTP " + status + ")");
      this.status = status;
    }
  }

  private final Http http;

  DriveSnapshots(Http http) {
    this.http = http;
  }

  String reserveId() throws Exception {
    JSONObject result =
        json(
            ok(
                http.execute(
                    "GET",
                    "/drive/v3/files/generateIds?count=1&space=appDataFolder&type=files",
                    null,
                    null,
                    65536)));
    if (!"appDataFolder".equals(result.getString("space"))
        || result.getJSONArray("ids").length() != 1)
      throw new IOException("Drive devolvió una reserva incompatible");
    return fileId(result.getJSONArray("ids").getString(0));
  }

  JSONArray list() throws Exception {
    JSONArray all = new JSONArray();
    Set<String> tokens = new HashSet<>(), ids = new HashSet<>();
    String token = "";
    do {
      if (!tokens.add(token) || tokens.size() > 100)
        throw new IOException("Listado de Drive incompleto");
      String path =
          "/drive/v3/files?spaces=appDataFolder&pageSize=100&fields="
              + encode("nextPageToken,incompleteSearch,files(" + FIELDS + ")")
              + "&q="
              + encode(
                  "trashed = false and appProperties has { key='productempo' and"
                      + " value='snapshot-v1' }");
      if (!token.isEmpty()) path += "&pageToken=" + encode(token);
      JSONObject page = json(ok(http.execute("GET", path, null, null, 1024 * 1024)));
      if (page.optBoolean("incompleteSearch"))
        throw new IOException("Drive no completó la búsqueda");
      JSONArray files = page.getJSONArray("files");
      for (int i = 0; i < files.length(); i++) {
        JSONObject entry = files.getJSONObject(i);
        metadata(entry);
        if (!ids.add(entry.getString("id")))
          throw new IOException("Drive repitió un archivo durante el listado");
        all.put(entry);
      }
      if (all.length() > 10000)
        throw new IOException("Demasiadas versiones; no se ha omitido ninguna en silencio");
      token = page.optString("nextPageToken");
      if (token.length() > 4096) throw new IOException("Token de paginación inválido");
    } while (!token.isEmpty());
    return all;
  }

  JSONObject read(String id) throws Exception {
    id = fileId(id);
    JSONObject before = metadata(id);
    byte[] data =
        ok(http.execute("GET", "/drive/v3/files/" + id + "?alt=media", null, null, MAX_BYTES));
    if (data.length != before.getLong("size") || !md5(data).equals(before.getString("md5Checksum")))
      throw new IOException("La versión descargada no coincide con sus metadatos");
    JSONObject after = metadata(id);
    if (!EditorDrafts.equal(before, after))
      throw new IOException("La versión cambió durante la descarga");
    JSONObject envelope = json(data);
    validate(envelope);
    rejectSelfParent(id, envelope);
    if (!envelope
        .getString("operation")
        .equals(before.getJSONObject("appProperties").getString("operation")))
      throw new IOException("La operación descargada no coincide");
    return envelope;
  }

  /** Persist the reserved ID AND envelope before calling; retry with exactly the same pair. */
  void publish(String id, JSONObject envelope) throws Exception {
    id = fileId(id);
    validate(envelope);
    rejectSelfParent(id, envelope);
    String payload = envelope.toString();
    if (payload.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
      throw new IOException("Versión demasiado grande");
    String boundary = "productempo_" + UUID.randomUUID().toString().replace("-", "");
    JSONObject meta =
        new JSONObject()
            .put("id", id)
            .put("name", "productempo-" + envelope.getString("operation") + ".json")
            .put("mimeType", "application/json")
            .put("parents", new JSONArray().put("appDataFolder"))
            .put(
                "appProperties",
                new JSONObject()
                    .put("productempo", "snapshot-v1")
                    .put("operation", envelope.getString("operation")));
    String multipart =
        "--"
            + boundary
            + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"
            + meta
            + "\r\n--"
            + boundary
            + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"
            + payload
            + "\r\n--"
            + boundary
            + "--\r\n";
    Response response =
        http.execute(
            "POST",
            "/upload/drive/v3/files?uploadType=multipart&fields=id",
            "multipart/related; boundary=" + boundary,
            multipart.getBytes(StandardCharsets.UTF_8),
            65536);
    if (response.status != 409) {
      JSONObject created = json(ok(response));
      if (!id.equals(created.getString("id"))) throw new IOException("Drive confirmó otro archivo");
    }
    // A duplicate-ID response alone proves nothing about which content was previously uploaded.
    if (!EditorDrafts.equal(envelope, read(id)))
      throw new IOException("El archivo existente contiene otra operación");
  }

  private JSONObject metadata(String id) throws Exception {
    JSONObject value =
        json(
            ok(
                http.execute(
                    "GET",
                    "/drive/v3/files/" + id + "?fields=" + encode(FIELDS),
                    null,
                    null,
                    65536)));
    metadata(value);
    if (!id.equals(value.getString("id")))
      throw new IOException("Identificador remoto incompatible");
    return value;
  }

  private static void metadata(JSONObject value) throws Exception {
    fileId(value.getString("id"));
    boolean appData = false;
    JSONArray spaces = value.getJSONArray("spaces");
    for (int i = 0; i < spaces.length(); i++)
      if ("appDataFolder".equals(spaces.getString(i))) appData = true;
    JSONObject props = value.getJSONObject("appProperties");
    long size = Long.parseLong(value.getString("size"));
    if (!appData
        || value.optBoolean("trashed")
        || !"snapshot-v1".equals(props.optString("productempo"))
        || !props.optString("operation").matches("[a-zA-Z0-9_-]{1,128}")
        || !value.getString("version").matches("[0-9]{1,30}")
        || size < 1
        || size > MAX_BYTES
        || !value.getString("md5Checksum").matches("[a-f0-9]{32}"))
      throw new IOException("Archivo de sincronización incompatible");
  }

  static void validate(JSONObject envelope) throws Exception {
    if (envelope.length() != 4
        || envelope.getInt("version") != 1
        || !envelope.getString("operation").matches("[a-zA-Z0-9_-]{1,128}"))
      throw new IOException("Versión de sincronización incompatible");
    JSONArray parents = envelope.getJSONArray("parents");
    Set<String> seen = new HashSet<>();
    if (parents.length() > 32) throw new IOException("Demasiadas ramas de sincronización");
    for (int i = 0; i < parents.length(); i++)
      if (!seen.add(fileId(parents.getString(i)))) throw new IOException("Antecesor duplicado");
    JSONObject document = envelope.getJSONObject("document");
    SyncMerge.merge(document, document, document).document();
  }

  static String fileId(String id) {
    if (id == null || !id.matches("[a-zA-Z0-9_-]{1,200}"))
      throw new IllegalArgumentException("Identificador de Drive inválido");
    return id;
  }

  private static void rejectSelfParent(String id, JSONObject envelope) throws Exception {
    JSONArray parents = envelope.getJSONArray("parents");
    for (int i = 0; i < parents.length(); i++)
      if (id.equals(parents.getString(i)))
        throw new IOException("Una versión no puede ser su propio antecesor");
  }

  private static String encode(String value) throws Exception {
    return URLEncoder.encode(value, "UTF-8");
  }

  private static byte[] ok(Response response) throws IOException {
    if (response.status < 200 || response.status >= 300) throw new Failure(response.status);
    return response.body;
  }

  static JSONObject json(byte[] bytes) throws Exception {
    return BoundedJson.parse(bytes, MAX_BYTES);
  }

  static String md5(byte[] bytes) throws Exception {
    byte[] digest = MessageDigest.getInstance("MD5").digest(bytes);
    StringBuilder result = new StringBuilder();
    for (byte b : digest) result.append(String.format(Locale.ROOT, "%02x", b & 255));
    return result.toString();
  }
}
