# Wann passt es?

Lokale Webanwendung, die für einen Ort, eine Outdoor-Aktivität, einen Zeitraum von bis zu sieben Tagen, eine Mindestdauer und persönliche Wetterwünsche passende Zeitfenster berechnet. Wiederverwendbare Suchprofile lassen sich speichern, verwenden, bearbeiten und löschen. Vergleiche mehrere Orte oder finde für eine Gruppe Treffpunkte zwischen ihren Startorten.

Wetterdaten und Ortssuche kommen von Open-Meteo (Ortsdaten auf Basis von GeoNames). Die Nutzung erfordert eine Internetverbindung. Die Treffpunktsuche verwendet einen mitgelieferten GeoNames-Katalog unter CC BY 4.0. [Open-Meteo](https://open-meteo.com/) · [GeoNames-Katalog](src/main/resources/geonames/README.md)

## Schnellstart

Voraussetzung: Java 21 (JDK). Maven muss nicht installiert sein, das Projekt bringt den Maven-Wrapper mit.

```bash
./mvnw spring-boot:run
```

Danach im Browser [http://localhost:8080](http://localhost:8080) öffnen. Alternativ `WannPasstEsApplication` in IntelliJ starten.

Die Anwendung bitte aus dem Projektverzeichnis starten: Die lokale Datenbank liegt relativ zum Arbeitsverzeichnis unter `./data/`.

## Tests

```bash
./mvnw test
```

Die Tests verwenden eine eigene In-Memory-H2-Datenbank und simulierte API-Antworten, nicht die Live-API.

Zwei Demo-Testklassen sind standardmäßig deaktiviert und werden nur über System-Properties eingeschaltet:

| Testklasse | Aktivierung | Hinweis |
| --- | --- | --- |
| `ProfileBrowserTests` | `-Ddemo.browser=true` | Benötigt Node.js und Playwright (Chromium); führt `src/test/browser/profile-flow.mjs` aus (Speichern, Verwenden, Bearbeiten, Löschen). Eine vorhandene Playwright-Installation lässt sich über die Umgebungsvariable `PLAYWRIGHT_MODULE` angeben. |
| `ProfilePerformanceTests` | `-Ddemo.performance=true` | Grenzwert über `-Ddemo.maxP95Millis` (Standard 1000) |

## Funktionen

Alle Seiten nutzen ein gemeinsames Layout mit Navigation (Planung, Ortsvergleich, Gruppenplanung, Ortssuche, Suchprofile) und eigenem CSS/JavaScript unter `src/main/resources/static/`. Die Gestaltung folgt dem Designsystem „Himmel & Schiefer“ in `.interface-design/system.md` (helle Flächen in einem Blauton, Systemschriften, ein Akzent nur für Hauptaktion, Fokus, Auswahl und Zeitfenster). Alle Kernfunktionen funktionieren auch ohne JavaScript; das Skript verbessert nur die Bedienung (Lösch-Rückfrage, Ladeanzeige, Übernahme noch nicht abgeschickter Eingaben beim Ortswechsel, Enddatum folgt dem Startdatum).

- **Planung** (`/`): Zeitraum mit Start- und Enddatum (jeweils heute bis heute + 6 Tage in der Zeitzone des Orts), Aktivität, Mindestdauer sowie Wünsche zu Temperatur, Wind und Niederschlag (Optionsfelder mit sichtbaren Grenzwerten). Ab etwa 960 px Breite steht die Suche links (rund 320 px) und das Ergebnis rechts; auf schmalen Bildschirmen kommen zuerst eine Zusammenfassung mit „Suche anpassen“, dann die Ergebnisse, dann das Formular. Ergebnis ist eine Zeile pro Tag des Zeitraums mit gemeinsamer Zeitskala 0–24 Uhr: passende Zeitfenster als hellblaue Intervalle im Tagesband und zusätzlich als Text (Beginn–Ende · Dauer). Fenster über Mitternacht erscheinen in allen berührten Tageszeilen und sind einmal beschriftet (z. B. „Sa 19:00 – Mo 00:00 · 29 Std.“), in den Folgetagen als „Fortsetzung“. Die Wetterwerte im Fenster (Temperatur-, Wind- und Niederschlagsbereich) lassen sich je Fenster aufklappen. Vergangene Stunden des heutigen Tags sind dezent markiert. Ohne Treffer erscheint ein ruhiger Hinweis mit Vorschlägen (alle sieben Tage durchsuchen, Mindestdauer halbieren, Wünsche lockern).
- **Ortsvergleich** (`/compare`): zwei bis fünf Orte auswählen und passende Zeitfenster nach Dauer vergleichen. Bei gleicher Dauer kommt der frühere Beginn zuerst. Mit Klick auf einen Ort erscheint dessen Tagesansicht. Die Wetterdaten für alle Orte werden mit einer gebündelten Abfrage geladen.
- **Gruppenplanung** (`/groups`): Aktivität, Zeitraum, Anzeigename und Wetterwünsche festlegen. Gäste treten über den Freigabelink mit Anzeigename und Stadt oder Postleitzahl bei. Ab zwei Teilnehmenden kann der Host bis zu drei reale Treffpunkte nach Anreiseentfernung vorschlagen und das Wetter vergleichen lassen. Ergebnisse bleiben unter dem Beitrittslink abrufbar. Planungen bestehen 24 Stunden im Arbeitsspeicher.
- **Ortssuche** (`/locations`): Suche ab zwei Zeichen, bis zu fünf Treffer, deutsche Ortsnamen. Beim Ortswechsel bleiben Aktivität, Mindestdauer, Wetterwünsche und Zeitraum (bzw. beim Bearbeiten eines Profils die Profilangaben) erhalten.
- **Suchprofile** (`/profiles`): aktuelle Auswahl unter einem eindeutigen Namen speichern, verwenden, bearbeiten (`/profiles/{id}/edit`) und löschen. Gespeichert werden auch der Ortsname und gegebenenfalls die eigene Aktivität.
- **Fehlerseiten**: Ungültige Parameter (z. B. unbekannte Auswahlwerte, Text statt Zahl, Mindestdauer kleiner 1, ungültiges Datum) führen zu einer deutschsprachigen Fehlerseite mit Status 400, unbekannte Adressen und Profile zu einer 404-Seite, unerwartete Fehler zu einer Seite ohne technische Details.

### Suchzeitraum

| Parameter | Verhalten |
| --- | --- |
| keiner | nur heute |
| `startDate` und `endDate` | gesamter Zeitraum (beide Tage eingeschlossen) |
| nur `startDate` | genau dieser Tag |
| nur `endDate` | von heute bis zum Enddatum |
| `searchDate` (bisheriger Parameter) | genau dieser Tag; `startDate`/`endDate` haben Vorrang |

Ein Enddatum vor dem Startdatum oder Daten außerhalb der sieben Vorhersagetage werden mit einer Meldung (Status 400) abgelehnt; dann wird keine Wetterabfrage ausgeführt. Vergangene Stunden werden ignoriert. Fenster werden am Ende des Zeitraums (Mitternacht nach dem Enddatum) abgeschnitten.

### Suchprofile

- Profilnamen haben nach dem Trimmen 1–100 Zeichen und sind eindeutig; der Vergleich ignoriert Groß-/Kleinschreibung und Leerzeichen am Anfang und Ende. Beim Bearbeiten darf ein Profil seinen eigenen Namen behalten.
- Ältere Profile ohne gespeicherten Ortsnamen zeigen „Unbekannter Ort (ID …)“ und bleiben nutzbar. Beim Bearbeiten wird der Name, wenn möglich, über die Ortssuche-API nachträglich ermittelt und mit dem nächsten Speichern übernommen.
- Die optionalen Spalten `location_name` und `custom_activity` werden beim Start per `ddl-auto=update` ergänzt. Bestehende Profile behalten ihre bisherigen Aktivitäten.

### Wetterwünsche (vorläufige Produktparameter)

Grenzen sind eingeschlossen; `ANY` bedeutet keine Grenze für das jeweilige Kriterium.

| Auswahl | Bedeutung |
| --- | --- |
| Temperatur `COOL` / `MILD` / `WARM` | 5–15 °C / 15–25 °C / 20–30 °C |
| Wind `WEAK` / `MODERATE` | max. 15 km/h / max. 30 km/h |
| Niederschlag `DRY` / `LIGHT_DRIZZLE` / `LIGHT_RAIN` | max. 0,0 / 0,2 / 1,0 mm pro Stunde |

Zur Auswahl stehen Spazieren, Laufen, Radfahren und Wandern. Ein eigener Name von bis zu 80 Zeichen ersetzt die Bezeichnung. Für jede Aktivität gelten die gewählten Wetterwünsche. Der von Open-Meteo gelieferte `weatherCode` wird geladen, aber noch nicht ausgewertet.

### Zeitfensterberechnung

`TimeWindowService` betrachtet benachbarte Stundenwerte im Abstand von genau einer Stunde. Temperatur und Wind müssen an beiden Intervall-Endpunkten passen; der Niederschlag wird vom Endpunkt genommen, weil dieser Wert die vorausgegangene Stunde beschreibt. Passende Intervalle werden zu Zeitfenstern zusammengefasst. Bei mehreren Tagen werden die Stundenwerte als durchgehende Reihe ausgewertet; die Mindestdauer gilt für das zusammenhängende Fenster. Das ist eine stündliche Näherung, keine Garantie für die Bedingungen zwischen den Messpunkten.

Unvollständige Wetterdaten (unterschiedlich lange oder fehlende Listen, `null`-Werte) führen nicht zum Absturz: Stunden ohne Zeit, Temperatur, Wind oder Niederschlag werden übersprungen und unterbrechen damit ein Zeitfenster. Liegen im Zeitraum gar keine verwertbaren Daten vor, erscheint ein Hinweis.

## Gemeinsame Planung mit Tunnel

1. Starte für die Gruppenplanung eine lokale Instanz mit einer leeren, temporären Profildatenbank. Der Tunnel macht die ganze Instanz unter einer öffentlichen URL erreichbar.

   ```bash
   SERVER_ADDRESS=127.0.0.1 SERVER_PORT=8081 SPRING_DATASOURCE_URL=jdbc:h2:mem:gruppenplanung ./mvnw spring-boot:run
   ```

2. Starte mit installiertem `cloudflared` in einem zweiten Terminal einen temporären Tunnel. [Cloudflare Quick Tunnels](https://developers.cloudflare.com/tunnel/get-started/quick-tunnels/)

   ```bash
   cloudflared tunnel --url http://localhost:8081
   ```

3. Öffne als Host die von `cloudflared` ausgegebene HTTPS-Adresse, gehe zu **Gruppenplanung** und lege die Planung dort an. Teile den dort angezeigten Beitrittslink oder QR-Code. Die Host-Ansicht bleibt im Browser verfügbar, in dem du die Planung angelegt hast.
4. Aktualisiere die Teilnehmerliste und starte ab zwei Teilnehmenden die Auswertung. Gäste sehen das Ergebnis nach dem Neuladen des Beitrittslinks. Stoppe den Tunnel nach der gemeinsamen Planung.

Der Beitrittslink übernimmt die aufgerufene Adresse einschließlich der vom Tunnel weitergegebenen HTTPS-Angaben. Der QR-Code entsteht lokal. Die App speichert je teilnehmender Person nur den Anzeigenamen und den ausgewählten Ort. Im geteilten Ergebnis stehen Anzeigenamen und Luftlinienentfernungen. Ein Anwendungsneustart entfernt die laufenden Planungen.

## Technik

- Java 21, Spring Boot 4.1 (siehe `pom.xml`), Maven-Wrapper
- Spring MVC mit Thymeleaf, Bean Validation, Spring Data JPA/Hibernate
- H2 als Datei-Datenbank (`./data/`, per `.gitignore` ausgeschlossen); Schema über `ddl-auto=update`
- Externe APIs über `RestClient` mit 5 s Verbindungs- und 10 s Lese-Timeout. Die kostenlose Open-Meteo-API ist für nichtkommerzielle Nutzung vorgesehen. Ein gemeinsames Budget zählt Wetterabfragen pro Ort und hält pro Instanz Abstand zu den Anbietergrenzen. [Open-Meteo-Nutzungsbedingungen](https://open-meteo.com/en/terms)
- Frontend: Thymeleaf-Fragmente (`templates/fragments/layout.html`), eigenes CSS (`static/css/app.css`) und optionales Vanilla-JavaScript (`static/js/app.js`); keine externen Bibliotheken, Fonts oder CDNs
- Package: `de.anton.wannpasstes`

## Bekannte Grenzen

- Für lokale Nutzung und temporäre, geteilte Gruppenplanungen. Die Profilverwaltung hat keine Anmeldung oder Benutzertrennung. Verwende für den Tunnel die separate Instanz aus der Anleitung.
- Suchzeitraum nur innerhalb der sieben Vorhersagetage. Am letzten Vorhersagetag kann der Messpunkt um Mitternacht fehlen, dann wird das letzte Stundenintervall nicht bewertet.
- Ohne JavaScript übernimmt der Ortswechsel den zuletzt abgeschickten (Planung) bzw. gespeicherten oder zuletzt übernommenen (Profil bearbeiten) Stand; noch nicht abgeschickte Änderungen in anderen Feldern gehen dann verloren. Mit JavaScript werden auch diese übernommen.
- Die Eindeutigkeit von Profilnamen wird in der Anwendung geprüft, nicht per Datenbank-Constraint (keine Absicherung gegen gleichzeitige Anfragen). Bereits vorhandene doppelte Namen aus der ersten Version bleiben bestehen, bis eines der Profile umbenannt wird.
- Der Ortsname eines Profils wird mit dem Formular übermittelt und nicht serverseitig gegen die Orts-ID geprüft.
- Profile speichern keinen Zeitraum; „Profil verwenden“ durchsucht wie bisher den heutigen Tag.
- Treffpunktentfernungen sind Luftlinien zwischen Ortskoordinaten. Der Katalog verwendet Städte ab 15.000 Einwohnern. Je nach Region kann der nächste geeignete Treffpunkt weiter von den Startorten entfernt liegen.
- Keine Wettergarantie und keine Sicherheitsaussage für Outdoor-Aktivitäten.

## Lizenz

MIT, siehe [LICENSE](LICENSE).
