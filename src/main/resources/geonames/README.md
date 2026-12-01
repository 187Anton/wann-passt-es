# GeoNames-Städtekatalog

`cities.tsv.gz` basiert auf dem GeoNames-Datensatz `cities15000.zip` vom 1. Dezember 2026. GeoNames stellt die Daten unter CC BY 4.0 bereit. [Datensatz](https://download.geonames.org/export/dump/cities15000.zip) · [Datenbeschreibung](https://download.geonames.org/export/dump/readme.txt) · [Lizenz](https://creativecommons.org/licenses/by/4.0/)

Für den lokalen Katalog wurden nur bewohnte Orte der Klasse `P` mit mindestens 15.000 Einwohnern übernommen. Stadtteile (`PPLX`), verlassene Orte (`PPLQ`), zerstörte Orte (`PPLW`) und historische Orte (`PPLH`) sind ausgeschlossen. Die UTF-8-Datei enthält ohne Kopfzeile die GeoNames-Spalten 1, 2, 5, 6, 9, 15 und 18 (ID, Name, Breitengrad, Längengrad, Ländercode, Einwohnerzahl, Zeitzone). Der Katalog wird beim Anwendungsstart lokal geladen.
