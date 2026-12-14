package com.memora.app;

import static org.junit.Assert.*;

import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SyncReviewTest {
  @Test
  public void progressAndReviewHistoryCannotComeFromDifferentChoices() throws Exception {
    JSONObject base = doc();
    base.getJSONObject("records")
        .put(
            "t",
            row(
                "topic",
                new JSONObject().put("title", "Topic").put("step", 0).put("completedCount", 0)));
    JSONObject left = copy(base), right = copy(base);
    fields(left, "t").put("step", 1).put("completedCount", 1);
    fields(right, "t").put("step", 2).put("completedCount", 2);
    left.getJSONObject("records")
        .put("rl", row("review", new JSONObject().put("topic", "t").put("completedAt", 1)));
    right
        .getJSONObject("records")
        .put("rr", row("review", new JSONObject().put("topic", "t").put("completedAt", 2)));
    SyncReview review = new SyncReview(base, left, right);
    JSONArray selections = choices(review, "local"), conflicts = review.conflicts();
    for (int i = 0; i < conflicts.length(); i++)
      if (conflicts.getJSONObject(i).getString("reason").equals("concurrent_study"))
        selections.getJSONObject(i).put("side", "remote");
    try {
      review.resolve(selections);
      fail();
    } catch (IllegalArgumentException expected) {
    }
    assertEquals(0, fields(base, "t").getInt("step"));
  }

  JSONObject doc() throws Exception {
    return new JSONObject()
        .put("version", 1)
        .put("space", "space-a")
        .put("records", new JSONObject());
  }

  JSONObject row(String type, JSONObject fields) throws Exception {
    return new JSONObject().put("type", type).put("fields", fields);
  }

  JSONObject task(String title) throws Exception {
    return row("task", new JSONObject().put("title", title).put("priority", 2));
  }

  JSONObject copy(JSONObject value) throws Exception {
    return new JSONObject(value.toString());
  }

  JSONObject fields(JSONObject doc, String id) throws Exception {
    return doc.getJSONObject("records").getJSONObject(id).getJSONObject("fields");
  }

  JSONArray choices(SyncReview review, String side) throws Exception {
    JSONArray all = new JSONArray();
    for (int i = 0; i < review.conflicts().length(); i++)
      all.put(new JSONObject().put("index", i).put("side", side));
    return all;
  }

  @Test
  public void choosingTitlePreservesIndependentNotesAndPriority() throws Exception {
    JSONObject base = doc();
    base.getJSONObject("records").put("a", task("Base"));
    JSONObject left = copy(base), right = copy(base);
    fields(left, "a").put("title", "Local").put("notes", "Local note");
    fields(right, "a").put("title", "Remote").put("priority", 3);
    SyncReview review = new SyncReview(base, left, right);
    JSONObject out = review.resolve(choices(review, "remote")).document();
    assertEquals("Remote", fields(out, "a").getString("title"));
    assertEquals("Local note", fields(out, "a").getString("notes"));
    assertEquals(3, fields(out, "a").getInt("priority"));
    assertEquals("Local", fields(left, "a").getString("title"));
    assertEquals("Base", fields(base, "a").getString("title"));
  }

  @Test
  public void atomicScheduleUsesOneWholeVersion() throws Exception {
    JSONObject base = doc();
    base.getJSONObject("records").put("a", task("A"));
    fields(base, "a").put("date", "2026-10-01").put("time", "10:00");
    JSONObject left = copy(base), right = copy(base);
    fields(left, "a").put("date", "2026-10-02");
    fields(right, "a").put("time", "12:00");
    SyncReview review = new SyncReview(base, left, right);
    JSONObject out = review.resolve(choices(review, "local")).document();
    assertEquals("2026-10-02", fields(out, "a").getString("date"));
    assertEquals("10:00", fields(out, "a").getString("time"));
  }

  @Test
  public void deletionAndRestoreRequireExplicitChoice() throws Exception {
    JSONObject base = doc();
    base.getJSONObject("records").put("a", task("Base"));
    JSONObject left = copy(base), right = copy(base);
    left.getJSONObject("records")
        .put("a", new JSONObject().put("type", "task").put("deleted", true));
    fields(right, "a").put("title", "Edited");
    SyncReview review = new SyncReview(base, left, right);
    assertTrue(
        review
            .resolve(choices(review, "local"))
            .document()
            .getJSONObject("records")
            .getJSONObject("a")
            .getBoolean("deleted"));
    assertEquals(
        "Edited",
        fields(review.resolve(choices(review, "remote")).document(), "a").getString("title"));
  }

  @Test
  public void choosingMissingBaseRetainsATombstoneForNewIdentity() throws Exception {
    JSONObject base = doc(), left = doc(), right = doc();
    left.getJSONObject("records").put("a", task("Left"));
    right.getJSONObject("records").put("a", task("Right"));
    SyncReview review = new SyncReview(base, left, right);
    assertTrue(
        review
            .resolve(choices(review, "base"))
            .document()
            .getJSONObject("records")
            .getJSONObject("a")
            .getBoolean("deleted"));
  }

  @Test
  public void missingNullAndArrayValuesStayDistinct() throws Exception {
    JSONObject base = doc();
    base.getJSONObject("records").put("a", task("A"));
    fields(base, "a").put("notes", "Original").put("tags", new JSONArray());
    JSONObject left = copy(base), right = copy(base);
    fields(left, "a").remove("notes");
    fields(right, "a").put("notes", JSONObject.NULL);
    fields(left, "a").put("tags", new JSONArray().put("left"));
    fields(right, "a").put("tags", new JSONArray().put("right"));
    SyncReview review = new SyncReview(base, left, right);
    JSONObject local = review.resolve(choices(review, "local")).document(),
        remote = review.resolve(choices(review, "remote")).document();
    assertFalse(fields(local, "a").has("notes"));
    assertTrue(fields(remote, "a").isNull("notes"));
    assertEquals("[\"left\"]", fields(local, "a").getJSONArray("tags").toString());
  }

  @Test
  public void concurrentStudySelectsCoherentProgressAndReviewLog() throws Exception {
    JSONObject base = doc();
    base.getJSONObject("records")
        .put(
            "t",
            row(
                "topic",
                new JSONObject().put("title", "Topic").put("step", 0).put("completedCount", 0)));
    JSONObject left = copy(base), right = copy(base);
    fields(left, "t").put("step", 1).put("completedCount", 1).put("notes", "Keep note");
    fields(right, "t").put("step", 1).put("completedCount", 1);
    left.getJSONObject("records")
        .put("rl", row("review", new JSONObject().put("topic", "t").put("completedAt", 1)));
    right
        .getJSONObject("records")
        .put("rr", row("review", new JSONObject().put("topic", "t").put("completedAt", 2)));
    SyncReview review = new SyncReview(base, left, right);
    JSONObject out = review.resolve(choices(review, "remote")).document();
    assertEquals(1, fields(out, "t").getInt("completedCount"));
    assertEquals("Keep note", fields(out, "t").getString("notes"));
    assertTrue(out.getJSONObject("records").getJSONObject("rl").getBoolean("deleted"));
    assertEquals(2, fields(out, "rr").getInt("completedAt"));
  }

  @Test
  public void incompleteDuplicateAndOverflowChoicesAreRejected() throws Exception {
    JSONObject base = doc();
    base.getJSONObject("records").put("a", task("Base"));
    JSONObject left = copy(base), right = copy(base);
    fields(left, "a").put("title", "L");
    fields(right, "a").put("title", "R");
    SyncReview review = new SyncReview(base, left, right);
    for (JSONArray invalid :
        new JSONArray[] {
          new JSONArray(),
          new JSONArray().put(new JSONObject().put("index", 4294967296L).put("side", "local")),
          new JSONArray().put(new JSONObject().put("index", 0).put("side", "latest"))
        }) {
      try {
        review.resolve(invalid);
        fail();
      } catch (IllegalArgumentException expected) {
      }
    }
  }

  @Test
  public void incompatibleRecordTypesAreNotReinterpretedByChoice() throws Exception {
    JSONObject base = doc(), left = doc(), right = doc();
    left.getJSONObject("records").put("a", task("L"));
    right.getJSONObject("records").put("a", row("habit", new JSONObject().put("title", "R")));
    SyncReview review = new SyncReview(base, left, right);
    try {
      review.resolve(choices(review, "local"));
      fail();
    } catch (IllegalStateException expected) {
    }
  }
}
