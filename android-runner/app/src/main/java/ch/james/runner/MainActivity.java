package ch.james.runner;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

public final class MainActivity extends Activity {
    private static final String HOME = "https://www.coop.ch/de/";
    private static final String GREEN = "#17645B";
    private static final String INK = "#20352F";
    private static final int MAX_ACTIONS = 6;
    private static final Product[] PRODUCTS = {
        new Product("3032108", "Barilla Spaghetti No. 5", "500 g", 2, HOME + "lebensmittel/vorraete/grundnahrungsmittel/teigwaren/spaghetti/barilla-spaghetti-no-5/p/3032108"),
        new Product("3033241", "Barilla Spaghetti No. 5", "1 kg", 1, HOME + "lebensmittel/vorraete/grundnahrungsmittel/teigwaren/spaghetti/barilla-spaghetti-no-5/p/3033241"),
        new Product("3081654", "Naturaplan Bio Vollmilch 3,9% Milchfett Past", "1 l", 3, HOME + "lebensmittel/milchprodukte-eier/milch/frische-milch/naturaplan-bio-vollmilch-39-milchfett-past/p/3081654")
    };
    private static final class Product {
        final String sku, name, pack, url;
        final int quantity;
        Product(String sku, String name, String pack, int quantity, String url) {
            this.sku = sku; this.name = name; this.pack = pack; this.quantity = quantity; this.url = url;
        }
    }
    private enum Phase { IDLE, SCAN, SCANNING, PREVIEW, CLICKING, VERIFY, FINAL, STOPPED }
    private Phase phase = Phase.IDLE;
    private WebView web;
    private LinearLayout root;
    private TextView status, domain;
    private Button primary, back, home, save, stop, report, reopen;
    private SharedPreferences prefs;
    private Handler handler = new Handler(Looper.getMainLooper());
    private int index, confirmed, attempts, generation;
    private boolean canStart, rendererGone, active, closingForLogin;
    private String token, script, receipt = "";

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("runner", MODE_PRIVATE);
        canStart = prefs.getBoolean("login_saved", false);
        receipt = prefs.getString("receipt", "");
        if (prefs.getBoolean("active", false)) {
            receipt += "\n" + Instant.now() + " INTERRUPTED – Warenkorb vor Neustart prüfen.";
            prefs.edit().putBoolean("active", false).putString("receipt", receipt).commit();
            phase = Phase.STOPPED;
        }
        try (InputStream in = getAssets().open("cart-guard.js")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int n; (n = in.read(buffer)) != -1;) bytes.write(buffer, 0, n);
            script = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) { script = null; }

        buildUi();
        configureWebView();
        if (phase == Phase.STOPPED) {
            message("Ein früherer Lauf wurde unterbrochen. Bitte prüfe zuerst den echten Warenkorb.", "Neuen Test vorbereiten");
        } else {
            message(canStart
                ? "Prüfe im Browser, ob das richtige Coop-Konto ohne erneute Anmeldung sichtbar ist. Öffne danach den Warenkorb."
                : "Melde dich in diesem Browser bei Coop an. Bestätige anschliessend das sichtbare Konto und schliesse den Runner.",
                canStart ? "Warenkorbtest starten" : "Anmeldung speichern & schliessen");
        }
        web.loadUrl(HOME);
    }

    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#F4F7F5"));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(i.left, i.top, i.right, i.bottom);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(14), dp(8), dp(14), dp(4));
        TextView title = label("James Runner · Coop", 20);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        header.addView(title);
        domain = label("coop.ch", 12);
        header.addView(domain);
        status = label("", 14);
        status.setPadding(0, dp(5), 0, dp(4));
        header.addView(status);
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        primary = button("Fortfahren", v -> primaryAction());
        primary.setTextColor(Color.WHITE);
        primary.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor(GREEN)));
        buttons.addView(primary);
        home = button("Coop öffnen", v -> { if (!active && !rendererGone) web.loadUrl(HOME); });
        buttons.addView(home);
        back = button("Zurück", v -> { if (web != null && web.canGoBack() && !rendererGone) web.goBack(); });
        buttons.addView(back);
        reopen = button("Produkt öffnen", v -> { if (phase == Phase.SCAN) openProduct(); });
        buttons.addView(reopen);
        save = button("Anmeldung speichern", v -> saveLogin());
        buttons.addView(save);
        stop = button("Stopp", v -> stopRun("USER_STOP"));
        buttons.addView(stop);
        report = button("Prüfbericht", v -> showReport());
        buttons.addView(report);
        scroll.addView(buttons);
        header.addView(scroll);
        root.addView(header);
        web = new WebView(this);
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        root.requestApplyInsets();
    }

    private int dp(int value) { return (int)(getResources().getDisplayMetrics().density * value + .5f); }
    private TextView label(String value, int sp) {
        TextView t = new TextView(this);
        t.setText(value); t.setTextColor(Color.parseColor(INK)); t.setTextSize(sp);
        return t;
    }
    private Button button(String text, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(text); b.setAllCaps(false); b.setTextSize(14); b.setOnClickListener(click);
        b.setMinHeight(dp(46)); b.setMinimumWidth(dp(80));
        return b;
    }

    private void configureWebView() {
        // No native JavaScript bridge, credentials access, remote commands or WebView debugging.
        WebView.setWebContentsDebuggingEnabled(false);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setJavaScriptCanOpenWindowsAutomatically(false); s.setSupportMultipleWindows(false);
        s.setGeolocationEnabled(false); s.setSafeBrowsingEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(true);
        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(web, false);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                if (!req.isForMainFrame() || navigationAllowed(req.getUrl().toString())) return false;
                if (active) stopRun("NAVIGATION_BLOCKED");
                else message("Ein Link ausserhalb der freigegebenen Coop-/Supercard-Domains wurde blockiert.", canStart ? "Warenkorbtest starten" : "Anmeldung speichern & schliessen");
                return true;
            }
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                if (!navigationAllowed(url)) {
                    view.stopLoading();
                    if (active) stopRun("NAVIGATION_BLOCKED");
                    return;
                }
                domain.setText("WebView · " + Uri.parse(url).getHost());
                if (phase == Phase.SCANNING || phase == Phase.PREVIEW)
                    stopRun("PAGE_CHANGED_AFTER_CHECK");
            }
            @Override public void onReceivedSslError(WebView view, SslErrorHandler h, SslError error) {
                h.cancel();
                if (active) stopRun("TLS_ERROR");
                else message("Die sichere Verbindung konnte nicht bestätigt werden.", canStart ? "Warenkorbtest starten" : "Anmeldung speichern & schliessen");
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError e) {
                if (req.isForMainFrame() && active) stopRun("PAGE_LOAD_FAILED");
            }
            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                rendererGone = true;
                if (active) stopRun("RENDERER_STOPPED");
                root.removeView(view); view.destroy();
                web = null;
                message("WebView wurde beendet. Prüfe den Warenkorb und starte die App neu.", "Test nicht verfügbar");
                primary.setEnabled(false); home.setEnabled(false); back.setEnabled(false); save.setEnabled(false);
                return true;
            }
        });
    }

    private static boolean shopHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(java.util.Locale.ROOT);
        return h.equals("coop.ch") || h.endsWith(".coop.ch") || h.equals("supercard.ch") || h.endsWith(".supercard.ch");
    }
    private boolean navigationAllowed(String raw) {
        try {
            URI u = new URI(raw);
            return "https".equals(u.getScheme()) && shopHost(u.getHost()) && u.getUserInfo() == null
                && (u.getPort() == -1 || u.getPort() == 443);
        } catch (Exception e) { return false; }
    }
    private boolean exactProduct(String raw, Product p) {
        try {
            URI u = new URI(raw);
            return "https".equals(u.getScheme()) && ("coop.ch".equals(u.getHost()) || "www.coop.ch".equals(u.getHost()))
                && u.getUserInfo() == null && (u.getPort() == -1 || u.getPort() == 443)
                && u.getQuery() == null && u.getFragment() == null
                && u.getPath().replaceFirst("/$", "").endsWith("/p/" + p.sku);
        } catch (Exception e) { return false; }
    }

    private void message(String text, String action) {
        status.setText(text); primary.setText(action);
        primary.setEnabled(!rendererGone && phase != Phase.SCANNING && phase != Phase.CLICKING);
        home.setEnabled(!active && !rendererGone);
        save.setEnabled(!active && !rendererGone);
        stop.setEnabled(active);
        reopen.setVisibility(phase == Phase.SCAN ? View.VISIBLE : View.GONE);
        back.setEnabled(!rendererGone && phase != Phase.PREVIEW && phase != Phase.SCANNING && phase != Phase.CLICKING);
    }
    private void confirm(String title, String body, String accept, Runnable action) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(body)
            .setNegativeButton("Abbrechen", null)
            .setPositiveButton(accept, (d, w) -> action.run()).show();
    }

    private void primaryAction() {
        if (rendererGone) return;
        switch (phase) {
            case IDLE:
                if (canStart) startTest(); else saveLogin();
                break;
            case STOPPED:
                startTest();
                break;
            case SCAN: checkButton(); break;
            case PREVIEW: clickButton(); break;
            case VERIFY: verifyAmount(); break;
            case FINAL: verifyFinal(); break;
            default: break;
        }
    }

    private void saveLogin() {
        if (active || rendererGone || web == null || !navigationAllowed(web.getUrl())) return;
        confirm("Shop-Anmeldung speichern",
            "Ist dein richtiges Coop-Konto sichtbar? Der Runner speichert nur die WebView-Sitzung. Nach dem Schliessen öffnest du die App erneut und prüfst, ob du noch angemeldet bist.",
            "Konto bestätigt", () -> {
                CookieManager.getInstance().flush();
                prefs.edit().putBoolean("login_saved", true).commit();
                closingForLogin = true;
                finishAndRemoveTask();
            });
    }
    private void startTest() {
        if (active || rendererGone) return;
        if (!canStart) { saveLogin(); return; }
        if (script == null) { stopRun("LOCAL_SCRIPT_MISSING"); return; }
        confirm("Echte Warenkorbdaten prüfen",
            "Bestätige nur, wenn du nach dem App-Neustart ohne erneute Anmeldung im richtigen Coop-Konto bist und im Warenkorb alle drei Testartikel momentan 0 Packungen haben.\n\n2 × Barilla 500 g · 1 × Barilla 1 kg · 3 × Naturaplan Vollmilch 1 l. Andere Artikel bleiben bestehen. Kein Checkout, keine Bestellung.",
            "Konto und Ausgangslage bestätigt", () -> {
                active = true; index = 0; confirmed = 0; attempts = 0; generation++;
                receipt = "James Runner 0.1.0\n" + Instant.now() + " TEST_STARTED\nKonto und Ausgangslage durch Bedienperson bestätigt (0 Testpackungen).";
                if (!prefs.edit().putBoolean("active", true).putString("receipt", receipt).commit()) {
                    stopRun("RECEIPT_WRITE_FAILED"); return;
                }
                openProduct();
            });
    }

    private String targetText() {
        Product p = PRODUCTS[index];
        return "Artikel " + (index + 1) + "/3 · " + p.name + " · " + p.pack + " · bestätigt " + confirmed + "/" + p.quantity;
    }
    private void openProduct() {
        if (!active || rendererGone) return;
        token = null; generation++; phase = Phase.SCAN;
        web.loadUrl(PRODUCTS[index].url);
        message(targetText() + ". Warte bis die Seite vollständig sichtbar ist. Schliesse allfällige Hinweise im Shop.", "Schaltfläche prüfen");
    }

    private void checkButton() {
        if (!active || phase != Phase.SCAN) return;
        Product p = PRODUCTS[index];
        if (!exactProduct(web.getUrl(), p)) {
            stopRun("PRODUCT_URL_NOT_EXACT"); return;
        }
        token = UUID.randomUUID().toString();
        phase = Phase.SCANNING;
        message(targetText() + ". Produkt und Bedienfeld werden geprüft.", "Prüfung läuft");
        evaluate("preview");
    }
    private void clickButton() {
        if (!active || phase != Phase.PREVIEW || attempts >= MAX_ACTIONS) return;
        Product p = PRODUCTS[index];
        if (!exactProduct(web.getUrl(), p)) { stopRun("PRODUCT_URL_CHANGED"); return; }
        // Persist the attempt BEFORE invoking the one mutating script. Never retry a dispatched or unknown action.
        attempts++;
        if (!log("ATTEMPT " + attempts + " SKU " + p.sku + " Erwartet: " + (confirmed + 1))) {
            stopRun("RECEIPT_WRITE_FAILED"); return;
        }
        phase = Phase.CLICKING;
        message(targetText() + ". Einmaliger Klick wird ausgeführt.", "Klick läuft");
        evaluate("click");
    }
    private void evaluate(String mode) {
        final int epoch = ++generation;
        final Product p = PRODUCTS[index];
        try {
            JSONObject args = new JSONObject();
            args.put("sku", p.sku).put("name", p.name).put("pack", p.pack).put("before", confirmed);
            String expression = script + "(" + args + "," + JSONObject.quote(mode) + "," + JSONObject.quote(token) + ")";
            handler.postDelayed(() -> {
                if (active && generation == epoch) stopRun("SCRIPT_TIMEOUT_" + mode);
            }, 15000);
            web.evaluateJavascript(expression, value -> {
                if (!active || epoch != generation) return;
                generation++;
                try {
                    JSONObject response = new JSONObject(value);
                    if (!response.optBoolean("ok")) {
                        stopRun(response.optString("code", "SCRIPT_RESULT_INVALID")); return;
                    }
                    String code = response.optString("code");
                    if ("preview".equals(mode) && "PREVIEW_READY".equals(code)) {
                        phase = Phase.PREVIEW;
                        message(targetText() + ". Prüfe die grün umrandete Schaltfläche; NICHT im Shop antippen. Nur bei korrekter Ware den Runner-Klick bestätigen.", "Einen Klick bestätigen");
                    } else if ("click".equals(mode) && "CLICK_DISPATCHED".equals(code)) {
                        phase = Phase.VERIFY;
                        message(targetText() + ". Kontrolliere im echten Warenkorb, ob jetzt genau " + (confirmed + 1) + " Packung(en) dieses Artikels enthalten sind.", "Menge bestätigen");
                    } else stopRun("SCRIPT_RESULT_INVALID");
                } catch (Exception e) { stopRun("SCRIPT_RESULT_UNKNOWN"); }
            });
        } catch (Exception e) { stopRun("SCRIPT_ERROR"); }
    }
    private void verifyAmount() {
        if (!active || phase != Phase.VERIFY) return;
        final Product p = PRODUCTS[index];
        confirm("Menge im echten Warenkorb", p.name + " · " + p.pack + "\nSind jetzt genau " + (confirmed + 1) + " Packung(en) im Warenkorb? Bei Unsicherheit abbrechen und Stopp wählen.",
            "Menge stimmt", () -> {
                if (!active || phase != Phase.VERIFY) return;
                confirmed++;
                if (!log("USER_CONFIRMED SKU " + p.sku + " Menge " + confirmed)) { stopRun("RECEIPT_WRITE_FAILED"); return; }
                if (confirmed == p.quantity) { index++; confirmed = 0; }
                if (index == PRODUCTS.length) {
                    phase = Phase.FINAL;
                    message("Öffne den echten Warenkorb. Prüfe alle drei Varianten und Gesamtmengen. Andere Positionen bleiben unverändert.", "Gesamtwarenkorb bestätigen");
                } else openProduct();
            });
    }
    private void verifyFinal() {
        if (!active || phase != Phase.FINAL) return;
        confirm("Gesamtwarenkorb bestätigen",
            "2 × Barilla 500 g\n1 × Barilla 1 kg\n3 × Naturaplan Vollmilch 1 l\n\nStimmen alle drei Mengen und Varianten im echten Coop-Warenkorb?",
            "Warenkorb stimmt", () -> {
                if (!active || phase != Phase.FINAL) return;
                if (!log("USER_CONFIRMED_CART_READY (keine unabhängige automatische Verifikation)")) { stopRun("RECEIPT_WRITE_FAILED"); return; }
                active = false; generation++; phase = Phase.IDLE;
                prefs.edit().putBoolean("active", false).commit();
                CookieManager.getInstance().flush();
                message("Test durch Bedienperson bestätigt. Keine Bestellung ausgelöst. Testartikel kannst du bei Bedarf manuell entfernen.", "Neuen Test vorbereiten");
            });
    }
    private void stopRun(String code) {
        generation++; token = null;
        if (active) log("STOP " + code + " · Versuchte Klicks: " + attempts + " · Ausgang manuell prüfen.");
        active = false; phase = Phase.STOPPED;
        prefs.edit().putBoolean("active", false).commit();
        message("Test gestoppt: " + code + ". Prüfe den echten Warenkorb vor einem Neustart. Keine automatische Wiederholung.", "Neuen Test vorbereiten");
    }
    private boolean log(String line) {
        receipt += "\n" + Instant.now() + " " + line;
        return prefs.edit().putString("receipt", receipt).commit();
    }
    private void showReport() {
        String version = "unbekannt";
        if (Build.VERSION.SDK_INT >= 26) {
            PackageInfo info = WebView.getCurrentWebViewPackage();
            if (info != null) version = info.packageName + " " + info.versionName;
        }
        String content = "Android " + Build.VERSION.RELEASE + "\nWebView " + version
            + "\n\n" + (receipt.isEmpty() ? "Noch kein Warenkorbtest." : receipt);
        new AlertDialog.Builder(this).setTitle("Lokaler Prüfbericht").setMessage(content)
            .setNegativeButton("Schliessen", null)
            .setPositiveButton("Kopieren", (d, w) -> {
                ClipboardManager clipboard = (ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
                clipboard.setPrimaryClip(ClipData.newPlainText("James Runner Prüfbericht", content));
            }).show();
    }
    @Override protected void onStop() {
        CookieManager.getInstance().flush();
        super.onStop();
    }
    @Override protected void onDestroy() {
        generation++;
        handler.removeCallbacksAndMessages(null);
        if (active && !closingForLogin) {
            log("INTERRUPTED · Warenkorb vor Neustart prüfen.");
            // Leave the active flag set until the next launch acknowledges the interruption.
        }
        if (web != null) { root.removeView(web); web.destroy(); web = null; }
        super.onDestroy();
    }
}
