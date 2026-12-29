package io.github.hiaselabs.wetter;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** Einstellungen mit Live-Vorschau aller drei Widgets. */
public final class MainActivity extends Activity {
    private static final int ASK_PLACE = 1, ASK_ALWAYS = 2;
    private static final int[] HEIGHTS = {96, 76, 176};
    private static final int[] TITLES = {R.string.w_days, R.string.w_bar, R.string.w_both};

    private Config c;
    private LinearLayout page;
    private final FrameLayout[] previews = new FrameLayout[3];
    private TextView status, placeText, updateText, versionText, autoText;
    private LinearLayout compare;
    private Button updateButton;
    private Switch always, battery, install;
    private LinearLayout updateBox;
    private Updater updater;
    private String updateUrl, updateVersion; // Adresse fehlt, wenn sich das Update nicht darüber installieren lässt
    private boolean loading, again;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout pinBox;
    private Button placeButton;
    private EditText search;
    private boolean hadPlace, left;
    private long askedAt;
    /** Widget, das nach dem Erlauben von selbst hinzugefügt wird. -1: keins */
    private int wanted = -1;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        c = Config.load(this);
        updater = new Updater(this, this::onUpdateStatus);
        updater.register();
        build();
        hadPlace = Weather.may(this, Manifest.permission.ACCESS_COARSE_LOCATION);
        // Bei jedem Öffnen, bis der Standort erlaubt oder ein fester Ort gewählt ist
        if (b == null && c.autoPlace && !hadPlace) askPlace();
        checkUpdate(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        showPlace();
        showAuto();
        showUpdate();
        WeatherJob.schedule(this);
        boolean place = Weather.may(this, Manifest.permission.ACCESS_COARSE_LOCATION);
        if (place != hadPlace || System.currentTimeMillis() - Weather.fetchedAt(this) > 10 * 60_000L) refresh();
        hadPlace = place;
        showPin();
        if (wanted >= 0 && !PinRight.blocked(this)) {
            int style = wanted;
            wanted = -1;
            pin(style);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (!has) left = true;
    }

    @Override
    protected void onPause() {
        left = true;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        updater.unregister();
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ---------------------------------------------------------------- Aufbau

    private void build() {
        ScrollView scroll = new ScrollView(this);
        page = column();
        page.setFocusableInTouchMode(true); // sonst springt beim Öffnen die Tastatur auf
        page.setPadding(dp(16), dp(20), dp(16), dp(32));
        scroll.addView(page);
        scroll.setClipToPadding(false);
        if (Build.VERSION.SDK_INT >= 30) {
            scroll.setOnApplyWindowInsetsListener((v, in) -> {
                android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return in;
            });
        }
        setContentView(scroll);

        page.addView(text(getString(R.string.app_name), 28, R.color.ink, true));
        status = text("", 14, R.color.soft, false);
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        Button now = new Button(this, null, android.R.attr.borderlessButtonStyle);
        now.setText("Aktualisieren");
        now.setAllCaps(false);
        now.setTextColor(getColor(R.color.accent));
        now.setOnClickListener(v -> refresh());
        line.addView(now);
        page.addView(line, margin(0, 6));

        updateBox = column();
        updateBox.setBackgroundResource(R.drawable.bg_card);
        updateBox.setPadding(dp(16), dp(14), dp(16), dp(14));
        updateBox.setVisibility(View.GONE);
        updateText = text("", 15, R.color.ink, false);
        updateBox.addView(updateText);
        updateButton = button("APK herunterladen", v -> {
            if (updateVersion == null) return;
            if (updateUrl != null && direct()) updater.installUpdate(updateUrl);
            else open(Updater.DOWNLOAD);
        });
        updateBox.addView(updateButton, margin(8, 0));
        page.addView(updateBox, margin(0, 14));

        LinearLayout sky = column();
        sky.setBackgroundResource(R.drawable.bg_sky);
        sky.setPadding(dp(12), dp(14), dp(12), dp(14));
        for (int i = 0; i < 3; i++) {
            final int style = i;
            LinearLayout head = new LinearLayout(this);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = text(getString(TITLES[i]), 16, R.color.on_sky, true);
            head.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            Button add = new Button(this, null, android.R.attr.borderlessButtonStyle);
            add.setText("Hinzufügen");
            add.setAllCaps(false);
            add.setTextColor(getColor(R.color.on_sky));
            add.setContentDescription(getString(TITLES[i]) + " zum Startbildschirm hinzufügen");
            add.setOnClickListener(v -> pin(style));
            head.addView(add);
            sky.addView(head);
            previews[i] = new FrameLayout(this);
            sky.addView(previews[i], new LinearLayout.LayoutParams(-1, dp(HEIGHTS[i])));
        }
        page.addView(sky);

        pinBox = column();
        pinBox.setBackgroundResource(R.drawable.bg_card);
        pinBox.setPadding(dp(16), dp(14), dp(16), dp(14));
        pinBox.addView(text("Dein Handy blockiert das Hinzufügen von Widgets. Erlaube der App einmal „Startbildschirm-Verknüpfungen“.", 15, R.color.ink, false));
        pinBox.addView(button("Berechtigung öffnen", v -> PinRight.open(this)), margin(8, 0));
        page.addView(pinBox, margin(14, 0));
        showPin();

        LinearLayout s = section("Ort");
        placeText = text("", 15, R.color.ink, false);
        s.addView(placeText);
        placeButton = button("Standort erlauben", v -> askPlace());
        s.addView(placeButton, margin(8, 4));
        toggle(s, "Automatisch nach Standort", c.autoPlace, on -> {
            c.autoPlace = on;
            save();
            if (on && !Weather.may(this, Manifest.permission.ACCESS_COARSE_LOCATION)) askPlace();
            else refresh();
            showPlace();
        });
        always = grant(s, "Ort auch im Hintergrund erkennen", v -> askAlways());
        search = new EditText(this);
        search.setHint("Oder festen Ort suchen");
        search.setSingleLine();
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v, a, e) -> { search(v.getText().toString().trim()); return true; });
        s.addView(search);

        s = section("Prognosen im Vergleich");
        s.addView(text("Wetterdienste rechnen verschieden. Tippe eine Prognose an, dann nutzt sie auch das Widget.", 14, R.color.soft, false));
        compare = column();
        s.addView(compare, margin(6, 6));
        s.addView(button("Bei Wetter.com nachschauen", v -> open(Link.url(Config.load(this), Link.WETTER_COM))), margin(6, 2));

        s = section("Aktualisieren");
        String[] names = {"alle 30 Minuten", "jede Stunde", "alle 2 Stunden", "alle 3 Stunden", "alle 6 Stunden", "nur per Knopf"};
        int[] minutes = {30, 60, 120, 180, 360, 0};
        int at = 1;
        for (int i = 0; i < minutes.length; i++) if (minutes[i] == c.every) at = i;
        choice(s, "Automatisch", names, at, i -> { c.every = minutes[i]; save(); WeatherJob.schedule(this); showAuto(); });
        toggle(s, "Knopf zum Aktualisieren im Widget", c.refresh, on -> { c.refresh = on; save(); });
        battery = grant(s, "Ohne Akku-Einschränkung", v -> askBattery());
        autoText = text("", 14, R.color.soft, false);
        s.addView(autoText, margin(4, 4));

        s = section("Anzeigen");
        toggle(s, "Regenschirm bei Regen", c.umbrella, on -> { c.umbrella = on; save(); });
        toggle(s, "Sonnenbrille bei hohem UV-Index", c.glasses, on -> { c.glasses = on; save(); });
        toggle(s, "Auto, wenn sich Laden lohnt", c.car, on -> { c.car = on; save(); });
        toggle(s, "kWh neben dem Auto", c.kwh, on -> { c.kwh = on; save(); });
        toggle(s, "Tiefsttemperatur", c.low, on -> { c.low = on; save(); });
        toggle(s, "Regenzeit und UV-Zahl in der Leiste", c.details, on -> { c.details = on; save(); });

        toggle(s, "Sonnenaufgang, Sonnenuntergang und Mond", c.astro, on -> { c.astro = on; save(); });
        s.addView(text("Ist ein Widget sehr flach, fehlt dafür der Platz. Zieh es dann etwas höher.", 14, R.color.soft, false), margin(0, 4));
        choice(s, "Tippen öffnet", Link.NAMES, Math.max(0, Math.min(c.open, Link.NAMES.length - 1)), i -> { c.open = i; save(); });

        s = section("Ab wann");
        slider(s, "Regenschirm ab Regenrisiko", 20, 90, 5, c.rainPct, v -> v + " %", v -> c.rainPct = v, false);
        slider(s, "Sonnenbrille ab", 3, 10, 1, c.uvMin, v -> "UV " + v, v -> c.uvMin = v, false);
        slider(s, "Auto ab Tagesertrag", 1, 40, 1, c.carMin, v -> v + " kWh", v -> c.carMin = v, false);

        s = section("Solaranlage");
        slider(s, "Größe", 2, 60, 1, Math.round(c.kwp * 2), v -> String.format(Locale.GERMANY, v % 2 == 0 ? "%.0f kWp" : "%.1f kWp", v / 2f), v -> c.kwp = v / 2f, false);
        slider(s, "Dachneigung", 0, 90, 5, c.tilt, v -> v + "°", v -> c.tilt = v, true);
        int az = 0;
        for (int i = 0; i < Config.AZIMUTHS.length; i++) if (Config.AZIMUTHS[i] == c.azimuth) az = i;
        choice(s, "Ausrichtung", Config.AZIMUTH_NAMES, az, i -> { c.azimuth = Config.AZIMUTHS[i]; save(); refresh(); });

        s = section("Aussehen");
        choice(s, "Hintergrund", new String[]{"Automatisch", "Hell", "Dunkel", "Durchsichtig"}, c.look, i -> { c.look = i; save(); });

        s = section("App-Updates");
        install = grant(s, "Direkt in der App installieren", v -> {
            boolean on = !direct();
            c.install = on;
            c.save(this);
            if (on && !updater.mayInstall()) {
                new AlertDialog.Builder(this)
                        .setMessage("Dafür musst du der App einmal erlauben, Apps zu installieren. Android zeigt dazu eine deutliche Warnung. Ohne das lädst du die APK einfach im Browser herunter.")
                        .setPositiveButton("Weiter", (x, w) -> updater.askInstall())
                        .setNegativeButton("Lieber Browser", (x, w) -> { c.install = false; c.save(this); showUpdate(); })
                        .setOnCancelListener(x -> { c.install = false; c.save(this); showUpdate(); }).show();
            }
            showUpdate();
        });
        s.addView(text("Aus: Der Knopf lädt die APK im Browser von GitHub.", 14, R.color.soft, false), margin(2, 2));

        TextView credit = text("Quelle: Open-Meteo.com (CC BY 4.0) mit den Modellen der genannten Wetterdienste. Alle Werte sind berechnet, nicht gemessen. An Open-Meteo geht nur der auf etwa 1 km gerundete Ort. Tippst du aufs Widget, bekommt die geöffnete Seite deinen Ort.", 13, R.color.soft, false);
        credit.setOnClickListener(v -> open("https://open-meteo.com/"));
        page.addView(credit, margin(20, 0));
        versionText = text("Version " + updater.version(), 13, R.color.soft, false);
        versionText.setGravity(Gravity.CENTER_VERTICAL);
        versionText.setMinHeight(dp(48));
        versionText.setOnClickListener(v -> checkUpdate(true));
        page.addView(versionText);
        showAuto();
        showUpdate();
        showPreviews();
        showStatus(null);
    }

    private void showPreviews() {
        Forecast f = Weather.cached(this, c);
        if (f == null) f = Forecast.sample(LocalDate.now(), c.kwp);
        int w = Math.round(getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density) - 56;
        for (int i = 0; i < 3; i++) {
            int high = HEIGHTS[i] + (c.astro ? 22 : 0);
            previews[i].getLayoutParams().height = dp(high);
            previews[i].requestLayout();
            previews[i].removeAllViews();
            previews[i].addView(Render.build(this, i, f, c, w, high, Weather.stale(this, c), false).apply(this, previews[i]));
        }
        showCompare();
    }

    /** Je Modell eine Zeile mit den drei Tagen; der Punkt zeigt, was das Widget nutzt. */
    private void showCompare() {
        compare.removeAllViews();
        for (Source src : Source.ALL) {
            Forecast f = Weather.cached(this, c, src.id);
            boolean mine = src.id.equals(c.source);
            LinearLayout box = column();
            box.setPadding(0, dp(10), 0, dp(10));
            LinearLayout head = new LinearLayout(this);
            head.setGravity(Gravity.CENTER_VERTICAL);
            RadioButton dot = new RadioButton(this);
            dot.setChecked(mine);
            dot.setClickable(false);
            dot.setFocusable(false);
            head.addView(dot);
            head.addView(text(src.name, 16, R.color.ink, true));
            TextView from = text(src.from, 14, R.color.soft, false);
            from.setPadding(dp(8), 0, 0, 0);
            head.addView(from, new LinearLayout.LayoutParams(0, -2, 1));
            box.addView(head);
            LinearLayout row = new LinearLayout(this);
            row.setPadding(dp(8), dp(4), 0, 0);
            StringBuilder say = new StringBuilder(src.name + ", " + src.from);
            String[] names = {"Heute", "Morgen", "Übermorgen"};
            for (int i = 0; f != null && i < f.days.size(); i++) {
                Forecast.Day d = f.days.get(i);
                LinearLayout cell = column();
                cell.addView(text(names[i], 13, R.color.soft, false));
                LinearLayout v = new LinearLayout(this);
                v.setGravity(Gravity.CENTER_VERTICAL);
                ImageView icon = new ImageView(this);
                icon.setImageResource(Render.drawable(d.icon));
                v.addView(icon, new LinearLayout.LayoutParams(dp(22), dp(22)));
                TextView t = text(d.hi + "°/" + d.lo + "°", 15, R.color.ink, false);
                t.setPadding(dp(4), 0, 0, 0);
                v.addView(t);
                cell.addView(v);
                row.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
                say.append(". ").append(names[i]).append(" ").append(d.hi).append(" bis ").append(d.lo).append(" Grad").append(d.rainFrom >= 0 ? ", Regen" : "");
            }
            if (f == null) row.addView(text("Noch keine Daten", 14, R.color.soft, false));
            box.addView(row);
            box.setContentDescription(say + (mine ? ". Ausgewählt" : ""));
            box.setOnClickListener(v -> { c.source = src.id; save(); });
            compare.addView(box);
        }
    }

    private void showStatus(String error) {
        long at = Weather.fetchedAt(this);
        boolean real = Weather.cached(this, c) != null;
        status.setText(loading ? "Wetter wird geladen …" : error != null ? error + (real ? " Stand " + Weather.clock(at) + "." : " Vorschau zeigt Beispielwetter.")
                : real ? "Stand " + Weather.clock(at) : "Vorschau mit Beispielwetter");
    }

    private void showPlace() {
        Config now = Config.load(this);
        String name = now.placeName.isEmpty() ? String.format(Locale.GERMANY, "%.2f / %.2f", now.lat, now.lon) : now.placeName;
        placeText.setText(now.hasPlace ? name : "Noch kein Ort bekannt");
        boolean coarse = Weather.may(this, Manifest.permission.ACCESS_COARSE_LOCATION);
        boolean back = Build.VERSION.SDK_INT < 29 || Weather.may(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        placeButton.setVisibility(now.autoPlace && !coarse ? View.VISIBLE : View.GONE);
        always.setVisibility(now.autoPlace && coarse && Build.VERSION.SDK_INT >= 29 ? View.VISIBLE : View.GONE);
        always.setChecked(back);
    }

    /** Zeigt nach, ob das automatische Aktualisieren auf diesem Handy wirklich läuft. */
    private void showAuto() {
        battery.setChecked(getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()));
        long last = Weather.lastAuto(this);
        int n = Weather.autoRuns(this).size();
        autoText.setText(!Widgets.any(this) ? "Läuft, sobald ein Widget auf dem Startbildschirm liegt."
                : c.every == 0 ? "Automatik ist aus."
                : last == 0 ? "Noch nicht von selbst gelaufen."
                : "Zuletzt von selbst um " + Weather.clock(last) + " Uhr, in den letzten 24 Stunden " + n + "-mal.");
    }

    // ---------------------------------------------------------------- Aktionen

    @SuppressLint("BatteryLife") // nicht im Play Store, und nur auf ausdrücklichen Wunsch
    private void askBattery() {
        boolean free = getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
        try {
            startActivity(free ? new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    : new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            appSettings();
        }
    }

    private void appSettings() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
    }

    private void save() {
        c.save(this);
        showPreviews();
        Widgets.updateAll(this);
    }

    private void refresh() {
        if (loading) { again = true; return; }
        loading = true;
        showStatus(null);
        new Thread(() -> {
            String error = Weather.refresh(getApplicationContext());
            Widgets.updateAll(getApplicationContext());
            runOnUiThread(() -> {
                loading = false;
                if (isDestroyed()) return;
                Config n = Config.load(this);
                c.hasPlace = n.hasPlace; c.lat = n.lat; c.lon = n.lon; c.placeName = n.placeName;
                showPreviews();
                showPlace();
                showStatus(error);
                if (again) { again = false; refresh(); }
            });
        }, "refresh").start();
    }

    private void pin(int style) {
        if (PinRight.blocked(this)) { pinBlocked(style); return; }
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        int before = Widgets.count(this);
        left = false;
        if (!m.isRequestPinAppWidgetSupported() || !m.requestPinAppWidget(new ComponentName(this, Widgets.ALL[style]), null, null)) {
            message("Dein Startbildschirm kann das nicht direkt. Halte ihn gedrückt, tippe auf „Widgets“ und such „" + getString(R.string.app_name) + "“.");
            return;
        }
        // Manche Handys sagen „ja“ und tun nichts. Kommt weder ein Fenster noch ein Widget, hilft nur die Einstellung.
        ui.postDelayed(() -> {
            if (!left && !isFinishing() && Widgets.count(this) == before) pinBlocked(style);
        }, 2000);
    }

    private void showPin() {
        pinBox.setVisibility(PinRight.blocked(this) ? View.VISIBLE : View.GONE);
    }

    private void pinBlocked(int style) {
        new AlertDialog.Builder(this).setTitle("Widget wurde blockiert")
                .setMessage("Nach „Nicht erlauben“ fragt das Handy nicht mehr von selbst. So geht es wieder:\n\n"
                        + "1. „Berechtigung öffnen“ antippen\n"
                        + "2. „Startbildschirm-Verknüpfungen“ erlauben (steht manchmal unter „Weitere Berechtigungen“)\n"
                        + "3. Zurück in die App\n\n"
                        + "Oder ohne Berechtigung: Startbildschirm gedrückt halten, „Widgets“, dann „" + getString(R.string.app_name) + "“.")
                .setPositiveButton("Berechtigung öffnen", (d, w) -> {
                    if (PinRight.blocked(this)) wanted = style; // nach dem Erlauben gleich weitermachen
                    PinRight.open(this);
                })
                .setNegativeButton("Nicht jetzt", null).show();
    }

    private void askPlace() {
        askedAt = SystemClock.elapsedRealtime();
        requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, ASK_PLACE);
    }

    private void placeBlocked() {
        new AlertDialog.Builder(this).setTitle("Standort ist gesperrt")
                .setMessage("Für das Wetter an deinem Ort braucht die App den ungefähren Standort. Nach zweimal „Nicht zulassen“ fragt Android nicht mehr selbst.\n\n"
                        + "Tippe auf „Einstellungen“, dann „Berechtigungen“, „Standort“ und „Bei Nutzung der App zulassen“.\n\n"
                        + "Mit einem festen Ort geht es auch ohne, dann fragt die App nicht mehr.")
                .setPositiveButton("Einstellungen", (d, w) -> appSettings())
                .setNeutralButton("Fester Ort", (d, w) -> {
                    search.requestFocus();
                    getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(search, 0);
                })
                .setNegativeButton("Nicht jetzt", null).show();
    }

    private void askAlways() {
        if (Weather.may(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION)) { appSettings(); return; }
        new AlertDialog.Builder(this)
                .setMessage("Damit das Widget unterwegs den neuen Ort kennt, ohne dass du die App öffnest, wähle gleich „Immer zulassen“. Ohne das gilt der Ort vom letzten Öffnen.")
                .setPositiveButton("Weiter", (d, w) -> {
                    askedAt = SystemClock.elapsedRealtime();
                    requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, ASK_ALWAYS);
                })
                .setNegativeButton("Nicht jetzt", null).show();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        showPlace();
        // Kommt das Nein sofort, hat Android gar kein Fenster gezeigt
        boolean silent = results.length > 0 && SystemClock.elapsedRealtime() - askedAt < 500;
        hadPlace = Weather.may(this, Manifest.permission.ACCESS_COARSE_LOCATION);
        if (code == ASK_ALWAYS && silent && !Weather.may(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION)) appSettings();
        else if (hadPlace) refresh();
        else if (code == ASK_PLACE && results.length > 0 && (silent || !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION))) placeBlocked();
    }

    private void search(String q) {
        if (q.length() < 2) return;
        new Thread(() -> {
            try {
                JSONArray r = Weather.search(q);
                String[] names = new String[r.length()];
                for (int i = 0; i < names.length; i++) {
                    JSONObject o = r.getJSONObject(i);
                    names[i] = o.getString("name") + (o.optString("admin1").isEmpty() ? "" : ", " + o.optString("admin1")) + (o.optString("country").isEmpty() ? "" : ", " + o.optString("country"));
                }
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    if (names.length == 0) { message("Nichts gefunden zu „" + q + "“."); return; }
                    new AlertDialog.Builder(this).setTitle("Welcher Ort?").setItems(names, (d, i) -> {
                        JSONObject o = r.optJSONObject(i);
                        c.autoPlace = false;
                        c.save(this);
                        Config.savePlace(this, o.optDouble("latitude"), o.optDouble("longitude"), o.optString("name"));
                        c = Config.load(this);
                        build();
                        showPlace();
                        refresh();
                    }).show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> { if (!isDestroyed()) message("Die Ortssuche hat keine Verbindung."); });
            }
        }, "search").start();
    }

    // ---------------------------------------------------------------- Update

    private String updateMsg = "";

    private void checkUpdate(boolean manual) {
        if (manual) versionText.setText("Suche nach Update …");
        updater.check((version, url, msg) -> {
            if (isDestroyed()) return;
            updateVersion = version;
            updateUrl = version == null ? null : url;
            updateMsg = msg;
            showUpdate();
        });
    }

    private boolean direct() { return c.install && updater.mayInstall(); }

    /** Groß nur, wenn es etwas zu tun gibt. Sonst eine kleine Zeile ganz unten. */
    private void showUpdate() {
        String mine = updater.version();
        updateBox.setVisibility(updateVersion != null ? View.VISIBLE : View.GONE);
        updateText.setText(updateMsg);
        updateButton.setText(updateUrl != null && direct() ? "Jetzt installieren" : "APK herunterladen");
        install.setChecked(direct());
        versionText.setText(updateMsg.isEmpty() ? "Version " + mine
                : updateMsg.startsWith("Du hast die neueste") ? "App ist aktuell (" + mine + ")"
                : updateVersion != null ? "Version " + mine : "Version " + mine + ". " + updateMsg);
    }

    private void onUpdateStatus(String state, String msg) {
        if (isDestroyed()) return;
        updateText.setText(msg);
        updateButton.setEnabled(!state.equals("progress"));
        if (state.equals("error") || state.equals("permission")) message(msg);
    }

    // ---------------------------------------------------------------- Bausteine

    interface OnToggle { void set(boolean on); }

    private LinearLayout section(String title) {
        page.addView(text(title, 18, R.color.ink, true), margin(24, 8));
        LinearLayout box = column();
        box.setBackgroundResource(R.drawable.bg_card);
        box.setPadding(dp(16), dp(12), dp(16), dp(12));
        page.addView(box);
        return box;
    }

    private void toggle(LinearLayout to, String label, boolean on, OnToggle l) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(16);
        s.setTextColor(getColor(R.color.ink));
        s.setChecked(on);
        s.setMinHeight(dp(48));
        s.setOnCheckedChangeListener((v, x) -> l.set(x));
        to.addView(s, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Schalter für etwas, das Android verwaltet: Er zeigt den Stand, tippen öffnet die Android-Abfrage. */
    private Switch grant(LinearLayout to, String label, View.OnClickListener ask) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(16);
        s.setTextColor(getColor(R.color.ink));
        s.setMinHeight(dp(48));
        s.setOnClickListener(v -> { s.setChecked(!s.isChecked()); ask.onClick(v); });
        to.addView(s, new LinearLayout.LayoutParams(-1, -2));
        return s;
    }

    private void slider(LinearLayout to, String label, int min, int max, int step, int value, IntFunction<String> format, IntConsumer set, boolean fetch) {
        LinearLayout row = new LinearLayout(this);
        row.addView(text(label, 16, R.color.ink, false), new LinearLayout.LayoutParams(0, -2, 1));
        TextView out = text(format.apply(value), 16, R.color.ink, true);
        row.addView(out);
        to.addView(row, margin(8, 0));
        SeekBar bar = new SeekBar(this);
        bar.setContentDescription(label);
        bar.setMax((max - min) / step);
        bar.setProgress((value - min) / step);
        bar.setMinimumHeight(dp(44));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            boolean dragging;

            @Override
            public void onProgressChanged(SeekBar b, int p, boolean user) {
                if (!user) return;
                int v = min + p * step;
                set.accept(v);
                out.setText(format.apply(v));
                showPreviews();
                if (!dragging) finish();
            }

            @Override
            public void onStartTrackingTouch(SeekBar b) { dragging = true; }

            @Override
            public void onStopTrackingTouch(SeekBar b) { dragging = false; finish(); }

            private void finish() {
                save();
                if (fetch) refresh();
            }
        });
        to.addView(bar, new LinearLayout.LayoutParams(-1, dp(44)));
    }

    private void choice(LinearLayout to, String label, String[] names, int selected, IntConsumer set) {
        Button b = button(label + ": " + names[selected], null);
        int[] now = {selected};
        b.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(label).setSingleChoiceItems(names, now[0], (d, i) -> {
            now[0] = i;
            b.setText(label + ": " + names[i]);
            set.accept(i);
            d.dismiss();
        }).show());
        to.addView(b, margin(6, 2));
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTextColor(getColor(R.color.on_accent));
        b.setBackgroundResource(R.drawable.bg_button);
        b.setMinHeight(dp(48));
        b.setPadding(dp(16), 0, dp(16), 0);
        b.setOnClickListener(l);
        return b;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(getColor(color));
        if (bold) t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
        return t;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout.LayoutParams margin(int top, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, dp(top), 0, dp(bottom));
        return p;
    }

    private void message(String s) {
        new AlertDialog.Builder(this).setMessage(s).setPositiveButton("OK", null).show();
    }

    private void open(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception ignored) { }
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
