package com.memora.app;
import android.app.*;
import android.content.Intent;
import android.provider.Settings;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class FocusConsentTest {
    Activity activity;
    @Before public void setup(){activity=Robolectric.buildActivity(Activity.class).setup().get();FocusShield.prefs(activity).edit().clear().commit();}
    @After public void close(){activity.finish();}
    @Test public void cancelDoesNotGrantConsentOrOpenSettings(){FocusShield.consent(activity);ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertFalse(FocusShield.prefs(activity).getBoolean("consent",false));assertFalse(FocusShield.prefs(activity).getBoolean("enabled",false));assertNull(Shadows.shadowOf(activity).getNextStartedActivity());}
    @Test public void acceptanceOpensSystemPermissionWithoutClaimingItGranted(){FocusShield.consent(activity);ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertTrue(FocusShield.prefs(activity).getBoolean("consent",false));Intent opened=Shadows.shadowOf(activity).getNextStartedActivity();assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS,opened.getAction());assertFalse(FocusShield.permission(activity));}
}
