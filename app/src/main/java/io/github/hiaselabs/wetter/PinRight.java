package io.github.hiaselabs.wetter;

import android.app.Activity;
import android.app.AppOpsManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.provider.Settings;

/**
 * Xiaomi (MIUI, HyperOS) hat eine eigene Berechtigung „Startbildschirm-Verknüpfungen“. Ist sie einmal abgelehnt,
 * verwirft das System jede Anfrage für ein Widget ohne Meldung und fragt nie wieder. Keine App kann das Fenster
 * erneut öffnen, sie kann nur erkennen, dass es gesperrt ist, und zur richtigen Einstellung führen.
 */
final class PinRight {
    private static final int OP = 10017; // Xiaomis Nummer für Verknüpfungen, steht in keiner Android-Doku
    static Integer forTest;

    private PinRight() { }

    /** true nur, wenn das System die Sperre eindeutig meldet. Unbekannt gilt als erlaubt. */
    static boolean blocked(Context c) {
        if (forTest != null) return forTest == AppOpsManager.MODE_IGNORED;
        if (!xiaomi()) return false;
        try {
            Object mode = AppOpsManager.class.getMethod("checkOpNoThrow", int.class, int.class, String.class)
                    .invoke(c.getSystemService(AppOpsManager.class), OP, Process.myUid(), c.getPackageName());
            return mode instanceof Integer && ((Integer) mode == AppOpsManager.MODE_IGNORED || (Integer) mode == AppOpsManager.MODE_ERRORED);
        } catch (Throwable e) {
            return false;
        }
    }

    static boolean xiaomi() {
        return "xiaomi".equalsIgnoreCase(Build.MANUFACTURER) || "redmi".equalsIgnoreCase(Build.BRAND) || "poco".equalsIgnoreCase(Build.BRAND);
    }

    /** Öffnet auf Xiaomi direkt die Berechtigungen dieser App, sonst die App-Einstellungen. */
    static void open(Activity a) {
        if (xiaomi()) {
            Intent i = new Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", a.getPackageName());
            for (String cls : new String[]{"com.miui.permcenter.permissions.PermissionsEditorActivity", null}) {
                try {
                    if (cls != null) i.setClassName("com.miui.securitycenter", cls);
                    else i.setComponent(null).setPackage("com.miui.securitycenter");
                    a.startActivity(i);
                    return;
                } catch (Exception ignored) { }
            }
        }
        a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName())));
    }
}
