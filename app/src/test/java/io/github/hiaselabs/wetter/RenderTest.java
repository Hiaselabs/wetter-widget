package io.github.hiaselabs.wetter;

import static org.junit.Assert.*;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDate;

/** Zeichnet die echten Widgets, prüft auf abgeschnittene Teile und legt Bilder unter build/bilder ab. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "de-w392dp-h850dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderTest {
    static final LocalDate D = LocalDate.of(2026, 6, 10);
    static final String[] FILES = {"drei-tage", "leiste", "leiste-und-tage"};
    static final int[] H = {96, 76, 176};

    static Forecast sommer() {
        Forecast f = new Forecast();
        f.now = 18; f.hour = 8; f.icon = "sun";
        f.days.add(Forecast.day(D, "sun", 29, 14, -1, 7, 37));
        f.days.add(Forecast.day(D.plusDays(1), "sun", 30, 16, -1, 8, 36));
        f.days.add(Forecast.day(D.plusDays(2), "storm", 22, 15, 13, 7, 13));
        return f;
    }

    static Forecast winter() {
        Forecast f = new Forecast();
        f.now = -11; f.hour = 8; f.icon = "fog";
        f.days.add(Forecast.day(D, "fog", -10, -12, -1, 0, 2));
        f.days.add(Forecast.day(D.plusDays(1), "snow", -10, -13, -1, 0, 2));
        f.days.add(Forecast.day(D.plusDays(2), "cloud", -10, -16, -1, 1, 3));
        return f;
    }

    /** Kalt und trotzdem Regen und Sonne: die breiteste Leiste. */
    static Forecast kalt() {
        Forecast f = new Forecast();
        f.now = -10; f.hour = 8; f.icon = "part";
        for (int i = 0; i < 3; i++) f.days.add(Forecast.day(D.plusDays(i), "part", -10, -12, 15, 1, 88));
        return f;
    }

    static Forecast alles() {
        Forecast f = new Forecast();
        f.now = -10; f.hour = 8; f.icon = "storm";
        for (int i = 0; i < 3; i++) f.days.add(Forecast.day(D.plusDays(i), "storm", -10, -12, 15, 10, 188));
        return f;
    }

    Bitmap draw(Context ctx, int style, Forecast f, io.github.hiaselabs.wetter.Config c, int w, int h, String stale) { return draw(ctx, style, f, c, w, h, stale, false); }

    Bitmap draw(Context ctx, int style, Forecast f, io.github.hiaselabs.wetter.Config c, int w, int h, String stale, boolean busy) {
        FrameLayout parent = new FrameLayout(ctx);
        View v = Render.build(ctx, style, f, c, w, h, stale, busy).apply(ctx, parent);
        parent.addView(v, new FrameLayout.LayoutParams(-1, -1));
        float d = ctx.getResources().getDisplayMetrics().density;
        int pw = Math.round(w * d), ph = Math.round(h * d);
        parent.measure(View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY));
        parent.layout(0, 0, pw, ph);
        check(parent, style + " " + w + "x" + h);
        View icon = parent.findViewById(busy ? R.id.refresh_busy : R.id.refresh_icon);
        if (f != null && c.refresh) free(parent, parent, icon, style + " " + w + "x" + h);
        else assertNull(icon);
        Bitmap b = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
        parent.draw(new Canvas(b));
        return b;
    }

    /** Nichts Sichtbares darf über den Rand seines Behälters ragen oder gekürzt sein. */
    static void check(ViewGroup g, String where) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v.getVisibility() != View.VISIBLE) continue;
            String at = where + ": " + (v instanceof TextView ? "„" + ((TextView) v).getText() + "“" : v.getClass().getSimpleName());
            assertTrue(at + " ragt heraus " + v.getLeft() + "," + v.getTop() + "," + v.getRight() + "," + v.getBottom() + " in " + g.getWidth() + "x" + g.getHeight(),
                    v.getLeft() >= 0 && v.getTop() >= 0 && v.getRight() <= g.getWidth() && v.getBottom() <= g.getHeight());
            if (v instanceof TextView && ((TextView) v).length() > 0) {
                TextView t = (TextView) v;
                assertTrue(at + " ist gekürzt", t.getLayout() != null && t.getLayout().getLineWidth(0) <= t.getWidth() + 1 && t.getLineCount() == 1);
            }
            if (v instanceof ImageView) assertTrue(at + " ist verschwunden", v.getWidth() > 0 && v.getHeight() > 0);
            if (v instanceof ViewGroup) check((ViewGroup) v, where);
        }
    }

    /** Nichts liegt unter dem Aktualisieren-Knopf. */
    static void free(ViewGroup root, ViewGroup g, View icon, String where) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v.getVisibility() != View.VISIBLE || v == icon) continue;
            if (v instanceof ViewGroup) { free(root, (ViewGroup) v, icon, where); continue; }
            android.graphics.Rect a = new android.graphics.Rect(0, 0, icon.getWidth(), icon.getHeight()), b = new android.graphics.Rect(0, 0, v.getWidth(), v.getHeight());
            root.offsetDescendantRectToMyCoords(icon, a);
            root.offsetDescendantRectToMyCoords(v, b);
            assertFalse(where + ": Knopf " + a + " liegt über " + (v instanceof TextView ? ((TextView) v).getText() : v.getClass().getSimpleName()) + " " + b, android.graphics.Rect.intersects(a, b));
        }
    }

    static void save(Bitmap b, String name) throws Exception {
        File dir = new File("build/bilder");
        dir.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    @Test
    public void bilder() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        var c = new io.github.hiaselabs.wetter.Config();
        for (int s = 0; s < 3; s++) {
            save(draw(ctx, s, Forecast.sample(D, 6), c, 360, H[s], null), FILES[s]);
            save(draw(ctx, s, sommer(), c, 360, H[s], null), FILES[s] + "-sommer");
            save(draw(ctx, s, winter(), c, 360, H[s], null), FILES[s] + "-winter");
            c.look = io.github.hiaselabs.wetter.Config.DARK;
            save(draw(ctx, s, Forecast.sample(D, 6), c, 360, H[s], null), FILES[s] + "-dunkel");
            c.look = io.github.hiaselabs.wetter.Config.CLEAR;
            save(draw(ctx, s, Forecast.sample(D, 6), c, 360, H[s], null), FILES[s] + "-durchsichtig");
            c.look = 0;
            save(draw(ctx, s, Forecast.sample(D, 6), c, 360, H[s], "14:30"), FILES[s] + "-veraltet");
            draw(ctx, s, sommer(), c, 360, H[s], null, true);
        }
        c.astro = true;
        for (int s = 0; s < 3; s++) save(draw(ctx, s, Forecast.sample(D, 6), c, 360, H[s] + 22, null), FILES[s] + "-mond");
        save(draw(ctx, 0, Forecast.sample(D, 6), c, 307, 154, null), "eng-mond");
        c.look = io.github.hiaselabs.wetter.Config.DARK;
        for (int k = 0; k < 8; k++) {
            Forecast f = Forecast.sample(D, 6);
            f.moon = k * 45;
            save(draw(ctx, 1, f, c, 360, 98, null), "mond-" + k);
        }
        c.look = 0;
        c.astro = false;
        save(draw(ctx, 0, Forecast.sample(D, 6), c, 360, 62, null), "drei-tage-niedrig");
        save(draw(ctx, 2, sommer(), c, 360, 130, null), "leiste-und-tage-niedrig");
        save(draw(ctx, 0, Forecast.sample(D, 6), c, 307, 69, null), "eng-niedrig");
        save(draw(ctx, 0, Forecast.sample(D, 6), c, 307, 154, null), "eng-hoch");
        save(draw(ctx, 0, Forecast.sample(D, 6), c, 360, 176, null), "drei-tage-hoch");
        save(draw(ctx, 0, Forecast.sample(D, 6), c, 360, 230, null), "drei-tage-riesig");
        save(draw(ctx, 1, Forecast.sample(D, 6), c, 360, 120, null), "leiste-hoch");
        save(draw(ctx, 2, Forecast.sample(D, 6), c, 360, 280, null), "leiste-und-tage-hoch");
        save(draw(ctx, 1, winter(), c, 307, 120, null), "eng-leiste-hoch");
        save(draw(ctx, 0, alles(), c, 307, 69, null), "eng-extrem");
        save(draw(ctx, 1, Forecast.sample(D, 6), c, 307, 76, null), "eng-leiste");
    }

    @Test
    public void nichtsAbgeschnittenBeiGrosserSchrift() {
        RuntimeEnvironment.setFontScale(1.3f);
        nichtsAbgeschnitten();
    }

    @Test
    public void nichtsAbgeschnitten() {
        Context ctx = RuntimeEnvironment.getApplication();
        var c = new io.github.hiaselabs.wetter.Config();
        Forecast[] all = {Forecast.sample(D, 6), sommer(), winter(), kalt(), alles()};
        int[][] heights = {{56, 62, 72, 84, 96, 120, 140, 154, 176, 200, 260}, {56, 76, 98, 110, 180}, {60, 118, 130, 170, 176, 240, 320}};
        for (int s = 0; s < 3; s++) for (Forecast f : all) for (int w : new int[]{290, 307, 330, 360, 420, 600}) for (int h : heights[s])
            for (String stale : new String[]{null, "14:30"}) for (boolean knopf : new boolean[]{true, false}) {
                c.refresh = knopf;
                c.astro = !knopf || w % 2 == 1;
                f.moon = w == 330 ? 180 : 200;
                draw(ctx, s, f, c, w, h, stale);
            }
        for (int s = 0; s < 3; s++) draw(ctx, s, null, c, 330, 76, null);
    }

    @Test
    @Config(sdk = 34, qualifiers = "de-w392dp-h850dp-night-xxhdpi")
    public void nachts() throws Exception {
        save(draw(RuntimeEnvironment.getApplication(), 2, sommer(), new io.github.hiaselabs.wetter.Config(), 360, 176, null), "nacht-automatisch");
    }

    @Test
    public void appOeffnetSich() throws Exception {
        Activity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        View v = ((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        View page = ((ViewGroup) v).getChildAt(0);
        Bitmap b = Bitmap.createBitmap(page.getWidth(), page.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas k = new Canvas(b);
        k.drawColor(a.getColor(R.color.page));
        page.draw(k);
        save(Bitmap.createScaledBitmap(b, b.getWidth() / 2, b.getHeight() / 2, true), "app");
        assertTrue(page.getHeight() > 1000);
    }
}
