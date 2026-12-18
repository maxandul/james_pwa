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
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;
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
import android.widget.EditText;
import android.text.InputType;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import ch.james.runner.RunnerOrder.Product;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import java.util.Arrays;

public final class MainActivity extends Activity {
    private static final String HOME = "https://www.coop.ch/de/";
    private static final String GREEN = "#17645B";
    private static final String INK = "#20352F";
    private static final long READ_TIMEOUT_MS = 40000;
    private static final long RELOAD_SETTLE_MS = 5000;
    private static final long POST_CLICK_SETTLE_MS = 8000;
    private static final long JS_TIMEOUT_MS = 8000;
    private static final long POLL_MS = 850;
    private static final Product[] TEST_PRODUCTS = {
        new Product("3032108", "Barilla Spaghetti No. 5", "500 g", 2, HOME + "lebensmittel/vorraete/grundnahrungsmittel/teigwaren/spaghetti/barilla-spaghetti-no-5/p/3032108"),
        new Product("3033241", "Barilla Spaghetti No. 5", "1 kg", 1, HOME + "lebensmittel/vorraete/grundnahrungsmittel/teigwaren/spaghetti/barilla-spaghetti-no-5/p/3033241"),
        new Product("3081654", "Naturaplan Bio Vollmilch 3,9% Milchfett Past", "1 l", 3, HOME + "lebensmittel/milchprodukte-eier/milch/frische-milch/naturaplan-bio-vollmilch-39-milchfett-past/p/3081654")
    };
    private Product[] products = TEST_PRODUCTS;
    private RunnerOrder remoteOrder;
    private boolean diagnoseOnly;
    private final ExecutorService apiExecutor = Executors.newSingleThreadExecutor();
    private boolean apiBusy, resumed, destroyed;
    private Button connectButton, fetchButton, resultButton, resolveButton;
    private enum Phase { IDLE, READING, CLICKING, WAIT_POST, STOPPED }
    private enum ReadKind { BASELINE, PRE_CLICK, AFTER_RELOAD, FINAL }
    private Phase phase = Phase.IDLE;
    private ReadKind readKind;
    private WebView web;
    private LinearLayout root;
    private TextView status, domain;
    private Button primary, back, home, save, stop, report, cartButton;
    private SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private RunnerPlan plan;
    private int index, generation, evaluation, readRetries, probeLogCount;
    private final RunnerPlan.StableRead stable = new RunnerPlan.StableRead();
    private long deadline;
    private boolean canStart, rendererGone, active, closingForLogin, committed, started, probeScheduled, evalInFlight;
    private String cartScript;
    private boolean cartReading;
    private int cartCheckGeneration;
    private String lastReadCode = "PAGE_NOT_READY", lastProbeState = "", script, receipt = "";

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
        try (InputStream in = getAssets().open("cart-page-guard.js")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int n; (n = in.read(buffer)) != -1;) bytes.write(buffer, 0, n);
            cartScript = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) { cartScript = null; }

        buildUi();
        configureWebView();
        if (phase == Phase.STOPPED) {
            message("Ein früherer Lauf wurde unterbrochen. Bitte prüfe zuerst den echten Warenkorb.", "Neuen Test vorbereiten");
        } else if (unresolved()) {
            message("Ein James-Auftrag ist noch offen. Status senden oder den Auftrag in James prüfen und klären.",idleAction());
        } else {
            message(canStart
                ? "Prüfe das richtige Coop-Konto. Der Runner übernimmt anschliessend die Gesamtmengen des Tests selbstständig."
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
        TextView title = label("James Runner 0.4.2 · Coop", 20);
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
        connectButton = button("James verbinden", v -> connectJames());
        buttons.addView(connectButton);
        fetchButton = button("Auftrag abrufen", v -> fetchOrder());
        buttons.addView(fetchButton);
        resultButton = button("Status senden", v -> sendResult());
        buttons.addView(resultButton);
        resolveButton = button("Auftrag klären", v -> clearLocalAfterReview());
        buttons.addView(resolveButton);
        home = button("Coop öffnen", v -> { if (!active && !rendererGone) web.loadUrl(HOME); });
        buttons.addView(home);
        back = button("Zurück", v -> { if (web != null && web.canGoBack() && !rendererGone) web.goBack(); });
        buttons.addView(back);
        save = button("Anmeldung speichern", v -> saveLogin());
        buttons.addView(save);
        stop = button("Stopp", v -> stopRun("USER_STOP"));
        buttons.addView(stop);
        cartButton = button("Warenkorb prüfen", v -> startCartCheck());
        buttons.addView(cartButton);
        report = button("Prüfbericht", v -> showReport());
        buttons.addView(report);
        scroll.addView(buttons);
        header.addView(scroll);
        root.addView(header);
        web = new WebView(this);
        web.setOnTouchListener((view, event) -> active || cartReading);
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
                if (!req.isForMainFrame()) return false;
                String url = req.getUrl().toString();
                if (active && !exactProduct(url, products[index])) {
                    stopRun("UNEXPECTED_NAVIGATION");
                    return true;
                }
                if (navigationAllowed(url)) return false;
                if (active) stopRun("NAVIGATION_BLOCKED");
                else message("Ein Link ausserhalb der freigegebenen Coop-/Supercard-Domains wurde blockiert.", canStart ? "Warenkorbtest starten" : "Anmeldung speichern & schliessen");
                return true;
            }
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                if (cartReading) endCartCheck("CART_NAVIGATION_CHANGED", "", false);
                if (!navigationAllowed(url)) {
                    view.stopLoading();
                    if (active) stopRun("NAVIGATION_BLOCKED");
                    return;
                }
                domain.setText("WebView · " + Uri.parse(url).getHost());
                if (active) {
                    if (phase != Phase.READING || !exactProduct(url, products[index]) || started) {
                        view.stopLoading();
                        stopRun("UNEXPECTED_NAVIGATION");
                        return;
                    }
                    started = true;
                }
            }
            @Override public void onPageCommitVisible(WebView view, String url) {
                if (active && phase == Phase.READING && started && exactProduct(url, products[index])) {
                    committed = true;
                    scheduleProbe(700);
                }
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (active && phase == Phase.READING && started && committed &&
                    exactProduct(url, products[index])) scheduleProbe(300);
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
                if (cartReading) endCartCheck("CART_RENDERER_STOPPED", "", false);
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
        boolean idle = !active && !apiBusy && !rendererGone;
        boolean unresolved = unresolved();
        primary.setEnabled(idle && (!canStart || !unresolved));
        home.setEnabled(idle);
        save.setEnabled(idle);
        stop.setEnabled(active);
        back.setEnabled(idle);
        report.setEnabled(!active && !apiBusy);
        cartButton.setEnabled(idle && canStart && !unresolved && cartScript!=null &&
            !prefs.getString("last_verified_targets","").isEmpty());
        connectButton.setEnabled(idle && !unresolved);
        fetchButton.setEnabled(idle && canStart && !unresolved && !prefs.getString("api_origin","").isEmpty());
        resultButton.setEnabled(!active && !apiBusy && !prefs.getString("pending_result","").isEmpty());
        resolveButton.setEnabled(!active && !apiBusy && unresolved);
    }

    private void confirm(String title, String body, String accept, Runnable action) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(body)
            .setNegativeButton("Abbrechen", null)
            .setPositiveButton(accept, (d, w) -> action.run()).show();
    }

    private void primaryAction() {
        if (rendererGone || active) return;
        if (canStart) startTest(); else saveLogin();
    }

    private void saveLogin() {
        if (active || rendererGone || web == null || !navigationAllowed(web.getUrl())) return;
        confirm("Shop-Anmeldung speichern",
            "Ist dein richtiges Coop-Konto sichtbar? Der Runner speichert nur die WebView-Sitzung. Nach dem Schliessen öffnest du die App erneut und prüfst, ob du noch angemeldet bist.",
            "Konto bestätigt", () -> {
                CookieManager.getInstance().flush();
                if (!prefs.edit().putBoolean("login_saved", true).commit()) {
                    message("Anmeldebestätigung konnte nicht gespeichert werden.", "Anmeldung speichern");
                    return;
                }
                closingForLogin = true;
                finishAndRemoveTask();
            });
    }

    private boolean unresolved() {
        return !prefs.getString("pending_claim","").isEmpty() || !prefs.getString("pending_result","").isEmpty();
    }

    private String idleAction() {
        return canStart ? "Warenkorbtest starten" : "Anmeldung speichern & schliessen";
    }

    private String targetsText(Product[] list) {
        StringBuilder b = new StringBuilder();
        for (Product p:list) {
            if (b.length()>0) b.append("\n");
            b.append(p.quantity).append(" × ").append(p.name).append(" · ").append(p.pack);
        }
        return b.toString();
    }

    private String totalsText() {
        StringBuilder b=new StringBuilder();
        for(Product p:products) {
            if(b.length()>0)b.append(" / ");
            b.append(p.quantity);
        }
        return b.toString();
    }

    private void startTest() {
        if (active || apiBusy || rendererGone || !canStart || unresolved()) return;
        if (script == null) {
            message("Der lokale Coop-Adapter fehlt.", "Test nicht verfügbar");
            return;
        }
        new AlertDialog.Builder(this).setTitle("Lokalen Warenkorbtest starten")
            .setMessage("Bestätige das richtige, aktuell angemeldete Coop-Konto.\n\n"
                + "Nur Spaghetti prüfen: Produktseite und Menge lesen, ohne Warenkorbklicks.\n\n"
                + "Alternativ Zielmengen vorbereiten:\n" + targetsText(TEST_PRODUCTS)
                + "\n\nNur fehlende Packungen ergänzen. Kein Checkout, keine Bestellung.")
            .setNegativeButton("Abbrechen", null)
            .setNeutralButton("Nur Spaghetti prüfen", (d,w) -> {
                Product p = TEST_PRODUCTS[0];
                beginRun(new Product[]{new Product(p.sku,p.name,p.pack,1,p.url)}, null, true);
            })
            .setPositiveButton("Zielmengen vorbereiten", (d,w) -> beginRun(TEST_PRODUCTS, null)).show();
    }

    private void beginRun(Product[] list, RunnerOrder job) {
        beginRun(list, job, false);
    }

    private void beginRun(Product[] list, RunnerOrder job, boolean readOnly) {
        if (active || apiBusy || rendererGone || !resumed || !canStart || script == null
            || (readOnly && (job != null || unresolved()))) {
            message("Auftrag nicht gestartet. Bitte in James den Status prüfen.", idleAction());
            return;
        }
        products = list.clone(); remoteOrder = job; diagnoseOnly = readOnly;
        plan = new RunnerPlan(Arrays.stream(products).mapToInt(p -> p.quantity).toArray());
        active = true; generation++;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        receipt = "James Runner 0.4.2\n" + Instant.now() + (readOnly ? " DIAGNOSIS_STARTED " : " TEST_STARTED ")
            + (job==null ? UUID.randomUUID().toString() : job.id)
            + (readOnly ? "\nKonto durch Bedienperson bestätigt. Nur lesen, keine Warenkorbänderung."
                : "\nKonto durch Bedienperson bestätigt. Zielmengen: " + totalsText() + "."
                    + (job==null ? "\nLOKALER_TEST" : "\nJAMES_AUFTRAG"));
        SharedPreferences.Editor startRecord = prefs.edit().putBoolean("active", true).putString("receipt", receipt);
        if (!readOnly) startRecord.remove("last_verified_targets");
        if (!startRecord.commit()) {
            stopRun("RECEIPT_WRITE_FAILED"); return;
        }
        web.getSettings().setCacheMode(WebSettings.LOAD_NO_CACHE);
        beginRead(ReadKind.BASELINE, 0);
    }

    private String targetText() {
        Product p = products[index];
        if (diagnoseOnly) return p.name + " · " + p.pack + " · Nur lesen";
        return "Artikel " + (index + 1) + "/" + products.length + " · " + p.name + " · " + p.pack + " · Ziel " + p.quantity;
    }

    private interface ApiWork { JSONObject run() throws Exception; }
    private interface ApiDone { void accept(JSONObject value) throws Exception; }

    private RunnerConnection connection() throws Exception {
        RunnerConnection c=RunnerConnection.load(prefs);
        if(c==null) throw new IllegalStateException("CONNECTION_MISSING");
        return c;
    }

    private void runApi(String waiting, ApiWork work, ApiDone done) {
        if (apiBusy || active || destroyed) return;
        apiBusy=true; message(waiting,idleAction());
        apiExecutor.execute(() -> {
            JSONObject value=null; String problem="";
            try {value=work.run();}
            catch(Exception e) {
                String m=e.getMessage();
                problem=m!=null && m.matches("(?:API_HTTP_[0-9]{3}|API_RESPONSE_INVALID|API_RESPONSE_TOO_LARGE|CONNECTION_MISSING|CONNECTION_SAVE_FAILED|INVALID_CONNECTION)")
                    ? m : "VERBINDUNG_FEHLGESCHLAGEN";
            }
            final JSONObject response=value;
            final String error=problem;
            runOnUiThread(() -> {
                if(destroyed) return;
                apiBusy=false;
                if(!error.isEmpty()) {
                    message("James: "+error+". Bei einem offenen Auftrag zuerst in James und im Coop-Warenkorb prüfen. Kein automatischer Neustart.",idleAction());
                    return;
                }
                try {done.accept(response);}
                catch(Exception e) {message("James: Antwort oder Auftragsdaten ungültig. Kein automatischer Neustart.",idleAction());}
            });
        });
    }

    private void connectJames() {
        if(active || apiBusy || unresolved()) return;
        LinearLayout fields=new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(20),dp(8),dp(20),dp(8));
        EditText address=new EditText(this);
        address.setHint("HTTPS-Adresse aus James");address.setSingleLine(true);
        address.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        address.setText(prefs.getString("api_origin",""));
        fields.addView(address);
        EditText code=new EditText(this);code.setHint("Gerätezugangscode");code.setSingleLine(true);
        code.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        fields.addView(code);
        new AlertDialog.Builder(this).setTitle("James verbinden")
            .setMessage("Unter Mehr → James Runner in James einen Gerätezugang erstellen. Adresse und Zugangscode hier eingeben. Der Code wird geschützt auf dem Tablet gespeichert.")
            .setView(fields).setNegativeButton("Abbrechen",null)
            .setPositiveButton("Verbinden",(dialog,which)->{
                String origin=address.getText().toString().trim(),token=code.getText().toString().trim();
                code.setText("");
                runApi("Geräteverbindung prüfen …",()->{
                    RunnerConnection c=new RunnerConnection(origin,token);
                    JSONObject answer=c.device();
                    if(answer.getInt("protocol")!=1) throw new IllegalStateException("API_RESPONSE_INVALID");
                    c.save(prefs);
                    return answer;
                },answer->message("James verbunden. Du kannst einen vorbereiteten Coop-Auftrag abrufen.",idleAction()));
            }).show();
    }

    private void fetchOrder() {
        if(active || apiBusy || unresolved() || !canStart || script==null) return;
        runApi("Auftrag bei James abrufen …",()->connection().next(),answer->{
            if(answer.getInt("protocol")!=1) throw new IllegalStateException("API_RESPONSE_INVALID");
            if(answer.isNull("job")) {
                String state=answer.optString("state","");
                String msg=state.equals("idle") ? "Kein Auftrag vorhanden. Erstelle ein Coop-Vorhaben in James."
                    : state.equals("expired") ? "Der Auftrag ist abgelaufen. Bitte in James verwerfen."
                    : state.equals("update_required") ? "Dieser Auftrag benötigt einen neueren Runner. Nicht gestartet."
                    : "Ein Auftrag muss zuerst in James geprüft werden.";
                message(msg,idleAction());return;
            }
            RunnerOrder order=RunnerOrder.parse(answer.getJSONObject("job"));
            message("James-Auftrag bereit. Prüfe das richtige Coop-Konto.",idleAction());
            if(!resumed) return;
            confirm("Auftrag aus James übernehmen",
                "Bestätige das richtige Coop-Konto und die folgenden Gesamtmengen:\n\n"
                +targetsText(order.products)+"\n\nBereits vorhandene Packungen zählen mit. Liegt eine Menge über dem Ziel, stoppt der Runner. Keine automatische Entfernung, kein Checkout und keine Bestellung.",
                "Auftrag starten",()->claimOrder(order));
        });
    }

    private void claimOrder(RunnerOrder order) {
        if(active || apiBusy || unresolved() || !resumed) return;
        // Durable marker before claim. A lost HTTP response is not permission to repeat.
        if(!prefs.edit().putString("pending_claim",order.id).commit()) {
            message("Auftragsmarker konnte nicht gespeichert werden.",idleAction());return;
        }
        runApi("Auftrag einmalig annehmen …",()->connection().claim(order.id),answer->{
            RunnerOrder claimed=RunnerOrder.parse(answer);
            if(!order.same(claimed) || !resumed || rendererGone) {
                message("Auftrag nicht ausgeführt. Status in James klären.",idleAction());return;
            }
            beginRun(claimed.products,claimed);
        });
    }

    private void retainResult(boolean ok,String code) {
        if(remoteOrder==null) return;
        try {
            JSONObject data=RunnerOrder.receipt(products,ok,plan.attempts(),code);
            if(!prefs.edit().putString("pending_result",data.toString()).commit())
                throw new IllegalStateException("RESULT_SAVE_FAILED");
            log("JAMES_RESULT_SAVED – Rückmeldung ausstehend");
        } catch(Exception ignored) {
            log("JAMES_RESULT_SAVE_FAILED – Auftrag manuell prüfen");
        }
    }

    private void sendResult() {
        if(active || apiBusy) return;
        String id=prefs.getString("pending_claim",""), data=prefs.getString("pending_result","");
        if(id.isEmpty() || data.isEmpty()) return;
        runApi("Prüfergebnis an James senden …",()->connection().result(id,new JSONObject(data)),answer->{
            if(!answer.optBoolean("accepted",false)) throw new IllegalStateException("API_RESPONSE_INVALID");
            if(!prefs.edit().remove("pending_result").remove("pending_claim").commit())
                throw new IllegalStateException("RESULT_CLEAR_FAILED");
            log("JAMES_RESULT_ACCEPTED");
            remoteOrder=null;
            boolean verified="verified".equals(new JSONObject(data).optString("status"));
            message(verified ? "Ergebnis an James zurückgemeldet. Öffne den echten Coop-Warenkorb und tippe auf «Warenkorb prüfen». Keine Bestellung."
                : "Stopp an James zurückgemeldet. Prüfe den echten Coop-Warenkorb manuell, bevor du einen neuen Auftrag startest.",idleAction());
        });
    }

    private void clearLocalAfterReview() {
        if(active || apiBusy || !unresolved()) return;
        confirm("Offenen Auftrag klären",
            "Nur fortfahren, wenn du den Auftrag in James geprüft oder beendet hast und der echte Coop-Warenkorb kontrolliert ist. Hier wird nur der lokale Auftragsmarker entfernt; James erhält dadurch keine Erfolgsmeldung.",
            "Geprüft – lokal freigeben",()->{
                if(!prefs.edit().remove("pending_claim").remove("pending_result").commit()) {
                    message("Auftragsmarker konnte nicht entfernt werden.",idleAction());return;
                }
                remoteOrder=null;
                log("LOCAL_REVIEW_ACKNOWLEDGED");
                message("Lokaler Auftragsmarker entfernt. Weitere Aufträge nur nach Prüfung in James.",idleAction());
            });
    }

    private void invalidateWork() {
        generation++; evaluation++; evalInFlight = false; probeScheduled = false;
        handler.removeCallbacksAndMessages(null);
    }

    private void beginRead(ReadKind kind, int i) {
        beginRead(kind,i,false);
    }

    private void beginRead(ReadKind kind, int i, boolean retry) {
        if (!active || rendererGone) return;
        if (!retry) readRetries=0;
        invalidateWork();
        web.stopLoading();
        index = i; readKind = kind; phase = Phase.READING;
        started = false; committed = false;
        resetProbe();
        String action = kind == ReadKind.BASELINE ? "Ausgangsmengen lesen"
            : kind == ReadKind.FINAL ? "Schlusskontrolle"
            : kind == ReadKind.AFTER_RELOAD ? "Nach erneutem Laden prüfen" : "Vor dem Klick prüfen";
        message(targetText() + ". " + action + " …", "Läuft");
        armDeadline();
        // Explicit reload rather than another loadUrl of the same product: the old
        // document must not count as fresh evidence.
        if (products[i].url.equals(web.getUrl())) web.reload();
        else web.loadUrl(products[i].url);
    }

    private void resetProbe() {
        stable.reset();
        lastReadCode = "PAGE_NOT_READY";
        lastProbeState = "";
        probeLogCount = 0;
        deadline = SystemClock.elapsedRealtime() + READ_TIMEOUT_MS;
    }

    private void armDeadline() {
        final int epoch = generation;
        handler.postDelayed(() -> {
            if (active && epoch == generation) onReadTimeout();
        }, READ_TIMEOUT_MS + 100);
    }

    private String readStage() {
        return phase == Phase.WAIT_POST ? "WAIT_POST" : readKind.name();
    }

    private void onReadTimeout() {
        if (!active) return;
        if (phase == Phase.READING && readRetries == 0 &&
            (readKind == ReadKind.AFTER_RELOAD || "PAGE_NOT_READY".equals(lastReadCode) ||
                "PRODUCT_SCOPE_UNKNOWN".equals(lastReadCode))) {
            // A bounded new navigation for a read only. A click is never retried.
            readRetries++;
            if (!log("READ_RETRY " + readKind.name() + " SKU " + products[index].sku
                + " [" + lastReadCode + "] – ausschliesslich erneut lesen")) {
                stopRun("RECEIPT_WRITE_FAILED"); return;
            }
            beginRead(readKind, index, true);
            return;
        }
        stopRun("READ_TIMEOUT_" + readStage() + "_" + lastReadCode);
    }

    private boolean noteProbe(String code, int quantity, String diagnostic) {
        String state = code + (quantity >= 0 ? " Menge " + quantity : "")
            + (diagnostic.isEmpty() ? "" : " [" + diagnostic + "]");
        if (state.equals(lastProbeState)) return true;
        lastProbeState = state;
        if (probeLogCount >= 10) return true;
        probeLogCount++;
        if (log("PROBE " + readStage() + " SKU " + products[index].sku + " " + state)) return true;
        stopRun("RECEIPT_WRITE_FAILED");
        return false;
    }

    private void scheduleProbe(long delay) {
        if (!active || probeScheduled || evalInFlight) return;
        if (phase != Phase.READING && phase != Phase.WAIT_POST) return;
        if (phase == Phase.READING && !committed) return;
        final int epoch = generation;
        probeScheduled = true;
        handler.postDelayed(() -> {
            if (!active || epoch != generation) return;
            probeScheduled = false;
            if (SystemClock.elapsedRealtime() >= deadline) {
                onReadTimeout(); return;
            }
            if (!exactProduct(web.getUrl(), products[index])) {
                stopRun("PRODUCT_URL_NOT_EXACT"); return;
            }
            evaluate("read", -1);
        }, delay);
    }

    private void evaluate(String mode, int expectedBefore) {
        if (!active || evalInFlight) return;
        if (diagnoseOnly && !"read".equals(mode)) {
            stopRun("DIAGNOSIS_READ_ONLY"); return;
        }
        final int epoch = generation;
        final int call = ++evaluation;
        final Product p = products[index];
        try {
            JSONObject args = new JSONObject();
            args.put("sku", p.sku).put("name", p.name).put("pack", p.pack)
                .put("target", p.quantity).put("before", expectedBefore);
            final String expression = script + "(" + args + "," + JSONObject.quote(mode) + ")";
            evalInFlight = true;
            handler.postDelayed(() -> {
                if (active && epoch == generation && evalInFlight && call == evaluation)
                    stopRun("SCRIPT_TIMEOUT_" + mode.toUpperCase(java.util.Locale.ROOT));
            }, JS_TIMEOUT_MS);
            web.evaluateJavascript(expression, value -> {
                if (!active || epoch != generation || call != evaluation || !evalInFlight) return;
                evalInFlight = false;
                try {
                    JSONObject response = new JSONObject(value);
                    String code = safeCode(response.optString("code", "SCRIPT_RESULT_INVALID"));
                    boolean ok = response.optBoolean("ok");
                    String diagnostic = response.optString("diagnostic", "");
                    // Accept only the two fixed numeric schemas. Never persist raw DOM data.
                    boolean scopeDiagnostic = "PRODUCT_SCOPE_UNKNOWN".equals(code) && diagnostic.matches(
                        "R=[0-9]{1,2},E=[0-9]{1,2},V=[0-9]{1,2},I=[0-9]{1,2},J=[0-9]{1,2},B=[0-9]{1,2},H=[0-9]{1,2},A=[0-9]{1,2},D=[0-9]{1,2},Z=[0-9]{1,2},K=[0-9]{1,2}");
                    boolean quantityDiagnostic = diagnostic.matches("W=[0-9]{1,2},L=[0-9]{1,2},A=[0-9]{1,2},O=[0-9]{1,2},P=[0-9]{1,2},M=[0-9]{1,2},B=[0-9]{1,2},C=[01],S=[01],F=[01],V=[0-9]{1,2}");
                    if (!scopeDiagnostic && !quantityDiagnostic) diagnostic = "";
                    Object raw = response.opt("quantity");
                    int quantity = raw instanceof Number && ((Number)raw).doubleValue() == ((Number)raw).intValue()
                        ? ((Number)raw).intValue() : -1;
                    if ("click".equals(mode)) {
                        if (!ok || !"CLICK_DISPATCHED".equals(code) || quantity != expectedBefore) {
                            if (!diagnostic.isEmpty() && !log("CLICK_DIAGNOSTIC SKU " + p.sku + " [" + diagnostic + "]")) {
                                stopRun("RECEIPT_WRITE_FAILED"); return;
                            }
                            stopRun("CLICK_NOT_ACKNOWLEDGED_" + code); return;
                        }
                        if (!log("CLICK_DISPATCHED SKU " + p.sku + " – keine Mengenbestätigung")) {
                            stopRun("RECEIPT_WRITE_FAILED"); return;
                        }
                        invalidateWork();
                        phase = Phase.WAIT_POST;
                        resetProbe();
                        message(targetText() + ". Auf die aktualisierte Warenkorbmenge warten …", "Läuft");
                        armDeadline();
                        scheduleProbe(POLL_MS);
                        return;
                    }
                    if (!ok || quantity < 0 || quantity > 999 ||
                        !("READ_ZERO_ADD_PRESENT".equals(code) || "READ_CART_INPUT".equals(code) || "READ_CART_STEPPER".equals(code)) ||
                        ((quantity == 0) != "READ_ZERO_ADD_PRESENT".equals(code))) {
                        lastReadCode = code;
                        stable.reset();
                        if (!noteProbe(code, -1, diagnostic)) return;
                        if ("ACCOUNT_NOT_VERIFIED".equals(code) || "DIALOG_VISIBLE".equals(code)
                            || "URL_NOT_EXACT".equals(code) || "INVALID_JOB".equals(code)) {
                            stopRun(code); return;
                        }
                        scheduleProbe(POLL_MS); return;
                    }
                    if (SystemClock.elapsedRealtime() >= deadline) { onReadTimeout(); return; }
                    handleRead(quantity, code);
                } catch (Exception e) { stopRun("SCRIPT_RESULT_UNKNOWN"); }
            });
        } catch (Exception e) { stopRun("SCRIPT_ERROR"); }
    }

    private String safeCode(String code) {
        return code != null && code.matches("[A-Z0-9_]{1,80}") ? code : "SCRIPT_RESULT_INVALID";
    }

    private void handleRead(int quantity, String code) {
        lastReadCode = code;
        if (!noteProbe(code, quantity, "")) return;
        boolean post = phase == Phase.WAIT_POST;
        boolean reloaded = phase == Phase.READING && readKind == ReadKind.AFTER_RELOAD;
        if (post || reloaded) {
            try {
                if (!plan.observePendingClick(index, quantity)) {
                    // The shop may still display the old quantity while saving/hydrating.
                    // Wait for the exact increment. Never approve or re-dispatch the click.
                    lastReadCode = "STALE_BEFORE_CLICK";
                    stable.reset();
                    scheduleProbe(POLL_MS);
                    return;
                }
            } catch (IllegalStateException e) {
                stopRun(safeCode(e.getMessage())); return;
            }
        }
        long requiredMs = post ? POST_CLICK_SETTLE_MS : RELOAD_SETTLE_MS;
        if (!stable.observe(quantity, SystemClock.elapsedRealtime(), requiredMs)) {
            scheduleProbe(POLL_MS);
            return;
        }
        if (diagnoseOnly) {
            // This path finishes after the stable read, without advancing the plan.
            if (!log("DIAGNOSIS_READ_ONLY SKU " + products[index].sku + " Menge " + quantity
                + " [" + code + "] – 0 Klicks")) {
                stopRun("RECEIPT_WRITE_FAILED"); return;
            }
            invalidateWork(); active = false; phase = Phase.IDLE;
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            prefs.edit().putBoolean("active", false).commit();
            web.getSettings().setCacheMode(WebSettings.LOAD_DEFAULT);
            message("Produkt und Menge erkannt: " + quantity + ". 0 Klicks. Bitte Prüfbericht kopieren.", idleAction());
            return;
        }
        if (post) {
            if (!log("VISIBLE_AFTER_CLICK SKU " + products[index].sku + " Menge " + quantity
                + " – stabil seit mindestens " + (POST_CLICK_SETTLE_MS / 1000) + " Sekunden")) {
                stopRun("RECEIPT_WRITE_FAILED"); return;
            }
            // Let the optimistic UI settle before leaving the page. The separate
            // fresh read is still required before the next mutation.
            readRetries = 0;
            beginRead(ReadKind.AFTER_RELOAD, index);
            return;
        }
        Product p = products[index];
        try {
            if (!log(readKind.name() + " SKU " + p.sku + " Menge " + quantity + " / Ziel " + p.quantity + " [" + code + "]")) {
                stopRun("RECEIPT_WRITE_FAILED"); return;
            }
            switch (readKind) {
                case BASELINE:
                    plan.recordBaseline(index, quantity);
                    if (index + 1 < products.length) beginRead(ReadKind.BASELINE, index + 1);
                    else {
                        if (!log("BASELINE_COMPLETE – " + plan.missing() + " fehlende Packungen; vorhandene Mengen berücksichtigt")) {
                            stopRun("RECEIPT_WRITE_FAILED"); return;
                        }
                        next();
                    }
                    break;
                case PRE_CLICK:
                    dispatchClick(quantity);
                    break;
                case AFTER_RELOAD:
                    plan.verifyClick(index, quantity);
                    if (!log("AUTO_CONFIRMED SKU " + p.sku + " Menge " + quantity + " nach Neuladen")) {
                        stopRun("RECEIPT_WRITE_FAILED"); return;
                    }
                    // The previous click is confirmed after a fresh reload and
                    // stable read. For the SAME SKU only, avoid another redundant
                    // reload; the guard rechecks identity, amount and control in
                    // the subsequent click evaluation itself.
                    if (plan.nextIndex()==index) {
                        if (!log("PRE_CLICK_REUSE SKU " + p.sku + " Menge " + quantity + " – frisch nach Neuladen")) {
                            stopRun("RECEIPT_WRITE_FAILED"); return;
                        }
                        readKind=ReadKind.PRE_CLICK;
                        dispatchClick(quantity);
                    } else next();
                    break;
                case FINAL:
                    plan.verifyFinal(index, quantity);
                    if (index + 1 < products.length) beginRead(ReadKind.FINAL, index + 1);
                    else finishVerified();
                    break;
            }
        } catch (IllegalStateException e) { stopRun(safeCode(e.getMessage())); }
    }

    private void dispatchClick(int quantity) {
        Product p=products[index];
        if (diagnoseOnly || !exactProduct(web.getUrl(),p)) { stopRun("PRECONDITION_CHANGED"); return; }
        plan.claimClick(index,quantity);
        if (!log("ATTEMPT " + plan.attempts() + " SKU " + p.sku + " Vorher " + quantity + " Erwartet " + (quantity + 1))) {
            stopRun("RECEIPT_WRITE_FAILED"); return;
        }
        invalidateWork();
        phase=Phase.CLICKING;
        message(targetText() + ". Fehlende Packung hinzufügen …", "Läuft");
        evaluate("click",quantity);
    }

    private void next() {
        if (diagnoseOnly) { stopRun("DIAGNOSIS_READ_ONLY"); return; }
        int i = plan.nextIndex();
        if (i >= 0) beginRead(ReadKind.PRE_CLICK, i);
        else {
            plan.startFinal();
            beginRead(ReadKind.FINAL, 0);
        }
    }

    private void finishVerified() {
        if (!plan.finished()) { stopRun("FINAL_MISMATCH"); return; }
        if (!log("AUTO_PRODUCT_QUANTITIES_VERIFIED – " + totalsText() + "; Produktseiten frisch geladen; separate Warenkorbseite nicht ausgelesen")) {
            stopRun("RECEIPT_WRITE_FAILED"); return;
        }
        invalidateWork(); active = false; phase = Phase.IDLE;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs.edit().putBoolean("active", false).commit();
        web.getSettings().setCacheMode(WebSettings.LOAD_DEFAULT);
        CookieManager.getInstance().flush();
        rememberVerifiedTargets();
        retainResult(true,"AUTO_PRODUCT_QUANTITIES_VERIFIED");
        message("Zielmengen auf Produktseiten geprüft: " + totalsText() + ". " + plan.attempts()
            + " Klick(s). Öffne den echten Coop-Warenkorb und tippe auf «Warenkorb prüfen». Keine Bestellung.", "Erneut prüfen / vorbereiten");
        if(remoteOrder!=null && resumed) sendResult();
    }

    private void rememberVerifiedTargets() {
        try {
            JSONArray targets=new JSONArray();
            for(Product p:products) targets.put(new JSONObject().put("sku",p.sku)
                .put("name",p.name).put("pack",p.pack).put("quantity",p.quantity));
            if (!prefs.edit().putString("last_verified_targets",targets.toString()).commit())
                log("CART_CHECK_TARGET_SAVE_FAILED");
        } catch(Exception e) { log("CART_CHECK_TARGET_SAVE_FAILED"); }
    }

    private boolean exactCart(String raw) {
        try {
            URI u=new URI(raw);
            return "https".equals(u.getScheme()) && ("coop.ch".equals(u.getHost())||"www.coop.ch".equals(u.getHost()))
                && u.getUserInfo()==null && (u.getPort()==-1||u.getPort()==443)
                && u.getQuery()==null && u.getFragment()==null
                && u.getPath().matches("/de/(cart|warenkorb)/?");
        } catch(Exception e) { return false; }
    }

    private void startCartCheck() {
        if(active||apiBusy||unresolved()||rendererGone||!resumed||cartScript==null) return;
        if(!exactCart(web.getUrl())) {
            log("CART_URL_NOT_SUPPORTED – keine Auswertung; keine Änderung");
            message("Öffne zuerst im Coop-Browser die vollständige Warenkorbseite (nicht die Miniansicht). Tippe dann erneut auf «Warenkorb prüfen».",idleAction());
            return;
        }
        try {
            JSONArray targets=new JSONArray(prefs.getString("last_verified_targets",""));
            if(targets.length()<1||targets.length()>RunnerPlan.MAX_PRODUCTS) throw new IllegalStateException();
            final String url=web.getUrl();
            cartReading=true; apiBusy=true;
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            int epoch=++cartCheckGeneration;
            message("Warenkorbseite lesen – keinerlei Änderungen …",idleAction());
            handler.postDelayed(()->{
                if(cartReading&&epoch==cartCheckGeneration) endCartCheck("CART_READ_TIMEOUT","",false);
            },20000);
            probeCart(targets,url,epoch,false);
        } catch(Exception e) { endCartCheck("CART_TARGETS_INVALID","",false); }
    }

    private boolean cartQuantitiesMatch(JSONArray expected,JSONArray actual) throws Exception {
        if(actual==null||actual.length()!=expected.length()) return false;
        for(int i=0;i<expected.length();i++) {
            JSONObject e=expected.getJSONObject(i), a=actual.getJSONObject(i);
            if(a.length()!=2||!e.getString("sku").equals(a.get("sku"))||
                !(a.get("quantity") instanceof Integer)||e.getInt("quantity")!=a.getInt("quantity")) return false;
        }
        return true;
    }

    private void probeCart(JSONArray targets,String url,int epoch,boolean second) {
        if(!cartReading||epoch!=cartCheckGeneration) return;
        if(!resumed||web==null||!url.equals(web.getUrl())||!exactCart(url)) {
            endCartCheck("CART_NAVIGATION_CHANGED","",false); return;
        }
        try {
            web.evaluateJavascript(cartScript+"("+targets+")",value->{
                if(!cartReading||epoch!=cartCheckGeneration) return;
                if(!resumed||web==null||!url.equals(web.getUrl())) {endCartCheck("CART_NAVIGATION_CHANGED","",false);return;}
                try {
                    JSONObject r=new JSONObject(value);
                    String code=safeCode(r.optString("code","CART_RESPONSE_INVALID"));
                    if(!code.startsWith("CART_")) code="CART_RESPONSE_INVALID";
                    String diag=r.optString("diagnostic","");
                    if(!diag.matches("M=[0-9]{1,2},R=[0-9]{1,2},L=[0-9]{1,2},T=[0-9]{1,2},Q=[0-9]{1,2},I=[0-9]{1,2},J=[0-9]{1,2},H=[0-9]{1,2},U=[0-9]{1,2},N=[0-9]{1,2},P=[0-9]{1,2},W=[0-9]{1,2},F=[0-9]{1,2},S=[0-9]{1,2}")) diag="";
                    if(!r.optBoolean("ok")||!"CART_MATCH".equals(code)||
                        !cartQuantitiesMatch(targets,r.optJSONArray("quantities"))) {
                        endCartCheck("CART_MATCH".equals(code)?"CART_RESPONSE_INVALID":code,diag,false);return;
                    }
                    if(second) endCartCheck("AUTO_CART_PAGE_QUANTITIES_VERIFIED",diag,true);
                    else handler.postDelayed(()->probeCart(targets,url,epoch,true),5000);
                } catch(Exception e) { endCartCheck("CART_RESPONSE_INVALID","",false); }
            });
        } catch(Exception e) { endCartCheck("CART_SCRIPT_FAILED","",false); }
    }

    private void endCartCheck(String code,String diag,boolean matched) {
        cartReading=false; apiBusy=false; cartCheckGeneration++;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        log(code+(diag.isEmpty()?"":" ["+diag+"]")+" – separate Warenkorbseite; nur gelesen");
        message(matched ? "Separate Warenkorbseite: alle Zielmengen zweimal übereinstimmend gelesen. Keine Bestellung."
            : "Warenkorbseitenprüfung: "+code+". Bitte Warenkorb manuell prüfen; keine Änderung und keine erneute Ausführung.",idleAction());
    }

    private void stopRun(String code) {
        boolean wasActive = active;
        invalidateWork();
        if (wasActive) {
            log("STOP " + safeCode(code) + " · Phase " + (phase == Phase.WAIT_POST
                ? "WAIT_POST" : readKind == null ? phase.name() : readKind.name())
                + " · SKU " + products[index].sku + " · Versuchte Klicks: "
                + (plan == null ? 0 : plan.attempts()) + " · Ausgang manuell prüfen.");
        }
        active = false; phase = Phase.STOPPED;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs.edit().putBoolean("active", false).commit();
        if (web != null && !rendererGone) {
            web.stopLoading();
            web.getSettings().setCacheMode(WebSettings.LOAD_DEFAULT);
        }
        if(wasActive) retainResult(false,safeCode(code));
        message("Test gestoppt: " + safeCode(code) + ". Prüfe den echten Warenkorb, bevor du erneut startest. Keine automatische Wiederholung.", "Neuen Test vorbereiten");
        if(wasActive && remoteOrder!=null && resumed) sendResult();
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
    @Override protected void onResume() {
        super.onResume(); resumed=true;
    }
    @Override protected void onPause() {
        resumed=false;
        if (cartReading) endCartCheck("CART_APP_LEFT_FOREGROUND","",false);
        if (active) stopRun("APP_LEFT_FOREGROUND");
        super.onPause();
    }
    @Override protected void onStop() {
        CookieManager.getInstance().flush();
        super.onStop();
    }
    @Override protected void onDestroy() {
        destroyed=true; apiExecutor.shutdownNow();
        invalidateWork();
        if (active && !closingForLogin) {
            log("INTERRUPTED · Warenkorb vor Neustart prüfen.");
            // Leave the active flag set until the next launch acknowledges the interruption.
        }
        if (web != null) { root.removeView(web); web.destroy(); web = null; }
        super.onDestroy();
    }
}
