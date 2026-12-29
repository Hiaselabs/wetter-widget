package io.github.hiaselabs.wetter;

/** Die Wettermodelle zur Auswahl. Open-Meteo liefert alle in einer Antwort. */
final class Source {
    static final String MIX = "mix";
    /** Von Open-Meteo je Ort zusammengestellt. Füllt Lücken, wenn ein Modell einen Wert nicht hat. */
    static final String SPARE = "best_match";

    final String id, name, from;

    private Source(String id, String name, String from) { this.id = id; this.name = name; this.from = from; }

    static final Source[] ALL = {
            new Source(MIX, "Mittelwert", "alle fünf Modelle zusammen"),
            new Source("icon_seamless", "ICON", "Deutscher Wetterdienst"),
            new Source("ecmwf_ifs", "IFS", "Europäisches Wetterzentrum"),
            new Source("gfs_seamless", "GFS", "Wetterdienst der USA"),
            new Source("meteofrance_seamless", "ARPEGE/AROME", "Météo-France"),
            new Source("ukmo_seamless", "UKMO", "Met Office, Großbritannien")};

    static String known(String id) {
        for (Source s : ALL) if (s.id.equals(id)) return id;
        return MIX;
    }

    static String query() {
        StringBuilder b = new StringBuilder(SPARE);
        for (Source s : ALL) if (!s.id.equals(MIX)) b.append(',').append(s.id);
        return b.toString();
    }
}
