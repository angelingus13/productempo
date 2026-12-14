package com.memora.app;

import static org.junit.Assert.*;

import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class DriveBranchesTest {
  JSONObject doc() throws Exception {
    return new JSONObject()
        .put("version", 1)
        .put("space", "space-a")
        .put(
            "records",
            new JSONObject()
                .put(
                    "task-a",
                    new JSONObject()
                        .put("type", "task")
                        .put(
                            "fields",
                            new JSONObject().put("title", "Original").put("priority", 2))));
  }

  JSONObject edit(JSONObject doc, String key, Object value) throws Exception {
    JSONObject copy = new JSONObject(doc.toString());
    copy.getJSONObject("records").getJSONObject("task-a").getJSONObject("fields").put(key, value);
    return copy;
  }

  JSONObject fields(JSONObject doc) throws Exception {
    return doc.getJSONObject("records").getJSONObject("task-a").getJSONObject("fields");
  }

  JSONObject node(String operation, JSONObject document, String... parents) throws Exception {
    JSONArray refs = new JSONArray();
    for (String id : parents) refs.put(id);
    return new JSONObject()
        .put("version", 1)
        .put("operation", operation)
        .put("document", document)
        .put("parents", refs);
  }

  @Test
  public void combinesTwoDevicesFromCommonAncestorAndKeepsAllHeads() throws Exception {
    JSONObject base = doc(),
        graph =
            new JSONObject()
                .put("root", node("r", base))
                .put("phone", node("p", edit(base, "title", "Móvil"), "root"))
                .put("tablet", node("t", edit(base, "notes", "Tablet"), "root"));
    DriveBranches.Result result = DriveBranches.combine("space-a", graph);
    assertTrue(result.ready());
    assertEquals("Móvil", fields(result.document()).getString("title"));
    assertEquals("Tablet", fields(result.document()).getString("notes"));
    assertEquals("[\"phone\",\"tablet\"]", result.heads().toString());
    assertTrue(EditorDrafts.equal(result.heads(), result.envelope("next").getJSONArray("parents")));
  }

  @Test
  public void simultaneousFirstConnectionsUnionIndependentRecords() throws Exception {
    JSONObject left = doc(), right = doc();
    JSONObject task = right.getJSONObject("records").getJSONObject("task-a");
    right.getJSONObject("records").remove("task-a");
    right.getJSONObject("records").put("task-b", task);
    DriveBranches.Result result =
        DriveBranches.combine(
            "space-a", new JSONObject().put("a", node("a", left)).put("b", node("b", right)));
    assertEquals(2, result.document().getJSONObject("records").length());
  }

  @Test
  public void noTimestampOrSortedIdWinnerWhenSameFieldConflicts() throws Exception {
    JSONObject base = doc(),
        graph =
            new JSONObject()
                .put("root", node("r", base))
                .put("z", node("z", edit(base, "title", "Z"), "root"))
                .put("a", node("a", edit(base, "title", "A"), "root"));
    DriveBranches.Result result = DriveBranches.combine("space-a", graph);
    assertFalse(result.ready());
    assertEquals(2, result.heads().length());
    assertTrue(result.conflicts().length() > 0);
    try {
      result.document();
      fail();
    } catch (IllegalStateException expected) {
    }
    try {
      result.envelope("next");
      fail();
    } catch (IllegalStateException expected) {
    }
  }

  @Test
  public void crissCrossHistoryBuildsCommonVirtualBase() throws Exception {
    JSONObject base = doc(),
        a = edit(base, "title", "A"),
        b = edit(base, "notes", "B"),
        both = edit(a, "notes", "B");
    JSONObject graph =
        new JSONObject()
            .put("root", node("r", base))
            .put("a", node("a", a, "root"))
            .put("b", node("b", b, "root"))
            .put("x", node("x", edit(both, "priority", 3), "a", "b"))
            .put("y", node("y", edit(both, "tags", new JSONArray().put("tag")), "a", "b"));
    JSONObject result = DriveBranches.combine("space-a", graph).document();
    assertEquals(3, fields(result).getInt("priority"));
    assertEquals("tag", fields(result).getJSONArray("tags").getString(0));
    assertEquals("A", fields(result).getString("title"));
    assertEquals("B", fields(result).getString("notes"));
  }

  @Test
  public void contradictoryCommonAncestorsRequireReview() throws Exception {
    JSONObject base = doc(), a = edit(base, "title", "A"), b = edit(base, "title", "B");
    JSONObject graph =
        new JSONObject()
            .put("root", node("r", base))
            .put("a", node("a", a, "root"))
            .put("b", node("b", b, "root"))
            .put("x", node("x", edit(a, "notes", "x"), "a", "b"))
            .put("y", node("y", edit(b, "notes", "y"), "a", "b"));
    DriveBranches.Result result = DriveBranches.combine("space-a", graph);
    assertFalse(result.ready());
    assertEquals("ancestor_conflict", result.conflicts().getJSONObject(0).getString("reason"));
  }

  @Test
  public void threeBranchesAreDeterministicRegardlessListingOrder() throws Exception {
    JSONObject base = doc();
    JSONObject r = node("r", base),
        a = node("a", edit(base, "title", "A"), "r"),
        b = node("b", edit(base, "notes", "B"), "r"),
        c = node("c", edit(base, "priority", 3), "r");
    DriveBranches.Result first =
        DriveBranches.combine(
            "space-a", new JSONObject().put("r", r).put("a", a).put("b", b).put("c", c));
    DriveBranches.Result second =
        DriveBranches.combine(
            "space-a", new JSONObject().put("c", c).put("b", b).put("a", a).put("r", r));
    assertTrue(EditorDrafts.equal(first.document(), second.document()));
    assertEquals(3, first.heads().length());
    assertEquals("A", fields(first.document()).getString("title"));
    assertEquals("B", fields(first.document()).getString("notes"));
    assertEquals(3, fields(first.document()).getInt("priority"));
  }

  @Test
  public void missingAncestorsCyclesForeignSpacesAndDuplicateOperationsAreRejected()
      throws Exception {
    JSONObject base = doc();
    JSONObject[] invalid = {
      new JSONObject().put("a", node("a", base, "missing")),
      new JSONObject().put("a", node("a", base, "b")).put("b", node("b", base, "a")),
      new JSONObject().put("a", node("a", base, "a")),
      new JSONObject().put("a", node("a", new JSONObject(base.toString()).put("space", "foreign"))),
      new JSONObject().put("a", node("same", base)).put("b", node("same", base))
    };
    for (JSONObject graph : invalid) {
      try {
        DriveBranches.combine("space-a", graph);
        fail(graph.toString());
      } catch (IllegalArgumentException expected) {
      }
    }
  }

  @Test
  public void descendantsCannotSilentlyDropOrChangeAnIdentity() throws Exception {
    JSONObject base = doc(), missing = new JSONObject(base.toString());
    missing.getJSONObject("records").remove("task-a");
    JSONObject changed = new JSONObject(base.toString());
    changed.getJSONObject("records").getJSONObject("task-a").put("type", "project");
    for (JSONObject child : new JSONObject[] {missing, changed}) {
      try {
        DriveBranches.combine(
            "space-a", new JSONObject().put("r", node("r", base)).put("c", node("c", child, "r")));
        fail();
      } catch (IllegalArgumentException | IllegalStateException expected) {
      }
    }
  }

  @Test
  public void deletionTombstoneSurvivesAnUnchangedConcurrentBranch() throws Exception {
    JSONObject base = doc(), deleted = new JSONObject(base.toString());
    deleted
        .getJSONObject("records")
        .put("task-a", new JSONObject().put("type", "task").put("deleted", true));
    JSONObject graph =
        new JSONObject()
            .put("r", node("r", base))
            .put("a", node("a", deleted, "r"))
            .put("b", node("b", base, "r"));
    assertTrue(
        DriveBranches.combine("space-a", graph)
            .document()
            .getJSONObject("records")
            .getJSONObject("task-a")
            .getBoolean("deleted"));
  }

  @Test
  public void emptyHistoryAndLongChainDoNotNeedRecursiveTraversal() throws Exception {
    assertEquals(
        0,
        DriveBranches.combine("space-a", new JSONObject())
            .document()
            .getJSONObject("records")
            .length());
    JSONObject graph = new JSONObject(), base = doc();
    for (int i = 0; i < 250; i++)
      graph.put(
          "n" + i, node("op" + i, base, i == 0 ? new String[] {} : new String[] {"n" + (i - 1)}));
    DriveBranches.Result result = DriveBranches.combine("space-a", graph);
    assertEquals("n249", result.heads().getString(0));
    assertEquals(1, result.heads().length());
  }
}
