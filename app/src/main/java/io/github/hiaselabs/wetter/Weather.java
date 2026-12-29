package io.github.hiaselabs.wetter;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.CancellationSignal;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Holt Standort und Wetter und merkt sich die letzte Antwort. Nicht im UI-Thread aufrufen. */
final class Weather {
    private static final Object LOCK = new Object();

    private static SharedPreferences cache(Context c) {
        return c.getSharedPreferences("weather", Context.MODE_PRIVATE);
    }

    static long fetchedAt(Context c) { return cache(c).getLong("at", 0); }

    /** Wertet die gemerkte Antwort aus; null, wenn es keine für heute gibt. */
    static Forecast cached(Context ctx, Config c) { return cached(ctx, c, c.source); }

    static Forecast cached(Context ctx, Config c, String source) {
        SharedPreferences p = cache(ctx);
        String a = p.getString("a", null);
        if (a == null) return null;
        try {
            return Forecast.parse(a, p.getString("b", null), System.currentTimeMillis(), c, source);
        } catch (Exception e) {
            return null;
        }
    }

    /** Uhrzeit des letzten Abrufs, wenn mindestens zwei Aktualisierungen ausgefallen sind, sonst null. */
    static String stale(Context ctx, Config c) {
        long at = fetchedAt(ctx);
        return isStale(System.currentTimeMillis() - at, c.every) && at > 0 ? clock(at) : null;
    }

    static boolean isStale(long age, int every) { return age > Math.max(3 * 60, every * 2 + 30) * 60_000L; }

    /** Merkt sich, wann die Aktualisierung von selbst lief, damit man es in der App nachsehen kann. */
    static void logAuto(Context ctx) {
        long now = System.currentTimeMillis();
        StringBuilder b = new StringBuilder();
        for (long t : autoRuns(ctx)) b.append(t).append(',');
        cache(ctx).edit().putString("auto", b.append(now).toString()).putLong("autoLast", now).apply();
    }

    /** Automatische Abrufe der letzten 24 Stunden. */
    static List<Long> autoRuns(Context ctx) {
        List<Long> out = new java.util.ArrayList<>();
        long from = System.currentTimeMillis() - 24 * 3600_000L;
        for (String s : cache(ctx).getString("auto", "").split(",")) {
            if (!s.isEmpty() && Long.parseLong(s) > from) out.add(Long.parseLong(s));
        }
        return out;
    }

    static long lastAuto(Context ctx) { return cache(ctx).getLong("autoLast", 0); }

    static String clock(long at) {
        return DateTimeFormatter.ofPattern("H:mm", Locale.GERMANY).format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()));
    }

    /** @return null wenn alles gut ging, sonst eine Meldung für den Nutzer */
    static String refresh(Context ctx) { return refresh(ctx, 15); }

    /** @param wait so viele Sekunden höchstens auf einen frischen Standort warten */
    static String refresh(Context ctx, int wait) {
        synchronized (LOCK) {
            if (Config.load(ctx).autoPlace) locate(ctx, wait);
            Config c = Config.load(ctx);
            if (!c.hasPlace) return "Noch kein Ort bekannt.";
            try {
                boolean two = c.azimuth == 999;
                String a = get(url(c, two ? -90 : c.azimuth, true)), b = two ? get(url(c, 90, false)) : null;
                if (Forecast.parse(a, b, System.currentTimeMillis(), c) == null) return "Open-Meteo hat keine Daten für heute geliefert.";
                cache(ctx).edit().putString("a", a).putString("b", b).putLong("at", System.currentTimeMillis()).apply();
                return null;
            } catch (HttpError e) {
                return "Open-Meteo antwortet mit HTTP " + e.code + ".";
            } catch (java.io.IOException e) {
                return "Keine Verbindung zum Wetterdienst.";
            } catch (Exception e) {
                return "Die Wetterdaten ließen sich nicht lesen.";
            }
        }
    }

    static String url(Config c, int azimuth, boolean all) {
        return String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f", c.lat, c.lon)
                + "&hourly=" + (all ? "temperature_2m,weather_code,is_day,precipitation,precipitation_probability,uv_index," : "") + "global_tilted_irradiance"
                + (all ? "&daily=temperature_2m_max,temperature_2m_min,sunrise,sunset" : "")
                + "&tilt=" + c.tilt + "&azimuth=" + azimuth + "&timezone=auto&forecast_days=5&models=" + Source.query();
    }

    // ---------------------------------------------------------------- Standort

    static boolean may(Context ctx, String permission) {
        return ctx.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("MissingPermission")
    private static void locate(Context ctx, int wait) {
        if (!may(ctx, Manifest.permission.ACCESS_COARSE_LOCATION)) return;
        try {
            LocationManager lm = ctx.getSystemService(LocationManager.class);
            if (lm == null) return;
            Location best = null;
            List<String> providers = lm.getProviders(true);
            for (String name : providers) {
                try {
                    Location l = lm.getLastKnownLocation(name);
                    if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                } catch (SecurityException ignored) { } // GPS braucht die genaue Freigabe
            }
            if (wait > 0 && (best == null || System.currentTimeMillis() - best.getTime() > 30 * 60_000L)) {
                String use = Build.VERSION.SDK_INT >= 31 && providers.contains(LocationManager.FUSED_PROVIDER) ? LocationManager.FUSED_PROVIDER
                        : providers.contains(LocationManager.NETWORK_PROVIDER) ? LocationManager.NETWORK_PROVIDER : null;
                if (use != null && Build.VERSION.SDK_INT >= 30) {
                    Location[] got = new Location[1];
                    CountDownLatch done = new CountDownLatch(1);
                    CancellationSignal stop = new CancellationSignal();
                    lm.getCurrentLocation(use, stop, Runnable::run, l -> { got[0] = l; done.countDown(); });
                    if (!done.await(wait, TimeUnit.SECONDS)) stop.cancel();
                    if (got[0] != null) best = got[0];
                }
            }
            if (best == null) return;
            Config c = Config.load(ctx);
            float lat = Config.round(best.getLatitude()), lon = Config.round(best.getLongitude());
            if (c.hasPlace && c.lat == lat && c.lon == lon && !c.placeName.isEmpty()) return;
            Config.savePlace(ctx, lat, lon, name(ctx, lat, lon));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (SecurityException | IllegalArgumentException ignored) {
            // Freigabe fehlt im Hintergrund: Es bleibt beim letzten bekannten Ort.
        }
    }

    @SuppressWarnings("deprecation")
    private static String name(Context ctx, double lat, double lon) {
        try {
            List<Address> a = new Geocoder(ctx, Locale.GERMANY).getFromLocation(lat, lon, 1);
            if (a == null || a.isEmpty()) return "";
            String s = a.get(0).getLocality();
            return s != null ? s : a.get(0).getSubAdminArea() != null ? a.get(0).getSubAdminArea() : "";
        } catch (Exception e) {
            return "";
        }
    }

    /** Ortssuche; jedes Ergebnis hat name, admin1, country, latitude, longitude. */
    static JSONArray search(String text) throws Exception {
        JSONArray r = new JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=8&language=de&name="
                + URLEncoder.encode(text, "UTF-8"))).optJSONArray("results");
        return r == null ? new JSONArray() : r;
    }

    // ---------------------------------------------------------------- Netz

    static final class HttpError extends Exception {
        final int code;
        HttpError(int code) { this.code = code; }
    }

    static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            int code = c.getResponseCode();
            if (code != 200) throw new HttpError(code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > 1_000_000) throw new java.io.IOException("Antwort zu groß");
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }

    private Weather() { }
}
