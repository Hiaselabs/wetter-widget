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
    }

    int now, hour;
    String icon = "cloud";
    final List<Day> days = new ArrayList<>();

    boolean showUmbrella(Day d, Config c) { return c.umbrella && d.rainFrom >= 0; }
    boolean showGlasses(Day d, Config c) { return c.glasses && Math.round(d.uv) >= c.uvMin; }
    boolean showCar(Day d, Config c) { return c.car && Math.round(d.kwh) >= c.carMin && d.kwhLeft >= 1; }

    /** @param second zweite Antwort für die andere Dachseite bei Ost/West, sonst null */
    static Forecast parse(String json, String second, long nowMs, Config c) throws JSONException {
        JSONObject j = new JSONObject(json), h = j.getJSONObject("hourly"), d = j.getJSONObject("daily");
        LocalDateTime now = LocalDateTime.ofEpochSecond(nowMs / 1000, 0, ZoneOffset.ofTotalSeconds(j.optInt("utc_offset_seconds")));
        JSONArray time = h.getJSONArray("time"), temp = h.getJSONArray("temperature_2m"), code = h.getJSONArray("weather_code"),
                mm = h.getJSONArray("precipitation"), pct = h.optJSONArray("precipitation_probability"),
                uv = h.getJSONArray("uv_index"), day = h.optJSONArray("is_day"), sun = h.getJSONArray("global_tilted_irradiance");
        JSONArray sun2 = second == null ? null : new JSONObject(second).getJSONObject("hourly").getJSONArray("global_tilted_irradiance");
        JSONArray dates = d.getJSONArray("time"), hi = d.getJSONArray("temperature_2m_max"), lo = d.getJSONArray("temperature_2m_min");

        Forecast f = new Forecast();
        f.hour = now.getHour();
        for (int i = 0; i < dates.length() && f.days.size() < 3; i++) {
            LocalDate date = LocalDate.parse(dates.getString(i));
            if (date.isBefore(now.toLocalDate()) || hi.isNull(i) || lo.isNull(i)) continue;
            if (!date.equals(now.toLocalDate().plusDays(f.days.size()))) break; // keine Lücken
            Day x = new Day();
            x.date = date;
            x.hi = (int) Math.round(hi.getDouble(i));
            x.lo = (int) Math.round(lo.getDouble(i));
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
                double a = temp.optDouble(k, x.hi), b = temp.optDouble(k + 1, a);
                f.now = (int) Math.round(a + (b - a) * now.getMinute() / 60.0);
                f.icon = icon(code.optInt(k, 3), day == null || day.optInt(k, 1) == 1);
            }

            double w = watt(sun, k + 1);
            if (sun2 != null) w = (w + watt(sun2, k + 1)) / 2;
            double e = w / 1000 * c.kwp * PERFORMANCE;
            x.kwh += e;
            if (left) x.kwhLeft += e;
            if (left) x.uv = Math.max(x.uv, num(uv, k));

            int cd = code.optInt(k + 1, 3);
            boolean falls = num(mm, k + 1) >= WET_MM && (pct == null || pct.isNull(k + 1) || pct.optDouble(k + 1) >= c.rainPct);
            boolean isSnow = isSnow(cd);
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

    /** Ein halb sonniger Tag bekommt Sonne mit Wolke, auch wenn keine einzige Stunde genau so ist. */
    private static String dayIcon(int[] n) {
        double all = Math.max(1, n[0] + n[1] + n[2] + n[3]), bright = (n[0] + n[1] * 0.6) / all;
        if (bright >= 0.75) return "sun";
        if (bright >= 0.3) return "part";
        return n[3] > n[2] ? "fog" : "cloud";
    }

    private static double num(JSONArray a, int i) {
        double v = a == null ? 0 : a.optDouble(i, 0);
        return Double.isNaN(v) ? 0 : v;
    }

    private static double watt(JSONArray a, int i) { return Math.max(0, num(a, i)); }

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
        f.now = 8; f.hour = 8; f.icon = "part";
        f.days.add(day(today, "part", 15, 4, 15, 4, 3.5 * kwp));
        f.days.add(day(today.plusDays(1), "sun", 21, 9, -1, 7, 5.5 * kwp));
        f.days.add(day(today.plusDays(2), "rain", 10, 4, 9, 2, 1.1 * kwp));
        return f;
    }

    static Day day(LocalDate date, String icon, int hi, int lo, int rainFrom, double uv, double kwh) {
        Day d = new Day();
        d.date = date; d.icon = icon; d.hi = hi; d.lo = lo; d.rainFrom = rainFrom; d.uv = uv; d.kwh = d.kwhLeft = kwh;
        return d;
    }
}
