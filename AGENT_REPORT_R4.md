# Abschlussbericht Runde 4

## 1. Akzeptanzkriterien

| Nr. | Status | Umsetzung und Nachweis |
| --- | --- | --- |
| A1 | Erfüllt | Ein eigener Aktivitätsname ist in der Einzelplanung, im Ortsvergleich und in der Gruppenplanung nutzbar. Er bleibt beim Ortswechsel erhalten und lässt sich im Suchprofil speichern, bearbeiten und wiederverwenden. Suche, Ortswechsel und Profilspeicherung wurden im Browser und mit MVC-Tests geprüft. |
| A2 | Erfüllt | Vorgegebene Aktivitäten und bestehende Profile behalten ihre bisherigen Werte. Die neue H2-Spalte ist optional. Die bestehenden Such-, Profil-, Migrations- und Fehlerseitentests sind grün. |
| B1 | Erfüllt | Der Ortsvergleich prüft zwei bis fünf Orte mit denselben Wetterwünschen und erstellt eine gemeinsame Rangliste aller passenden Zeitfenster. Open-Meteo erhält eine gebündelte Anfrage für alle Orte und sieben Vorhersagetage. Rangfolge und Abfrageformat sind getestet. |
| B2 | Erfüllt | Über einen Ort in der Rangliste oder über die Ortsauswahl gelangt man zum Tagesband mit Zeitfenstern und aufklappbaren Wetterdetails. Der Wechsel zwischen Ortsansichten wurde im Browser ohne JavaScript geprüft. |
| B3 | Erfüllt | Der Vergleich meldet ungültige Orts-IDs, doppelte Orte und eine Anzahl außerhalb von zwei bis fünf verständlich. Die MVC-Tests prüfen die Fehler vor der Wetterabfrage. Im Browser wurden Hinzufügen, Entfernen und ein doppelter Ort geprüft. |
| C1 | Erfüllt | Der Host legt die Planung mit Aktivität, Zeitraum, Anzeigename und Wetterwünschen an. Die Host-Ansicht zeigt den vollständigen Beitrittslink und einen lokal erzeugten QR-Code. |
| C2 | Erfüllt | Gäste treten ohne Konto mit Anzeigename und einem per Ortsname oder Postleitzahl ausgewählten Startort bei. Beide Wege wurden in separaten Browserkontexten bei 360 px geprüft. |
| C3 | Erfüllt | Der Host prüft die Teilnehmendenliste und startet ab zwei Beitritten die Auswertung. Ein bis drei Katalogorte erscheinen mit Luftlinienentfernungen pro Person und einer gemeinsamen Wetterrangliste. Host und Gäste sehen dasselbe Ergebnis. Die Beispielplanung Berlin–Leipzig wurde im Browser ausgewertet. |
| C4 | Erfüllt | Zufällige UUIDv4-ID, Host-Rechte über die Browsersitzung und Ablauf nach 24 Stunden. Gespeichert werden Anzeigenamen und ausgewählte Orte auf Ortsebene. Die Ablaufgrenze und das Verhalten bei wiederholtem Beitritt sind getestet. |
| D1 | Erfüllt | Der Link verwendet die Request-Adresse einschließlich weitergeleitetem Host, Schema, Port und Pfadpräfix. Der MVC-Test dekodiert den PNG-QR-Code und vergleicht seine Nutzlast mit dem sichtbaren Link für direkten und weitergeleiteten Zugriff. |
| D2 | Erfüllt | Die README beschreibt den Start einer temporären Instanz, den Quick Tunnel, die Einladung und den Ergebnisabruf. |
| T | Erfüllt | Getestet sind unter anderem Kandidatenwahl, Entfernung über die Datumsgrenze, Rangfolge, Anfragebündelung, Beitritt, Ablauf und Adressbildung. Die Maven-Suite ist grün. |

## 2. Entscheidungen und Annahmen

- **Aktivitätsname:** Das optionale Feld hat maximal 80 Zeichen. Ein ausgefülltes Feld bestimmt die Bezeichnung. Temperatur, Wind und Niederschlag folgen bei allen Aktivitäten den gewählten Kriterien. Alte Profilzeilen verwenden weiterhin dieselben gespeicherten Aktivitätswerte.
- **Rangfolge:** Ein längeres passendes Zeitfenster steht weiter oben. Bei gleicher Dauer entscheidet der frühere Beginn als absoluter Zeitpunkt und bei erneutem Gleichstand die Orts-ID. Die Zeitangaben werden in Ortszeit angezeigt. Für den Vergleich muss der gewählte Zeitraum an allen Orten im Vorhersagebereich liegen. Die Gruppenplanung wertet bei Bedarf die noch gemeinsame Teilmenge des zuvor geplanten Zeitraums aus. [Open-Meteo-Vorhersagedokumentation](https://open-meteo.com/en/docs)
- **Datenquelle:** Die Ortssuche verwendet Open-Meteo auf Basis von GeoNames. Treffpunkte kommen aus einem mitgelieferten, globalen GeoNames-Katalog mit 31.763 bewohnten Orten ab 15.000 Einwohnern. Somit kann die App die Treffpunktwahl ohne weitere API-Abfragen ausführen und landesübergreifend echte Städte vorschlagen. Herkunft, Filter und Spalten des Auszugs sind beim Katalog dokumentiert. [Open-Meteo-Ortssuche](https://open-meteo.com/en/docs/geocoding-api) · [GeoNames-Katalog im Projekt](src/main/resources/geonames/README.md)
- **Faire Anreise:** Für jede Stadt wird die Luftlinie zu allen Startorten über die Haversine-Formel berechnet. Zuerst zählt die kürzeste längste Einzelstrecke, danach die Summe der Strecken. Bei Gleichstand folgen Einwohnerzahl und Orts-ID. Der Suchbereich ist die Schnittmenge der Kreise um alle Startorte. Als gemeinsamer Radius gilt der größere Wert aus 60 Prozent der maximalen Distanz zwischen zwei Startorten und der besten längsten Strecke plus einem Puffer. Der Puffer beträgt 10 Prozent der maximalen Distanz, mindestens 10 und höchstens 35 km. So wird auch bei dünner Stadtabdeckung ein realer Ort berücksichtigt. Die Auswahl enthält bis zu drei Orte mit mindestens 12 km Abstand zueinander.
- **Lobby:** Es sind bis zu 100 aktive Planungen und 20 Teilnehmende je Planung möglich. Die Speicherung erfolgt im Arbeitsspeicher. Ein neuer Beitritt macht ein früheres Ergebnis ungültig, damit die nächste Auswertung alle Teilnehmenden berücksichtigt. Der Host kann über denselben Beitrittslink selbst teilnehmen.
- **QR-Code und API-Budget:** Die neue Abhängigkeit ZXing Core erzeugt den PNG-QR-Code lokal. Die zwei Open-Meteo-Clients teilen ein rollierendes Budget pro Prozess. Eine Wetterabfrage wird pro abgefragtem Ort gewichtet. Die lokalen Grenzen von 580 je Minute, 4.800 je Stunde und 9.600 je Tag liegen unter den veröffentlichten Grenzen für nichtkommerzielle Nutzung. [ZXing](https://github.com/zxing/zxing) · [Open-Meteo-Nutzungsbedingungen](https://open-meteo.com/en/terms)

## 3. Gestaltung

Die neuen Seiten verwenden die hellen Flächen, Systemschrift, Abstände und Fokusfarben von „Himmel & Schiefer“. Ranglisten führen Ortsname, Datum, Uhrzeit und Dauer zusammen. Die Ortsauswahl nutzt dieselben Tagesbänder und Wetterdetails wie die Einzelplanung. Am Handy steht der Beitritt in einer Spalte. Die Host-Ansicht bündelt Einladung und Teilnehmendenliste neben dem Ergebnis. Formulare, Beitritt und Ortsauswahl sind ohne JavaScript bedienbar.

## 4. Ausgeführte Prüfungen

- `./mvnw test` mit Java 21.0.13. Maven meldete 137 Tests, davon 134 bestanden, 0 fehlgeschlagen, 0 Fehler und 3 standardmäßig übersprungene Demo-Tests. Neue API-Antworten stammen aus Fixtures oder Mocks.
- Playwright mit Chromium gegen `http://127.0.0.1:8081`, simulierte Geocoding- und Wetterdaten, temporäre H2-Datenbank. Geprüft wurden Gruppenerstellung, Host-Ansicht, Einladungslink, geladenes QR-Bild, zwei Beitritte, Aktualisierung, Auswertung und Aufruf des Ergebnisses durch einen Gast. Die Beitritts- und Ergebnisansicht wurden bei 360 px geprüft, die Host-Ansicht bei 360 und 1280 px.
- Im gleichen Browserlauf wurden Ortsvergleich bei 360 und 1280 px, Tastatureingabe bei der Ortssuche, Auswahl und Entfernen von Orten, Duplikatmeldung, Rangliste und Umschalten des Tagesbands geprüft. Ein weiterer Ablauf deckte freie Aktivität, Ortswechsel, Profilspeicherung und Wiederverwendung ab.
- Die Screenshots wurden visuell auf Umbrüche, sichtbare Aktionen und die Ausrichtung der Bereiche geprüft. Die automatischen Breitenprüfungen meldeten bei den getesteten Ansichten keinen horizontalen Seitenüberlauf und keine Bedienelemente außerhalb des Viewports.

## 5. Bekannte Grenzen und nächste Schritte

- Planungen verfallen 24 Stunden nach Erstellung oder beim Neustart. Host-Rechte sind an die Sitzung gebunden. Host und Gäste laden die Ansicht bei Änderungen erneut.
- Luftlinien hängen von den Ortsmittelpunkten ab. Fahrzeiten und Verbindungen können die Reihenfolge in der Praxis verändern. Bei späterem Bedarf lassen sich Verkehrsmittel und Reisezeiten als eigene Kriterien ergänzen.
- Falls Open-Meteo ausfällt oder die gemeinsam verfügbare Vorhersage keine passenden Fenster liefert, zeigt die App einen Hinweis. Die externen Dienste wurden durch simulierte Antworten und die dokumentierten Schnittstellen geprüft. Die Tunneladresse wurde mit Proxy-Headern simuliert. Ein öffentlich erreichbarer Tunnel war für diese Prüfung nicht erforderlich.

## 6. Neue URLs

| Methode und Pfad | Zweck |
| --- | --- |
| `GET /compare` | Ortsvergleich mit Ortsauswahl und Wetterrangliste. Die Zeitansicht eines Orts ist über `#place-{id}` erreichbar. |
| `GET /groups` | Formular für eine neue Gruppenplanung. |
| `GET /groups/{id}/host` | Host-Ansicht mit Einladungslink, QR-Code, Teilnehmenden und Ergebnis. |
| `GET /groups/{id}/join` | Beitrittsseite und geteiltes Ergebnis. |
| `POST /groups` | Gruppenplanung anlegen. |
| `POST /groups/{id}/join` | Startort suchen oder Beitritt abschließen. |
| `POST /groups/{id}/evaluate` | Auswertung als Host starten. |

## 7. Schritte für vergleichbare Screenshots

1. Starte die Anwendung lokal gemäß README und öffne **Gruppenplanung** (`/groups`).
2. Lege als **Alex** die eigene Aktivität **Grillen** für morgen an. Setze Temperatur, Wind und Niederschlag jeweils auf **keine Vorgabe** und die Mindestdauer auf **60 Minuten**.
3. Öffne den Beitrittslink in einem privaten Browserfenster. Gib **Kim** und **Berlin** ein, suche den Ort und wähle **Berlin, Deutschland** aus.
4. Öffne den Link erneut und tritt als **Robin** mit **04109** bei. Wähle **Leipzig, Sachsen, Deutschland** aus.
5. Kehre zur Host-Ansicht zurück, wähle **Liste aktualisieren** und klicke **Treffpunkte auswerten**. Die Ansicht zeigt die Treffpunkte und die Wetterrangliste.
6. Lade den Beitrittslink im privaten Fenster neu. Für den Handy-Screenshot stelle die Ansichtsbreite auf 360 px. Uhrzeiten und Fensterlängen richten sich nach dem Vorhersagetag.
