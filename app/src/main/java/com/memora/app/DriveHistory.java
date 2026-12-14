package com.memora.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/**
 * Loads a complete observed graph. Concurrent/newly visible files cause a retry, not a partial
 * apply.
 */
final class DriveHistory {
  interface Source {
    JSONArray list() throws Exception;

    JSONObject read(String id) throws Exception;
  }

  static DriveBranches.Result load(String space, DriveSnapshots drive) throws Exception {
    return load(
        space,
        new Source() {
          public JSONArray list() throws Exception {
            return drive.list();
          }

          public JSONObject read(String id) throws Exception {
            return drive.read(id);
          }
        });
  }

  static DriveBranches.Result load(String space, Source source) throws Exception {
    JSONObject first = index(source.list()), snapshots = new JSONObject();
    SortedSet<String> pending = new TreeSet<>();
    first.keys().forEachRemaining(pending::add);
    long bytes = 0;
    while (!pending.isEmpty()) {
      String id = pending.first();
      pending.remove(id);
      if (snapshots.has(id)) continue;
      if (snapshots.length() >= 10000)
        throw new IOException("Demasiadas versiones en el historial");
      JSONObject envelope = source.read(id);
      DriveSnapshots.validate(envelope);
      if (!space.equals(envelope.getJSONObject("document").getString("space")))
        throw new IOException("El historial pertenece a otra cuenta");
      bytes += envelope.toString().getBytes(StandardCharsets.UTF_8).length;
      if (bytes > 32L * 1024 * 1024)
        throw new IOException("Historial demasiado grande; no se ha aplicado parcialmente");
      snapshots.put(id, envelope);
      JSONArray parents = envelope.getJSONArray("parents");
      for (int i = 0; i < parents.length(); i++) {
        String parent = DriveSnapshots.fileId(parents.getString(i));
        if (!snapshots.has(parent)) pending.add(parent);
      }
    }
    JSONObject second = index(source.list());
    if (!EditorDrafts.equal(first, second))
      throw new IOException("El historial cambió durante la descarga; vuelve a sincronizar");
    return DriveBranches.combine(space, snapshots);
  }

  private static JSONObject index(JSONArray files) throws Exception {
    if (files.length() > 10000) throw new IOException("Demasiadas versiones en el listado");
    JSONObject result = new JSONObject();
    for (int i = 0; i < files.length(); i++) {
      JSONObject file = files.getJSONObject(i);
      String id = DriveSnapshots.fileId(file.getString("id"));
      if (result.has(id)) throw new IOException("Listado duplicado");
      result.put(id, new JSONObject(file.toString()));
    }
    return result;
  }
}
