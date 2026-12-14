package com.memora.app;

import java.util.*;
import org.json.*;

/** Combines an entire observed immutable history; never elects a winner using file timestamps. */
final class DriveBranches {
  static final class Result {
    private final JSONObject document;
    private final JSONArray heads, conflicts;
    private final Map<String, JSONObject> observed;

    Result(
        JSONObject document,
        JSONArray heads,
        JSONArray conflicts,
        Map<String, JSONObject> observed) {
      this.document = document;
      this.heads = heads;
      this.conflicts = conflicts;
      this.observed = observed;
    }

    boolean containsVersion(String id) {
      return observed.containsKey(id);
    }

    void requireVersion(String id, JSONObject expected) throws Exception {
      if (!observed.containsKey(id) || !EditorDrafts.equal(observed.get(id), expected))
        throw new IllegalStateException(
            "Falta la versión confirmada o cambió su contenido; revisa Drive antes de continuar");
    }

    boolean ready() {
      return conflicts.length() == 0;
    }

    JSONArray heads() throws Exception {
      return new JSONArray(heads.toString());
    }

    JSONArray conflicts() throws Exception {
      return new JSONArray(conflicts.toString());
    }

    JSONObject document() throws Exception {
      if (!ready())
        throw new IllegalStateException("Hay ramas incompatibles; ninguna se ha descartado");
      return new JSONObject(document.toString());
    }

    JSONObject envelope(String operation) throws Exception {
      JSONObject out =
          new JSONObject()
              .put("version", 1)
              .put("operation", operation)
              .put("parents", heads())
              .put("document", document());
      DriveSnapshots.validate(out);
      return out;
    }
  }

  private static final class Node {
    final String id;
    final JSONObject document;
    final List<Integer> parents = new ArrayList<>(), children = new ArrayList<>();
    final BitSet ancestors = new BitSet();

    Node(String id, JSONObject document) {
      this.id = id;
      this.document = document;
    }
  }

  private static final class Combined {
    final JSONObject document;
    final JSONArray conflicts;

    Combined(JSONObject document, JSONArray conflicts) {
      this.document = document;
      this.conflicts = conflicts;
    }
  }

  private final List<Node> nodes = new ArrayList<>();
  private final Map<String, Combined> cache = new HashMap<>();
  private final JSONObject empty;

  private DriveBranches(String space) throws Exception {
    empty = new JSONObject().put("version", 1).put("space", space).put("records", new JSONObject());
    SyncMerge.merge(empty, empty, empty).document();
  }

  static Result combine(String space, JSONObject snapshots) throws Exception {
    DriveBranches graph = new DriveBranches(space);
    return graph.run(snapshots);
  }

  private Result run(JSONObject snapshots) throws Exception {
    if (snapshots.length() > 10000)
      throw new IllegalArgumentException("Demasiadas versiones para combinar");
    SortedSet<String> ids = new TreeSet<>();
    snapshots.keys().forEachRemaining(ids::add);
    Map<String, Integer> index = new HashMap<>();
    Set<String> operations = new HashSet<>();
    long chars = 0;
    for (String id : ids) {
      DriveSnapshots.fileId(id);
      JSONObject envelope = snapshots.getJSONObject(id);
      DriveSnapshots.validate(envelope);
      chars += envelope.toString().length();
      if (chars > 32L * 1024 * 1024)
        throw new IllegalArgumentException("Historial demasiado grande para combinar en memoria");
      if (!operations.add(envelope.getString("operation")))
        throw new IllegalArgumentException(
            "La misma operación aparece en archivos distintos; revisa los duplicados");
      JSONObject document = envelope.getJSONObject("document");
      if (!empty.getString("space").equals(document.getString("space")))
        throw new IllegalArgumentException("El historial contiene otra cuenta");
      index.put(id, nodes.size());
      nodes.add(new Node(id, new JSONObject(document.toString())));
    }
    int[] indegree = new int[nodes.size()];
    for (int i = 0; i < nodes.size(); i++) {
      JSONArray parents = snapshots.getJSONObject(nodes.get(i).id).getJSONArray("parents");
      for (int j = 0; j < parents.length(); j++) {
        Integer parent = index.get(parents.getString(j));
        if (parent == null)
          throw new IllegalArgumentException(
              "Falta una versión antecesora; vuelve a descargar el historial completo");
        if (parent == i) throw new IllegalArgumentException("Una versión es su propio antecesor");
        nodes.get(i).parents.add(parent);
        nodes.get(parent).children.add(i);
        indegree[i]++;
      }
    }
    PriorityQueue<Integer> queue = new PriorityQueue<>();
    for (int i = 0; i < nodes.size(); i++) if (indegree[i] == 0) queue.add(i);
    int visited = 0;
    while (!queue.isEmpty()) {
      int i = queue.remove();
      Node node = nodes.get(i);
      visited++;
      for (int parent : node.parents) {
        node.ancestors.or(nodes.get(parent).ancestors);
        // Every descendant must preserve identities/tombstones and cannot change record types.
        SyncMerge.merge(nodes.get(parent).document, node.document, node.document).document();
      }
      node.ancestors.set(i);
      for (int child : node.children) if (--indegree[child] == 0) queue.add(child);
    }
    if (visited != nodes.size())
      throw new IllegalArgumentException("El historial contiene un ciclo");
    List<Integer> heads = new ArrayList<>();
    JSONArray names = new JSONArray();
    for (int i = 0; i < nodes.size(); i++)
      if (nodes.get(i).children.isEmpty()) {
        heads.add(i);
        names.put(nodes.get(i).id);
      }
    if (heads.size() > 32)
      throw new IllegalArgumentException("Más de 32 ramas simultáneas requieren revisión");
    Combined combined = combineGroup(heads, 0);
    Map<String, JSONObject> observed = new HashMap<>();
    for (Node node : nodes) observed.put(node.id, node.document);
    return new Result(combined.document, names, combined.conflicts, observed);
  }

  private Combined combineGroup(List<Integer> heads, int depth) throws Exception {
    if (depth > 32)
      throw new IllegalArgumentException(
          "Historial entrecruzado demasiado complejo; requiere revisión");
    String key = heads.toString();
    if (cache.containsKey(key)) return cache.get(key);
    if (heads.isEmpty()) return new Combined(empty, new JSONArray());
    JSONObject current = nodes.get(heads.get(0)).document;
    BitSet ancestry = (BitSet) nodes.get(heads.get(0)).ancestors.clone();
    JSONArray leftHeads = new JSONArray().put(nodes.get(heads.get(0)).id);
    for (int n = 1; n < heads.size(); n++) {
      Node right = nodes.get(heads.get(n));
      BitSet common = (BitSet) ancestry.clone();
      common.and(right.ancestors);
      BitSet closest = (BitSet) common.clone();
      for (int i = common.nextSetBit(0); i >= 0; i = common.nextSetBit(i + 1)) {
        BitSet previous = (BitSet) nodes.get(i).ancestors.clone();
        previous.clear(i);
        closest.andNot(previous);
      }
      List<Integer> bases = new ArrayList<>();
      JSONArray baseNames = new JSONArray();
      for (int i = closest.nextSetBit(0); i >= 0; i = closest.nextSetBit(i + 1)) {
        bases.add(i);
        baseNames.put(nodes.get(i).id);
      }
      Combined base = combineGroup(bases, depth + 1);
      if (base.conflicts.length() > 0) {
        Combined blocked =
            new Combined(
                null,
                new JSONArray()
                    .put(
                        new JSONObject()
                            .put("reason", "ancestor_conflict")
                            .put("leftHeads", new JSONArray(leftHeads.toString()))
                            .put("rightHead", right.id)
                            .put("baseHeads", baseNames)
                            .put("conflicts", base.conflicts)));
        cache.put(key, blocked);
        return blocked;
      }
      SyncMerge.Result merge = SyncMerge.merge(base.document, current, right.document);
      if (!merge.ready()) {
        Combined blocked =
            new Combined(
                null,
                new JSONArray()
                    .put(
                        new JSONObject()
                            .put("reason", "record_conflict")
                            .put("leftHeads", new JSONArray(leftHeads.toString()))
                            .put("rightHead", right.id)
                            .put("baseHeads", baseNames)
                            .put("conflicts", merge.conflicts())));
        cache.put(key, blocked);
        return blocked;
      }
      current = merge.document();
      ancestry.or(right.ancestors);
      leftHeads.put(right.id);
    }
    Combined result = new Combined(current, new JSONArray());
    cache.put(key, result);
    return result;
  }
}
