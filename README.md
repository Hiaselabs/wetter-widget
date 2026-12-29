# Wetter-Widget

Schlichtes Wetter für den Android-Startbildschirm. Regenschirm, Sonnenbrille und Auto erscheinen nur, wenn sie an dem Tag wirklich zählen.

**[APK herunterladen](https://github.com/Hiaselabs/wetter-widget/releases/latest/download/WetterWidget.apk)** (Android 8 oder neuer)

## Drei Widgets

| | Beispiel | Sommer |
|---|---|---|
| **Drei Tage** | ![](https://raw.githubusercontent.com/Hiaselabs/wetter-widget/vorschau/drei-tage.png) | ![](https://raw.githubusercontent.com/Hiaselabs/wetter-widget/vorschau/drei-tage-sommer.png) |
| **Leiste** | ![](https://raw.githubusercontent.com/Hiaselabs/wetter-widget/vorschau/leiste.png) | ![](https://raw.githubusercontent.com/Hiaselabs/wetter-widget/vorschau/leiste-sommer.png) |
| **Leiste und Tage** | ![](https://raw.githubusercontent.com/Hiaselabs/wetter-widget/vorschau/leiste-und-tage.png) | ![](https://raw.githubusercontent.com/Hiaselabs/wetter-widget/vorschau/leiste-und-tage-sommer.png) |

Dunkel und durchsichtig:

<img src="https://raw.githubusercontent.com/Hiaselabs/wetter-widget/vorschau/drei-tage-dunkel.png" width="360"> <img src="https://raw.githubusercontent.com/Hiaselabs/wetter-widget/vorschau/drei-tage-durchsichtig.png" width="360">

Die Bilder zeichnet jeder Bau aus der echten App neu, mit Beispielwetter.

## „Hinzufügen“ tut nichts?

Xiaomi, Redmi und Poco fragen nur einmal. Nach „Nicht erlauben“ verwirft das Handy jede weitere Anfrage ohne Meldung. Die App erkennt das und führt über „Berechtigung öffnen“ zur Einstellung „Startbildschirm-Verknüpfungen“. Danach fügt sie das Widget hinzu. Ohne Berechtigung geht es immer so: Startbildschirm gedrückt halten, „Widgets“, dann „Wetter-Widget“.

## Was die Symbole heißen

- **Regenschirm:** Es regnet mindestens 0,2 mm in einer Stunde, bei einem Regenrisiko ab 50 %. Schnee zählt nicht. In der schmalen Tagesspalte geht er vor der Sonnenbrille.
- **Sonnenbrille:** UV-Index ab 6.
- **Auto mit ≈ kWh:** geschätzter Solarstrom für den ganzen Tag, ab 10 kWh.

Heute steht groß die Temperatur von jetzt, daneben klein Höchst- und Tiefstwert. Ziehst du ein Widget größer, wachsen Symbole und Schrift mit. Der kleine Pfeil holt das Wetter sofort neu. Wird er orange und steht „Stand 14:30“ dabei, sind die Daten alt:

<img src="https://raw.githubusercontent.com/Hiaselabs/wetter-widget/vorschau/drei-tage-veraltet.png" width="360">

Alle Schwellen und jedes Symbol lassen sich in der App ändern oder ausschalten, dazu kWh-Anzeige, Tiefsttemperatur, Anlagengröße, Dachneigung, Ausrichtung und Hintergrund. Die Einstellungen gelten für alle drei Widgets.

Der Solarstrom ist eine Schätzung: Einstrahlung auf die Dachfläche × Anlagengröße × 0,8 für Verluste. Schatten kennt sie nicht.

## Prognosen, Sonne und Mond

Die App zeigt fünf Wettermodelle nebeneinander (Deutscher Wetterdienst, Europäisches Wetterzentrum, USA, Frankreich, Großbritannien) und deren Mittelwert. Was du antippst, nutzt auch das Widget. Voreingestellt ist der Mittelwert.

Auf Wunsch steht unten eine Zeile mit Sonnenaufgang, Sonnenuntergang und Mondphase:

<img src="https://raw.githubusercontent.com/Hiaselabs/wetter-widget/vorschau/drei-tage-mond.png" width="360">

Ein Tippen aufs Widget öffnet Wetter.com am eigenen Ort, wahlweise yr.no oder die App.

## Standort und Daten

Das Wetter kommt von [Open-Meteo](https://open-meteo.com/) (CC BY 4.0). Die Werte sind berechnet, nicht gemessen, und können deshalb um ein, zwei Grad von anderen Wetter-Apps abweichen. Übertragen wird nur der auf etwa 1 km gerundete Ort. Es gibt kein Konto und keine Statistik.

Mit „Immer zulassen“ wandert das Widget unterwegs mit. Sonst gilt der Ort vom letzten Öffnen der App, oder ein fest gewählter.

## Updates und Signatur

Die App fragt beim Öffnen GitHub nach einer neuen Version und zeigt dann einen Knopf zum Herunterladen im Browser. Wer will, schaltet „Direkt in der App installieren“ ein. Das braucht einmal eine Android-Freigabe, und die App prüft vorher App, Version und Signatur.

Gebaut wird bei jeder Änderung an `main`. Einmalig nötig ist das Repository-Secret `ANDROID_KEYSTORE_PASSWORD`. Der erste Lauf erzeugt damit den Signaturschlüssel und legt ihn verschlüsselt im Zweig `android-signing` ab. **Passwort aufheben und den Zweig nie löschen**, sonst lassen sich keine Updates mehr über die installierte App spielen.

## Lizenz

Der Code steht unter der [MIT-Lizenz](LICENSE). Die Wetterdaten von Open-Meteo stehen unter CC BY 4.0.
