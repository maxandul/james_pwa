# James Runner – Aufbau ab 0.3

## Gesicherte Abnahme vom 18.12.2026

Der Nutzer bestätigte auf dem Galaxy Tab S8 (Android 16, WebView 147.0.7727.55)
Version 0.2.2: Ausgang 1/0/0, fünf fehlende Packungen ergänzt, sämtliche Mengen
nach Neuladen verifiziert, echter Warenkorb korrekt (2/1/3). Wiederholung:
0 Klicks, derselbe korrekte Warenkorb. Der unveränderte Quellstand liegt auf
`archive/android-runner-0.2.2-verified`, Commit
`2c90c213d76f9cb1e4fb45b5bdb327a7a21b23f2`.
Die APK 0.2.2 und ihr dauerhaftes Zertifikat bleiben erhalten.

## Stufe 0.3: begrenzte, authentifizierte Aufträge

James nutzt weiterhin die bestehenden Einkaufsorte, Produkte, Shop-Angebote
und Einkaufsvorhaben. Nur exakt bestätigte Coop-Angebote sind zulässig.
Ein Vorhaben enthält die Gesamtzielmenge pro Shop-Packung, nicht die Anzahl
zusätzlicher Klicks. Der Runner ergänzt nur die Differenz zum bestehenden
Warenkorb. Ein höherer Ausgangsbestand führt zum Stopp, nie zur Reduktion.
Grenzen: 1–3 unterschiedliche Artikel, 1–3 Packungen je Artikel,
maximal 6 Packungen insgesamt; Packungsangabe als ganze Zahl mit g/kg/l/ml/cl.
Die vorhandene lokale Coop-Identitäts- und Mengenprüfung bleibt aktiv.

1. James: Mehr → James Runner → Gerätezugang erstellen. Adresse und einmal
   sichtbaren Gerätezugangscode auf dem Tablet in «James verbinden» eingeben.
2. James: ein Coop-Einkaufsvorhaben mit präzisen Produktzuordnungen erstellen,
   «Coop-Warenkorb mit James Runner vorbereiten», Zielmengen prüfen und
   ausdrücklich freigeben.
3. Tablet: James Runner öffnen, korrektes Coop-Konto sichtbar prüfen und
   «Auftrag abrufen» tippen. Die Zielmengen nochmals bestätigen.
4. Die native App nimmt den Auftrag einmalig an, liest den Ausgangsbestand
   aller Artikel und ergänzt nur fehlende Packungen. Jede Mutation wird vorab
   protokolliert und nach Neuladen verifiziert.
5. Das Ergebnis (Status, Anzahl Klickversuche, Code, bestätigte Zielmengen)
   geht an James zurück. Bei Verbindungsfehler kann nur der Ergebnisbericht,
   nicht der Auftrag, erneut gesendet werden. Der echte Warenkorb ist für die
   praktische Abnahme separat zu prüfen.

Kein Checkout, keine Bezahlung, keine Bestellbestätigung durch die App,
keine automatische Bestandsänderung, keine Ersatzartikel, keine
Warenkorb-Entfernung. Keine unbeaufsichtigte Hintergrundausführung.
Die separate Warenkorbseite wird noch nicht automatisch ausgelesen.
Keine Shop-Zugangsdaten, Cookies, HTML oder Screenshots an James.
Der lokale Test aus 0.2.2 bleibt verfügbar.

## API v1

Nur HTTPS, native Verbindung ohne Redirects. Ausschliesslich
`Authorization: Bearer <Gerätezugang>`, keine PWA-Cookies. Token wird
serverseitig als SHA-256-Digest und auf Android mittels Keystore/AES-GCM
gespeichert. Widerruf und Änderung des Benutzer-Auth-Standes sperren den
Zugang. Keine eingehenden Ports oder Browserbase-Abhängigkeit.

- GET `/api/runner/v1/device`: Verbindungsprüfung.
- GET `/api/runner/v1/next`: nur der gebundene, noch nicht angenommene Auftrag.
- POST `/api/runner/v1/jobs/{id}/claim`: einmalige Annahme, erneute Prüfung
  des eingefrorenen Produkt-Snapshots, Berechtigung und Ablaufzeit; kein Replay.
- POST `/api/runner/v1/jobs/{id}/result`: exakt validiertes Ergebnis, identische
  Wiederholung ist erlaubt. `verified` bedeutet nur Mengen auf Produktseiten,
  nicht unabhängige Warenkorbverifikation oder Bestellung.

Ein offener Auftrag pro Haushalt. Die 30-Minuten-Frist gilt für die Annahme.
Bei Abbruch, unbekanntem Ergebnis, widerrufenem Zugang nach der Annahme oder
verlorener Antwort muss der Eigentümer den tatsächlichen Warenkorb prüfen,
den Runner stoppen und den Auftrag in James manuell klären. Kein erneutes
Claiming. Der Runner selbst behält bis dahin einen lokalen Auftragsmarker.
Browserbase-Warenkorbaufträge und Runner-Aufträge sperren sich gegenseitig.

## Sichere Inbetriebnahme (noch nicht erfolgt)

Entwicklungsbranch `feat/android-runner-poc`, kein Merge oder Deployment
der laufenden James-App. Vor Live-Test: CI und Migration prüfen; dann mit
Freigabe eine passende Testumgebung bereitstellen, Web und Worker zusammen
auf den gleichen Schema-/Code-Stand bringen. Neue Migration
`5a0c137da102` ergänzt ausschliesslich zwei Runner-Tabellen.
Vorherige Datenbank sichern; kein automatischer Downgrade.
Standardmässig ist die Funktion deaktiviert. Für einen ausdrücklich
freigegebenen Haushalt werden gesetzt:

- `ANDROID_RUNNER_ENABLED=1`
- `ANDROID_RUNNER_HOUSEHOLD_ID=<numerische Haushalts-ID>`
- `PUBLIC_BASE_URL=https://<James-Host>` (bestehende Konfiguration)

Gerätezugangscode nie in Chat, Logs, URL, Repo oder Artefakte kopieren.
Nach CI zunächst einen kleinen dynamischen Auftrag mit realem Konto und
unabhängiger Warenkorbprüfung testen, danach ein neues Vorhaben mit
denselben Gesamtzielmengen (0 Klicks erwarten). Danach einen anderen
Artikel und einen kontrollierten Stopp/Rückmeldung testen. Erst danach
über grössere Einkaufsvorhaben und JayJay-Anbindung entscheiden.
