# James Android Runner – Coop-Praxistest 0.4.0

Eigenständiger privater Prototyp für das Galaxy Tab S8 (SM-X700, Android 16).
Version 0.1 wurde vom Nutzer am 17.12.2026 auf dem echten Tablet bestätigt:
alle drei Varianten und sechs Packungen im echten Coop-Warenkorb.
Version 0.2 automatisiert das Ermitteln, Ergänzen und erneute Prüfen der Mengen.
Version 0.2.1 reagiert auf den Tablet-Befund vom 18.12.2026: Der erste Klick wurde
sichtbar angenommen, die neu geladene Produktseite lieferte aber innerhalb von
25 Sekunden keine eindeutig interpretierbare Mengenanzeige. Die genaue Ursache
(Shop-Aktualisierung oder abweichendes DOM) ist noch nicht nachgewiesen.
Der nächste Tablet-Bericht bestätigte ein dauerhaft vorhandenes, aber nicht
wie erwartet beschriftetes Mengenfeld beim erneuten Laden (0.2.1:
QUANTITY_WIDGET_LABEL_UNKNOWN, null Klicks). 0.2.2 ergänzt die strikt
lokale Prüfung eines Mengenreglers des exakten Artikels.
Der Nutzer hat 0.2.2 am 18.12.2026 im echten Warenkorb abgenommen: 5 fehlende Packungen ergänzt, korrekte Gesamtmengen 2 / 1 / 3 und 0 Klicks beim erneuten Lauf.
0.3.0 ist ein normales Update von 0.2.x (gleiches Zertifikat). Die API-Anbindung wurde auf der James-Testumgebung bereitgestellt; Auftragsabruf und Rückmeldung wurden auf dem Tablet bestätigt. 0.3.1 ist ein reines Android-Update, ohne Änderung des James-API-Protokolls.
Siehe [James Runner – Architektur und Testablauf](../docs/ANDROID_RUNNER.md).

## Installation und Signierung (einmalig)

- Version 0.1 wurde mit einem temporären Testschlüssel signiert. Android erlaubt
  kein Update auf den neuen permanenten Schlüssel: **0.1 einmal deinstallieren,
  danach 0.2 installieren und einmal erneut bei Coop anmelden.**
  Die echten Coop-Warenkorbpositionen auf dem Shop-Konto werden dadurch nicht
  absichtlich verändert. Der lokale 0.1-Prüfbericht und die WebView-Sitzung gehen
  beim Deinstallieren verloren. Vorher bei Bedarf den Prüfbericht kopieren.
- Ab 0.2 wird derselbe private Schlüssel für alle APK-Updates verwendet.
  Die App-ID bleibt gleich. Keine erneute Installation oder neue Anmeldung
  für ein normales Update erforderlich, sofern Coop die Sitzung beibehält.
- Aktualisiere Android System WebView (stabile Version) über Google Play.
  Installiere die geprüfte, signierte APK von GitHub Actions oder aus der
  bereitgestellten Datei. Kein Play-Store-Verfahren, kein Root.
- Android/Samsung Auto Blocker kann externe APK-Installationen verhindern.
  Installiere ausschliesslich das geprüfte eigene Artefakt. Lass sicherheitsrelevante
  Einstellungen unverändert, bis die konkrete Meldung geklärt ist.

### Dauerhafter APK-Schlüssel

Einmal auf dem privaten Windows-PC `android-runner/tools/setup-signing.ps1`
ausführen (GitHub CLI erforderlich). Das Skript erzeugt eine eigene verschlüsselte
PKCS12-PFX-Sicherung in `%LOCALAPPDATA%\JamesRunnerSigning` und legt ausschliesslich
im eigenen Repository `maxandul/james_pwa` zwei Actions-Secrets an:

- `JAMES_RUNNER_KEYSTORE_B64`
- `JAMES_RUNNER_KEYSTORE_PASSWORD`

Die GitHub-Actions-Variable `JAMES_RUNNER_CERT_SHA256` enthält den öffentlichen
Zertifikatsfingerabdruck zur Prüfung bei jedem Build. Repo-Secrets sind für
vertrauenswürdige Workflows des Repos verfügbar; niemals den Schlüssel in Code,
Logs, Build-Artefakte, Cloudbibliothek oder Chat aufnehmen. PFX-Sicherung und
Passphrase getrennt sicher aufbewahren/privat sichern. Das Skript prüft vorhandene
Signaturdaten und erzeugt nicht still einen Ersatzschlüssel. Freigabe und Login
erfolgen lokal; nur `SIGNING_READY` oder der öffentliche Fingerabdruck melden.

CI kompiliert auch ohne Schlüssel, stoppt vor Veröffentlichung, wenn Schlüssel
oder Fingerabdruck fehlen/falsch sind. Kein Fallback auf temporären Schlüssel.
Danach wird jeder Build mit demselben Zertifikat signiert und überprüft.

## Testablauf 0.2.2

1. Das richtige Coop-Konto muss sichtbar sein. Bei einem Update von 0.2.x ist
   keine erneute Anmeldung nötig, sofern die Session noch gültig ist. Andernfalls
   anmelden, «Anmeldung speichern & schliessen», App neu öffnen. Keine
   Zugangsdaten an James übermitteln.
2. Den aktuellen Warenkorb prüfen und die vorhandenen Testartikel belassen.
   Bei genau 1 / 0 / 0 sollten noch **5 Packungen** ergänzt werden. Beim Klick
   auf «Warenkorbtest starten» einmal den gesamten Auftrag bestätigen.
   Es sollten **0 Klicks** erfolgen, wenn die Zielmengen bereits stimmen.
3. Nach erfolgreichem Prüflauf den echten Warenkorb öffnen und unabhängig abgleichen.
   Dann (wenn gewünscht) manuell die drei Testartikel entfernen. Neuer Lauf mit
   denselben Zielen soll **6 Klicks** ausführen. Teilmengen dürfen bereits im
   Warenkorb liegen: nur fehlende Packungen werden ergänzt.
4. App während eines Laufs im Vordergrund lassen, nicht gleichzeitig auf einem
   anderen Gerät den Zielwarenkorb ändern. Bei Unsicherheit «Stopp».
5. Am Ende den echten Coop-Warenkorb unabhängig ansehen und «Prüfbericht» kopieren.
   Keine Bestellung/Checkout/Zahlung.

| Artikelnummer | Produkt | Packung | Soll |
|---|---|---|---:|
| 3032108 | Barilla Spaghetti No. 5 | 500 g | 2 |
| 3033241 | Barilla Spaghetti No. 5 | 1 kg | 1 |
| 3081654 | Naturaplan Bio Vollmilch 3,9% Milchfett Past | 1 l | 3 |

## Automatische Prüfung, bewusst konservativ

Vor allen Änderungen lädt der Runner alle drei Produktseiten neu und prüft
die sichtbare Mengenanzeige im exakten Produktcontainer. Die öffentliche
Coop-Oberfläche wurde mit `data-product-basic-info`, `data-productid`,
`data-testauto=productbasket`, `data-cs-override-id=add-to-basket-SKU` und
dem Mengenfeld «Anzahl im Warenkorb» sowie dem Plus-Button «Menge um 1 erhöhen»
beobachtet. Die Anzeige beim angemeldeten Tablet-Konto wird erst live geprüft.

- Exakte HTTPS-Produkt-URL, sichtbarer Hauptcontainer, Artikelnummer, Titel,
  Packungsgrösse und Warenkorb-Bedienelemente. Empfehlungen werden ausgeschlossen.
  Bei Login-Hinweis oder gesperrtem/unklarem DOM wird gestoppt.
- Mengenfeld «Anzahl im Warenkorb» ist die UI-Evidenz bei Menge > 0.
  Null wird nur mit eindeutigem sichtbarem aktivem Add-Button der exakten SKU
  und ohne widersprüchliche Mengenanzeige akzeptiert.
- Vor jeglicher Mutation wird der gesamte Ausgangsbestand der drei Ziele gelesen.
  Über Ziel: Stopp ohne Änderungen. Bereits am Ziel: keine Klicks.
  Danach prüft der Runner erneut unmittelbar vor jedem Klick die bisher bekannte
  Menge und dispatcht maximal einmal. Höchstens sechs Klickversuche pro Lauf.
  Nach einem Klick muss die sichtbare Menge um genau eine steigen; sie wird
  über mindestens acht Sekunden konsistent gelesen, damit der Shop Zeit zum
  Aktualisieren hat. Anschliessend wird auf der frisch geladenen Seite über
  mindestens fünf Sekunden konsistente Evidenz verlangt. Die alte Menge ist
  während des Speicherns ein Wartezustand, keine Bestätigung. Andere unerwartete
  Mengen führen zum Stopp. Jede Lesephase hat ein 40-Sekunden-Limit; bei einem
  Timeout der Leseprüfung nach Neuladen ist genau eine weitere reine
  Neuladung/Leseprüfung zulässig. Der Klick selbst wird niemals wiederholt.
  Die Protokolle unterscheiden fehlende, widersprüchliche, mehrdeutige oder
  nicht eindeutig bezeichnete Mengenfelder und die betreffende Lesephase.
  Zusätzlich werden exakt beschriftete native Labels, aria-labelledby und
  explizite Spinbuttons als mögliche Mengenfelder berücksichtigt.
- 0.2.2: Ein unbeschriftetes numerisches Feld darf nur gelesen werden, wenn genau
  ein solches Feld und genau ein eng benachbarter Plus-/Minus-Regler innerhalb des
  geprüften Hauptproduktcontainers gefunden werden. Zudem müssen eindeutige
  Warenkorb-Markierungen oder explizite Mengenbeschriftungen beider Tasten
  vorhanden sein; konkurrierende Add-Bedienelemente, unklare, mehrdeutige oder
  widersprüchliche Mengen führen zum Stopp. Der Minus-/Entfernen-Knopf wird
  nie ausgeführt. Der Status READ_CART_STEPPER bezeichnet diese alternative
  Evidenz, READ_CART_INPUT ein ausdrücklich beschriftetes Warenkorbfeld.
- Beim nächsten Fehler werden ausschliesslich begrenzte strukturelle Kennzahlen
  zum geprüften Produkt im lokalen Prüfbericht ausgegeben: W Mengenfeldkandidaten,
  L explizite Warenkorbbeschriftungen, A bekannte Add-Controls, O andere
  Add-Controls, P Plus, M Minus, B max. benachbarte Buttons, C Warenkorbmarker,
  S eindeutiges Beschriftungspaar, F gesperrte Aktionen, V gültige Zahlenfelder.
  Keine Rohtexte, HTML, Screenshots, Kontodaten oder anderen Warenkorbinhalte.
  Die Variante ist synthetisch getestet; das echte angemeldete DOM muss weiterhin
  auf dem Tablet bestätigt werden.
- Keine Wiederholung eines unklaren oder fehlgeschlagenen Klicks. Ein potenziell
  verändernder Klick wird vorher lokal protokolliert. Bei einem Stopp bitte
  im echten Warenkorb prüfen und nicht blind neu starten.
- Abschliessend werden die drei Zielmengen auf erneut geladenen Produktseiten
  abgeglichen. **Noch kein Parser der separaten Warenkorbseite**; die automatische
  Prüfung nutzt die tatsächliche Mengenanzeige des Shops auf den Produktseiten.
  Das Ergebnis im echten Warenkorb beim ersten Test nochmals selbst verifizieren.
- No-cache-Lesezugriffe, nur im Vordergrund, feste Grenzen/Timeouts. Abbruch bei
  unerwarteter Navigation, TLS-/Renderer-Fehler, Verlassen der App.
  Keine automatischen Bestellungen/Checkout/Bezahlung, keine Ersatzprodukte,
  keine Entfernungen oder Änderungen weiterer Produkte.

## Datenschutz und Sicherheit

Nur Netzwerkberechtigung. Cookies liegen im app-lokalen WebView-Speicher.
Kein nativer JavaScript-Bridge, kein Auslesen von Passwörtern oder Cookies,
kein Export von HTML oder Screenshots. Ab 0.3 begrenzte native HTTPS-Auftrags-API zu James, separat vom WebView, mit widerrufbarem Gerätezugang. Keine Shop-API, keine KI oder frei programmierbare Fernsteuerung. Keine UA-Maskierung.
Top-Level-URLs auf Coop/Supercard-Domains beschränkt; im Lauf nur zur exakten
Produkt-URL der aktuellen Testposition. Prüfbericht mit Statuscodes, SKU,
Mengen und Zeit, Android-/WebView-Version. Kein Konto, Adressen, Zugangsdaten
oder kompletter Warenkorb im Bericht.

## Build und Tests

Android SDK 36, Build Tools 35.0.0, JDK 17, Gradle 8.11.1, AGP 8.10.1.
CI läuft ausschliesslich auf `feat/android-runner-poc`. Quellcode, synthetische
DOM-Tests und eigenständige Java-Tests für die Sollmengenlogik. Kein Deployment.
Die Tests beweisen nicht die Kompatibilität mit dem echten angemeldeten Coop-DOM.

```sh
node --test android-runner/tests/*.test.cjs
javac -d /tmp/runner-test android-runner/app/src/main/java/ch/james/runner/RunnerPlan.java android-runner/tests/RunnerPlanTest.java
java -cp /tmp/runner-test ch.james.runner.RunnerPlanTest
gradle --no-daemon -p android-runner :app:assembleRelease
```

## Stufe 0.3: James-Anbindung

Der lokale Test bleibt verfügbar. Für dynamische Aufträge benötigt das Tablet
eine freigegebene James-Testumgebung und einen Gerätezugangscode.
Siehe die Architektur- und Inbetriebnahmeanleitung im Repository.
Keine produktive Änderung oder Bestellabschluss im vorliegenden Prototyp.

## 0.3.1: Nur-Lese-Diagnose auf dem Tablet

Zwei dynamische Aufträge (SKU 3020051 und 3032108) stoppten in 0.3.0 mit
PRODUCT_SCOPE_UNKNOWN und null Klickversuchen. Nach dem Stopp war die normale
Produktseite mit Warenkorbfeld sichtbar. Der Hauptprodukt-Selektor ist gegenüber
dem abgenommenen Stand 0.2.2 unverändert; die Ursache des Fehlers ist noch offen.

1. APK als Update installieren, nicht deinstallieren. Richtiges Konto prüfen.
2. «Warenkorbtest starten» → «Nur Spaghetti prüfen» auswählen, **nicht**
   «Zielmengen vorbereiten». Es wird ausschliesslich SKU 3032108 gelesen:
   auch bei Menge oberhalb des Diagnoseziels wird nichts geändert. Kein
   James-Auftrag wird benötigt oder zurückgemeldet.
3. Prüfbericht nach Abschluss oder Stopp kopieren. Für diese Diagnose darf
   der Warenkorb unverändert bleiben.

Falls PRODUCT_SCOPE_UNKNOWN erneut auftritt, gibt der Prüfbericht ausschliesslich
begrenzte numerische Kennzahlen aus: R Anzahl Elemente mit beiden ursprünglichen
Markern, E davon exakte SKU, V davon sichtbar, I exakte data-productid-Marker,
J exakte data-product-id-Marker, B Produktbereich-Marker, H sichtbare exakte
Titel, A sichtbare artikelgenaue Add-Buttons, D exakte Root-Elemente mit
display:contents, Z exakte Root-Elemente ohne positive Layoutabmessungen, K exakte
Roots mit sichtbarem passendem Titel. Alle Werte 0–99; keine Rohtexte oder
Kontoinhalte. Die Kriterien für Warenkorbklicks sind unverändert streng.
Die Diagnose ist auch für normale lokale und dynamische Testaufträge aktiv.

## 0.3.2: Produktbereich mit display:contents

Der Tablet-Befund vom 18.12.2026 (SKU 3032108 nach manuellem Öffnen der
Produktseite und Diagnose) zeigt R=1,E=1,V=0,I=1,J=0,B=1,H=1,A=0,D=1,Z=1,K=1.
Der exakte Produktcontainer ist vorhanden und enthält den sichtbaren
Produkttitel. Er nutzt CSS display:contents und erzeugt deshalb selbst keine
Layoutbox. Der bisherige Sichtbarkeitstest hat ihn fälschlicherweise verworfen.
Die eng begrenzte Ausnahme gilt ausschliesslich für einen exakt zur SKU
gehörenden Produktbereich mit display:contents und sichtbarem exaktem Titel.
Mehrdeutige Container, falsche Titel, falsche Packungen und nicht sichtbare,
nicht eindeutig zugeordnete oder deaktivierte Bedienelemente stoppen weiterhin.
Die Regeln zum Lesen, Klicken, Verifizieren und erneuten Laden bleiben gleich.
Der frühere Fehlerseiten-Befund (alle Diagnosewerte null) ist damit nicht als
behoben nachgewiesen. Zuerst den Nur-Lese-Test auf dem Tablet wiederholen,
danach einen normalen James-Auftrag ausführen und den echten Warenkorb prüfen.

## 0.4.0: grössere, weiterhin begrenzte Aufträge

Der Stand 0.3.2 ist praktisch abgenommen und unverändert archiviert.
Version 0.4.0 erweitert die Begrenzung auf 12 unterschiedliche Coop-SKUs,
8 Packungen je SKU, 30 Packungen insgesamt. Dies gilt für die neue serverseitige
Runner-Logik und den Android-Parser, nicht für den Browserbase-Test. Alte Runner
erhalten grosse Aufträge nicht; Claim verweigert ohne die explizite
Fähigkeitskennung. Kleine Aufträge funktionieren weiterhin mit API v1.
Für grössere Aufträge muss auch James auf den neuen Stand gebracht werden.
Keine Datenbankmigration, keine Änderung des Gerätezugangscodes.

Alle Zielmengen sind Gesamtmengen. Vor dem ersten Klick werden alle
Ausgangsbestände gelesen; vorhandene Packungen zählen mit. Ein Überbestand
stoppt ohne Entfernung. Je nach Ausgang wird die Zahl tatsächlich fehlender
Packungen protokolliert. Für direkt aufeinanderfolgende Klicks derselben SKU
wird die bereits frisch neu geladene, stabile Mengenprüfung unmittelbar
wiederverwendet. Der Klick-Guard prüft die Menge und Identität nochmals
atomar. Kein zweiter Klick bei unklarem Ausgang. Eine unklare Produktseite
bzw. Lesetimeout nach Neuladen kann genau einmal lesend neu geladen werden.
Während eines aktiven Laufs bleibt der Bildschirm eingeschaltet. Verlassen
der App unterbricht wie zuvor; kein Hintergrunddienst und kein Auto-Retry
einer Mutation.

### Separate Warenkorbseitenprüfung (Pilot, noch nicht live abgenommen)

Nach einem erfolgreich auf den Produktseiten verifizierten Auftrag speichert
der Runner lokal nur dessen exakte SKU, Produktname, Packung und Zielmenge.
Der bisherige API-Ergebnisbericht bleibt kompatibel und bedeutet weiterhin
ausschliesslich Produktseitenverifikation. Öffne danach im Runner den
vollständigen Coop-Warenkorb (nicht die Miniansicht), tippe auf
«Warenkorb prüfen» (bei Bedarf horizontale Buttonleiste verschieben).
Die Prüfung liest die sichtbare Seite ausschliesslich, ohne zu klicken.
Zwei übereinstimmende exakte Zuordnungen im Abstand von fünf Sekunden sind
für AUTO_CART_PAGE_QUANTITIES_VERIFIED nötig. Andere Produkte bleiben
unberührt; die App exportiert keine Namen anderer Produkte, HTML oder
Kontodaten. Die akzeptierten Pfade, Warenkorbzeilen- und Mengenmarker sind
konservative Testhypothesen, noch nicht mit dem echten angemeldeten DOM
abgenommen. Unbekannte Struktur wird nicht als Erfolg gewertet.
Der Prüfbericht enthält einen Fehlercode und nur begrenzte numerische
Kennzahlen M (Warenkorbbereiche), R (markierte Zeilen), L (Ziellinks),
T (eindeutig identifizierte Zielzeilen), Q (Mengenfeldkandidaten).
Bei unklarer Prüfung muss der Nutzer den echten Warenkorb manuell abgleichen.
Kein Checkout, keine Bestellung, kein Entfernen von Artikeln.

### Nächste Tablet-Abnahme

1. Update ohne Deinstallation. Mit der unveränderten API kann ein kleiner
   neuer Auftrag mit denselben Gesamtzielmengen (0 Klicks) geprüft werden.
2. Test einer zusätzlichen fehlenden Packung und der separaten Warenkorbseite.
3. Erst nach Freigabe/Bereitstellung des neuen James-API-Stands einen
   gemischten Auftrag mit mehr als drei Positionen testen; vorerst kleine
   Mengen und mehrere unterschiedliche Artikel, bestehende und fehlende.
4. Echten Warenkorb und James-Status unabhängig bestätigen. Wenn die
   Warenkorbseitenprüfung nicht greift, nur ihren Prüfbericht übermitteln;
   keine DOM-Annahmen als nachgewiesene Kompatibilität behandeln.

## 0.4.1: Nur-Lese-Diagnose der echten Warenkorbseite

Tablet-Test vom 18.12.2026: erfolgreicher James-Auftrag SKU 3032108,
0 → 3 Packungen in genau drei bestätigten Klicks, inklusive
PRE_CLICK_REUSE, abschliessender Produktseitenprüfung und akzeptierter
API-Rückmeldung. Der anschliessende Warenkorbseiten-Test meldete
CART_ITEM_SCOPE_UNKNOWN [M=1,R=1,L=0,T=0,Q=0]. Hauptbereich und Zeile
wurden erkannt, der erwartete sichtbare Produktlink fehlte.

0.4.1 akzeptiert alternativ explizite, exakt zur SKU passende
data-productid/data-product-id-Attribute in genau einer markierten,
sichtbaren Zeile. Alle Identitätssignale müssen zu dieser Zeile gehören;
widersprüchliche Produkt-IDs oder Produktlinks stoppen die Prüfung.
Name, Packung, eindeutiges beschriftetes Mengenfeld und zwei stabile
Lesungen bleiben Pflicht. Die zusätzliche Identitätsvariante ist eine
Testhypothese und noch nicht am echten DOM nachgewiesen.

Die numerische Diagnose enthält zusätzlich I (passende ID auf einer
Zeile), J (sichtbare explizite ID im Hauptbereich), H (sichtbare passende
Produktlinks auch mit Query/Fragment), U (solche Links inklusive
unsichtbarer), N (Zeilen mit exaktem Namen), P (davon mit passender
Packung), W (Mengenfeldkandidaten in solchen Zeilen), F (davon exakt
beschriftet). H/U allein gelten nicht als Identitätsnachweis.
Keine echten URLs, DOM-Texte, Kontodaten oder sonstigen Warenkorbinhalte
werden exportiert. Produktseiten-Klickadapter, API und Zielmengenlogik
bleiben unverändert. Update ohne Deinstallation; anschliessend
denselben Warenkorb mit «Warenkorb prüfen» erneut rein lesend testen.

## 0.4.2: tatsächliches Coop-Titelformat und Mengenanzeige

Tablet-Test 18.12.2026 mit 0.4.1:
CART_ITEM_NAME_UNKNOWN [M=1,R=1,L=0,T=0,Q=0,I=1,J=2,H=1,U=2,N=0,P=0,W=0,F=0].
Die expliziten Produkt-IDs identifizierten die Zeile eindeutig. Der sichtbare
Titel lautet «Barilla Spaghetti No. 5 (500g)», die Menge ist als kompakter
Minus-/Zahl-/Plus-Stepper dargestellt. 0.4.2 akzeptiert deshalb zusätzlich
den vollständigen exakten Produktnamen mit einer einzigen angehängten,
geklammerten, exakt passenden Packungsgrösse (mit oder ohne Leerzeichen
zwischen Menge und Einheit). Eine falsche Packung im Titel wird auch dann
nicht akzeptiert, wenn andere Texte die erwartete Packung enthalten.
Die eindeutige Artikelnummer bleibt zwingend.

Die Nur-Lese-Prüfung kann alternativ zu einem explizit beschrifteten
Mengenfeld ein einziges numerisches Feld innerhalb eines kompakten,
eindeutigen Minus-/Plus-Steppers der exakt identifizierten Zeile lesen.
Fehlende, mehrdeutige, unsichtbare oder nicht semantisch passende
Bedienelemente stoppen; keine Auswertung blosser Zeilenposition,
Gesamtpreis oder sonstiger Zahlen. Kein Klick, auch nicht auf den Stepper.
S in der Diagnose zählt die erkannten Steppers. Die konkrete
Stepper-DOM-Struktur bleibt bis zur Tablet-Abnahme eine Testhypothese.

Update ohne Deinstallation; denselben Warenkorb erneut prüfen.


### Erste unabhängige Tablet-Abnahme (18.12.2026)

APK 0.4.2, Build-Commit c02b776842f980461d04146672d64ffd5bfde500,
Workflow 50384669698, dauerhaftes Signaturzertifikat unverändert.
Auf Samsung Tab S8, Android 16, WebView 147.0.7727.55 wurde der bereits
mit 0.4.0 ausgeführte James-Auftrag für SKU 3032108 (Ziel 3) erneut
ausschliesslich lesend geprüft. Die neue App behielt den Auftragsbeleg
mit der ursprünglichen Versionskennung und erzeugte am 18.12.2026
20:54:13 UTC den Erfolgseintrag:

AUTO_CART_PAGE_QUANTITIES_VERIFIED [M=1,R=1,L=0,T=1,Q=1,I=1,J=2,H=1,U=2,N=1,P=1,W=1,F=0,S=1]

Damit sind die explizite Artikel-ID, der kombinierte Name/Packung und
der kompakte Stepper am tatsächlichen Coop-Warenkorb für diese SKU
nachgewiesen. Der zuvor bereitgestellte Screenshot bestätigt die drei
500-g-Packungen; der API-Ergebnisbericht aus 0.4.0 war akzeptiert.
Die separate Warenkorbprüfung blieb lokal und führte keine
Warenkorbänderungen aus. Nicht nachgewiesen sind bislang die neue
Prüfung mehrerer Artikel in derselben Warenkorbseite und die erweiterten
serverseitigen Auftragsgrenzen. Die laufende James-API ist weiterhin
auf dem bisherigen Stand. Als Nächstes einen kleinen dynamischen
Mehrartikelauftrag mit bis zu drei Positionen und anschliessender
separater Warenkorbprüfung testen; danach neuen API-Stand nur mit
Deploy-Freigabe bereitstellen.
