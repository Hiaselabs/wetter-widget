package io.github.hiaselabs.wetter;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

public class ForecastTest {
    static final LocalDate D = LocalDate.of(2026, 6, 10);
    static final int OFFSET = 7200;
    final Config c = new Config();
    JSONObject root, h;

    /** Fünf trockene, wolkige Tage; Werte lassen sich je Stunde ändern. */
    @Before
    public void setUp() throws Exception {
        h = new JSONObject();
        JSONArray time = new JSONArray();
        for (int i = 0; i < 120; i++) time.put(D.atStartOfDay().plusHours(i).toString());
        h.put("time", time);
        for (String k : new String[]{"precipitation", "precipitation_probability", "uv_index", "global_tilted_irradiance"}) h.put(k, fill(0));
        h.put("temperature_2m", fill(10)).put("weather_code", fill(3)).put("is_day", fill(1));
        JSONArray days = new JSONArray(), hi = new JSONArray(), lo = new JSONArray();
        for (int i = 0; i < 5; i++) { days.put(D.plusDays(i).toString()); hi.put(20.4 + i); lo.put(-0.4 + i); }
        root = new JSONObject().put("utc_offset_seconds", OFFSET).put("hourly", h)
                .put("daily", new JSONObject().put("time", days).put("temperature_2m_max", hi).put("temperature_2m_min", lo));
    }

    static JSONArray fill(double v) throws Exception { JSONArray a = new JSONArray(); for (int i = 0; i < 120; i++) a.put(v); return a; }
    void set(String k, int i, double v) throws Exception { h.getJSONArray(k).put(i, v); }
    static long at(int day, int hour) { return LocalDateTime.of(D.plusDays(day), java.time.LocalTime.of(hour, 0)).toEpochSecond(ZoneOffset.ofTotalSeconds(OFFSET)) * 1000; }
    Forecast parse(int day, int hour) throws Exception { return Forecast.parse(root.toString(), null, at(day, hour), c); }

    @Test
    public void trockenerTagZeigtNichts() throws Exception {
        Forecast f = parse(0, 8);
        assertEquals(3, f.days.size());
        assertEquals(20, f.days.get(0).hi);
        assertEquals(0, f.days.get(0).lo);
        assertEquals("cloud", f.icon);
        for (Forecast.Day d : f.days) assertFalse(f.showUmbrella(d, c) || f.showGlasses(d, c) || f.showCar(d, c));
    }

    @Test
    public void regenZaehltFuerDieStundeDavor() throws Exception {
        set("precipitation", 16, 1.5); set("precipitation_probability", 16, 80); set("weather_code", 16, 61);
        Forecast f = parse(0, 8);
        assertEquals(15, f.days.get(0).rainFrom);
        assertTrue(f.showUmbrella(f.days.get(0), c));
        assertEquals("rain", f.days.get(0).icon);
        assertEquals(-1, f.days.get(1).rainFrom);
        assertTrue("um 15 Uhr regnet es gerade", parse(0, 15).days.get(0).rainFrom == 15);
        assertEquals("Regen vorbei", -1, parse(0, 16).days.get(0).rainFrom);
    }

    @Test
    public void keinSchirmBeiGeringemRisikoTropfenOderSchnee() throws Exception {
        set("precipitation", 16, 1.5); set("precipitation_probability", 16, 40);
        set("precipitation", 40, 0.1); set("precipitation_probability", 40, 90);
        set("precipitation", 64, 2); set("precipitation_probability", 64, 90); set("weather_code", 64, 73);
        Forecast f = parse(0, 8);
        for (Forecast.Day d : f.days) assertEquals(-1, d.rainFrom);
        assertEquals("snow", f.days.get(2).icon);
    }

    @Test
    public void nachtregenMorgenIstEgal() throws Exception {
        set("precipitation", 24 + 4, 3); set("precipitation_probability", 24 + 4, 90);
        assertEquals(-1, parse(0, 8).days.get(1).rainFrom);
    }

    @Test
    public void solarstromFuerDenGanzenTag() throws Exception {
        for (int i = 9; i <= 18; i++) set("global_tilted_irradiance", i, 500); // 5 kWh/m²
        Forecast f = parse(0, 8);
        assertEquals(5 * 6 * 0.8, f.days.get(0).kwh, 0.01);
        assertTrue(f.showCar(f.days.get(0), c));
        Forecast noon = parse(0, 13);
        assertEquals("Mittags noch derselbe Tageswert", 24, noon.days.get(0).kwh, 0.01);
        assertFalse("abends ist nichts mehr zu holen", parse(0, 19).showCar(parse(0, 19).days.get(0), c));
        c.carMin = 25;
        assertFalse(f.showCar(f.days.get(0), c));
    }

    @Test
    public void ostWestIstDerMittelwert() throws Exception {
        set("global_tilted_irradiance", 9, 1000);
        JSONObject west = new JSONObject().put("hourly", new JSONObject().put("global_tilted_irradiance", fill(0)));
        assertEquals(0.5 * 6 * 0.8, Forecast.parse(root.toString(), west.toString(), at(0, 6), c).days.get(0).kwh, 0.01);
    }

    @Test
    public void sonnenbrilleNurSolangeUvHochIst() throws Exception {
        set("uv_index", 13, 7.2);
        assertTrue(parse(0, 8).showGlasses(parse(0, 8).days.get(0), c));
        assertFalse(parse(0, 17).showGlasses(parse(0, 17).days.get(0), c));
        c.glasses = false;
        assertFalse(parse(0, 8).showGlasses(parse(0, 8).days.get(0), c));
    }

    @Test
    public void gemerkteDatenWandernMitDemDatum() throws Exception {
        assertEquals(D.plusDays(2), parse(2, 0).days.get(0).date);
        assertEquals(3, parse(2, 0).days.size());
        assertEquals(1, parse(4, 9).days.size());
        assertNull("alles veraltet", parse(6, 9));
    }

    @Test
    public void fehlendeWerteStoerenNicht() throws Exception {
        h.getJSONArray("precipitation_probability").put(16, JSONObject.NULL);
        h.getJSONArray("global_tilted_irradiance").put(16, JSONObject.NULL);
        set("precipitation", 16, 1);
        assertEquals(15, parse(0, 8).days.get(0).rainFrom);
    }

    @Test
    public void jetztWirdZwischenDenStundenGerechnet() throws Exception {
        set("temperature_2m", 9, 20);
        assertEquals(15, Forecast.parse(root.toString(), null, at(0, 8) + 30 * 60_000L, c).now);
    }

    @Test
    public void jetztLiegtZwischenTiefUndHoch() throws Exception {
        for (int i = 0; i < 24; i++) set("temperature_2m", i, 23);
        assertEquals(23, parse(0, 8).days.get(0).hi);
    }

    @Test
    public void veraltetErstNachZweiAusfaellen() {
        long h = 3600_000L;
        assertFalse(Weather.isStale(2 * h, 60));
        assertTrue(Weather.isStale(3 * h + 1, 60));
        assertFalse(Weather.isStale(12 * h, 360));
        assertTrue(Weather.isStale(13 * h, 360));
    }

    /** Verteilt einen Wert auf die fünf Modelle. */
    void models(String key, int hour, double... v) throws Exception {
        int n = 0;
        for (Source s : Source.ALL) {
            if (s.id.equals(Source.MIX)) continue;
            String name = key + "_" + s.id;
            if (!h.has(name)) h.put(name, new JSONArray(h.getJSONArray(key).toString()));
            h.getJSONArray(name).put(hour, v[n++]);
        }
    }

    @Test
    public void mittelwertUndEinzelnesModell() throws Exception {
        JSONObject d = root.getJSONObject("daily");
        double[] hi = {4, 5, 6, 7, 8};
        int n = 0;
        for (Source s : Source.ALL) if (!s.id.equals(Source.MIX)) d.put("temperature_2m_max_" + s.id, new JSONArray(d.getJSONArray("temperature_2m_max").toString()).put(1, hi[n++]));
        assertEquals(6, parse(0, 8).days.get(1).hi);
        c.source = "gfs_seamless";
        assertEquals(6, parse(0, 8).days.get(1).hi);
        c.source = "icon_seamless";
        assertEquals(4, parse(0, 8).days.get(1).hi);
    }

    @Test
    public void regenBrauchtEinigkeitDerModelle() throws Exception {
        models("precipitation", 16, 1, 1, 1, 0, 0);
        set("precipitation_probability", 16, 60);
        models("weather_code", 16, 61, 61, 73, 3, 3);
        assertEquals(15, parse(0, 8).days.get(0).rainFrom); // (60 + 60) / 2
        models("precipitation", 16, 1, 0, 0, 0, 0);
        assertEquals(-1, parse(0, 8).days.get(0).rainFrom); // (60 + 20) / 2
        c.source = "icon_seamless";
        assertEquals(15, parse(0, 8).days.get(0).rainFrom);
        c.source = "ukmo_seamless";
        assertEquals(-1, parse(0, 8).days.get(0).rainFrom);
    }

    @Test
    public void wetterlageAusMehrerenModellen() {
        assertEquals(1, Forecast.code(new double[]{0, 1, 2, 1, 0}));
        assertEquals(61, Forecast.code(new double[]{61, 63, 3, 3}));
        assertEquals(45, Forecast.code(new double[]{45, 45, 3}));
        assertEquals(3, Forecast.code(new double[]{61, 3, 3, 3, 3}));
        assertEquals(73, Forecast.wetCode(new double[]{61, 73, 71, 3}));
    }

    @Test
    public void sonnenzeiten() throws Exception {
        JSONArray up = new JSONArray(), down = new JSONArray();
        for (int i = 0; i < 5; i++) { up.put(D.plusDays(i) + "T05:14"); down.put(D.plusDays(i) + "T21:10"); }
        root.getJSONObject("daily").put("sunrise_best_match", up).put("sunset_best_match", down);
        assertEquals("5:14", parse(0, 8).days.get(0).sunrise);
        assertEquals("21:10", parse(0, 8).days.get(0).sunset);
    }

    @Test
    public void mondBeiBekanntenFinsternissen() {
        long sun = java.time.Instant.parse("2026-08-12T17:37:00Z").toEpochMilli(), moon = java.time.Instant.parse("2026-08-28T04:18:00Z").toEpochMilli();
        double a = Moon.angle(sun);
        assertTrue("Neumond " + a, a < 1 || a > 359);
        assertEquals(180, Moon.angle(moon), 1);
        assertEquals("Vollmond", Moon.name(Moon.angle(moon)));
        assertEquals("Neumond", Moon.name(a));
        assertTrue(Moon.name(60).startsWith("zunehmend"));
        assertTrue(Moon.name(300).startsWith("abnehmend"));
        assertEquals(2, Moon.phase(90));
        assertEquals(6, Moon.phase(270));
        assertEquals(50, Moon.lit(90));
    }

    @Test
    public void linkZumOrt() {
        c.placeName = "Haag an der Donau";
        assertEquals("https://www.wetter.com/suche/?q=Haag+an+der+Donau", Link.url(c, Link.WETTER_COM));
        assertNull(Link.url(c, Link.APP));
        assertNull("ohne Ort lieber die App", Link.url(c, Link.YR));
        c.hasPlace = true; c.lat = 48.14f; c.lon = 11.58f;
        assertEquals("https://www.yr.no/en/forecast/daily-table/48.14,11.58", Link.url(c, Link.YR));
    }

    @Test
    public void adresseIstGerundet() throws Exception {
        c.lat = Config.round(48.51234); c.lon = Config.round(11.98765);
        String u = Weather.url(c, 0, true);
        assertTrue(u, u.contains("latitude=48.51&longitude=11.99&"));
        assertTrue(u, u.contains("tilt=30&azimuth=0"));
    }

    @Test
    public void versionsvergleich() throws Exception {
        assertTrue(Updater.newer("1.0.12", "1.0.9"));
        assertFalse(Updater.newer("1.0.9", "1.0.9"));
    }

    @Test
    public void warnungBeiAnderemSchluessel() {
        String alt = "a".repeat(64), neu = "b".repeat(64), satz = "Text\n\nPasst über installierte Apps mit Schlüssel (SHA-256): ";
        assertTrue(Updater.fits(satz + neu, neu));
        assertTrue(Updater.fits(satz + neu + ", " + alt + "\nmehr", alt)); // nachweislich abgelöster Schlüssel
        assertFalse(Updater.fits(satz + neu, alt));
        assertFalse(Updater.fits(satz + neu + "\n" + alt, alt)); // nur diese Zeile zählt
        assertTrue(Updater.fits("ohne Angabe", alt));
        assertTrue(Updater.fits(null, alt));
        assertTrue(Updater.fits(satz + neu, ""));
        // Der Release-Text allein darf nie zum Löschen raten, erst die geprüfte Datei
        assertFalse(Updater.hint("1.2").contains("deinstallieren"));
        assertTrue(Updater.conflict("1.2").contains("deinstallieren"));
    }
}
