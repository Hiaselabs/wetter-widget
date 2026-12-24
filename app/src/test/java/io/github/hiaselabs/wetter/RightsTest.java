package io.github.hiaselabs.wetter;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.AlertDialog;
import android.app.AppOpsManager;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

/** Abgelehnte Berechtigungen: Die App erklärt jedes Mal den Weg und macht nach dem Erlauben weiter. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "de-w392dp-h850dp-xxhdpi")
public class RightsTest {
    @After
    public void clean() { PinRight.forTest = null; }

    static View find(View v, String text) {
        if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View r = find(((ViewGroup) v).getChildAt(i), text);
            if (r != null) return r;
        }
        return null;
    }

    static CharSequence title() {
        AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
        return d == null || !d.isShowing() ? "" : shadowOf(d).getTitle();
    }

    @Test
    public void gesperrtesHinzufuegen() {
        PinRight.forTest = AppOpsManager.MODE_IGNORED;
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = c.get();
        shadowOf(AppWidgetManager.getInstance(a)).setRequestPinAppWidgetSupported(true);
        View root = a.getWindow().getDecorView();
        assertTrue("Hinweis fehlt", find(root, "Berechtigung öffnen").isShown());
        for (int i = 0; i < 3; i++) { // auch beim dritten Mal kommt die Erklärung
            find(root, "Hinzufügen").performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals("Widget wurde blockiert", title().toString());
            if (i < 2) ShadowAlertDialog.getLatestAlertDialog().dismiss();
        }
        assertEquals(0, Widgets.count(a));
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        Intent i = shadowOf(a).getNextStartedActivity();
        while (i != null && !Settings.ACTION_APPLICATION_DETAILS_SETTINGS.equals(i.getAction())) i = shadowOf(a).getNextStartedActivity();
        assertNotNull("Einstellungen nicht geöffnet", i);
        c.pause();
        PinRight.forTest = AppOpsManager.MODE_ALLOWED;
        c.resume();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("nach dem Erlauben nicht von selbst hinzugefügt", 1, Widgets.count(a));
        assertFalse("Hinweis steht noch da", find(root, "Berechtigung öffnen").isShown());
    }

    @Test
    public void gesperrterStandort() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        String[] p = {Manifest.permission.ACCESS_COARSE_LOCATION};
        assertTrue(find(a.getWindow().getDecorView(), "Standort erlauben").isShown());
        shadowOf(a.getPackageManager()).setShouldShowRequestPermissionRationale(p[0], true);
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3));
        a.onRequestPermissionsResult(1, p, new int[]{PackageManager.PERMISSION_DENIED});
        assertEquals("nach dem ersten Nein noch keine Erklärung", "", title().toString());
        shadowOf(a.getPackageManager()).setShouldShowRequestPermissionRationale(p[0], false);
        a.onRequestPermissionsResult(1, p, new int[]{PackageManager.PERMISSION_DENIED});
        assertEquals("Standort ist gesperrt", title().toString());
    }
}
