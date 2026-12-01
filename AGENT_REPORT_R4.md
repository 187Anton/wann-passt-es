# Abschlussbericht Runde 4

Auftrag: `TASK-R4.md` – freie Aktivitäten, Vergleich mehrerer Orte, gemeinsame Planung (Lobby) und Erreichbarkeit über Tunnel. Arbeitsbranch: `agent/hermes-deepseek-r4`.

## 1. Umgesetzte Punkte und Akzeptanzkriterien

| Nr. | Kriterium | Status | Umsetzung |
| --- | --- | --- | --- |
| A1 | Freie Aktivität anlegen, für eine Suche verwenden, in einem Suchprofil speichern | erfüllt | `Activity.CUSTOM` plus `customActivityName` (1–60 Zeichen nach Trimmen). Der Name wird auf der Planungsseite, in der Ortssuche, im Profilformular und in der Profilliste mitgeführt. Wetteranforderungen kommen aus den vorhandenen Wünschen zu Temperatur, Wind und Niederschlag. |
| A2 | Vorgegebene Aktivitäten und bestehende Suchprofile unverändert | erfüllt | Die vier bisherigen Aktivitäten bleiben unverändert. Die neue Spalte `custom_activity_name` ist nullable und wird per `ddl-auto=update` ergänzt; ältere Profile funktionieren weiter. Die bestehende Testsuite bleibt grün. |
| B1 | Suche mit 2 bis 5 Orten liefert eine gemeinsame Rangliste aus Ort und Zeitfenster | erfüllt | Neue Seite `/compare`: Orte per Suche hinzufügen/entfernen, Rangliste mit bestem Zeitfenster, Anzahl und Gesamtdauer. Sortierung nach längstem Fenster, dann Gesamtdauer, dann Ort. |
| B2 | Aus dem Ergebnis einen Ort auswählen | erfüllt | Jede Ranglistenzeile verlinkt auf `/compare?...&selected=<id>`; darunter erscheint das vollständige Tagesband des Orts (gemeinsames Fragment mit der Planungsseite). |
| B3 | Ungültige, doppelte oder zu viele Orte führen zu verständlicher Meldung | erfüllt | 400 mit deutscher Meldung bei weniger als zwei Orten, mehr als fünf Orten, doppelten IDs, nicht numerischen oder nicht positiven IDs. Es wird keine Wetterabfrage ausgeführt. |
| C1 | Planung anlegen, Beitrittslink und QR-Code anzeigen | erfüllt | `/lobby` (Formular) und `/lobby/{token}` (Host-Ansicht) mit absolutem Beitrittslink, lokal erzeugtem QR-Code (`/lobby/{token}/qr.png`), Gültigkeitsdatum und Teilnehmerliste. |
| C2 | Beitritt per Link ohne Konto, nur Name und Ort, am Handy bedienbar | erfüllt | `/join/{token}`: Name und Startort (Ortsname oder Postleitzahl). Kein Konto, keine Adresse. Bei 360 px Breite geprüft: kein horizontaler Überlauf, Formularfelder und Hauptbutton 296 px breit. |
| C3 | Ab zwei Teilnehmenden 1 bis 3 reale Orte mit Wetterrangliste und Entfernungen | erfüllt | `MeetingPointFinder` wählt bis zu drei Orte aus der gebündelten Ortsdatei (mindestens 20.000 Einwohner, mindestens 20 km Abstand zueinander). `PlanningEvaluationService` vergleicht dort das Wetter und zeigt je Vorschlag die Luftlinie jedes Teilnehmenden. Ergebnis ist auch über den Beitrittslink sichtbar. |
| C4 | Bezeichner nicht erratbar, Planungen verfallen, Startorte nur auf Ortsebene | erfüllt | 16 Byte aus `SecureRandom`, URL-sicheres Base64 ohne Padding (22 Zeichen). Gültigkeit sieben Tage; abgelaufene Planungen liefern Status 410 und werden stündlich gelöscht. Gespeichert werden nur Anzeigename, Ortname, Koordinaten und optional die GeoNames-ID, keine Adresse. |
| D1 | Link und QR folgen der aufgerufenen Adresse, auch mit `X-Forwarded-*`; durch Test belegt | erfüllt | `PublicUrlResolver` wertet `Forwarded` (Vorrang) und `X-Forwarded-Proto/-Host/-Port` aus, sonst Scheme/Host/Port der Anfrage. Tests in `PublicUrlResolverTests` und `LobbyWebMvcTests`; zusätzlich live per `curl` mit gesetzten Headern geprüft. |
| D2 | README beschreibt den Ablauf mit Tunnel | erfüllt | Neuer README-Abschnitt „Gemeinsame Planung mit Tunnel“ inklusive `cloudflared tunnel --url http://localhost:8081`, Hinweis auf die Tunnel-Adresse und Datenschutz-/Sicherheitshinweise. |
| T | Neue Logik getestet, `./mvnw test` grün | erfüllt | 183 Tests, 0 Fehler, 0 Fehlschläge, 3 übersprungen (deaktivierte Demo-Tests). Neue Tests für Kandidatenwahl, Rangliste, Beitritt, Adressbildung, QR-Rundlauf, Token, Ablauf, Postleitzahlen und JPA-Persistenz. |

## 2. Entscheidungen und Annahmen

- **Freie Aktivität als fünfter Aktivitätswert.** `Activity.CUSTOM` nutzt die bestehende Enum-Spalte; der freie Name liegt in einer neuen nullable Spalte. Dadurch bleiben alte Profile ohne Datenmigration gültig und die vorhandenen Wetterwünsche gelten unverändert. Freie Namen werden auf 1–60 Zeichen geprüft, nicht gekürzt.
- **Rangliste: Wetter zuerst, Fairness als Gleichstand-Entscheidung.** In `/compare` zählt das längste passende Fenster, dann die Gesamtdauer, dann der Name. Bei der Lobby-Auswertung kommt bei gleichem Wetter die kleinere maximale Entfernung vor dem Namen, damit bei Gleichstand nicht der alphabetisch erste, weiter entfernte Ort gewinnt.
- **„Fair“ = Minimax.** Vorgeschlagen wird der Ort, der den weitesten Einzelweg eines Teilnehmenden minimiert; bei Gleichstand entscheidet die kleinere Gesamtdistanz. Das ist bewusst nicht die Summe aller Wege, weil sonst ein Ort nahe einer großen Gruppe deutlich benachteiligte Einzelpersonen erzeugen könnte. Entfernungen sind Luftlinien (Haversine), keine Fahrstrecken.
- **Ortsdaten für Vorschläge: gebündelte Datei.** `src/main/resources/places/larger-places.tsv` enthält 228 reale Orte in Deutschland, Österreich und der Schweiz mit mindestens 20.000 Einwohnern, Koordinaten, Einwohnerzahl und Zeitzone. Die Datei wurde einmalig aus GeoNames-Daten über die Open-Meteo-Geocoding-API erzeugt (Stand 01.12.2026) und wird zur Laufzeit nur gelesen. Vorteile: deterministisch, testbar, kein zusätzlicher Live-Dienst, keine Rate-Limits. Kandidaten liegen innerhalb eines Radius um den Schwerpunkt der Startorte (`max(120 km, 0,6 × größter Teilnehmerabstand)`); außerhalb der Abdeckung wird ersatzweise der nächstgelegene enthaltene Ort vorgeschlagen.
- **„Zwischen den Orten“ über den Schwerpunkt plus Minimax.** Der Schwerpunkt definiert die Region, die Minimax-Bewertung zieht den Vorschlag zum fairen Mittelpunkt. So entstehen keine willkürlichen Koordinaten im Wald, sondern nur Orte aus der Datei.
- **Gebündelte Wetterabfragen.** Open-Meteo erlaubt mehrere Koordinaten pro Anfrage. `WeatherClient.fetchForecasts` sendet alle Orte einer Zeitzone in einem Aufruf (Komma-Listen für `latitude`/`longitude`, `timeformat=unixtime`). Bei mehreren Zeitzonen gibt es einen Aufruf je Zeitzone. Das reduziert die Anfragen von bis zu 5 auf meist 1.
- **Postleitzahlen über zippopotam.us.** Die Open-Meteo-Ortssuche löst deutsche Postleitzahlen unzuverlässig auf (z. B. `10115` → New York). Deshalb fragt `PostalCodeClient` für fünfstellige (DE) bzw. vierstellige (AT/CH) Eingaben zippopotam.us ab (kostenlos, ohne Schlüssel, mit eigenem User-Agent, Erfolge im Speicher gecacht). Numerische Eingaben werden bewusst nicht als Ortsname nachgesucht, damit keine falschen Orte in anderen Ländern entstehen.
- **QR-Code mit ZXing.** Neue Abhängigkeit `com.google.zxing:core:3.5.3` (reines Java, keine Transitivabhängigkeiten, kein Webdienst). Ein eigener QR-Encoder inklusive Reed-Solomon wäre deutlich fehleranfälliger; ZXing erzeugt den Code lokal, und ein Test decodiert das PNG wieder zum Beitrittslink. Die Abhängigkeit ist die einzige neue in `pom.xml`.
- **Adressbildung ohne globale Proxy-Konfiguration.** `PublicUrlResolver` liest die Header selbst, statt `server.forward-headers-strategy` global zu setzen. Das hält das Verhalten explizit, testbar und unabhängig von der Servlet-Konfiguration. Ungültige Host-Werte (Leerzeichen, Pfade, Steuerzeichen) werden ignoriert und durch die Anfrageadresse ersetzt.
- **Ablauf und Aufräumen.** Planungen sind sieben Tage gültig. Der Zugriff prüft den Ablauf (410), zusätzlich löscht ein stündlicher Job abgelaufene Planungen samt Teilnehmenden. Maximal 20 Teilnehmende pro Planung als einfache Missbrauchsgrenze.
- **Auswertung ohne Zwischenspeicher.** Host- und Beitrittsseite berechnen die Vorschläge bei Bedarf neu. Das ist einfach und immer aktuell, kostet aber pro Aufruf einen gebündelten Wetteraufruf; als bekannte Grenze dokumentiert.
- **Gemeinsames Zeitband-Fragment.** Die Ergebnisdarstellung der Planungsseite wurde nach `templates/fragments/timeline.html` ausgelagert und von Planung und Ortsvergleich genutzt. Das Markup blieb unverändert, die bestehenden Tests laufen weiter.
- **Startorte nur auf Ortsebene.** Gespeichert werden Anzeigename, aufgelöster Ortname, Koordinaten und optional die GeoNames-ID. Postleitzahlen und Adressen werden nicht gespeichert.

## 3. Gestaltungskonzept des Frontends

Die neuen Seiten bleiben im Designsystem „Himmel & Schiefer“: helle Flächen, ein Blauton, Systemschriften, Akzentfarbe nur für Hauptaktion, Fokus, Auswahl und Zeitfenster. Der Ortsvergleich nutzt bewusst das bekannte Zwei-Spalten-Raster der Planung (Suche links, Rangliste rechts; auf schmalen Bildschirmen zuerst Ergebnis, dann Formular), damit die Bedienung vertraut bleibt. Die Lobby-Seiten sind einspaltige, ruhige Karten: Beitritt mit klar abgesetztem Link und QR-Code, Teilnehmerliste mit zurückhaltenden Zeilen, Auswertung als Rangliste mit Entfernungszeilen. Die Beitrittsseite ist mobil-first aufgebaut, mit großen Eingabefeldern, klaren Hinweisen zu Name/Postleitzahl und ohne dekorative Ablenkung; der QR-Code bleibt auch bei 360 px Breite vollständig sichtbar.

## 4. Ausgeführte Prüfungen

- `./mvnw test`: **183 Tests, 0 Fehlschläge, 0 Fehler, 3 übersprungen** (die standardmäßig deaktivierten Demo-Tests `ProfileBrowserTests` mit 1 und `ProfilePerformanceTests` mit 2 Tests). Ergebnis: `BUILD SUCCESS`.
- Neue automatisierte Tests: `CompareWebMvcTests`, `WeatherClientTests` (gebündelte Abfrage), `MeetingPointFinderTests`, `PlanningEvaluationServiceTests`, `PlanningJpaTests`, `LobbyWebMvcTests`, `LobbyHttpTests`, `PostalCodeClientTests`, `StartLocationServiceTests`, `PublicUrlResolverTests`, `QrCodeServiceTests`, `PlanningTokensTests`, Ergänzungen in `MainpageWebMvcTests` und `SearchProfileControllerTests`.
- Manueller Lauf der Anwendung auf **Port 8081** mit In-Memory-H2:
  - Planung mit freier Aktivität „Grillen“ über die Oberfläche gespeichert, in der Profilliste als „Grillen“ angezeigt und über „Profil verwenden“ als „Grillen in Berlin“ geöffnet (Playwright).
  - `/compare` mit Berlin und Potsdam gegen die Live-APIs: Rangliste, „Bestes Zeitfenster“ und ausgewähltes Tagesband für Berlin funktionierten.
  - Lobby über das Formular angelegt; Beitrittslink `http://localhost:8081/join/<22 Zeichen>` und QR-Code (260 px, Anzeige 200 px) sichtbar.
  - Zwei Teilnehmende über das Formular (Potsdam per Ortsname, Berlin per Postleitzahl `10115`), Auswertung gestartet; Host- und Beitrittsseite zeigten dieselben drei Vorschläge mit Entfernungen je Person.
  - Playwright bei 360 px Breite: kein horizontaler Überlauf auf Host-, Beitritts-, Lobby- und Vergleichsseite; Teilnehmerformular und Hauptbutton 296 px breit.
  - `curl` mit `X-Forwarded-Proto: https`, `X-Forwarded-Host: meet.example.org` ergab `https://meet.example.org/join/...`; mit `Forwarded: proto=https;host=tunnel.example.net:8443` ergab `https://tunnel.example.net:8443/join/...`.
  - Browser-Konsole ohne Fehler. Der Kopieren-Button setzt den Link in die Zwischenablage und zeigt „Kopiert“.
- Bewusst nicht geprüft: echter Scan des QR-Codes mit einer Handykamera. Ersatzweise decodiert `QrCodeServiceTests` das erzeugte PNG wieder zum exakten Link.

## 5. Bekannte Lücken, Risiken und Vorschläge für nächste Schritte

- Vorschlagsorte sind auf Deutschland, Österreich und die Schweiz beschränkt (gebündelte Datei). Für andere Länder wird ersatzweise der nächstgelegene enthaltene Ort vorgeschlagen; das ist dokumentiert, aber nicht ideal.
- Fairness basiert auf Luftlinie, nicht auf Reisezeit oder Verkehrsmittel. Ein späterer Schritt könnte Routing (z. B. ÖPNV/Fahrrad) ergänzen.
- Postleitzahlen hängen für DE/AT/CH von zippopotam.us ab. Bei Ausfall erscheint ein Hinweis; Ortsnamen funktionieren weiter.
- Die Auswertung wird pro Aufruf neu berechnet. Bei häufigen Aufrufen entstehen wiederholte Wetteranfragen; ein kurzer Cache (z. B. 5 Minuten) wäre eine sinnvolle Erweiterung.
- Keine Konten, keine CSRF-Absicherung, jeder mit dem Link kann beitreten; Namen werden nicht geprüft. Das entspricht der lokalen Ausrichtung, ist aber vor einer öffentlichen Bereitstellung zu adressieren.
- Teilnehmende können ihren Beitritt nicht bearbeiten oder zurückziehen, weil keine Identität gespeichert wird.
- Der QR-Code wird lokal erzeugt, aber nicht signiert; der Link selbst ist das Geheimnis. Wer ihn kennt, kann beitreten.
- `weatherCode` bleibt ungenutzt; die Bewertung ist weiterhin eine stündliche Näherung ohne Wettergarantie.

## 6. URLs der neuen Seiten

| Methode | URL | Zweck |
| --- | --- | --- |
| GET | `/compare` | Orte vergleichen (Parameter: `locationIds`, `query`, `selected`, Zeitraum, Aktivität, Wünsche) |
| GET | `/lobby` | Formular für eine neue gemeinsame Planung |
| POST | `/lobby` | Planung anlegen, Weiterleitung auf die Host-Ansicht |
| GET | `/lobby/{token}` | Host-Ansicht mit Beitrittslink, QR-Code, Teilnehmenden und Auswertung |
| GET | `/lobby/{token}/qr.png` | QR-Code des Beitrittslinks als PNG |
| POST | `/lobby/{token}/evaluate` | Auswertung starten (ab zwei Startorten) |
| GET | `/join/{token}` | Beitrittsseite mit Formular, Teilnehmenden und ggf. Ergebnis |
| POST | `/join/{token}` | Beitritt mit Name und Startort |

Bestehende Seiten bleiben: `/`, `/locations`, `/profiles`, `/profiles/{id}/edit`, `/profiles/delete`.

## 7. Schrittfolge für vergleichbare Screenshots

1. Frischen Zustand starten (In-Memory-Datenbank, Port 8081):
   `./mvnw spring-boot:run -Dspring-boot.run.arguments="--server.port=8081 --spring.datasource.url=jdbc:h2:mem:demo;DB_CLOSE_ON_EXIT=FALSE"`
2. `http://localhost:8081/lobby` öffnen.
3. Name der Planung: „Grillabend im Park“; Aktivität: „Eigene Aktivität“ → „Grillen“; Zeitraum: heute bis heute + 2 Tage (Vorbelegung heute); Mindestdauer 90; bei Temperatur, Wind und Niederschlag jeweils „Egal“ wählen (für zuverlässige Treffer); „Planung anlegen“.
4. Host-Ansicht: Screenshot mit Beitrittslink, QR-Code und „Noch niemand beigetreten“.
5. Beitrittslink in einem zweiten Fenster/Inkognito-Tab öffnen; Name „Anna“, Startort „Potsdam“; „Beitreten“. Danach erneut öffnen (oder Formular erneut nutzen): Name „Ben“, Startort `10115`; „Beitreten“. Screenshot der Beitrittsseite bei 360 px Breite.
6. Zur Host-Ansicht zurückkehren; „Auswertung starten“ klicken. Screenshot der Auswertung mit drei Vorschlägen und den Luftlinien.
7. Beitrittslink erneut öffnen: Das Ergebnis ist ohne Konto sichtbar. Screenshot.
8. Für den Ortsvergleich `http://localhost:8081/compare` öffnen, Berlin und Potsdam per Suche hinzufügen, Zeitraum und „Egal“-Wünsche wie oben, „Orte vergleichen“, dann „Zeitfenster ansehen“ bei einem Ort. Screenshot der Rangliste und des ausgewählten Tagesbands.
