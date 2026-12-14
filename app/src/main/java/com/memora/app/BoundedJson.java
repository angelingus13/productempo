package com.memora.app;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import org.json.*;

/** Bounded, strict UTF-8 JSON object parsing shared by remote and local documents. */
final class BoundedJson {
  static JSONObject parse(byte[] bytes, int maxBytes) throws Exception {
    if (bytes.length > maxBytes) throw new IOException("Respuesta demasiado grande");
    String value =
        StandardCharsets.UTF_8
            .newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString();
    int depth = 0;
    boolean quoted = false, escaped = false;
    for (int i = 0; i < value.length(); i++) {
      char c = value.charAt(i);
      if (quoted) {
        if (escaped) escaped = false;
        else if (c == '\\') escaped = true;
        else if (c == '"') quoted = false;
      } else if (c == '"') quoted = true;
      else if (c == '{' || c == '[') {
        if (++depth > 20) throw new IOException("Respuesta demasiado anidada");
      } else if (c == '}' || c == ']') {
        if (--depth < 0) throw new IOException("JSON inválido");
      } else if (c == '\'' || c == '/' || c == '\\') throw new IOException("JSON no estándar");
    }
    if (quoted || depth != 0) throw new IOException("JSON incompleto");
    JSONTokener parser = new JSONTokener(value);
    Object parsed = parser.nextValue();
    if (!(parsed instanceof JSONObject) || parser.nextClean() != 0)
      throw new IOException("Respuesta JSON incompatible");
    return (JSONObject) parsed;
  }
}
