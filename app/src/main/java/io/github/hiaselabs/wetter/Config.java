package io.github.hiaselabs.wetter;

import android.content.Context;
import android.content.SharedPreferences;

/** Alle Einstellungen. Gelten für alle Widgets gemeinsam. */
final class Config {
    static final int AUTO = 0, LIGHT = 1, DARK = 2, CLEAR = 3;
    /** Dachrichtungen; Azimut wie bei Open-Meteo: 0 = Süd, -90 = Ost, 90 = West. 999 = halb Ost, halb West. */
    static final int[] AZIMUTHS = {0, -45, 45, -90, 90, 999};
    static final String[] AZIMUTH_NAMES = {"Süd", "Südost", "Südwest", "Ost", "West", "Ost/West"};

    boolean umbrella = true, glasses = true, car = true, kwh = true, low = true, details = true, refresh = true;
    /** Updates direkt in der App einspielen statt über den Browser. */
    boolean install = false;
    /** Zeile mit Sonnenaufgang, Sonnenuntergang und Mond. */
    boolean astro = false;
    /** Wettermodell, siehe Source. */
    String source = Source.MIX;
    /** Was ein Tippen aufs Widget öffnet, siehe Link. */
    int open = Link.WETTER_COM;
    /** Minuten zwischen zwei automatischen Abrufen, 0 = nie. */
    int every = 60;
    int rainPct = 50, uvMin = 6, carMin = 10, tilt = 30, azimuth = 0, look = AUTO;
    float kwp = 6f;
    boolean autoPlace = true;
    /** Zuletzt benutzter Ort, auf rund 1 km gerundet. */
    boolean hasPlace;
    float lat, lon;
    String placeName = "";

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("config", Context.MODE_PRIVATE);
    }

    static Config load(Context ctx) {
        SharedPreferences p = prefs(ctx);
        Config c = new Config();
        c.umbrella = p.getBoolean("umbrella", c.umbrella);
        c.glasses = p.getBoolean("glasses", c.glasses);
        c.car = p.getBoolean("car", c.car);
        c.kwh = p.getBoolean("kwh", c.kwh);
        c.low = p.getBoolean("low", c.low);
        c.details = p.getBoolean("details", c.details);
        c.refresh = p.getBoolean("refresh", c.refresh);
        c.every = p.getInt("every", c.every);
        c.install = p.getBoolean("install", c.install);
        c.astro = p.getBoolean("astro", c.astro);
        c.source = Source.known(p.getString("source", c.source));
        c.open = p.getInt("open", c.open);
        c.rainPct = p.getInt("rainPct", c.rainPct);
        c.uvMin = p.getInt("uvMin", c.uvMin);
        c.carMin = p.getInt("carMin", c.carMin);
        c.tilt = p.getInt("tilt", c.tilt);
        c.azimuth = p.getInt("azimuth", c.azimuth);
        c.look = p.getInt("look", c.look);
        c.kwp = p.getFloat("kwp", c.kwp);
        c.autoPlace = p.getBoolean("autoPlace", c.autoPlace);
        c.hasPlace = p.contains("lat") && p.contains("lon");
        c.lat = p.getFloat("lat", 0);
        c.lon = p.getFloat("lon", 0);
        c.placeName = p.getString("placeName", "");
        return c;
    }

    void save(Context ctx) {
        prefs(ctx).edit()
                .putBoolean("umbrella", umbrella).putBoolean("glasses", glasses).putBoolean("car", car)
                .putBoolean("kwh", kwh).putBoolean("low", low).putBoolean("details", details)
                .putBoolean("refresh", refresh).putBoolean("install", install)
                .putBoolean("astro", astro).putString("source", source).putInt("open", open).putInt("every", every)
                .putInt("rainPct", rainPct).putInt("uvMin", uvMin).putInt("carMin", carMin)
                .putInt("tilt", tilt).putInt("azimuth", azimuth).putInt("look", look).putFloat("kwp", kwp)
                .putBoolean("autoPlace", autoPlace).apply();
    }

    static void savePlace(Context ctx, double lat, double lon, String name) {
        prefs(ctx).edit().putFloat("lat", round(lat)).putFloat("lon", round(lon)).putString("placeName", name).apply();
    }

    /** Zwei Nachkommastellen: genau genug fürs Wetter, aber keine Hausnummer. */
    static float round(double v) {
        return Math.round(v * 100) / 100f;
    }
}
