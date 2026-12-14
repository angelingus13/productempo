package com.memora.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/**
 * Account identity is obtained from Drive over the same authorized transport, never from UI input.
 */
final class DriveAccount {
  static final String ABOUT = "/drive/v3/about?fields=user(permissionId,emailAddress,displayName)";

  interface Gate {
    void require() throws IOException;
  }

  static final class Session implements AutoCloseable {
    final String space, email, displayName;
    private final Gate gate;
    private DriveSnapshots.Http transport;
    private final Runnable eraseToken;
    private volatile boolean closed;
    private String generation;
    private SuiteStore boundStore;

    private Session(
        String space,
        String email,
        String displayName,
        DriveSnapshots.Http transport,
        Gate gate,
        Runnable eraseToken) {
      this.space = space;
      this.email = email;
      this.displayName = displayName;
      this.transport = transport;
      this.gate = gate;
      this.eraseToken = eraseToken;
    }

    synchronized void bind(SuiteStore store) throws Exception {
      check();
      JSONObject captured = SyncIdentity.capture(store, space);
      generation = captured.getString("generation");
      boundStore = store;
    }

    synchronized void requireCurrent(SuiteStore store) throws Exception {
      check();
      if (generation == null || !SyncIdentity.current(store, space, generation))
        throw new IOException("La sesión cambió o necesita revisar la copia restaurada");
    }

    synchronized JSONObject confirm(SuiteStore store, String token, String fileId)
        throws Exception {
      requireCurrent(store);
      return SyncCoordinator.acknowledge(store, token, fileId);
    }

    synchronized void resolveReview(SuiteStore store, JSONObject ticket, org.json.JSONArray choices)
        throws Exception {
      requireCurrent(store);
      if ("before_upload".equals(ticket.optString("mode")))
        SyncUploadReview.apply(store, ticket, choices);
      else SyncPublishedReview.apply(store, ticket, choices);
    }

    DriveSnapshots.Http http() {
      return (method, path, type, body, limit) -> {
        DriveSnapshots.Http request;
        synchronized (this) {
          checkBound();
          request = transport;
        }
        DriveSnapshots.Response response = request.execute(method, path, type, body, limit);
        synchronized (this) {
          checkBound();
        } // Late responses are never accepted after invalidation.
        return response;
      };
    }

    private void check() throws IOException {
      if (closed) throw new IOException("La cuenta está desconectada");
      gate.require();
    }

    private void checkBound() throws IOException {
      check();
      try {
        if (boundStore == null || !SyncIdentity.current(boundStore, space, generation))
          throw new IOException("La sesión requiere conectar o revisar la cuenta");
      } catch (IOException failure) {
        throw failure;
      } catch (Exception failure) {
        throw new IOException("No se pudo verificar la sesión local");
      }
    }

    @Override
    public synchronized void close() {
      closed = true;
      generation = null;
      boundStore = null;
      transport = null;
      eraseToken.run();
    }
  }

  static Session open(String token, Gate gate) throws Exception {
    if (token == null || token.isEmpty()) throw new IOException("Google no devolvió autorización");
    AtomicReference<String> credential = new AtomicReference<>(token);
    try {
      return verify(new GoogleDriveHttp(credential::get), gate, () -> credential.set(null));
    } catch (Exception failure) {
      credential.set(null);
      throw failure;
    }
  }

  static Session verify(DriveSnapshots.Http transport, Gate gate, Runnable eraseToken)
      throws Exception {
    gate.require();
    DriveSnapshots.Response response = transport.execute("GET", ABOUT, null, null, 65536);
    gate.require();
    if (response.status != 200) throw new DriveSnapshots.Failure(response.status);
    JSONObject user = DriveSnapshots.json(response.body).getJSONObject("user");
    String id = user.getString("permissionId"),
        email = user.optString("emailAddress"),
        name = user.optString("displayName");
    if (!id.matches("[a-zA-Z0-9_-]{1,256}") || email.length() > 320 || name.length() > 256)
      throw new IOException("Drive devolvió una identidad incompatible");
    MessageDigest hash = MessageDigest.getInstance("SHA-256");
    byte[] bytes = hash.digest(("Productempo:Drive:" + id).getBytes(StandardCharsets.UTF_8));
    StringBuilder space = new StringBuilder("drive-");
    for (byte b : bytes) space.append(String.format(Locale.ROOT, "%02x", b & 255));
    return new Session(space.toString(), email, name, transport, gate, eraseToken);
  }
}
