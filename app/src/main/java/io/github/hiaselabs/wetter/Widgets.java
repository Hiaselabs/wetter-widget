package io.github.hiaselabs.wetter;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.RemoteViews;
import android.widget.Toast;

/** Drei Widgets, die der Startbildschirm einzeln anbietet. */
public abstract class Widgets extends AppWidgetProvider {
    public static final class Days extends Widgets { }
    public static final class Bar extends Widgets { }
    public static final class Both extends Widgets { }

    /** Reihenfolge wie Render.DAYS, BAR, BOTH. */
    static final Class<?>[] ALL = {Days.class, Bar.class, Both.class};

    private static final String REFRESH = "io.github.hiaselabs.wetter.REFRESH";
    private static volatile boolean busy;

    static PendingIntent refreshIntent(Context ctx) {
        return PendingIntent.getBroadcast(ctx, 1, new Intent(ctx, Days.class).setAction(REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Der Knopf im Widget holt das Wetter sofort, ohne auf den Hintergrunddienst zu warten. */
    @Override
    public void onReceive(Context context, Intent i) {
        if (!REFRESH.equals(i.getAction())) { super.onReceive(context, i); return; }
        if (busy) return;
        busy = true;
        Context ctx = context.getApplicationContext();
        PendingResult result = goAsync();
        updateAll(ctx);
        new Thread(() -> {
            String error = "Aktualisieren ging nicht.";
            try {
                long start = System.currentTimeMillis();
                error = Weather.refresh(ctx, 5);
                Thread.sleep(Math.max(0, 700 - (System.currentTimeMillis() - start))); // sonst blitzt es nur
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                busy = false;
                updateAll(ctx);
                if (error != null) {
                    String msg = error;
                    new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show());
                }
                result.finish();
            }
        }, "widget-refresh").start();
    }

    @Override
    public void onUpdate(Context ctx, AppWidgetManager m, int[] ids) {
        updateAll(ctx);
        WeatherJob.schedule(ctx);
        int every = Config.load(ctx).every;
        long age = System.currentTimeMillis() - Weather.fetchedAt(ctx);
        if (Weather.fetchedAt(ctx) == 0 || every > 0 && age > (every + 20) * 60_000L) WeatherJob.now(ctx);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context ctx, AppWidgetManager m, int id, Bundle options) {
        updateAll(ctx);
    }

    @Override
    public void onDisabled(Context ctx) {
        if (!any(ctx)) WeatherJob.cancel(ctx);
    }

    static boolean any(Context ctx) { return count(ctx) > 0; }

    static int count(Context ctx) {
        AppWidgetManager m = AppWidgetManager.getInstance(ctx);
        int n = 0;
        for (Class<?> k : ALL) n += m.getAppWidgetIds(new ComponentName(ctx, k)).length;
        return n;
    }

    static void updateAll(Context ctx) {
        AppWidgetManager m = AppWidgetManager.getInstance(ctx);
        Config c = Config.load(ctx);
        Forecast f = Weather.cached(ctx, c);
        String stale = Weather.stale(ctx, c);
        String url = f == null ? null : Link.url(c, c.open);
        Intent target = url == null ? new Intent(ctx, MainActivity.class)
                : new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent open = PendingIntent.getActivity(ctx, url == null ? 0 : 2, target,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        for (int style = 0; style < ALL.length; style++) {
            for (int id : m.getAppWidgetIds(new ComponentName(ctx, ALL[style]))) {
                Bundle o = m.getAppWidgetOptions(id);
                // Hochformat: schmalste Breite, größte Höhe
                int w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
                RemoteViews rv = Render.build(ctx, style, f, c, w, h > 0 ? h : style == Render.BOTH ? 180 : 90, stale, busy);
                rv.setOnClickPendingIntent(android.R.id.background, open);
                m.updateAppWidget(id, rv);
            }
        }
    }
}
