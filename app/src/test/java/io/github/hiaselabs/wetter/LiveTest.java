package io.github.hiaselabs.wetter;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.io.PrintWriter;
import java.util.Iterator;

/** Holt echtes Wetter für München und prüft, ob jedes Modell noch liefert. Ohne Netz übersprungen. */
public class LiveTest {
    @Test
    public void echteAntwort() throws Exception {
        Config c = new Config();
        c.lat = 48.14f; c.lon = 11.58f;
        String json = null;
        try {
            json = Weather.get(Weather.url(c, 0, true));
        } catch (java.io.IOException e) {
            Assume.assumeNoException(e);
        } catch (Weather.HttpError e) {
            Assume.assumeTrue("Open-Meteo antwortet mit " + e.code, e.code == 400);
            fail("Open-Meteo kennt die Anfrage nicht mehr: " + Weather.url(c, 0, true));
        }
        new File("build/bilder").mkdirs();
        try (PrintWriter out = new PrintWriter("build/bilder/live.txt", "UTF-8")) {
            JSONObject h = new JSONObject(json).getJSONObject("hourly");
            for (Iterator<String> i = h.keys(); i.hasNext(); ) {
                String k = i.next();
                int none = 0, n = h.getJSONArray(k).length();
                for (int x = 0; x < n; x++) if (h.getJSONArray(k).isNull(x)) none++;
                if (none > 0) out.println("Lücken " + k + ": " + none + " von " + n);
            }
            for (Source s : Source.ALL) {
                if (!s.id.equals(Source.MIX)) assertTrue(s.id + " fehlt", h.has("temperature_2m_" + s.id) && !h.getJSONArray("temperature_2m_" + s.id).isNull(30));
                Forecast f = Forecast.parse(json, null, System.currentTimeMillis(), c, s.id);
                assertEquals(3, f.days.size());
                out.print(s.name + ": jetzt " + f.now + "° " + f.icon);
                for (Forecast.Day d : f.days) out.printf(" | %s %d/%d %s Regen ab %d UV %.1f %.1f kWh %s-%s", d.date, d.hi, d.lo, d.icon, d.rainFrom, d.uv, d.kwh, d.sunrise, d.sunset);
                out.println();
                assertFalse(f.days.get(0).sunrise.isEmpty());
            }
            out.println("Mond " + Moon.name(Moon.angle(System.currentTimeMillis())) + ", Antwort " + json.length() / 1024 + " KB");
        }
    }
}
