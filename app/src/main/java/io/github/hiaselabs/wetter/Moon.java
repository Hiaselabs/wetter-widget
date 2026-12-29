package io.github.hiaselabs.wetter;

/** Mondphase aus den Hauptgliedern der Mondbahn (nach Meeus), auf etwa eine Stunde genau. */
final class Moon {
    /** Winkel zwischen Mond und Sonne: 0 = Neumond, 90 = zunehmender Halbmond, 180 = Vollmond, 270 = abnehmender Halbmond. */
    static double angle(long ms) {
        double t = (ms / 86400000.0 + 2440587.5 - 2451545.0) / 36525;
        double d = 297.8501921 + 445267.1114034 * t, m = 357.5291092 + 35999.0502909 * t, n = 134.9633964 + 477198.8675055 * t;
        double a = d + 6.289 * sin(n) - 2.100 * sin(m) + 1.274 * sin(2 * d - n) + 0.658 * sin(2 * d) + 0.214 * sin(2 * n) + 0.110 * sin(d);
        return ((a % 360) + 360) % 360;
    }

    private static double sin(double deg) { return Math.sin(Math.toRadians(deg)); }

    /** Beleuchteter Anteil in Prozent. */
    static int lit(double angle) { return (int) Math.round((1 - Math.cos(Math.toRadians(angle))) * 50); }

    /** 0 Neumond, 2 und 6 Halbmond, 4 Vollmond, dazwischen zu- und abnehmend. Hauptphasen gelten etwa einen halben Tag davor und danach. */
    static int phase(double angle) {
        for (int k = 0; k <= 4; k++) if (Math.abs(angle - k * 90) < 6.5) return k * 2 % 8;
        return (int) (angle / 90) * 2 + 1;
    }

    static String name(double angle) {
        String[] names = {"Neumond", "zunehmend", "Halbmond", "zunehmend", "Vollmond", "abnehmend", "Halbmond", "abnehmend"};
        int p = phase(angle);
        return p % 2 == 0 ? names[p] : names[p] + ", " + lit(angle) + " %";
    }

    private Moon() { }
}
