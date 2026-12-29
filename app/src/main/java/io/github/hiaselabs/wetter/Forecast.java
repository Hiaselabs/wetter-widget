package io.github.hiaselabs.wetter;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

/** Wertet die Antwort von Open-Meteo aus. Reine Rechenlogik, ohne Android. */
final class Forecast {
    /** Verluste durch Wechselrichter, Wärme und Kabel. */
    static final double PERFORMANCE = 0.8;
    static final double WET_MM = 0.2;

    static final class Day {
        LocalDate date;
        String icon = "cloud";
        int hi, lo;
        /** Stunde, ab der es regnet, oder -1. */
        int rainFrom = -1;
        double uv;
        /** Geschätzter Solarstrom für den ganzen Tag, und was davon noch kommt. */
        double kwh, kwhLeft;
        /** Uhrzeiten wie „8:04“, leer wenn unbekannt. */
        String sunrise = "", sunset = "";
    }

    int now, hour;
    String icon = "cloud";
    /** Mondphase, siehe Moon.angle. */
    double moon;
    final List<Day> days = new ArrayList<>();

    boolean showUmbrella(Day d, Config c) { return c.umbrella && d.rainFrom >= 0; }
    boolean showGlasses(Day d, Config c) { return c.glasses && Math.round(d.uv) >= c.uvMin; }
    boolean showCar(Day d, Config c) { return c.car && Math.round(d.kwh) >= c.carMin && d.kwhLeft >= 1; }

    /** Eine Messgröße über alle gewählten Modelle, mit Ersatz für Lücken. */
    private static final class Col {
        private final List<JSONArray> main = new ArrayList<>();
        private final JSONArray spare;

        Col(JSONObject o, String key, String source) {
            for (Source s : Source.ALL) {
                if (s.id.equals(Source.MIX) || !source.equals(Source.MIX) && !source.equals(s.id)) continue;
                JSONArray a = o.optJSONArray(key + "_" + s.id);
                if (a != null) main.add(a);
            }
            JSONArray best = o.optJSONArray(key + "_" + Source.SPARE);
            spare = best != null ? best : o.optJSONArray(key); // ohne Zusatz: Antwort mit nur einem Modell
        }

        double[] all(int i) {
            double[] out = new double[main.size()];
            int n = 0;
            for (JSONArray a : main) {
                double v = a.optDouble(i);
                if (!Double.isNaN(v)) out[n++] = v;
            }
            if (n > 0) return java.util.Arrays.copyOf(out, n);
            double v = spare == null ? Double.NaN : spare.optDouble(i);
            return Double.isNaN(v) ? new double[0] : new double[]{v};
        }

        /** Mittelwert, oder NaN wenn nichts da ist. */
        double mean(int i) {
            double[] v = all(i);
            double sum = 0;
            for (double x : v) sum += x;
            return v.length == 0 ? Double.NaN : sum / v.length;
        }

        double mean(int i, double other) {
            double v = mean(i);
            return Double.isNaN(v) ? other : v;
        }
    }

    /** Wetter einer Stunde aus mehreren Modellen: Niederschlag, wenn ihn mindestens die Hälfte sieht, sonst mittlere Bewölkung. */
    static int code(double[] codes) {
        if (codes.length == 0) return 3;
        int wet = 0, fog = 0;
        double cloud = 0;
        for (double c : codes) {
            if (c >= 51) wet++;
            if (c == 45 || c == 48) fog++;
            cloud += Math.min(c, 3);
        }
        if (wet * 2 >= codes.length) return wetCode(codes);
        if (fog * 2 >= codes.length) return 45;
        return (int) Math.round(cloud / codes.length);
    }

    /** Häufigste Niederschlagsart; bei Gleichstand die erste. Regen, wenn kein Modell eine nennt. */
    static int wetCode(double[] codes) {
        int best = 61, most = 0;
        for (double c : codes) {
            if (c < 51) continue;
            int n = 0;
            for (double d : codes) if (d >= 51 && icon((int) d, true).equals(icon((int) c, true))) n++;
            if (n > most) { most = n; best = (int) c; }
        }
        return best;
    }

    static Forecast parse(String json, String second, long nowMs, Config c) throws JSONException {
        return parse(json, second, nowMs, c, c.source);
    }

    /**
     * @param second zweite Antwort für die andere Dachseite bei Ost/West, sonst null
     * @param source Wettermodell, siehe Source
     */
    static Forecast parse(String json, String second, long nowMs, Config c, String source) throws JSONException {
        JSONObject j = new JSONObject(json), h = j.getJSONObject("hourly"), d = j.getJSONObject("daily");
        LocalDateTime now = LocalDateTime.ofEpochSecond(nowMs / 1000, 0, ZoneOffset.ofTotalSeconds(j.optInt("utc_offset_seconds")));
        JSONArray time = h.getJSONArray("time"), dates = d.getJSONArray("time");
        Col temp = new Col(h, "temperature_2m", source), code = new Col(h, "weather_code", source), mm = new Col(h, "precipitation", source),
                pct = new Col(h, "precipitation_probability", source), uv = new Col(h, "uv_index", source), light = new Col(h, "is_day", source),
                sun = new Col(h, "global_tilted_irradiance", source);
        Col sun2 = second == null ? null : new Col(new JSONObject(second).getJSONObject("hourly"), "global_tilted_irradiance", source);
        Col hi = new Col(d, "temperature_2m_max", source), lo = new Col(d, "temperature_2m_min", source);

        Forecast f = new Forecast();
        f.hour = now.getHour();
        f.moon = Moon.angle(nowMs);
        for (int i = 0; i < dates.length() && f.days.size() < 3; i++) {
            LocalDate date = LocalDate.parse(dates.getString(i));
            double top = hi.mean(i), low = lo.mean(i);
            if (date.isBefore(now.toLocalDate()) || Double.isNaN(top) || Double.isNaN(low)) continue;
            if (!date.equals(now.toLocalDate().plusDays(f.days.size()))) break; // keine Lücken
            Day x = new Day();
            x.date = date;
            x.hi = (int) Math.round(top);
            x.lo = (int) Math.round(low);
            x.sunrise = clock(d, "sunrise", i);
            x.sunset = clock(d, "sunset", i);
            f.days.add(x);
        }
        if (f.days.isEmpty() || !f.days.get(0).date.equals(now.toLocalDate())) return null; // Daten zu alt

        int[][] kinds = new int[f.days.size()][4]; // sonnig, halb, bewölkt, Nebel
        boolean[] wet = new boolean[f.days.size()], snow = new boolean[f.days.size()], storm = new boolean[f.days.size()];
        // Regen und Einstrahlung stehen jeweils für die Stunde VOR dem Zeitstempel.
        for (int k = 0; k + 1 < time.length(); k++) {
            LocalDateTime start = LocalDateTime.parse(time.getString(k));
            int hr = start.getHour(), di = (int) (start.toLocalDate().toEpochDay() - now.toLocalDate().toEpochDay());
            if (di < 0 || di >= f.days.size()) continue;
            Day x = f.days.get(di);
            boolean left = di > 0 || hr >= f.hour;

            if (di == 0 && hr == f.hour) {
                double a = temp.mean(k, x.hi), b = temp.mean(k + 1, a);
                f.now = (int) Math.round(a + (b - a) * now.getMinute() / 60.0);
                f.icon = icon(code(code.all(k)), light.mean(k, 1) >= 0.5);
            }

            double w = Math.max(0, sun.mean(k + 1, 0));
            if (sun2 != null) w = (w + Math.max(0, sun2.mean(k + 1, 0))) / 2;
            double e = w / 1000 * c.kwp * PERFORMANCE;
            x.kwh += e;
            if (left) x.kwhLeft += e;
            if (left) x.uv = Math.max(x.uv, uv.mean(k, 0));

            double[] codes = code.all(k + 1);
            boolean falls = risk(mm.all(k + 1), pct.mean(k + 1)) >= c.rainPct;
            int cd = falls ? wetCode(codes) : code(codes);
            boolean isSnow = falls && isSnow(cd);
            if (falls && !isSnow && left && hr <= 22 && (di == 0 || hr >= 6) && x.rainFrom < 0) x.rainFrom = hr;
            if (hr >= 7 && hr <= 20) {
                if (falls) {
                    if (isSnow) snow[di] = true; else wet[di] = true;
                    if (cd >= 95) storm[di] = true;
                }
                kinds[di][cd <= 1 ? 0 : cd == 2 ? 1 : cd == 45 || cd == 48 ? 3 : 2]++;
            }
        }
        Day today = f.days.get(0); // „Jetzt“ liegt immer zwischen Tief und Hoch
        today.hi = Math.max(today.hi, f.now);
        today.lo = Math.min(today.lo, f.now);
        for (int i = 0; i < f.days.size(); i++) {
            int[] n = kinds[i];
            f.days.get(i).icon = storm[i] ? "storm" : wet[i] ? "rain" : snow[i] ? "snow" : dayIcon(n);
        }
        return f;
    }

    /**
     * Regenrisiko einer Stunde in Prozent. Null, wenn kein Modell nennenswert Niederschlag hat.
     * Bei mehreren Modellen zählt zur Hälfte, wie viele sich einig sind.
     */
    static double risk(double[] mm, double pct) {
        int wet = 0;
        for (double v : mm) if (v >= WET_MM) wet++;
        if (wet == 0) return 0;
        double share = 100.0 * wet / mm.length;
        if (Double.isNaN(pct)) return share;
        return mm.length == 1 ? pct : (pct + share) / 2;
    }

    /** „8:04“ aus „2026-12-29T08:04“; die Sonne ist für alle Modelle gleich. */
    private static String clock(JSONObject daily, String key, int i) {
        JSONArray a = daily.optJSONArray(key + "_" + Source.SPARE);
        if (a == null) a = daily.optJSONArray(key);
        String s = a == null || a.isNull(i) ? "" : a.optString(i);
        return s.length() < 16 ? "" : Integer.parseInt(s.substring(11, 13)) + s.substring(13, 16);
    }

    /** Ein halb sonniger Tag bekommt Sonne mit Wolke, auch wenn keine einzige Stunde genau so ist. */
    private static String dayIcon(int[] n) {
        double all = Math.max(1, n[0] + n[1] + n[2] + n[3]), bright = (n[0] + n[1] * 0.6) / all;
        if (bright >= 0.75) return "sun";
        if (bright >= 0.3) return "part";
        return n[3] > n[2] ? "fog" : "cloud";
    }

    static boolean isSnow(int code) { return code >= 71 && code <= 77 || code == 85 || code == 86; }

    static String icon(int code, boolean day) {
        if (code <= 1) return day ? "sun" : "moon";
        if (code == 2) return day ? "part" : "part_night";
        if (code == 45 || code == 48) return "fog";
        if (code >= 95) return "storm";
        if (isSnow(code)) return "snow";
        if (code >= 51) return "rain";
        return "cloud";
    }

    /** Beispieltage für die Vorschau, solange noch keine echten Daten da sind. */
    static Forecast sample(LocalDate today, double kwp) {
        Forecast f = new Forecast();
        f.now = 8; f.hour = 8; f.icon = "part"; f.moon = 130;
        f.days.add(day(today, "part", 15, 4, 15, 4, 3.5 * kwp));
        f.days.add(day(today.plusDays(1), "sun", 21, 9, -1, 7, 5.5 * kwp));
        f.days.add(day(today.plusDays(2), "rain", 10, 4, 9, 2, 1.1 * kwp));
        return f;
    }

    static Day day(LocalDate date, String icon, int hi, int lo, int rainFrom, double uv, double kwh) {
        Day d = new Day();
        d.date = date; d.icon = icon; d.hi = hi; d.lo = lo; d.rainFrom = rainFrom; d.uv = uv; d.kwh = d.kwhLeft = kwh;
        d.sunrise = "6:32"; d.sunset = "19:58";
        return d;
    }
}
