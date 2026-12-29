package io.github.hiaselabs.wetter;

import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.time.format.TextStyle;
import java.util.Locale;

/** Baut die drei Widgets. Dieselbe Ansicht zeigt auch die Vorschau in der App. */
final class Render {
    static final int DAYS = 0, BAR = 1, BOTH = 2;
    private static final String[] NAMES = {"Jetzt", "Morgen", "Übermorgen"};

    /** Eine Größenstufe der Tagesspalte; Maße in dp, wie im jeweiligen Layout. */
    private static final class Step {
        final int layout, icon, mark, gaps;
        final float label, temp, kwh;
        final boolean stacked;

        Step(int layout, int icon, int mark, int gaps, float label, float temp, float kwh, boolean stacked) {
            this.layout = layout; this.icon = icon; this.mark = mark; this.gaps = gaps;
            this.label = label; this.temp = temp; this.kwh = kwh; this.stacked = stacked;
        }

        float height(float font) {
            return label * LINE * font + icon + mark + gaps + (stacked ? temp * LINE * font : 0);
        }
    }

    private static final float LINE = 1.2f;
    private static final Step SMALL = new Step(R.layout.day_small, 24, 17, 1, 13, 15, 13, false);
    /** Von groß nach klein: Genommen wird die größte, die in die Höhe passt. */
    private static final Step[] STEPS = {
            new Step(R.layout.day_tall_xl, 70, 28, 15, 19, 30, 17, true),
            new Step(R.layout.day_tall_l, 52, 24, 10, 16, 24, 15, true),
            new Step(R.layout.day_tall, 38, 20, 7, 14, 19, 13, true),
            new Step(R.layout.day, 28, 20, 3, 13, 17, 13, false)};

    private static Step step(float height, float font) {
        for (Step s : STEPS) if (s.height(font) + 14 <= height) return s;
        return SMALL;
    }

    /** Textbreite in dp bei Schriftgröße 1 dp. */
    private static float em(String s) {
        android.graphics.Paint p = new android.graphics.Paint();
        p.setTextSize(100);
        return p.measureText(s) / 100 * 1.02f;
    }

    private static float font(Context ctx) {
        return Math.max(0.85f, Math.min(1.3f, ctx.getResources().getConfiguration().fontScale));
    }

    private static void size(RemoteViews rv, int id, float dp) {
        rv.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, dp);
    }

    /**
     * @param stale Uhrzeit wie „14:30“, wenn die Daten alt sind, sonst null
     * @param busy  gerade wird geladen
     */
    static RemoteViews build(Context ctx, int style, Forecast f, Config c, int widthDp, int heightDp, String stale, boolean busy) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget);
        rv.removeAllViews(R.id.top);
        rv.removeAllViews(R.id.days);
        rv.removeAllViews(R.id.corner_start);
        rv.removeAllViews(R.id.corner_end);
        if (widthDp <= 0) widthDp = 320;
        Paint p = new Paint(c.look);
        rv.setInt(android.R.id.background, "setBackgroundResource", p.background);
        p.text(rv, R.id.empty, p.ink);
        p.fill(rv, R.id.hline, p.line);
        if (f == null) {
            show(rv, R.id.top, false);
            show(rv, R.id.hline, false);
            show(rv, R.id.days, false);
            show(rv, R.id.sky, false);
            show(rv, R.id.empty, true);
            rv.setTextViewText(R.id.empty, c.hasPlace ? "Wetter wird geladen, tippen zum Öffnen" : "Tippen und Ort festlegen");
            return rv;
        }
        show(rv, R.id.empty, false);
        // Sonne und Mond nur, wenn für das Wetter genug Höhe bleibt
        boolean astro = c.astro && !f.days.get(0).sunrise.isEmpty() && heightDp - 22 >= (style == DAYS ? SMALL.height(font(ctx)) + 6 : 54);
        show(rv, R.id.sky, astro);
        if (astro) {
            sky(ctx, rv, f, c, p, widthDp);
            heightDp -= 22;
        }
        boolean bar = style != DAYS, days = style == DAYS || style == BOTH && heightDp >= 118;
        show(rv, R.id.top, bar);
        show(rv, R.id.days, days);
        show(rv, R.id.hline, bar && days);
        boolean start = false; // Knopf links oben, wo über „Jetzt“ Platz ist
        if (bar) rv.addView(R.id.top, bar(ctx, f, c, p, widthDp, days ? heightDp / 2 : heightDp, stale));
        if (days) {
            Step step = step(bar ? heightDp / 2f : heightDp, font(ctx));
            start = !bar && step != SMALL;
            boolean strip = step == SMALL && style == DAYS && c.refresh; // Platz für den Knopf am Rand
            float px = ctx.getResources().getDisplayMetrics().density;
            rv.setViewPadding(R.id.days, Math.round(4 * px), 0, Math.round((strip ? 26 : 4) * px), 0);
            int from = style == DAYS ? 0 : 1;
            int n = f.days.size() - from;
            float col = (widthDp - (strip ? 30 : 8) - (n - 1)) / (float) Math.max(1, n) - 4;
            boolean any = false;
            for (int i = from; i < f.days.size(); i++) any |= f.showUmbrella(f.days.get(i), c) || f.showGlasses(f.days.get(i), c) || f.showCar(f.days.get(i), c);
            for (int i = from; i < f.days.size(); i++) {
                if (i > from) {
                    RemoteViews line = new RemoteViews(ctx.getPackageName(), R.layout.vline);
                    p.fill(line, R.id.vline, p.line);
                    rv.addView(R.id.days, line);
                }
                rv.addView(R.id.days, day(ctx, f, i, c, p, step, col, any, i == 0 ? stale : null));
            }
        }
        if (c.refresh) {
            RemoteViews r = new RemoteViews(ctx.getPackageName(), start ? R.layout.refresh_start : R.layout.refresh_end);
            show(r, R.id.refresh_icon, !busy);
            show(r, R.id.refresh_busy, busy);
            r.setImageViewResource(R.id.refresh_icon, stale != null ? R.drawable.ic_refresh_warn : R.drawable.ic_refresh);
            if (p.fixed) r.setInt(R.id.refresh_icon, "setColorFilter", stale != null ? p.warn : p.soft);
            r.setOnClickPendingIntent(R.id.refresh, Widgets.refreshIntent(ctx));
            rv.addView(start ? R.id.corner_start : R.id.corner_end, r);
        }
        return rv;
    }

    private static void sky(Context ctx, RemoteViews rv, Forecast f, Config c, Paint p, int widthDp) {
        Forecast.Day d = f.days.get(0);
        String moon = Moon.name(f.moon);
        float room = widthDp - 44 - 3 * 20 - 2 * 14, base = Math.min(14, 13 * font(ctx));
        float text = Math.min(base, room / em(d.sunrise + d.sunset + moon));
        if (text < 11) {
            moon = Moon.lit(f.moon) + " %";
            text = Math.min(base, room / em(d.sunrise + d.sunset + moon));
        }
        rv.setTextViewText(R.id.t_rise, d.sunrise);
        rv.setTextViewText(R.id.t_set, d.sunset);
        rv.setTextViewText(R.id.t_moon, moon);
        rv.setImageViewResource(R.id.moon, moon(Moon.phase(f.moon), c.lat < 0));
        for (int id : new int[]{R.id.t_rise, R.id.t_set, R.id.t_moon}) {
            size(rv, id, text);
            p.text(rv, id, p.soft);
        }
    }

    /** Auf der Südhalbkugel steht der Mond andersherum. */
    private static int moon(int phase, boolean south) {
        int[] ids = {R.drawable.ic_moon_0, R.drawable.ic_moon_1, R.drawable.ic_moon_2, R.drawable.ic_moon_3,
                R.drawable.ic_moon_4, R.drawable.ic_moon_5, R.drawable.ic_moon_6, R.drawable.ic_moon_7};
        return ids[south ? (8 - phase) % 8 : phase];
    }

    private static RemoteViews bar(Context ctx, Forecast f, Config c, Paint p, int widthDp, int heightDp, String stale) {
        Forecast.Day d = f.days.get(0);
        boolean u = f.showUmbrella(d, c), g = f.showGlasses(d, c), car = f.showCar(d, c);
        String now = f.now + "°", hi = d.hi + "°", lo = d.lo + "°";
        String tu = !u || !c.details ? "" : d.rainFrom <= f.hour ? "jetzt" : "ab " + d.rainFrom + " Uhr";
        String tg = !g || !c.details ? "" : "UV " + Math.round(d.uv);
        String tc = !car || !c.kwh ? "" : "≈ " + Math.round(d.kwh) + " kWh";
        float side = stale != null ? Math.max(em("Stand"), em(stale)) : Math.max(em(hi), c.low ? em(lo) : 0);

        // Vom Schönsten zum Knappsten, bis es in die Breite passt.
        float fs = font(ctx), icon = 0, big = 0, text = 0, tipText = 0, left = 0, right = c.refresh ? 27 : 18, need = 0;
        int layout = R.layout.bar;
        boolean hilo = true;
        for (int i = heightDp >= 74 + 24 * fs ? 0 : heightDp >= 64 + 22 * fs ? 1 : 2; i < 6; i++) {
            layout = i == 0 ? R.layout.bar_large : i == 1 ? R.layout.bar_mid : R.layout.bar;
            icon = i == 0 ? 64 : i == 1 ? 54 : 44;
            float tip = i == 0 ? 38 : i == 1 ? 33 : 28;
            big = (i == 0 ? 50 : i == 1 ? 42 : 34) * fs;
            text = (i == 0 ? 19 : i == 1 ? 16 : 14) * fs;
            tipText = (i == 0 ? 16 : i == 1 ? 14 : i == 2 ? 13 : 12) * fs;
            left = i < 3 ? 18 : 12;
            if (i >= 4) tg = "";
            hilo = i < 5;
            need = left + icon + 10 + em(now) * big + (hilo ? 10 + side * text : 0) + 4 + right
                    + (u ? 10 + Math.max(tip, em(tu) * tipText) : 0) + (g ? 10 + Math.max(tip, em(tg) * tipText) : 0) + (car ? 10 + Math.max(tip, em(tc) * tipText) : 0);
            if (need <= widthDp) break;
        }
        if (need > widthDp) big = Math.max(16, big - (need - widthDp) / em(now));

        RemoteViews rv = new RemoteViews(ctx.getPackageName(), layout);
        float px = ctx.getResources().getDisplayMetrics().density;
        rv.setViewPadding(R.id.bar, Math.round(left * px), 0, Math.round(right * px), 0);
        rv.setImageViewResource(R.id.icon, drawable(f.icon));
        rv.setTextViewText(R.id.now, now);
        rv.setTextViewText(R.id.hi, hi);
        rv.setTextViewText(R.id.lo, lo);
        rv.setTextViewText(R.id.stale_time, stale == null ? "" : stale);
        rv.setTextViewText(R.id.t_umb, tu);
        rv.setTextViewText(R.id.t_uv, tg);
        rv.setTextViewText(R.id.t_car, tc);
        size(rv, R.id.now, big);
        for (int id : new int[]{R.id.hi, R.id.lo, R.id.stale_word, R.id.stale_time}) size(rv, id, text);
        for (int id : new int[]{R.id.t_umb, R.id.t_uv, R.id.t_car}) size(rv, id, tipText);
        show(rv, R.id.hilo, hilo && stale == null);
        show(rv, R.id.lo, c.low);
        show(rv, R.id.stale, hilo && stale != null);
        show(rv, R.id.tip_umb, u);
        show(rv, R.id.tip_uv, g);
        show(rv, R.id.tip_car, car);
        show(rv, R.id.t_umb, !tu.isEmpty());
        show(rv, R.id.t_uv, !tg.isEmpty());
        show(rv, R.id.t_car, !tc.isEmpty());
        p.text(rv, R.id.now, p.ink);
        p.text(rv, R.id.hi, p.soft);
        p.text(rv, R.id.lo, p.soft);
        p.text(rv, R.id.stale_word, p.warn);
        p.text(rv, R.id.stale_time, p.warn);
        p.text(rv, R.id.t_umb, p.rain);
        p.text(rv, R.id.t_uv, p.ink);
        p.text(rv, R.id.t_car, p.ink);
        p.icons(rv);
        return rv;
    }

    /**
     * Eine Tagesspalte. Heute steht groß die Temperatur von jetzt und klein der Tag, sonst Hoch und Tief.
     * Fallen Schirm und Sonnenbrille zusammen, geht der Schirm vor.
     */
    private static RemoteViews day(Context ctx, Forecast f, int i, Config c, Paint p, Step st, float col, boolean anyMark, String stale) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), st.layout);
        Forecast.Day d = f.days.get(i);
        boolean small = st == SMALL, u = f.showUmbrella(d, c), g = !u && f.showGlasses(d, c), car = f.showCar(d, c);
        float fs = font(ctx);

        // Temperaturen
        String big = (i == 0 ? f.now : d.hi) + "°";
        String soft = i > 0 ? (c.low ? d.lo + "°" : "") : c.low ? d.hi + "°/" + d.lo + "°" : "bis " + d.hi + "°";
        float room = (st.stacked ? col : col - st.icon - 6) - 5, part = i == 0 ? 0.72f : 1;
        float temp = Math.min(st.temp * fs, room / (em(big) + part * em(soft)));
        if (i == 0 && c.low && temp * part < 10) {
            soft = "bis " + d.hi + "°";
            temp = Math.min(st.temp * fs, room / (em(big) + part * em(soft)));
        }
        rv.setTextViewText(R.id.hi, big);
        rv.setTextViewText(R.id.lo, soft);
        size(rv, R.id.hi, temp);
        size(rv, R.id.lo, temp * part);
        show(rv, R.id.lo, !soft.isEmpty());
        rv.setImageViewResource(R.id.icon, drawable(i == 0 ? f.icon : d.icon));

        // Name des Tages, bei alten Daten die Uhrzeit
        String name = small && i > 0 ? d.date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.GERMAN).replace(".", "") : NAMES[i];
        float label = small ? st.label * fs : Math.min(st.label * fs, col / em(NAMES[2]));
        if (stale != null) name = !small && em("Stand " + stale) * label <= col - 36 ? "Stand " + stale : stale;
        float icons = (u || g ? st.mark : 0) + (car ? 6 + st.mark : 0);
        String kwh = car && c.kwh ? "≈ " + Math.round(d.kwh) : "";
        boolean named = true;
        float left = col - icons - (kwh.isEmpty() ? 0 : 4);
        if (small) {
            if (stale != null) label = Math.min(label, (left - 6) / em(name));
            float want = left - em(name) * label - 6;
            named = stale != null || want >= em(kwh) * 11;
            if (named) left = want;
        }
        float ks = kwh.isEmpty() ? 0 : Math.min(st.kwh * fs, left / em(kwh));
        rv.setTextViewText(R.id.label, name);
        rv.setTextViewText(R.id.stale, name);
        size(rv, R.id.label, label);
        size(rv, R.id.stale, label);
        show(rv, R.id.label, named && stale == null);
        show(rv, R.id.stale, stale != null);
        rv.setViewVisibility(R.id.marks, anyMark || small ? View.VISIBLE : View.GONE);
        show(rv, R.id.umb, u);
        show(rv, R.id.uv, g);
        show(rv, R.id.car, car);
        show(rv, R.id.kwh, ks >= 9);
        rv.setTextViewText(R.id.kwh, kwh);
        if (ks >= 9) size(rv, R.id.kwh, ks);
        p.text(rv, R.id.label, p.soft);
        p.text(rv, R.id.stale, p.warn);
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
        final int background, ink, soft, line, rain, warn;

        Paint(int look) {
            fixed = look != Config.AUTO;
            warn = look == Config.LIGHT ? 0xFFB85C00 : 0xFFFFB14A;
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
