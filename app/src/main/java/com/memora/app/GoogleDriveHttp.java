package com.memora.app;

import java.io.*;
import java.net.*;
import javax.net.ssl.HttpsURLConnection;

/** Native-only transport. Tokens remain in memory; no redirects, response-body logs or retries. */
final class GoogleDriveHttp implements DriveSnapshots.Http {
  interface TokenSource {
    String accessToken() throws IOException;
  }

  private final TokenSource tokens;

  GoogleDriveHttp(TokenSource tokens) {
    this.tokens = tokens;
  }

  @Override
  public DriveSnapshots.Response execute(
      String method, String path, String contentType, byte[] body, int limit) throws IOException {
    if (!("GET".equals(method) || "POST".equals(method))
        || !(path.startsWith("/drive/v3/files")
            || path.startsWith("/upload/drive/v3/files")
            || ("GET".equals(method) && DriveAccount.ABOUT.equals(path)))
        || path.contains("\r")
        || path.contains("\n")
        || path.contains("#")
        || path.contains("..")
        || limit < 1
        || limit > DriveSnapshots.MAX_BYTES) throw new IOException("Solicitud de Drive inválida");
    String token = tokens.accessToken();
    if (token == null || token.isEmpty() || token.contains("\r") || token.contains("\n"))
      throw new IOException("Es necesario autorizar Google Drive");
    HttpsURLConnection connection =
        (HttpsURLConnection) new URL("https://www.googleapis.com" + path).openConnection();
    try {
      connection.setInstanceFollowRedirects(false);
      connection.setConnectTimeout(15000);
      connection.setReadTimeout(30000);
      connection.setUseCaches(false);
      connection.setRequestMethod(method);
      connection.setRequestProperty("Authorization", "Bearer " + token);
      connection.setRequestProperty("Accept-Encoding", "identity");
      if (body != null) {
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", contentType);
        connection.setFixedLengthStreamingMode(body.length);
        try (OutputStream stream = connection.getOutputStream()) {
          stream.write(body);
        }
      }
      int status = connection.getResponseCode();
      if (status < 200 || status >= 300) return new DriveSnapshots.Response(status, new byte[0]);
      if (connection.getContentLengthLong() > limit)
        throw new IOException("Respuesta de Drive demasiado grande");
      try (InputStream stream = connection.getInputStream()) {
        return new DriveSnapshots.Response(status, readBounded(stream, limit));
      }
    } finally {
      connection.disconnect();
    }
  }

  static byte[] readBounded(InputStream stream, int limit) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buffer = new byte[8192];
    int count;
    while ((count = stream.read(buffer)) != -1) {
      if (count > limit - out.size()) throw new IOException("Respuesta de Drive demasiado grande");
      out.write(buffer, 0, count);
    }
    return out.toByteArray();
  }
}
