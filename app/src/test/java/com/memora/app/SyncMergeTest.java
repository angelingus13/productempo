package com.memora.app;

import static org.junit.Assert.*;

import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SyncMergeTest {
  JSONObject doc() throws Exception {
    return new JSONObject()
        .put("version", 1)
        .put("space", "space-a")
        .put("records", new JSONObject());
  }

  JSONObject copy(JSONObject d) throws Exception {
    return new JSONObject(d.toString());
  }

  JSONObject put(JSONObject d, String id, String type, JSONObject fields) throws Exception {
    d.getJSONObject("records").put(id, new JSONObject().put("type", type).put("fields", fields));
    return d;
  }

  JSONObject fields(JSONObject d, String id) throws Exception {
    return d.getJSONObject("records").getJSONObject(id).getJSONObject("fields");
  }

  JSONObject base() throws Exception {
    return put(
        doc(),
        "task-a",
        "task",
        new JSONObject()
            .put("title", "Original")
            .put("notes", "Notas")
            .put("date", "2026-09-26")
            .put("time", "09:00")
            .put("repeat", "none")
            .put("done", false));
  }

  void delete(JSONObject d, String id, String type) throws Exception {
    d.getJSONObject("records").put(id, new JSONObject().put("type", type).put("deleted", true));
  }

  void blocked(SyncMerge.Result r) throws Exception {
    assertFalse(r.ready());
    assertTrue(r.conflicts().length() > 0);
    try {
      r.document();
      fail();
    } catch (IllegalStateException expected) {
    }
  }

  @Test
  public void independentFieldsMergeWithoutChangingInputs() throws Exception {
    JSONObject b = base(), l = copy(b), r = copy(b);
    fields(l, "task-a").put("title", "Local");
    fields(r, "task-a").put("notes", "Remote");
    String before = l.toString();
    JSONObject result = SyncMerge.merge(b, l, r).document();
    assertEquals("Local", fields(result, "task-a").getString("title"));
    assertEquals("Remote", fields(result, "task-a").getString("notes"));
    assertEquals(before, l.toString());
    fields(result, "task-a").put("title", "Tamper");
    assertEquals("Local", fields(l, "task-a").getString("title"));
  }

  @Test
  public void conflictingNotesPreserveBothAlternativesAndCannotApply() throws Exception {
    JSONObject b = base(), l = copy(b), r = copy(b);
    fields(l, "task-a").put("notes", "Left");
    fields(r, "task-a").put("notes", "Right");
    SyncMerge.Result result = SyncMerge.merge(b, l, r);
    blocked(result);
    String conflicts = result.conflicts().toString();
    assertTrue(conflicts.contains("Left"));
    assertTrue(conflicts.contains("Right"));
  }

  @Test
  public void explicitDeletionPropagatesAndDoesNotResurrect() throws Exception {
    JSONObject b = base(), r = copy(b);
    delete(r, "task-a", "task");
    JSONObject merged = SyncMerge.merge(b, copy(b), r).document();
    assertTrue(merged.getJSONObject("records").getJSONObject("task-a").getBoolean("deleted"));
    assertEquals(merged.toString(), SyncMerge.merge(b, copy(b), merged).document().toString());
  }

  @Test
  public void editVersusDeletionRequiresDecision() throws Exception {
    JSONObject b = base(), l = copy(b), r = copy(b);
    fields(l, "task-a").put("notes", "Nueva nota");
    delete(r, "task-a", "task");
    blocked(SyncMerge.merge(b, l, r));
  }

  @Test
  public void missingBaseRecordIsNotAnImplicitDelete() throws Exception {
    try {
      SyncMerge.merge(base(), doc(), base());
      fail();
    } catch (IllegalArgumentException expected) {
    }
  }

  @Test
  public void simultaneousCreationsWithDifferentIdsArePreserved() throws Exception {
    JSONObject l = put(doc(), "one", "task", new JSONObject().put("title", "One")),
        r = put(doc(), "two", "task", new JSONObject().put("title", "Two"));
    assertEquals(2, SyncMerge.merge(doc(), l, r).document().getJSONObject("records").length());
  }

  @Test
  public void identityCollisionCannotSilentlyCombineDifferentRecords() throws Exception {
    JSONObject l = put(doc(), "same", "task", new JSONObject().put("title", "One")),
        r = put(doc(), "same", "task", new JSONObject().put("title", "Two"));
    blocked(SyncMerge.merge(doc(), l, r));
  }

  @Test
  public void scheduleChangesAreAtomicEvenWhenDifferentFieldsChanged() throws Exception {
    JSONObject b = base(), l = copy(b), r = copy(b);
    fields(l, "task-a").put("date", "2026-09-27");
    fields(r, "task-a").put("done", true);
    blocked(SyncMerge.merge(b, l, r));
  }

  @Test
  public void arraysAreNotUnionedAndNullDiffersFromRemovedField() throws Exception {
    JSONObject b = base(), l = copy(b), r = copy(b);
    fields(b, "task-a").put("subtasks", new JSONArray());
    l = copy(b);
    r = copy(b);
    fields(l, "task-a").put("subtasks", new JSONArray().put("a"));
    fields(r, "task-a").put("subtasks", new JSONArray().put("b"));
    blocked(SyncMerge.merge(b, l, r));
    l = copy(b);
    r = copy(b);
    fields(l, "task-a").put("notes", JSONObject.NULL);
    fields(r, "task-a").remove("notes");
    blocked(SyncMerge.merge(b, l, r));
  }

  @Test
  public void differentAccountsAndUnknownVersionsAreRejected() throws Exception {
    JSONObject other = base().put("space", "space-b");
    try {
      SyncMerge.merge(base(), base(), other);
      fail();
    } catch (IllegalArgumentException expected) {
    }
    try {
      SyncMerge.merge(base(), base(), base().put("version", 2));
      fail();
    } catch (IllegalArgumentException expected) {
    }
  }

  @Test
  public void localRuntimeAndNestedCredentialsAreRejected() throws Exception {
    JSONObject b = base();
    fields(b, "task-a").put("alarm", 123);
    try {
      SyncMerge.merge(b, b, b);
      fail();
    } catch (IllegalArgumentException expected) {
    }
    b = base();
    fields(b, "task-a").put("extra", new JSONObject().put("accessToken", "secret"));
    try {
      SyncMerge.merge(b, b, b);
      fail();
    } catch (IllegalArgumentException expected) {
    }
  }

  @Test
  public void typeChangesAreRejectedEvenIfOneSideUnchanged() throws Exception {
    JSONObject b = base(), r = copy(b);
    r.getJSONObject("records").getJSONObject("task-a").put("type", "habit");
    blocked(SyncMerge.merge(b, copy(b), r));
  }

  @Test
  public void concurrentSameDayHabitLogsRequireResolution() throws Exception {
    JSONObject b = doc(), l = doc(), r = doc();
    JSONObject fields =
        new JSONObject().put("habit", "habit-a").put("date", "2026-09-26").put("value", 1);
    put(l, "log-a", "log", fields);
    put(r, "log-b", "log", copy(fields));
    blocked(SyncMerge.merge(b, l, r));
  }

  @Test
  public void concurrentReviewsAreNotHiddenByEqualCounters() throws Exception {
    JSONObject b =
        put(
            doc(),
            "topic-a",
            "topic",
            new JSONObject().put("title", "Tema").put("completedCount", 0).put("step", 0));
    JSONObject l = copy(b), r = copy(b);
    fields(l, "topic-a").put("completedCount", 1).put("step", 1);
    fields(r, "topic-a").put("completedCount", 1).put("step", 1);
    put(
        l,
        "review-a",
        "review",
        new JSONObject().put("topic", "topic-a").put("completedAt", "2026-09-26"));
    put(
        r,
        "review-b",
        "review",
        new JSONObject().put("topic", "topic-a").put("completedAt", "2026-09-26"));
    SyncMerge.Result result = SyncMerge.merge(b, l, r);
    blocked(result);
    assertTrue(result.conflicts().toString().contains("concurrent_study"));
  }

  @Test
  public void reviewAndIndependentTopicTitleCanMerge() throws Exception {
    JSONObject b =
        put(
            doc(),
            "topic-a",
            "topic",
            new JSONObject().put("title", "Tema").put("completedCount", 0));
    JSONObject l = copy(b), r = copy(b);
    fields(l, "topic-a").put("completedCount", 1);
    put(l, "review-a", "review", new JSONObject().put("topic", "topic-a"));
    fields(r, "topic-a").put("title", "Mejor título");
    JSONObject result = SyncMerge.merge(b, l, r).document();
    assertEquals("Mejor título", fields(result, "topic-a").getString("title"));
    assertEquals(1, fields(result, "topic-a").getInt("completedCount"));
  }

  @Test
  public void reviewCannotSurviveItsTopicDeletionSilently() throws Exception {
    JSONObject b = put(doc(), "topic-a", "topic", new JSONObject().put("title", "Tema")),
        l = copy(b),
        r = copy(b);
    put(l, "review-a", "review", new JSONObject().put("topic", "topic-a"));
    delete(r, "topic-a", "topic");
    blocked(SyncMerge.merge(b, l, r));
  }

  @Test
  public void identicalRetryAndSwappedSidesConverge() throws Exception {
    JSONObject b = base(), l = copy(b), r = copy(b);
    fields(l, "task-a").put("title", "Uno");
    fields(r, "task-a").put("notes", "Dos");
    String result = SyncMerge.merge(b, l, r).document().toString();
    assertEquals(result, SyncMerge.merge(b, r, l).document().toString());
    JSONObject done = SyncMerge.merge(b, l, r).document();
    assertEquals(result, SyncMerge.merge(done, copy(done), copy(done)).document().toString());
  }

  @Test
  public void oversizedAndDeepRecordsFailBeforeMerge() throws Exception {
    JSONObject b = base();
    fields(b, "task-a").put("notes", new String(new char[200001]).replace('\0', 'a'));
    try {
      SyncMerge.merge(b, b, b);
      fail();
    } catch (IllegalArgumentException expected) {
    }
    b = base();
    JSONObject nested = fields(b, "task-a");
    for (int i = 0; i < 15; i++) {
      JSONObject next = new JSONObject();
      nested.put("nested", next);
      nested = next;
    }
    try {
      SyncMerge.merge(b, b, b);
      fail();
    } catch (IllegalArgumentException expected) {
    }
  }

  @Test
  public void habitTargetAndItsRuleHistoryCannotBeMixedAcrossDevices() throws Exception {
    JSONObject b =
        put(
            doc(),
            "habit-a",
            "habit",
            new JSONObject().put("target", 1).put("ruleHistory", new JSONArray()));
    JSONObject l = copy(b), r = copy(b);
    fields(l, "habit-a").put("target", 2);
    fields(r, "habit-a")
        .put(
            "ruleHistory",
            new JSONArray().put(new JSONObject().put("target", 1).put("unit", "páginas")));
    blocked(SyncMerge.merge(b, l, r));
  }
}
