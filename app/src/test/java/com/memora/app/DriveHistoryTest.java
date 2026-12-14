package com.memora.app;

import static org.junit.Assert.*;

import java.io.IOException;
import java.util.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class DriveHistoryTest {
  final DriveBranchesTest data = new DriveBranchesTest();

  class Source implements DriveHistory.Source {
    JSONObject rows = new JSONObject();
    JSONArray first = new JSONArray(), second = new JSONArray();
    int listings = 0;
    List<String> reads = new ArrayList<>();

    public JSONArray list() {
      return listings++ == 0 ? first : second;
    }

    public JSONObject read(String id) throws Exception {
      reads.add(id);
      if (!rows.has(id)) throw new IOException("Missing version");
      return rows.getJSONObject(id);
    }

    Source add(String id, JSONObject row, boolean listed) throws Exception {
      rows.put(id, row);
      if (listed) {
        JSONObject meta = new JSONObject().put("id", id).put("version", "1");
        first.put(meta);
        second.put(new JSONObject(meta.toString()));
      }
      return this;
    }
  }

  @Test
  public void downloadsReferencedAncestorEvenIfAbsentFromListing() throws Exception {
    JSONObject root = data.doc();
    Source source =
        new Source()
            .add("root", data.node("r", root), false)
            .add("a", data.node("a", data.edit(root, "title", "A"), "root"), true)
            .add("b", data.node("b", data.edit(root, "notes", "B"), "root"), true);
    DriveBranches.Result result = DriveHistory.load("space-a", source);
    assertTrue(result.ready());
    assertEquals(3, source.reads.size());
    assertTrue(source.reads.contains("root"));
    assertEquals("A", data.fields(result.document()).getString("title"));
    assertEquals("B", data.fields(result.document()).getString("notes"));
  }

  @Test
  public void newlyVisibleBranchRequiresReloadInsteadOfPartialResult() throws Exception {
    Source source = new Source().add("a", data.node("a", data.doc()), true);
    source.second.put(new JSONObject().put("id", "b").put("version", "1"));
    try {
      DriveHistory.load("space-a", source);
      fail();
    } catch (IOException expected) {
    }
    assertEquals(2, source.listings);
  }

  @Test
  public void missingParentOrInterruptedDownloadReturnsNoResult() throws Exception {
    Source source = new Source().add("a", data.node("a", data.doc(), "missing"), true);
    try {
      DriveHistory.load("space-a", source);
      fail();
    } catch (IOException expected) {
    }
    assertEquals(1, source.listings);
  }

  @Test
  public void repeatedParentIsReadOnceAndListingOrderDoesNotMatter() throws Exception {
    JSONObject root = data.doc();
    Source source =
        new Source()
            .add("r", data.node("r", root), true)
            .add("a", data.node("a", root, "r"), true)
            .add("b", data.node("b", root, "r"), true);
    source.second =
        new JSONArray().put(source.first.get(2)).put(source.first.get(0)).put(source.first.get(1));
    assertTrue(DriveHistory.load("space-a", source).ready());
    assertEquals(3, new HashSet<>(source.reads).size());
    assertEquals(3, source.reads.size());
  }

  @Test
  public void modifiedMetadataAndForeignSpaceCannotBeApplied() throws Exception {
    Source source = new Source().add("a", data.node("a", data.doc()), true);
    source.second.getJSONObject(0).put("version", "2");
    try {
      DriveHistory.load("space-a", source);
      fail();
    } catch (IOException expected) {
    }
    Source foreign = new Source().add("a", data.node("a", data.doc().put("space", "other")), true);
    try {
      DriveHistory.load("space-a", foreign);
      fail();
    } catch (IOException expected) {
    }
  }
}
