package com.memora.app;

import static org.junit.Assert.*;

import android.app.*;
import android.widget.*;
import java.util.concurrent.atomic.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SyncReviewDialogTest {
  JSONObject conflict() throws Exception {
    JSONObject row =
        new JSONObject()
            .put("reason", "field_conflict")
            .put("fields", "title")
            .put("label", "Mi tarea");
    for (String side : new String[] {"base", "local", "remote"})
      row.put(
          side,
          new JSONObject().put("present", true).put("value", new JSONObject().put("title", side)));
    return row;
  }

  @Test
  public void noDefaultChoiceAndFinalConfirmationBeforeApplying() throws Exception {
    org.robolectric.android.controller.ActivityController<Activity> controller =
        Robolectric.buildActivity(Activity.class).create();
    AtomicReference<JSONArray> result = new AtomicReference<>();
    SyncReviewDialog review =
        new SyncReviewDialog(
            controller.get(), new JSONArray().put(conflict()), result::set, () -> {});
    try {
      review.show();
      AlertDialog first = ShadowAlertDialog.getLatestAlertDialog();
      assertFalse(first.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
      ((RadioButton) first.findViewById(R.id.sync_choice_remote)).performClick();
      assertTrue(first.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
      first.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
      assertNull(result.get());
      AlertDialog confirmation = ShadowAlertDialog.getLatestAlertDialog();
      confirmation.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
      assertEquals("remote", result.get().getJSONObject(0).getString("side"));
    } finally {
      review.close();
      controller.destroy();
    }
  }

  @Test
  public void cancelMakesNoSelectionAndStructuralDetailsAreNotHidden() throws Exception {
    org.robolectric.android.controller.ActivityController<Activity> controller =
        Robolectric.buildActivity(Activity.class).create();
    AtomicBoolean cancelled = new AtomicBoolean();
    SyncReviewDialog review =
        new SyncReviewDialog(
            controller.get(),
            new JSONArray().put(conflict()),
            selection -> fail(),
            () -> cancelled.set(true));
    try {
      review.show();
      ShadowAlertDialog.getLatestAlertDialog()
          .getButton(AlertDialog.BUTTON_NEGATIVE)
          .performClick();
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
      assertTrue(cancelled.get());
      assertFalse(SyncReviewDialog.canPresent(new JSONObject().put("reason", "concurrent_study")));
      assertFalse(SyncReviewDialog.canPresent(conflict().put("fields", "project")));
    } finally {
      review.close();
      controller.destroy();
    }
  }
}
