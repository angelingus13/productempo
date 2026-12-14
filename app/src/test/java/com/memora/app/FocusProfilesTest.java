package com.memora.app;

import static org.junit.Assert.*;

import android.content.*;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FocusProfilesTest {
  Context c;
  SharedPreferences prefs;

  Set<String> set(String... s) {
    return new HashSet<>(Arrays.asList(s));
  }

  @Before
  public void setup() {
    c = RuntimeEnvironment.getApplication();
    prefs = FocusShield.prefs(c);
    prefs
        .edit()
        .clear()
        .putStringSet("apps", set("com.example.social"))
        .putStringSet("domains", set("example.com"))
        .putBoolean("enabled", true)
        .putBoolean("consent", true)
        .commit();
  }

  @Test
  public void migrationPreservesSelectionAndPermissionsAndRunsOnce() throws Exception {
    JSONObject state = FocusProfiles.read(c);
    String id = state.getString("active");
    assertEquals("Mi enfoque", FocusProfiles.profile(state, id).getString("name"));
    assertEquals(set("com.example.social"), prefs.getStringSet("apps", null));
    assertEquals(set("example.com"), prefs.getStringSet("domains", null));
    assertTrue(prefs.getBoolean("enabled", false));
    assertTrue(prefs.getBoolean("consent", false));
    assertEquals(id, FocusProfiles.read(c).getString("active"));
  }

  @Test
  public void createDoesNotActivateAndSwitchUpdatesBothRuleSets() throws Exception {
    String original = FocusProfiles.read(c).getString("active"),
        other = FocusProfiles.create(c, "Estudiar", null);
    assertEquals(original, FocusProfiles.read(c).getString("active"));
    FocusProfiles.activate(c, other);
    assertTrue(prefs.getStringSet("apps", null).isEmpty());
    assertTrue(prefs.getStringSet("domains", null).isEmpty());
    FocusProfiles.selection(c, "domains", set("study.example"));
    FocusProfiles.activate(c, original);
    assertEquals(set("example.com"), prefs.getStringSet("domains", null));
    FocusProfiles.activate(c, other);
    assertEquals(set("study.example"), prefs.getStringSet("domains", null));
  }

  @Test
  public void duplicationIsIndependentAndCanCopyInactiveProfile() throws Exception {
    String original = FocusProfiles.read(c).getString("active"),
        empty = FocusProfiles.create(c, "Vacío", null);
    FocusProfiles.activate(c, empty);
    String copied = FocusProfiles.create(c, "Trabajo", original);
    FocusProfiles.activate(c, copied);
    assertEquals(set("example.com"), prefs.getStringSet("domains", null));
    FocusProfiles.selection(c, "domains", set("new.example"));
    FocusProfiles.activate(c, original);
    assertEquals(set("example.com"), prefs.getStringSet("domains", null));
  }

  @Test
  public void invalidNamesAndDuplicateNamesDoNotAlterProfiles() throws Exception {
    String id = FocusProfiles.read(c).getString("active");
    String before = prefs.getString("profiles_v1", null);
    for (String name :
        new String[] {" ", "MI ENFOQUE", new String(new char[61]).replace('\0', 'a')}) {
      try {
        FocusProfiles.create(c, name, null);
        fail();
      } catch (IllegalArgumentException expected) {
      }
      assertEquals(before, prefs.getString("profiles_v1", null));
    }
    FocusProfiles.rename(c, id, "Lectura");
    assertEquals("Lectura", FocusProfiles.profile(FocusProfiles.read(c), id).getString("name"));
  }

  @Test
  public void cannotDeleteActiveProfileOrLastProfile() throws Exception {
    String id = FocusProfiles.read(c).getString("active");
    try {
      FocusProfiles.delete(c, id);
      fail();
    } catch (IllegalArgumentException expected) {
    }
    String other = FocusProfiles.create(c, "Trabajo", null);
    try {
      FocusProfiles.delete(c, id);
      fail();
    } catch (IllegalArgumentException expected) {
    }
    FocusProfiles.delete(c, other);
    assertEquals(1, FocusProfiles.read(c).getJSONArray("profiles").length());
  }

  @Test
  public void protectedAppsAreExcludedAndInvalidDomainsRejected() throws Exception {
    FocusProfiles.selection(
        c, "apps", set("com.android.settings", c.getPackageName(), "com.example.social"));
    assertEquals(set("com.example.social"), prefs.getStringSet("apps", null));
    String before = prefs.getString("profiles_v1", null);
    try {
      FocusProfiles.selection(c, "domains", set("https://example.com/path"));
      fail();
    } catch (IllegalArgumentException expected) {
    }
    assertEquals(before, prefs.getString("profiles_v1", null));
  }

  @Test
  public void corruptStorageIsNotReplacedWithEmptyProfiles() throws Exception {
    prefs.edit().putString("profiles_v1", "{broken").commit();
    try {
      FocusProfiles.read(c);
      fail();
    } catch (JSONException expected) {
    }
    assertEquals("{broken", prefs.getString("profiles_v1", null));
    assertEquals(set("example.com"), prefs.getStringSet("domains", null));
  }

  @Test
  public void staleEditorCannotOverwriteNewActiveProfile() throws Exception {
    String old = FocusProfiles.read(c).getString("active"),
        next = FocusProfiles.create(c, "Estudio", null);
    FocusProfiles.activate(c, next);
    try {
      FocusProfiles.selection(c, "domains", set("changed.example"), old);
      fail();
    } catch (IllegalStateException expected) {
    }
    assertTrue(prefs.getStringSet("domains", null).isEmpty());
    FocusProfiles.activate(c, old);
    assertEquals(set("example.com"), prefs.getStringSet("domains", null));
  }
}
