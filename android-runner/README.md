# James Android Runner – Coop-Praxistest 0.1.0

Eigenständiger, privater Machbarkeitstest für das Galaxy Tab S8 (SM-X700, Android 16).
Keine Integration in die produktive James-PWA und kein Railway-Deployment.

## Installation

- Aktualisiere über Google Play zunächst **Android System WebView** (stabile Version).
- Lade das ZIP-Artefakt des erfolgreichen GitHub-Actions-Builds herunter. Entpacke es
  und installiere `JamesRunner-0.1.0.apk` auf deinem privaten Tablet.
- Die APK ist signiert und nicht als Debug-App gebaut. Kein Play-Store-Verfahren,
  kein Root oder dauerhaft aktivierter Entwicklermodus.
- Android bzw. Samsung Auto Blocker kann externe APK-Installationen blockieren.
  Installiere ausschliesslich das selbst gebaute, geprüfte Artefakt. Falls du eine
  einmalige Freigabe für den verwendeten Datei-Manager erteilst, entziehe sie
  nach der Installation wieder. Lass sonstige Sicherheitseinstellungen unverändert.
- Diese erste Version wird pro Build mit einem temporären Schlüssel signiert.
  Bei einem späteren Build muss die Test-App daher ggf. deinstalliert werden
  (dabei gehen die lokale Sitzung und der Prüfbericht verloren). Für die
  produktive Variante ist ein eigener, dauerhaft gesicherter Signaturschlüssel nötig.

## Testablauf

1. App öffnen. Im integrierten WebView die Coop-Anmeldung manuell durchführen.
   Keine Zugangsdaten an James übermitteln. Bei geblocktem Login abbrechen und
   melden, statt einen Sicherheitsmechanismus zu umgehen.
2. Sichtbares richtiges Konto kontrollieren. **Anmeldung speichern & schliessen**
   antippen und bestätigen. App neu öffnen. Prüfe, ob das richtige Konto ohne
   erneute Anmeldung sichtbar ist. Das ist der erste Nachweis.
3. Im WebView den echten Warenkorb öffnen. Die drei Testprodukte müssen jeweils
   0 Packungen im Warenkorb haben. Sonstige Produkte müssen nicht entfernt werden.
   Erst dann **Warenkorbtest starten** und die Ausgangslage bestätigen.
4. Der Runner öffnet nacheinander exakte Produktseiten. Warte, bis die Seite
   vollständig sichtbar und ein allfälliger Hinweis geschlossen ist.
   **Schaltfläche prüfen** sucht die erwartete, eindeutige Schaltfläche.
5. Kontrolliere den grün markierten Button auf dem korrekten Produkt.
   **Nicht innerhalb des Shops darauf tippen**. Mit **Einen Klick bestätigen**
   führst du genau einen Runner-Klick aus. Danach im echten Shop prüfen,
   ob die angegebene Menge stimmt, und bestätigen. Bei Unsicherheit **Stopp**.
6. Am Ende den echten Warenkorb öffnen und alle Positionen prüfen.
   Kein Checkout, keine Bestellung, keine Zahlung.
7. **Prüfbericht** kopieren und im Chat teilen. Nach der Abnahme darfst du
   die Testartikel bei Bedarf manuell aus dem Warenkorb entfernen.

| Artikelnummer | Produkt | Packung | Soll |
|---|---|---|---:|
| 3032108 | Barilla Spaghetti No. 5 | 500 g | 2 |
| 3033241 | Barilla Spaghetti No. 5 | 1 kg | 1 |
| 3081654 | Naturaplan Bio Vollmilch 3,9% Milchfett Past | 1 l | 3 |

Bei Abbruch können Änderungen bereits erfolgt sein. Nie blind neu starten
oder Klicks wiederholen. Der tatsächliche Warenkorb ist massgebend.
Der Runner liest keine kompletten Warenkorbdaten aus, die Mengen werden
durch dich sichtbar bestätigt, nicht automatisch unabhängig verifiziert.

## Schutz / Grenzen

- Nur Netzwerkberechtigung. HTTPS, keine SSL-Fehler-Ausnahme. Top-Level-Navigation
  nur zu Coop/Supercard-Domains; unbekannte Anmelde-Domains sind ein Testbefund.
- Standard-WebView, keine UA-Maskierung, keine Passwort- oder Cookie-Auslesung,
  kein JavaScript-Native-Bridge, keine Remote-Skripte, keine KI oder Fernsteuerung.
  JavaScript ist für den Shop erforderlich; die sechs festen Aktionen prüfen URL,
  Name, Packungsgrösse, sichtbare eindeutige Schaltfläche sowie eine vorher
  markierte Elementidentität. Keine automatische Wiederholung.
- WebView-Cookies verbleiben in app-lokalem Speicher. Kein Geräte-Backup,
  kein Telemetrie-Upload, kein Export von URLs, HTML, Cookies, Kontodaten oder
  Screenshots. Der lokale Prüfbericht enthält nur technische Statuscodes,
  Artikelnummern, Mengen, Zeiten und WebView-/Android-Version.
- Testprotokolle und Login können durch Android-Löschen der App-Daten entfernt
  werden. Nicht löschen, solange wir die Sitzungspersistenz testen.
- Wenn der Shop seinen Login oder Add-Button im WebView nicht unterstützt bzw.
  die DOM-Struktur vom konservativen Selektor abweicht, stoppt der Test.
  Kein Nachweis für Coop-Kompatibilität vor dem echten Tablet-Test.

## Build und Tests

Android SDK 36, Build Tools 35.0.0, JDK 17, Gradle 8.11.1, AGP 8.10.1.
Keine zusätzlichen App-Bibliotheken. Der Workflow läuft ausschliesslich
auf `feat/android-runner-poc`; er erstellt und signiert nur die APK.
Die Android-App ändert keine PWA-Dateien und ruft keine James-API auf.

```sh
node --test android-runner/tests/*.test.cjs
gradle --no-daemon -p android-runner :app:assembleRelease
```

Die Node-Tests prüfen synthetische DOMs, nicht die echte Coop-Seite.
Die echte Anmeldung, Wiederöffnung und alle sechs Warenkorbklicks bleiben
auf dem Tab S8 zu testen.

## Nächster Schritt (erst nach Erfolg)

Eindeutiges automatisches Warenkorblesen und Sollmengen-Idempotenz;
danach begrenzte, authentifizierte Aufträge über James/Railway, mit einem
lokalen Geräte-Token und WebView im Vordergrund. Kein eingehender Netzwerkport.
Weiterhin getrennte ausdrückliche Freigabe für einen späteren Bestellabschluss.
Galaxus-/Browserbase-Integration bleibt unverändert.
