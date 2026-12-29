package io.github.hiaselabs.wetter;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Locale;

/** Wetterseiten, die sich direkt am eigenen Ort öffnen lassen. */
final class Link {
    static final int WETTER_COM = 0, YR = 1, APP = 2;
    static final String[] NAMES = {"Wetter.com", "yr.no", "diese App"};

    /** @return Adresse am Ort, oder null für die App selbst */
    static String url(Config c, int target) {
        if (target == WETTER_COM) {
            // Die Suche springt bei einem eindeutigen Ort gleich auf dessen Vorhersage.
            return c.placeName.isEmpty() ? "https://www.wetter.com/" : "https://www.wetter.com/suche/?q=" + encode(c.placeName);
        }
        if (target == YR && c.hasPlace) return String.format(Locale.US, "https://www.yr.no/en/forecast/daily-table/%.2f,%.2f", c.lat, c.lon);
        return null;
    }

    private static String encode(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new AssertionError(e);
        }
    }

    private Link() { }
}
