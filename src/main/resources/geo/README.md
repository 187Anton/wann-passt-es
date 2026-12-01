# Ortsdaten

Beide Dateien stammen von [GeoNames](https://www.geonames.org/) und stehen unter
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Abgerufen am 01.12.2026.

| Datei | Quelle | Inhalt |
| --- | --- | --- |
| `cities.csv` | `cities15000.zip` aus https://download.geonames.org/export/dump/ | Orte ab 15.000 Einwohnern in Deutschland und den Nachbarländern (DE, AT, CH, LI, LU, BE, NL, DK, PL, CZ, FR), ohne Ortsteile (`PPLX`) und historische Orte. Spalten: GeoNames-ID, Name, Breite, Länge, Ländercode, Einwohner, Zeitzone. |
| `postal-codes.csv.gz` | `DE.zip`, `AT.zip`, `CH.zip` aus https://download.geonames.org/export/zip/ | Postleitzahlen mit Ortsname (in Österreich der Gemeindename), Bundesland/Kanton und Koordinaten auf drei Nachkommastellen, je Kombination aus PLZ und Ort einmal. Englische oder französische Regionsnamen der Quelle (z. B. „Saxony“, „Canton de Vaud“) wurden durch die deutschen ersetzt („Sachsen“, „Kanton Waadt“), passend zu den deutschen Namen der Open-Meteo-Ortssuche. Spalten: Ländercode, PLZ, Ort, Region, Breite, Länge. |

Die Vorschläge der gemeinsamen Planung werden aus `cities.csv` gewählt, Postleitzahlen der Teilnehmenden über `postal-codes.csv.gz` aufgelöst.
