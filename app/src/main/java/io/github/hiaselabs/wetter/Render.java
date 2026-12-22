package io.github.hiaselabs.wetter;

import android.content.Context;
import android.view.View;
import android.widget.RemoteViews;

import java.time.format.TextStyle;
import java.util.Locale;

/** Baut die drei Widgets. Dieselbe Ansicht zeigt auch die Vorschau in der App. */
final class Render {
    static final int DAYS = 0, BAR = 1, BOTH = 2;
    private static final String[] NAMES = {"Heute", "Morgen", "Übermorgen"};

    /** @param stale „Stand 14:30“, wenn die Daten alt sind, sonst null */
    static RemoteViews build(Context ctx, int style, Forecast f, Config c, int widthDp, int heightDp, String stale) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget);
        rv.removeAllViews(R.id.top);
        rv.removeAllViews(R.id.days);
        Paint p = new Paint(c.look);
        rv.setInt(android.R.id.background, "setBackgroundResource", p.background);
        p.text(rv, R.id.empty, p.ink);
        p.fill(rv, R.id.hline, p.line);
        if (f == null) {
            show(rv, R.id.top, false);
            show(rv, R.id.hline, false);
            show(rv, R.id.days, false);
            show(rv, R.id.empty, true);
            rv.setTextViewText(R.id.empty, c.hasPlace ? "Wetter wird geladen, tippen zum Öffnen" : "Tippen und Ort festlegen");
            return rv;
        }
        show(rv, R.id.empty, false);
        boolean bar = style != DAYS, days = style == DAYS || style == BOTH && heightDp >= 118;
        show(rv, R.id.top, bar);
        show(rv, R.id.days, days);
        show(rv, R.id.hline, bar && days);
        if (bar) rv.addView(R.id.top, bar(ctx, f, c, p, widthDp, stale));
        if (days) {
            boolean small = heightDp < (style == DAYS ? 84 : 170);
            int from = style == DAYS ? 0 : 1;
            boolean any = false;
            for (int i = from; i < f.days.size(); i++) any |= f.showUmbrella(f.days.get(i), c) || f.showGlasses(f.days.get(i), c) || f.showCar(f.days.get(i), c);
            for (int i = from; i < f.days.size(); i++) {
                if (i > from) {
                    RemoteViews line = new RemoteViews(ctx.getPackageName(), R.layout.vline);
                    p.fill(line, R.id.vline, p.line);
                    rv.addView(R.id.days, line);
                }
                rv.addView(R.id.days, day(ctx, f, i, c, p, small, any, i == 0 ? stale : null));
            }
        }
        return rv;
    }

    private static RemoteViews bar(Context ctx, Forecast f, Config c, Paint p, int widthDp, String stale) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.bar);
        Forecast.Day d = f.days.get(0);
        boolean u = f.showUmbrella(d, c), g = f.showGlasses(d, c), car = f.showCar(d, c);
        int tips = (u ? 1 : 0) + (g ? 1 : 0) + (car ? 1 : 0);
        rv.setImageViewResource(R.id.icon, drawable(f.icon));
        rv.setTextViewText(R.id.now, f.now + "°");
        rv.setTextViewText(R.id.hi, d.hi + "°");
        rv.setTextViewText(R.id.lo, d.lo + "°");
        boolean room = tips < 3 && !(widthDp > 0 && widthDp < 290 && tips == 2);
        show(rv, R.id.hilo, room);
        show(rv, R.id.lo, c.low);
        show(rv, R.id.stale, stale != null && tips < 2);
        rv.setTextViewText(R.id.stale, stale == null ? "" : stale);
        show(rv, R.id.tip_umb, u);
        show(rv, R.id.tip_uv, g);
        show(rv, R.id.tip_car, car);
        rv.setTextViewText(R.id.t_umb, d.rainFrom <= f.hour ? "jetzt" : "ab " + d.rainFrom + " Uhr");
        rv.setTextViewText(R.id.t_uv, "UV " + Math.round(d.uv));
        rv.setTextViewText(R.id.t_car, "≈ " + Math.round(d.kwh) + " kWh");
        show(rv, R.id.t_umb, c.details);
        show(rv, R.id.t_uv, c.details);
        show(rv, R.id.t_car, c.kwh);
        p.text(rv, R.id.now, p.ink);
        p.text(rv, R.id.hi, p.soft);
        p.text(rv, R.id.lo, p.soft);
        p.text(rv, R.id.stale, p.soft);
        p.text(rv, R.id.t_umb, p.rain);
        p.text(rv, R.id.t_uv, p.ink);
        p.text(rv, R.id.t_car, p.ink);
        p.icons(rv);
        return rv;
    }

    /** Schmale Spalte: Fällt beides an, geht der Schirm vor der Sonnenbrille. */
    private static RemoteViews day(Context ctx, Forecast f, int i, Config c, Paint p, boolean small, boolean anyMark, String stale) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), small ? R.layout.day_small : R.layout.day);
        Forecast.Day d = f.days.get(i);
        boolean u = f.showUmbrella(d, c), g = !u && f.showGlasses(d, c), car = f.showCar(d, c);
        String name = small ? d.date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.GERMAN).replace(".", "") : NAMES[i];
        rv.setTextViewText(R.id.label, stale == null ? name : small ? stale.replace("Stand ", "") : stale);
        rv.setImageViewResource(R.id.icon, drawable(d.icon));
        rv.setTextViewText(R.id.hi, d.hi + "°");
        rv.setTextViewText(R.id.lo, d.lo + "°");
        show(rv, R.id.lo, c.low);
        rv.setViewVisibility(R.id.marks, anyMark || small ? View.VISIBLE : View.GONE);
        show(rv, R.id.umb, u);
        show(rv, R.id.uv, g);
        show(rv, R.id.car, car);
        show(rv, R.id.kwh, car && c.kwh && !(small && stale != null));
        rv.setTextViewText(R.id.kwh, "≈ " + Math.round(d.kwh));
        p.text(rv, R.id.label, p.soft);
        p.text(rv, R.id.hi, p.ink);
        p.text(rv, R.id.lo, p.soft);
        p.text(rv, R.id.kwh, p.ink);
        p.icons(rv);
        return rv;
    }

    private static void show(RemoteViews rv, int id, boolean on) {
        rv.setViewVisibility(id, on ? View.VISIBLE : View.GONE);
    }

    static int drawable(String icon) {
        switch (icon) {
            case "sun": return R.drawable.ic_sun;
            case "moon": return R.drawable.ic_moon;
            case "part": return R.drawable.ic_part;
            case "part_night": return R.drawable.ic_part_night;
            case "fog": return R.drawable.ic_fog;
            case "rain": return R.drawable.ic_rain;
            case "snow": return R.drawable.ic_snow;
            case "storm": return R.drawable.ic_storm;
            default: return R.drawable.ic_cloud;
        }
    }

    /** Farben. Bei „Automatisch“ bleiben die aus den Ressourcen, die mit Hell und Dunkel mitgehen. */
    private static final class Paint {
        final boolean fixed;
        final int background, ink, soft, line, rain;

        Paint(int look) {
            fixed = look != Config.AUTO;
            switch (look) {
                case Config.LIGHT: background = R.drawable.bg_light; ink = 0xFF10233D; soft = 0xFF5A6A82; line = 0xFFE3EAF3; rain = 0xFF1D62C4; break;
                case Config.DARK: background = R.drawable.bg_dark; ink = 0xFFF1F6FF; soft = 0xFFA9BAD3; line = 0xFF2A3D59; rain = 0xFF7DB4FF; break;
                case Config.CLEAR: background = R.drawable.bg_clear; ink = 0xFFFFFFFF; soft = 0xFFE3EAF3; line = 0x55FFFFFF; rain = 0xFFFFFFFF; break;
                default: background = R.drawable.bg_auto; ink = soft = line = rain = 0;
            }
        }

        void text(RemoteViews rv, int id, int color) { if (fixed) rv.setTextColor(id, color); }
        void fill(RemoteViews rv, int id, int color) { if (fixed) rv.setInt(id, "setBackgroundColor", color); }

        void icons(RemoteViews rv) {
            if (!fixed) return;
            rv.setInt(R.id.umb, "setColorFilter", rain);
            rv.setInt(R.id.uv, "setColorFilter", ink);
            rv.setInt(R.id.car, "setColorFilter", ink);
        }
    }

    private Render() { }
}
