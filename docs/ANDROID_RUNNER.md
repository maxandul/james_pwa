# James Runner – Aufbau ab 0.3

## Gesicherte Abnahme vom 18.12.2026

Der Nutzer bestätigte auf dem Galaxy Tab S8 (Android 16, WebView 147.0.7727.55)
Version 0.2.2: Ausgang 1/0/0, fünf fehlende Packungen ergänzt, sämtliche Mengen
nach Neuladen verifiziert, echter Warenkorb korrekt (2/1/3). Wiederholung:
0 Klicks, derselbe korrekte Warenkorb. Der unveränderte Quellstand liegt auf
`archive/android-runner-0.2.2-verified`, Commit
`2c90c213d76f9cb1e4fb45b5bdb327a7a21b23f2`.
Die APK 0.2.2 und ihr dauerhaftes Zertifikat bleiben erhalten.

## Gesicherte End-to-End-Abnahme Version 0.3.2 vom 18.12.2026

**Abgenommener Stand:** `archive/android-runner-0.3.2-verified`, exakter
CI-Build-Commit `2421585ca408c5fbb320bae19d8219f77a34a30d`.
Permanentes Signaturzertifikat wie 0.2.x/0.3.x. Die geprüfte APK
`JamesRunner-0.3.2.apk` wurde im James-pwa-Ordner der persönlichen
Dateibibliothek gesichert (SHA-256
`670cfa581358f7c140a966c8a3d60e6f591a45540ddc7d67c9cf54b62cbbe10c`).
GitHub Actions: Run 50364078876; API-, DOM-, Java-, Build- und Signaturprüfungen bestanden.

**Praxistest auf dem Galaxy Tab S8 SM-X700:** Android 16, System WebView
147.0.7727.55. James über Railway-Testumgebung, API-Stand
`51058f8c636b3a880cd80c698cf661aebd613459` auf `feat/cooking`.
0.3.2 ist ausschliesslich ein Android-Update.

| Test | Beobachtung |
|---|---|
| Nur lesen | SKU 3032108, Menge 2 erkannt, 0 Klicks |
| Lokaler Dreiproduktetest | Baseline und Schlusskontrolle jeweils 2/1/3, 0 Klicks |
| Dynamischer Auftrag, Ziel unter Bestand | Bei SKU 3032108 Ausgang 2, Ziel 1: ABOVE_TARGET, 0 Klicks, Ergebnis angenommen |
| Dynamischer Auftrag, fehlende Packung | SKU 3032108, Ausgang 2, Ziel 3: genau 1 Klick; Menge 3 mindestens 8 Sekunden stabil, nach Neuladen und Schlusskontrolle bestätigt; Ergebnis von James angenommen |
| Unabhängige Abnahme | Nutzer bestätigte tatsächlich 3 Packungen des Zielartikels im Coop-Warenkorb und erfolgreichen Status in James |

Der vollständige dynamische Auftrag dauerte rund 41 Sekunden. Die
Produktbereichserkennung berücksichtigt die am Tablet nachgewiesene
CSS-Konstellation `display:contents`, ohne die übrigen Identitäts- und
Kontrollprüfungen zu lockern. Die separate Warenkorbseite wird noch nicht
automatisch gelesen; die unabhängige Abnahme erfolgte durch den Nutzer.
Ein früherer intermittierender Coop-Fehlerseitenbefund ist nicht als
dauerhaft behoben nachgewiesen. Kein Checkout oder Bestellabschluss.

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

## Sichere Inbetriebnahme (Testumgebung bereit)

Der API-Stand 0.3.0 wurde nach erfolgreicher CI und Migration am 18.12.2026 in
`feat/cooking` integriert und in der Railway-Testumgebung für den freigegebenen
Haushalt aktiviert. Web und Worker wurden geprüft. Die Migration
`5a0c137da102` ergänzt ausschliesslich zwei Runner-Tabellen. Der Eigentümer
verzichtete für diesen Test ausdrücklich auf ein weiteres Backup, da noch
keine relevanten Daten erfasst waren. Vor späteren produktiven Migrationen
mit echten Daten: Datenbank sichern, kein automatischer Downgrade.
Die Android-Korrekturen 0.3.1/0.3.2 bleiben auf `feat/android-runner-poc`;
dafür war kein erneutes Server-Deployment erforderlich.
Standardmässig ist die Funktion deaktiviert. Für einen ausdrücklich
freigegebenen Haushalt werden gesetzt:

- `ANDROID_RUNNER_ENABLED=1`
- `ANDROID_RUNNER_HOUSEHOLD_ID=<numerische Haushalts-ID>`
- `PUBLIC_BASE_URL=https://<James-Host>` (bestehende Konfiguration)

Gerätezugangscode nie in Chat, Logs, URL, Repo oder Artefakte kopieren.
Der kleine dynamische Auftrag sowie der kontrollierte Stopp sind abgenommen
(siehe Test oben). Weitere Akzeptanztests vor Alltagseinsatz: neuer
dynamischer Auftrag mit unverändertem Ziel (0 Klicks), neuer Artikel mit
Ausgang 0, dynamischer Auftrag mit mehreren unterschiedlichen Artikeln.
Danach Vorschlag für 0.4: unabhängige Warenkorbseitenprüfung, klare
Gesamtzielmengen und Behandlung bereits vorhandener Warenkorbinhalte,
erweiterte kontrollierte Mengen- und Artikelgrenzen, robuste Abbruch- und
Wiederanlauflogik, schlankerer Übergang von der PWA zum Runner.
Erst danach grössere reale Aufträge und JayJay-Anbindung.
Kein automatischer Bestellabschluss als Teil dieser Abnahme.

## Stufe 0.4.0 (Entwicklungsstand, Tablet-Abnahme ausstehend)

- Runner-Aufträge bis 12 unterschiedliche Artikel, 8 Packungen je Artikel,
  30 Packungen gesamt. Der bestehende Browserbase-Pilot behält seine
  bisherigen Grenzen. Keine Schemaänderung. Kleine API-v1-Aufträge bleiben
  kompatibel; grössere Aufträge werden nur bei der Fähigkeitskennung
  `X-James-Runner-Capability: expanded-cart-v1` ausgeliefert und angenommen.
  Sie ist eine Versionskennung, keine neue Autorisierung; der bestehende
  Gerätezugang und Haushalts-/Auftragsprüfungen bleiben unverändert.
- Die Gesamtzielmenge wird als solche angezeigt; vorhandene Packungen
  zählen mit. Überbestand stoppt vor der ersten Mutation. Nach dem Lesen
  aller Ausgangsmengen wird die fehlende Gesamtpackungszahl protokolliert.
- Redundantes Neuladen vor dem unmittelbar folgenden Klick derselben SKU
  entfällt, wenn die vorangegangene Mutation bereits nach frischem Neuladen
  stabil bestätigt ist. Der unmittelbar danach ausgeführte Klick-Guard
  prüft wieder exakte Identität, Menge und Bedienelement. Kein Replay.
- Ein lesender Timeout kann pro Phase genau einmal neu geladen werden
  (nach Mutation nur die Leseprüfung, nie den Klick). Anzeige bleibt
  bei aktivem Lauf eingeschaltet, App-Wechsel stoppt weiterhin.
- Separate, rein lesende Warenkorbseitenprüfung: Nach verifizierten
  Produktseiten wird der Ziel-Snapshot lokal gespeichert. Nutzer öffnet
  den vollständigen Warenkorb und startet die zusätzliche Prüfung.
  Zwei exakte, übereinstimmende Abgleiche im Abstand von fünf Sekunden
  sind nötig. Bei unbekannter Struktur oder fehlender Identität wird
  niemals Erfolg gemeldet. Dieser Parser wurde ausschliesslich an
  synthetischen DOMs getestet; tatsächliche Coop-Warenkorbstruktur und
  Pfad müssen auf dem Tablet geprüft werden. Der erfolgreiche
  Produktseitenbericht wird wie zuvor an James übermittelt, die
  zusätzliche Warenkorbseitenprüfung verbleibt vorerst im lokalen
  Prüfbericht und ändert den James-Status nicht.
- Kein automatisches Entfernen, kein Checkout, keine Bestellung.
  Kein Merge oder Deployment im Rahmen des Builds von 0.4.0. Die neuen
  Auftragsgrenzen in James werden erst nach Bereitstellung des Servercodes
  wirksam; APK 0.4.0 kann kleine Aufträge am bisherigen Server ausführen.
