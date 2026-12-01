# Abschlussbericht Runde 4: Orte, freie Aktivitäten und gemeinsame Planung

Branch: `agent/claude-opus-r4`. Grundlage: `TASK-R4.md`, Regeln aus `AGENTS.md`.

## 1. Umsetzung je Akzeptanzkriterium

| Nr. | Kriterium | Status | Umsetzung |
| --- | --- | --- | --- |
| A1 | Freie Aktivität anlegen, für eine Suche verwenden, im Suchprofil speichern | erfüllt | `Activity.CUSTOM` („Eigene Aktivität …“) mit frei gewählter Bezeichnung (`activityName`, bis 60 Zeichen) in allen Aktivitätsauswahlen (Planung, Ortsvergleich, gemeinsame Planung, Profil bearbeiten). Die Wetteranforderungen sind die gewählten Wetterwünsche; fünf Vorlagen (`ActivityTemplate`) setzen Bezeichnung und passende Wünsche vor. Suchprofile speichern die Bezeichnung in der neuen Spalte `custom_activity_name`. Tests: `CustomActivityTests`, `CustomActivityWebMvcTests`. |
| A2 | Vorgegebene Aktivitäten und bestehende Suchprofile unverändert | erfüllt | Enum-Werte, Parameter und URLs bleiben gleich; die neue Spalte ist nullable und wird per `ddl-auto=update` ergänzt. Alle 123 bisherigen Tests laufen unverändert grün, `SchemaMigrationAndRestartTests` eingeschlossen. Der Browser-Demotest (`-Ddemo.browser=true`) läuft ebenfalls unverändert durch. |
| B1 | 2–5 Orte → gemeinsame Rangliste aus Ort und Zeitfenster | erfüllt | `/compare`, `PlaceComparisonService`: ein gebündelter Wetterabruf für alle Orte (`WeatherClient.fetchForecasts`, mehrere Koordinaten in einer Open-Meteo-Anfrage), danach alle passenden Fenster aller Orte in einer Liste. Tests: `PlaceComparisonServiceTests`, `WeatherClientMultiPlaceTests`, `CompareWebMvcTests`. |
| B2 | Ort aus dem Ergebnis auswählen | erfüllt | „Ort auswählen“ im Überblick je Ort öffnet die Planungsseite für diesen Ort mit derselben Suche (Aktivität, Wünsche, Zeitraum) und zeigt dort alle Zeitfenster als Tagesbänder. |
| B3 | Ungültige, doppelte, zu viele Orte → verständliche Meldung | erfüllt | Meldungen am Feld bzw. oben (Status 400): weniger als 2, mehr als 5, gleiche Eingabe, gleicher Ort in anderer Schreibweise (z. B. „Potsdam“ und „14467“), unbekannter Ort. Bei mehrdeutigen Namen erscheint eine Auswahlliste statt einer stillen Annahme. |
| C1 | Planung anlegen, Beitrittslink und QR-Code | erfüllt | `/plans/new` → Verwaltungsseite `/plans/{id}/host/{schlüssel}` mit Link (Kopieren-Schaltfläche mit JavaScript) und lokal erzeugtem SVG-QR-Code (`QrCodeSvg`). |
| C2 | Beitritt per Link ohne Konto, nur Name und Ort, am Handy bedienbar | erfüllt | `/plans/{id}`: Name und Ortsname oder PLZ. PLZ werden lokal aufgelöst, Namen über die Open-Meteo-Ortssuche, Mehrdeutiges über eine Auswahl. Bei 360 px Breite im Browser geprüft: kein horizontales Scrollen, Felder und Schaltfläche 48 px hoch. |
| C3 | Ab zwei Teilnehmenden 1–3 reale Orte mit Wetterrangliste und Entfernungen je Person | erfüllt | `MeetingPointFinder` + `PlanningService.evaluate`; die Auswertung ist auf Host-Seite und über den Beitrittslink sichtbar. Tests: `MeetingPointFinderTests`, `PlanningServiceTests`, `PlanningHttpTests`. |
| C4 | Nicht erratbare Bezeichner, Verfall, Startorte nur auf Ortsebene | erfüllt | 128-Bit-Zufallstoken für ID und Host-Schlüssel, Verfall nach 7 Tagen (410-Seite, stündliches Löschen), gespeichert werden nur Name, Ortsname, Region, Land und Ortskoordinaten. Tests: `PlanningServiceTests`. |
| D1 | Link und QR-Code folgen der aufgerufenen Adresse, auch mit `X-Forwarded-*`, durch Test belegt | erfüllt | `ForwardedHeaderFilter` (registriert in `WebConfiguration`); Link aus `ServletUriComponentsBuilder.fromCurrentContextPath()`. `PlanningHttpTests.joinLinkAndQrCodeFollowTheForwardedAddress` prüft über echtes HTTP `X-Forwarded-Host/-Proto`, zusätzlich `-Port`/`-Prefix`, den `Forwarded`-Header und den Fall ohne Header. Geprüft werden jeweils Link und QR-Code. |
| D2 | README beschreibt den Ablauf mit Tunnel | erfüllt | Abschnitt „Gemeinsam planen mit Tunnel“. |
| T | Neue Logik getestet, `./mvnw test` grün | erfüllt | 58 neue Tests in 9 Klassen; Suite: 181 Tests, 0 fehlgeschlagen, 3 übersprungen (siehe Abschnitt 4). |

## 2. Eigene Entscheidungen und Annahmen

**Freie Aktivität als Bezeichnung mit Vorlagen statt eigener Verwaltungsseite.** Wie die vorgegebenen Aktivitäten ist auch die eigene Aktivität eine Bezeichnung; was passt, legen die Wetterwünsche fest, die ohnehin in jedem Formular stehen. Wiederverwendbar wird eine eigene Aktivität über Suchprofile, die es schon gibt. Vorlagen (Grillen, Draußen essen gehen, Picknick, Baden gehen, Gartenarbeit) setzen Bezeichnung und Wünsche mit einem Klick. Ohne JavaScript funktionieren sie als Link, mit JavaScript ohne Neuladen. Eine eigene Tabelle „Meine Aktivitäten“ hätte Löschregeln für referenzierte Einträge und eine weitere Seite gebraucht, ohne für die Aufgabe mehr zu leisten.

**Fairness = kürzeste längste Einzelstrecke (Minimax).** Wenn eine Person deutlich weiter fahren muss als die anderen, wirkt das unfair. Eine kleine Gesamtstrecke kann genau das verursachen: Wohnen drei Personen in Berlin und eine in Leipzig, liegt der Punkt mit der kleinsten Gesamtstrecke in Berlin. Deshalb:
1. *Bereich:* Mittelpunkt des kleinsten Kreises um alle Startorte (exakt über alle Paare und Dreiergruppen berechnet, in einer lokalen Projektion). Das ist der Punkt mit der kürzesten weitesten Anreise. Um ihn wird mit 35 % des Kreisradius gesucht, mindestens 20 km. Gibt es darin weniger als drei Orte, wird der Bereich schrittweise vergrößert, bis höchstens 400 km.
2. *Kandidaten:* nur Orte aus der Ortsliste (ab 15.000 Einwohnern), also nie ein Punkt im Wald.
3. *Reihenfolge:* kürzeste weiteste Anreise, dann kleinere Gesamtstrecke, dann größerer Ort. Vorschläge liegen mindestens 5 km (bzw. ein Fünftel des Suchradius) auseinander, damit nicht drei Nachbarorte erscheinen.

**Ortsdaten aus eingebetteten GeoNames-Auszügen.** Open-Meteo kann nicht nach Orten in der Nähe eines Punkts suchen. Nominatim, Overpass oder der GeoNames-Webdienst hätten ein Konto, strenge Ratenlimits oder eine weitere Live-Abhängigkeit bedeutet. Deshalb liegt `cities15000` von GeoNames (CC BY 4.0) gefiltert im Projekt: 2.703 Orte in DE und den Nachbarländern, 155 KB. Das ist offline, deterministisch testbar und hat kein Ratenlimit. Die IDs sind dieselben wie bei Open-Meteo. Für die 1–3 gewählten Orte holt die App deshalb deutsche Namen und Bundesländer über die Open-Meteo-Ortssuche, weil GeoNames z. B. „Munich“ führt. Fällt die API aus, werden die Katalogdaten verwendet.

**Postleitzahlen lokal.** Live geprüft: Die Open-Meteo-Ortssuche findet deutsche PLZ kaum („14467“ liefert nur einen Ort in den USA). Daher liegt auch der GeoNames-PLZ-Auszug für DE/AT/CH im Projekt (`postal-codes.csv.gz`, 425 KB). Englische oder französische Regionsnamen der Quelle wurden durch die deutschen ersetzt.

**Auflösung von Ortsnamen.** Ein Name wird direkt übernommen, wenn er eindeutig ist oder es in DE/AT/CH einen deutlich größten Ort genau dieses Namens gibt (mindestens fünfmal so viele Einwohner wie der nächste ähnlich benannte Ort). Sonst erscheint eine Auswahl. Live geprüft: „Berlin“, „Rostock“, „Hamburg“, „Köln“, „München“ und „Zürich“ werden direkt erkannt; „Neustadt“, „Frankfurt“ und die PLZ „8010“ (Graz/Zürich) bieten eine Auswahl. Mit „Name, Bundesland“ ist jede Eingabe eindeutig.

**Rangliste nach Fensterlänge.** Alle gelisteten Fenster erfüllen alle Wünsche; das längste Fenster gibt am meisten Spielraum. Bei gleicher Länge zählt der frühere Beginn, danach die Eingabereihenfolge. Sichtbar sind die ersten zehn Einträge.

**Host-Schlüssel im Link statt Cookie.** Ohne Konten braucht der Host einen eigenen Zugang. Ein zweiter Zufallsschlüssel im Pfad lässt sich als Lesezeichen speichern und funktioniert auch auf einem anderen Gerät. Ein falscher Schlüssel ergibt 404, verrät also nicht, ob es die Planung gibt.

**Seiten außer der gemeinsamen Planung bleiben lokal (`LocalAccessFilter`).** Über den Tunnel wäre sonst die ganze App öffentlich, einschließlich Löschen von Suchprofilen. Anfragen von anderen Geräten (Proxy-Header oder nicht-lokale Adresse) dürfen nur `/plans/...`, CSS/JS und Fehlerseiten nutzen; der Rest antwortet mit 403. Abschaltbar mit `app.local-only-pages=false`. `/plans/new` bleibt erreichbar, weil der Host die Planung über die Tunnel-Adresse anlegen muss, damit der Link stimmt.

**`ForwardedHeaderFilter` im Code statt per `server.forward-headers-strategy`.** Die Test-`application.properties` ersetzt die der Anwendung vollständig. Eine reine Property-Lösung wäre in Tests deshalb nicht aktiv gewesen; das ist beim Testen aufgefallen. Die Registrierung im Code gilt überall. Die Header werden jedem Client geglaubt; sie beeinflussen nur Links in der Antwort an genau diese Anfrage.

**Weitere Festlegungen:** Verfall 7 Tage nach Anlegen (der Zeitraum liegt immer in den nächsten 7 Tagen), höchstens 20 Personen je Planung, Namen bis 40 Zeichen und je Planung eindeutig. „Heute“ für Planungen in deutscher Zeit (`Europe/Berlin`). Wetterrangliste einer Auswertung 10 Minuten zwischengespeichert. Teilnehmende sehen nur die Namen der anderen, der Host auch die Orte. Die Teilnehmerliste der Host-Seite aktualisiert sich alle 15 s per JavaScript (optional laut Auftrag).

**Neue Abhängigkeit:** `io.nayuki:qrcodegen:1.8.0` (MIT, eine Klasse, keine weiteren Abhängigkeiten). Ein QR-Code muss ohne externen Dienst entstehen; ein eigener Encoder (Reed-Solomon, Masken, Formatinformationen) wäre fehleranfällig und kaum prüfbar.

**Kleine Änderung an bestehender Oberfläche:** Das neue Bezeichnungsfeld heißt „Eigene Bezeichnung“ und nicht „Name der eigenen Aktivität“. Sonst hätte der bestehende Browser-Demotest (`getByLabel('Aktivität')`) zwei Felder gefunden; so blieb er unverändert. Bestehende Tests wurden nicht geändert.

## 3. Gestaltungskonzept

Die neuen Seiten folgen „Himmel & Schiefer“: helle Flächen in einem Blauton, Systemschrift, Radien 8/12 px, der Akzent nur für Hauptaktion, Fokus, Platz 1 der Rangliste und Zeitfenster. Der Ortsvergleich übernimmt das zweispaltige Raster der Planung: links die Suche mit fünf Ortsfeldern, unter denen der erkannte Ort mit Häkchen steht, rechts die Rangliste als ruhige nummerierte Liste mit aufklappbaren Wetterwerten, darunter der Überblick je Ort mit zurückhaltender „Ort auswählen“-Schaltfläche. Die gemeinsame Planung ist einspaltig: „Einladen“ mit Link und QR-Code nebeneinander, dann Teilnehmende mit der Hauptaktion „Auswertung starten“, dann die Vorschläge als Karten mit Entfernung je Person (die weiteste Anreise hervorgehoben) und die Rangliste. Die Beitrittsseite ist für Handys gedacht: keine Navigation zu lokalen Seiten, große Felder und eine breite Hauptschaltfläche, und ein Hinweis, welche Daten gespeichert werden.

## 4. Ausgeführte Prüfungen

| Prüfung | Ergebnis |
| --- | --- |
| `./mvnw test` vor Beginn | 123 Tests, 0 fehlgeschlagen, 3 übersprungen |
| `./mvnw test` am Ende (tatsächlich ausgeführt) | **181 Tests, 0 fehlgeschlagen, 0 Fehler, 3 übersprungen** (die per System-Property abgeschalteten Demotests `ProfileBrowserTests` und `ProfilePerformanceTests`) |
| `ProfileBrowserTests` mit `-Ddemo.browser=true` und `PLAYWRIGHT_MODULE` aus einer vorhandenen lokalen Playwright-Installation | 1 Test, bestanden (Speichern, Verwenden, Bearbeiten, Löschen) |
| `ProfilePerformanceTests` | nicht ausgeführt |
| HTTP-Prüfung der App auf Port 8081 (In-Memory-Datenbank, echte Open-Meteo-APIs) | Planung angelegt; „Potsdam“ (Name) und „04109“ (PLZ) beigetreten, „Neustadt“ führte zur Auswahl; Auswertung schlug Lutherstadt Wittenberg, Zerbst/Anhalt und Dessau vor (weiteste Anreise 66/82/84 km) mit Wetterrangliste. Ortsvergleich Potsdam, 10115, Leipzig, Rostock mit Rangliste und „Ort auswählen“-Links. Proxy-Header ergeben die Tunnel-Adresse im Link; `/` mit `X-Forwarded-For` → 403, lokal → 200. Ein Vergleichsaufruf lieferte einmal vorübergehend „Wetterdaten nicht verfügbar“, beim nächsten Aufruf nicht mehr. Seitdem wird der Fehlergrund protokolliert. |
| Browser (Playwright) auf 8081 | Host-Seite bei 1280 px; Beitrittsseite bei 360 px ohne horizontales Scrollen; Ortsvergleich; Vorlage „Picknick“ setzt per JavaScript Aktivität, Bezeichnung und Wünsche ohne Neuladen. |
| Tunnel | **nicht** gestartet (laut Auftrag). Dass cloudflared den öffentlichen Host und `X-Forwarded-Proto: https` weitergibt, ist eine Annahme; belegt ist das Verhalten mit den Headern durch Tests. |

Hinweis zum Ablauf: Port 8081 war zeitweise von einer Anwendung aus einem anderen Projektverzeichnis belegt. Diese wurde nicht angetastet; geprüft wurde, sobald der Port frei war. Beendet wurden nur eigene Instanzen, deren Prozess aus diesem Projekt stammte.

## 5. Lücken, Risiken, nächste Schritte

- **Tunnel nicht real erprobt.** Falls ein Tunnel den `Host`-Header auf `localhost` umschreibt und kein `X-Forwarded-Host` setzt, zeigt die Host-Seite den Hinweis „Dieser Link funktioniert nur auf diesem Rechner“. Der Fehler fällt also auf, ist aber nicht behoben. Nächster Schritt: einmal mit `cloudflared tunnel --url` prüfen.
- **Öffentlichkeit des Tunnels:** Wer die Tunnel-Adresse kennt, kann Planungen anlegen und mit dem Beitrittslink beitreten. Es gibt kein Ratenlimit und keinen CSRF-Schutz. Persönliche Seiten sind über den Tunnel gesperrt.
- **Abdeckung der Ortsdaten:** Vorschläge nur in DE und Nachbarländern, PLZ nur DE/AT/CH. Außerhalb erscheint die Meldung, dass kein größerer Ort gefunden wurde.
- **Luftlinie statt Fahrzeit;** Fairness rein geometrisch. Mit einem Routing-Dienst ließen sich Fahrzeiten vergleichen.
- **Rangliste ohne Tageslicht:** Lange Nachtfenster können vorne stehen. Ein Tageslichtfilter oder eine Gewichtung wäre ein sinnvoller nächster Schritt.
- **Mehrdeutige Ortsnamen:** Die Größenregel kann bei unbekannten kleinen Orten danebenliegen. Der erkannte Ort wird deshalb immer mit Bundesland angezeigt und ist mit „Name, Bundesland“ korrigierbar.
- **Teilnehmende können ihren Eintrag nicht selbst ändern** (ohne Konto); der Host kann Personen entfernen.
- Profile speichern weiterhin keinen Zeitraum (wie bisher).

## 6. URLs der neuen Seiten

| URL | Seite |
| --- | --- |
| `/compare` | Orte vergleichen (Formular und Rangliste; Parameter u. a. `place` mehrfach, `choice0`–`choice4`, `template`) |
| `/plans/new` | Gemeinsame Planung anlegen (Formular; `POST /plans` legt an) |
| `/plans/{id}/host/{hostKey}` | Verwaltungsseite des Hosts: Beitrittslink, QR-Code, Teilnehmende, Auswertung (`POST …/evaluate`, `POST …/participants/{pid}/delete`) |
| `/plans/{id}` | Beitrittsseite und Ergebnis für Teilnehmende (`POST /plans/{id}/join`) |

Erweiterte bestehende Seiten: `/` und `/profiles/{id}/edit` (eigene Aktivität, Vorlagen über `template=…`), `/profiles` (Anzeige der eigenen Aktivität).

## 7. Schrittfolge für vergleichbare Screenshots

In einer frisch gestarteten Anwendung (`./mvnw spring-boot:run`, Internet nötig) im Browser unter `http://localhost:8080`:

1. Oben „Gemeinsam planen“ öffnen (`/plans/new`).
2. „Dein Anzeigename“: `Anna`. Zeitraum: heute bis heute + 3 Tage. Unter „Vorlagen für eigene Aktivitäten“ auf **Grillen** klicken (setzt „Eigene Aktivität …“, Bezeichnung „Grillen“, Mild, schwacher Wind, trocken). Für sicher sichtbare Zeitfenster die Wünsche lockern: Temperatur **Egal**, Wind **Höchstens mäßiger Wind**, Niederschlag **Höchstens leichter Regen**. Mindestdauer `120`. „Planung anlegen“.
3. Die Verwaltungsseite zeigt Link und QR-Code (bei `localhost` mit Hinweis zum Tunnel). Auf „Selbst teilnehmen“ klicken (öffnet die Beitrittsseite `/plans/{id}`).
4. Name `Ben`, Startort `Potsdam` → „Beitreten“.
5. Zurück zur Beitrittsseite (gleicher Link), Name `Cem`, Startort `04109` → „Beitreten“.
6. Zurück zur Verwaltungsseite (Browser zurück bzw. Lesezeichen) und neu laden: Ben (Potsdam, Brandenburg) und Cem (Leipzig, Sachsen) stehen in der Liste. „Auswertung starten“.
7. Ergebnis: drei Vorschläge mit Entfernungen je Person (beim Test am 01.12.2026: Lutherstadt Wittenberg, Zerbst/Anhalt, Dessau) und die Wetterrangliste. Dieselbe Auswertung zeigt die Beitrittsseite `/plans/{id}`, für Handy-Screenshots bei 360 px Breite.

Ohne Browser lassen sich die Schritte 2–6 so ausführen (Bash, macOS-`date`; unter Linux `date -d '+3 days' +%F`):

```bash
B=http://localhost:8080
HOST=$(curl -s -o /dev/null -w '%{redirect_url}' --data-urlencode hostName=Anna \
  -d activity=CUSTOM --data-urlencode activityName=Grillen -d minDurationMinutes=120 \
  -d temperaturePreference=ANY -d windPreference=MODERATE -d precipitationPreference=LIGHT_RAIN \
  -d startDate=$(date +%F) -d endDate=$(date -v+3d +%F) $B/plans)
ID=$(echo "$HOST" | cut -d/ -f5)
curl -s -o /dev/null -d name=Ben --data-urlencode place=Potsdam $B/plans/$ID/join
curl -s -o /dev/null -d name=Cem -d place=04109 $B/plans/$ID/join
curl -s -o /dev/null -X POST "$HOST/evaluate"
echo "Host: $HOST"; echo "Beitritt: $B/plans/$ID"
```
