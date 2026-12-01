# Wann passt es?

Lokale Webanwendung, die für einen Ort, eine Outdoor-Aktivität, einen Zeitraum von bis zu sieben Tagen, eine Mindestdauer und persönliche Wetterwünsche passende Zeitfenster berechnet. Wiederverwendbare Suchprofile lassen sich speichern, verwenden, bearbeiten und löschen. Außerdem beantwortet sie „Wo passt es?“: für eigene Aktivitäten, im Vergleich mehrerer Orte und für Gruppen, deren Mitglieder an verschiedenen Orten wohnen.

Wetter- und Ortsdaten stammen von [Open-Meteo](https://open-meteo.com/) (Ortsdaten basierend auf GeoNames). Für die Nutzung ist daher eine Internetverbindung nötig. Postleitzahlen und die Orte für Treffpunkt-Vorschläge kommen aus mitgelieferten GeoNames-Auszügen (siehe `src/main/resources/geo/README.md`).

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

Alle Seiten nutzen ein gemeinsames Layout mit Navigation (Planung, Ortssuche, Orte vergleichen, Gemeinsam planen, Suchprofile) und eigenem CSS/JavaScript unter `src/main/resources/static/`. Die Gestaltung folgt dem Designsystem „Himmel & Schiefer“ in `.interface-design/system.md` (helle Flächen in einem Blauton, Systemschriften, ein Akzent nur für Hauptaktion, Fokus, Auswahl und Zeitfenster). Alle Kernfunktionen funktionieren auch ohne JavaScript; das Skript verbessert nur die Bedienung (Lösch-Rückfrage, Ladeanzeige, Übernahme noch nicht abgeschickter Eingaben beim Ortswechsel, Enddatum folgt dem Startdatum, Vorlagen ohne Neuladen anwenden, Bezeichnungsfeld nur bei eigener Aktivität, Link kopieren, automatische Aktualisierung der Teilnehmerliste).

- **Planung** (`/`): Zeitraum mit Start- und Enddatum (jeweils heute bis heute + 6 Tage in der Zeitzone des Orts), Aktivität, Mindestdauer sowie Wünsche zu Temperatur, Wind und Niederschlag (Optionsfelder mit sichtbaren Grenzwerten). Ab etwa 960 px Breite steht die Suche links (rund 320 px) und das Ergebnis rechts; auf schmalen Bildschirmen kommen zuerst eine Zusammenfassung mit „Suche anpassen“, dann die Ergebnisse, dann das Formular. Ergebnis ist eine Zeile pro Tag des Zeitraums mit gemeinsamer Zeitskala 0–24 Uhr: passende Zeitfenster als hellblaue Intervalle im Tagesband und zusätzlich als Text (Beginn–Ende · Dauer). Fenster über Mitternacht erscheinen in allen berührten Tageszeilen und sind einmal beschriftet (z. B. „Sa 19:00 – Mo 00:00 · 29 Std.“), in den Folgetagen als „Fortsetzung“. Die Wetterwerte im Fenster (Temperatur-, Wind- und Niederschlagsbereich) lassen sich je Fenster aufklappen. Vergangene Stunden des heutigen Tags sind dezent markiert. Ohne Treffer erscheint ein ruhiger Hinweis mit Vorschlägen (alle sieben Tage durchsuchen, Mindestdauer halbieren, Wünsche lockern).
- **Eigene Aktivität**: In jeder Aktivitätsauswahl (Planung, Ortsvergleich, gemeinsame Planung, Profil bearbeiten) gibt es „Eigene Aktivität …“ mit frei wählbarer Bezeichnung (bis 60 Zeichen, z. B. „Essen gehen“). Was passt, legen wie immer die Wetterwünsche fest. Vorlagen (Grillen, Draußen essen gehen, Picknick, Baden gehen, Gartenarbeit) setzen Bezeichnung und passende Wetterwünsche, die sich danach anpassen lassen. Suchprofile speichern die Bezeichnung mit (Spalte `custom_activity_name`, per `ddl-auto=update`).
- **Orte vergleichen** (`/compare`): 2 bis 5 Orte als Name oder Postleitzahl, dazu Zeitraum, Aktivität, Mindestdauer und Wetterwünsche. Das Wetter aller Orte wird mit **einer** Anfrage an Open-Meteo geladen (mehrere Koordinaten in einem Aufruf). Ergebnis ist eine gemeinsame Rangliste aus Ort und Zeitfenster (längstes Fenster zuerst, bei gleicher Länge das frühere; höchstens zehn Einträge sichtbar) und ein Überblick je Ort mit „Ort auswählen“, das die Planung für diesen Ort mit allen Zeitfenstern öffnet. Zu wenige, zu viele, doppelte oder unbekannte Orte führen zu einer Meldung am Feld (Status 400); bei mehrdeutigen Namen (z. B. „Neustadt“, „Frankfurt“) wählt man den gemeinten Ort aus einer Liste.
- **Gemeinsam planen** (`/plans/new`): Der Host legt Aktivität, Zeitraum, Mindestdauer, Wetterwünsche und seinen Anzeigenamen fest und bekommt eine Verwaltungsseite (`/plans/{id}/host/{schlüssel}`) mit Beitrittslink und QR-Code. Teilnehmende öffnen den Link (`/plans/{id}`), geben Namen und Startort (Ortsname oder Postleitzahl) ein und treten ohne Konto bei. Ab zwei Startorten startet der Host die Auswertung: Die App sucht den Punkt, von dem aus die weiteste Anreise am kürzesten ist, schlägt dort bis zu drei echte Orte ab 15.000 Einwohnern vor, vergleicht deren Wetter wie beim Ortsvergleich und zeigt jede Luftlinienentfernung je Person. Das Ergebnis sehen auch alle über den Beitrittslink.
- **Ortssuche** (`/locations`): Suche ab zwei Zeichen, bis zu fünf Treffer, deutsche Ortsnamen. Beim Ortswechsel bleiben Aktivität, Mindestdauer, Wetterwünsche und Zeitraum (bzw. beim Bearbeiten eines Profils die Profilangaben) erhalten.
- **Suchprofile** (`/profiles`): aktuelle Auswahl unter einem eindeutigen Namen speichern, verwenden, bearbeiten (`/profiles/{id}/edit`) und löschen. Gespeichert wird auch der Ortsname.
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
- Die Spalte `location_name` wird beim Start per `ddl-auto=update` ergänzt; bestehende Profile bleiben erhalten.

### Gemeinsame Planung: Regeln

- Planungs-ID und Host-Schlüssel sind je 128 Bit Zufall (`SecureRandom`, 22 Zeichen). Ein falscher Schlüssel verhält sich wie eine unbekannte Planung (404).
- Planungen gelten sieben Tage ab dem Anlegen; danach erscheint eine Seite „Planung abgelaufen“ (410). Eine stündliche Aufräumroutine löscht abgelaufene Planungen samt Teilnehmenden und Vorschlägen.
- Gespeichert werden je Person nur der Name (bis 40 Zeichen, je Planung eindeutig) und der aufgelöste Ort: Ortsname, Bundesland, Land und die Koordinaten des Orts. Die eingegebene Adresse oder PLZ wird nicht gespeichert. Höchstens 20 Personen je Planung.
- Teilnehmende sehen nur die Namen der anderen, der Host zusätzlich deren Orte und kann Personen entfernen.
- Die Wetterrangliste einer Auswertung wird zehn Minuten zwischengespeichert, damit viele Aufrufe des Beitrittslinks keine neuen Wetterabfragen auslösen.

### Wetterwünsche (vorläufige Produktparameter)

Grenzen sind eingeschlossen; `ANY` bedeutet keine Grenze für das jeweilige Kriterium.

| Auswahl | Bedeutung |
| --- | --- |
| Temperatur `COOL` / `MILD` / `WARM` | 5–15 °C / 15–25 °C / 20–30 °C |
| Wind `WEAK` / `MODERATE` | max. 15 km/h / max. 30 km/h |
| Niederschlag `DRY` / `LIGHT_DRIZZLE` / `LIGHT_RAIN` | max. 0,0 / 0,2 / 1,0 mm pro Stunde |

Die Aktivität (Spazieren, Laufen, Radfahren, Wandern) ist eine Bezeichnung und setzt keine automatischen Wetterregeln. Der von Open-Meteo gelieferte `weatherCode` wird geladen, aber noch nicht ausgewertet.

### Zeitfensterberechnung

`TimeWindowService` betrachtet benachbarte Stundenwerte im Abstand von genau einer Stunde. Temperatur und Wind müssen an beiden Intervall-Endpunkten passen; der Niederschlag wird vom Endpunkt genommen, weil dieser Wert die vorausgegangene Stunde beschreibt. Passende Intervalle werden zu Zeitfenstern zusammengefasst. Bei mehreren Tagen werden die Stundenwerte als durchgehende Reihe ausgewertet; die Mindestdauer gilt für das zusammenhängende Fenster. Das ist eine stündliche Näherung, keine Garantie für die Bedingungen zwischen den Messpunkten.

Unvollständige Wetterdaten (unterschiedlich lange oder fehlende Listen, `null`-Werte) führen nicht zum Absturz: Stunden ohne Zeit, Temperatur, Wind oder Niederschlag werden übersprungen und unterbrechen damit ein Zeitfenster. Liegen im Zeitraum gar keine verwertbaren Daten vor, erscheint ein Hinweis.

## Gemeinsam planen mit Tunnel

Die App läuft auf dem Rechner des Hosts. Damit Handys sie erreichen, wird sie über einen Tunnel freigegeben, z. B. mit [cloudflared](https://developers.cloudflare.com/cloudflare-one/connections/connect-networks/do-more-with-tunnels/trycloudflare/) (ohne Konto):

1. App starten: `./mvnw spring-boot:run` (Port 8080).
2. In einem zweiten Terminal den Tunnel starten: `cloudflared tunnel --url http://localhost:8080`. cloudflared zeigt eine Adresse wie `https://beispiel-wort.trycloudflare.com`.
3. **Diese Tunnel-Adresse** im Browser öffnen und dort unter „Gemeinsam planen“ (`/plans/new`) die Planung anlegen. Beitrittslink und QR-Code verwenden immer die Adresse, über die die Seite aufgerufen wurde – hinter dem Tunnel also die Tunnel-Adresse (über die `X-Forwarded-*`-Header des Tunnels). Eine Adresse muss nirgends eingetragen werden. Wird die Seite über `localhost` geöffnet, weist ein Hinweis darauf hin, dass der Link nur auf diesem Rechner funktioniert.
4. Link teilen oder QR-Code scannen lassen. Teilnehmende treten am Handy mit Name und Ort oder PLZ bei; die Teilnehmerliste der Verwaltungsseite aktualisiert sich alle 15 Sekunden.
5. Ab zwei Startorten „Auswertung starten“. Das Ergebnis erscheint auf der Verwaltungsseite und über den Beitrittslink.
6. Danach den Tunnel mit `Strg+C` beenden.

Über den Tunnel (und von anderen Geräten im Netz) sind nur die gemeinsame Planung (`/plans/...`), CSS/JavaScript und Fehlerseiten erreichbar. Planung, Ortsvergleich, Ortssuche und Suchprofile antworten dort mit 403 und bleiben auf dem Rechner des Hosts. Als „lokal“ gilt eine Anfrage von `localhost` ohne Proxy-Header. Abschalten lässt sich das mit `app.local-only-pages=false`. Eine Quick-Tunnel-Adresse ist öffentlich: Wer sie kennt, kann eine Planung anlegen oder mit dem Beitrittslink beitreten. Den Tunnel daher nur für die Dauer der Planung laufen lassen.

## Technik

- Java 21, Spring Boot 4.1 (siehe `pom.xml`), Maven-Wrapper
- Spring MVC mit Thymeleaf, Bean Validation, Spring Data JPA/Hibernate
- H2 als Datei-Datenbank (`./data/`, per `.gitignore` ausgeschlossen); Schema über `ddl-auto=update`
- Externe APIs über `RestClient` mit 5 s Verbindungs- und 10 s Lese-Timeout
- `X-Forwarded-*`/`Forwarded`-Header werden über Springs `ForwardedHeaderFilter` übernommen (registriert in `WebConfiguration`)
- QR-Code lokal als SVG über die Bibliothek `io.nayuki:qrcodegen` (MIT), kein externer Dienst
- Ortsdaten für Vorschläge (`geo/cities.csv`) und Postleitzahlen (`geo/postal-codes.csv.gz`) als GeoNames-Auszüge (CC BY 4.0) im Projekt
- Frontend: Thymeleaf-Fragmente (`templates/fragments/layout.html`), eigenes CSS (`static/css/app.css`) und optionales Vanilla-JavaScript (`static/js/app.js`); keine externen Bibliotheken, Fonts oder CDNs
- Package: `de.anton.wannpasstes`

## Bekannte Grenzen

- Lokale Version, **nicht für eine öffentliche Bereitstellung gedacht**: keine Anmeldung, keine Benutzertrennung, keine explizite CSRF-Absicherung; leeres Datenbankpasswort nur für lokale Entwicklung. Ein Tunnel ist nur für die gemeinsame Planung vorgesehen (siehe oben).
- Suchzeitraum nur innerhalb der sieben Vorhersagetage. Am letzten Vorhersagetag kann der Messpunkt um Mitternacht fehlen, dann wird das letzte Stundenintervall nicht bewertet.
- Ohne JavaScript übernimmt der Ortswechsel den zuletzt abgeschickten (Planung) bzw. gespeicherten oder zuletzt übernommenen (Profil bearbeiten) Stand; noch nicht abgeschickte Änderungen in anderen Feldern gehen dann verloren. Mit JavaScript werden auch diese übernommen.
- Die Eindeutigkeit von Profilnamen wird in der Anwendung geprüft, nicht per Datenbank-Constraint (keine Absicherung gegen gleichzeitige Anfragen). Bereits vorhandene doppelte Namen aus der ersten Version bleiben bestehen, bis eines der Profile umbenannt wird.
- Der Ortsname eines Profils wird mit dem Formular übermittelt und nicht serverseitig gegen die Orts-ID geprüft.
- Profile speichern keinen Zeitraum; „Profil verwenden“ durchsucht wie bisher den heutigen Tag.
- Treffpunkt-Vorschläge gibt es nur in Deutschland und den Nachbarländern (Datenbasis `cities.csv`), Postleitzahlen nur für Deutschland, Österreich und die Schweiz. Entfernungen sind Luftlinie, keine Fahrzeiten.
- Ortsnamen ohne Zusatz werden direkt übernommen, wenn es in DE/AT/CH einen deutlich größten Ort mit genau diesem Namen gibt; sonst wählt man aus einer Liste. Der erkannte Ort wird immer mit Bundesland angezeigt.
- Die Rangliste bewertet nur die Länge der Zeitfenster (alle erfüllen die Wünsche). Tageslicht wird nicht berücksichtigt, ein langes Fenster in der Nacht kann also weit oben stehen.
- Die gemeinsame Planung hat keine Anmeldung: Wer den Beitrittslink kennt, kann beitreten; wer den Host-Link kennt, kann auswerten und Personen entfernen. Es gibt kein Ratenlimit für Beitritte.
- Keine Wettergarantie und keine Sicherheitsaussage für Outdoor-Aktivitäten.

## Lizenz

MIT, siehe [LICENSE](LICENSE). Die mitgelieferten Ortsdaten stammen von GeoNames und stehen unter CC BY 4.0.
