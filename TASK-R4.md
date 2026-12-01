# Auftrag Runde 4: Orte, freie Aktivitäten und gemeinsame Planung

## Ziel

Bisher beantwortet die App die Frage „Wann passt es?“ für eine vorgegebene Aktivität an einem Ort. Nach dieser Runde soll sie auch „Wo passt es?“ beantworten: für frei benannte Aktivitäten, über mehrere Orte hinweg und für Gruppen, deren Mitglieder an verschiedenen Orten wohnen.

## Ausgangslage

Du arbeitest auf dem aktuellen Stand von `main`. Alle bestehenden Funktionen bleiben erhalten und funktionieren weiter: vorgegebene Aktivitäten, Suchprofile, mehrtägige Suche, Ortssuche und Fehlerseiten. Neue Seiten folgen dem Design-System in `.interface-design/system.md`.

## Teil A: Freie Aktivität

- Neben den vorgegebenen Aktivitäten kann der Nutzer eine eigene Aktivität mit frei gewähltem Namen verwenden, zum Beispiel „Essen gehen“ oder „Grillen“.
- Die Wetteranforderungen einer freien Aktivität werden über die Kriterien festgelegt, die die App schon kennt (Temperatur, Wind, Niederschlag). Wie die Auswahl aussieht, entscheidest du, zum Beispiel über Vorlagen, Voreinstellungen oder freie Einstellung.
- Freie Aktivitäten lassen sich überall dort verwenden, wo vorgegebene Aktivitäten verwendet werden, auch in gespeicherten Suchprofilen.

## Teil B: Mehrere Orte vergleichen

- Für eine Suche lassen sich 2 bis 5 Orte angeben.
- Das Ergebnis ist eine gemeinsame Rangliste aus Ort und Zeitfenster, sodass erkennbar ist, wo und wann es am besten passt.
- Aus dem Ergebnis lässt sich ein Ort auswählen. Danach zeigt die App die Zeitfenster für diesen Ort.
- Wetterdaten werden möglichst gebündelt abgerufen statt einzeln pro Ort und Tag, soweit die Wetter-API das erlaubt.

## Teil C: Gemeinsame Planung (Lobby)

- Ein Host legt eine Planung an. Dazu gehören eine Aktivität (vorgegeben oder frei), ein Zeitraum und ein Anzeigename.
- Die App zeigt dem Host einen Beitrittslink und einen QR-Code, der diesen Link enthält.
- Teilnehmende öffnen den Link, typischerweise am Handy, geben Namen und Startort ein und treten bei. Als Startort reicht ein Ortsname oder eine Postleitzahl, eine genaue Adresse wird nicht abgefragt. Benutzerkonten gibt es nicht.
- Der Host sieht, wer beigetreten ist. Eine automatische Aktualisierung der Teilnehmerliste ist optional.
- Sobald mindestens zwei Startorte vorliegen, kann der Host die Auswertung starten:
  1. Die App bestimmt einen Bereich zwischen den Startorten der Teilnehmenden.
  2. Dort schlägt sie 1 bis 3 tatsächlich existierende, größere Orte vor, also keinen beliebigen Koordinatenpunkt im Wald oder auf einem Feld.
  3. Das Wetter an den Vorschlägen wird wie in Teil B verglichen.
  4. Zu jedem Vorschlag ist die Luftlinienentfernung jedes Teilnehmers sichtbar.
- Wie „zwischen“ und „fair“ genau berechnet werden (zum Beispiel Gesamtstrecke minimieren oder längste Einzelstrecke minimieren) und woher die Ortsdaten kommen, entscheidest du. Begründe beides im Bericht.
- Das Ergebnis der Auswertung ist auch über den Beitrittslink einsehbar.
- Startorte werden nur auf Ortsebene gespeichert. Planungen haben einen nicht erratbaren Bezeichner und verfallen nach einer angemessenen Zeit.

## Teil D: Erreichbarkeit von anderen Geräten

- Die App läuft lokal auf dem Rechner des Hosts. Andere Geräte erreichen sie über einen Tunnel, geplant ist `cloudflared tunnel --url http://localhost:<port>`.
- Beitrittslink und QR-Code enthalten die Adresse, über die der Host die Seite aufgerufen hat. Das gilt auch hinter einem Tunnel, der `X-Forwarded-*`-Header setzt. Es gibt keine fest eingetragene Adresse.
- Die Beitrittsseite ist auf Handybildschirmen ab 360 px Breite gut bedienbar.
- Die README bekommt einen kurzen Abschnitt, wie man eine gemeinsame Planung mit Tunnel startet.
- Starte selbst keinen Tunnel und mache die Anwendung nicht öffentlich erreichbar.

## Rahmenbedingungen

- Keine API-Schlüssel und keine kostenpflichtigen Dienste. Die Nutzungsbedingungen verwendeter freier Dienste werden eingehalten (zum Beispiel User-Agent und Ratenlimit).
- Der QR-Code wird ohne externen Webdienst erzeugt. Der Beitrittslink darf die App nicht verlassen.
- Tests rufen wie bisher keine Live-APIs auf.
- Bestehende Tests bleiben grün.

## Akzeptanzkriterien

| Nr. | Kriterium |
| --- | --- |
| A1 | Eine freie Aktivität lässt sich anlegen, für eine Suche verwenden und in einem Suchprofil speichern. |
| A2 | Vorgegebene Aktivitäten und bestehende Suchprofile funktionieren unverändert. |
| B1 | Eine Suche mit 2 bis 5 Orten liefert eine gemeinsame Rangliste aus Ort und Zeitfenster. |
| B2 | Aus dem Ergebnis lässt sich ein Ort auswählen. |
| B3 | Ungültige, doppelte oder zu viele Orte führen zu einer verständlichen Meldung. |
| C1 | Eine Planung lässt sich anlegen und zeigt Beitrittslink und QR-Code. |
| C2 | Der Beitritt per Link funktioniert ohne Konto, nur mit Name und Ort, und ist am Handy bedienbar. |
| C3 | Ab zwei Teilnehmenden liefert die Auswertung 1 bis 3 reale Orte mit Wetterrangliste und Entfernungen pro Teilnehmer. |
| C4 | Bezeichner sind nicht erratbar, Planungen verfallen, Startorte werden nur auf Ortsebene gespeichert. |
| D1 | Link und QR-Code folgen der aufgerufenen Adresse, auch mit `X-Forwarded-*`-Headern. Das ist durch einen Test belegt. |
| D2 | Die README beschreibt den Ablauf mit Tunnel. |
| T | Neue Logik ist getestet (mindestens Kandidatenwahl, Rangliste über mehrere Orte, Beitritt, Adressbildung hinter Proxy). `./mvnw test` ist grün. |

## Abschlussbericht

Lege `AGENT_REPORT_R4.md` an, gegliedert wie in `AGENTS.md` beschrieben. Ergänze zwei Punkte:

6. Die URLs aller neuen Seiten.
7. Eine kurze Schrittfolge, mit der man in einer frisch gestarteten Anwendung eine Planung mit zwei Teilnehmenden und ausgewerteten Vorschlägen herstellt. Sie wird für vergleichbare Screenshots gebraucht.
