package io.github.hiaselabs.wetter;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.RemoteViews;

/** Drei Widgets, die der Startbildschirm einzeln anbietet. */
public abstract class Widgets extends AppWidgetProvider {
    public static final class Days extends Widgets { }
    public static final class Bar extends Widgets { }
    public static final class Both extends Widgets { }

    /** Reihenfolge wie Render.DAYS, BAR, BOTH. */
    static final Class<?>[] ALL = {Days.class, Bar.class, Both.class};

    @Override
    public void onUpdate(Context ctx, AppWidgetManager m, int[] ids) {
        updateAll(ctx);
        WeatherJob.schedule(ctx);
        if (System.currentTimeMillis() - Weather.fetchedAt(ctx) > 50 * 60_000L) WeatherJob.now(ctx);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context ctx, AppWidgetManager m, int id, Bundle options) {
        updateAll(ctx);
    }

    @Override
    public void onDisabled(Context ctx) {
        if (!any(ctx)) WeatherJob.cancel(ctx);
    }

    static boolean any(Context ctx) {
        AppWidgetManager m = AppWidgetManager.getInstance(ctx);
        for (Class<?> k : ALL) if (m.getAppWidgetIds(new ComponentName(ctx, k)).length > 0) return true;
        return false;
    }

    static void updateAll(Context ctx) {
        AppWidgetManager m = AppWidgetManager.getInstance(ctx);
        Config c = Config.load(ctx);
        Forecast f = Weather.cached(ctx, c);
        String stale = Weather.stale(ctx);
        PendingIntent open = PendingIntent.getActivity(ctx, 0, new Intent(ctx, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        for (int style = 0; style < ALL.length; style++) {
            for (int id : m.getAppWidgetIds(new ComponentName(ctx, ALL[style]))) {
                Bundle o = m.getAppWidgetOptions(id);
                // Hochformat: schmalste Breite, größte Höhe
                int w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
                RemoteViews rv = Render.build(ctx, style, f, c, w, h > 0 ? h : style == Render.BOTH ? 180 : 90, stale);
                rv.setOnClickPendingIntent(android.R.id.background, open);
                m.updateAppWidget(id, rv);
            }
        }
    }
}
