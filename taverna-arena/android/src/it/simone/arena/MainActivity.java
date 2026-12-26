package it.simone.arena;

import android.app.Activity;
import android.app.ActivityManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.JSONObject;

import java.io.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class MainActivity extends Activity {
    static final String HOST = "appassets.androidplatform.net";
    static final String RES_VERSION = "10";
    WebView web;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Window w = getWindow();
        w.setStatusBarColor(Color.parseColor("#1c1714"));
        w.setNavigationBarColor(Color.parseColor("#1c1714"));
        w.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#1c1714"));
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setTextZoom(100);
        web.addJavascriptInterface(new Bridge(), "Arena");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (!HOST.equals(u.getHost())) return null;
                String path = u.getPath();
                if (path == null || path.length() <= 1) path = "/index.html";
                try {
                    InputStream in = getAssets().open("web" + path);
                    String mime = path.endsWith(".html") ? "text/html" : path.endsWith(".js") ? "application/javascript" : path.endsWith(".css") ? "text/css" : path.endsWith(".png") ? "image/png" : "application/octet-stream";
                    return new WebResourceResponse(mime, "utf-8", in);
                } catch (Exception e) {
                    return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, null);
                }
            }
        });
        web.loadUrl("https://" + HOST + "/index.html");
    }

    void js(final String fn, final String arg) {
        final String q = JSONObject.quote(arg);
        runOnUiThread(() -> web.evaluateJavascript(fn + "(" + q + ")", null));
    }

    /** Forge needs a deep stack: run engine work on a thread with 128 MB stack. */
    void bg(Runnable r) {
        new Thread(null, () -> {
            try { r.run(); }
            catch (Throwable t) {
                StringWriter sw = new StringWriter();
                t.printStackTrace(new PrintWriter(sw));
                js("onError", sw.toString());
            }
        }, "forge", 128L << 20).start();
    }

    String forgeDir() { return new File(getFilesDir(), "forge").getAbsolutePath() + "/"; }

    void extractRes() throws IOException {
        File dir = new File(forgeDir());
        File marker = new File(dir, "res.version");
        if (marker.exists()) {
            try (BufferedReader r = new BufferedReader(new FileReader(marker))) {
                if (RES_VERSION.equals(r.readLine())) return;
            }
        }
        js("onStatus", "Primo avvio: preparo i dati delle carte...");
        try (ZipInputStream z = new ZipInputStream(new BufferedInputStream(getAssets().open("res.zip"), 1 << 16))) {
            ZipEntry e; byte[] buf = new byte[1 << 16]; int n = 0;
            while ((e = z.getNextEntry()) != null) {
                File f = new File(dir, e.getName());
                if (!f.getCanonicalPath().startsWith(dir.getCanonicalPath())) continue;
                if (e.isDirectory()) { f.mkdirs(); continue; }
                f.getParentFile().mkdirs();
                try (OutputStream o = new FileOutputStream(f)) { int k; while ((k = z.read(buf)) > 0) o.write(buf, 0, k); }
                if (++n % 200 == 0) js("onStatus", "Primo avvio: preparo i dati delle carte... (" + n + " file)");
            }
        }
        try (Writer wr = new FileWriter(marker)) { wr.write(RES_VERSION); }
    }

    String asset(String name) throws IOException {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int k;
            while ((k = in.read(buf)) > 0) b.write(buf, 0, k);
            return b.toString("UTF-8");
        }
    }

    void push(final String json) {
        runOnUiThread(() -> web.evaluateJavascript("window.onArena(" + JSONObject.quote(json) + ")", null));
    }

    static final int REQ_EXPORT = 41;

    /** The person chose where to save the zip of the saved games: write it there. */
    @Override
    protected void onActivityResult(int req, int res, android.content.Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_EXPORT) return;
        if (res != RESULT_OK || data == null || data.getData() == null) { js("onLogsExported", "annullato"); return; }
        final Uri uri = data.getData();
        new Thread(() -> {
            try (OutputStream o = getContentResolver().openOutputStream(uri)) {
                int n = it.simone.forgearena.GameRecorder.export(o);
                js("onLogsExported", "ok:" + n);
            } catch (Throwable t) { js("onLogsExported", "errore: " + t); }
        }, "export").start();
    }

    /**
     * Zips the games not sent yet into the phone's Download folder and opens the mail app with the zip attached,
     * addressed to who trains the pilots. The page then asks whether the mail went out before marking them sent.
     */
    void sendUnsent() {
        new Thread(() -> {
            try {
                if (android.os.Build.VERSION.SDK_INT < 29) { js("onDataSent", "vecchio"); return; }
                String to = asset("invio.txt").trim();
                String name = "dctrainer-dati-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.ROOT).format(new java.util.Date()) + ".zip";
                android.content.ContentValues v = new android.content.ContentValues();
                v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/zip");
                v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/DCTrainer");
                final Uri uri = getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) { js("onDataSent", "errore: non riesco a creare il file"); return; }
                final int n;
                try (OutputStream o = getContentResolver().openOutputStream(uri)) {
                    n = it.simone.forgearena.GameRecorder.exportUnsent(o);
                }
                if (n == 0) { getContentResolver().delete(uri, null, null); js("onDataSent", "vuoto"); return; }
                final android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_SEND);
                i.setType("application/zip");
                i.putExtra(android.content.Intent.EXTRA_EMAIL, new String[] {to});
                i.putExtra(android.content.Intent.EXTRA_SUBJECT, "DCTrainer: " + n + " partite");
                i.putExtra(android.content.Intent.EXTRA_TEXT, "In allegato " + n + " partite giocate con DCTrainer "
                        + it.simone.forgearena.ArenaMatch.VERSION + " (" + android.os.Build.MODEL + ").");
                i.putExtra(android.content.Intent.EXTRA_STREAM, uri);
                i.setClipData(android.content.ClipData.newRawUri("partite", uri));
                i.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                // only mail apps answer
                i.setSelector(new android.content.Intent(android.content.Intent.ACTION_SENDTO, Uri.parse("mailto:")));
                runOnUiThread(() -> {
                    try { startActivity(i); js("onDataSent", "ok:" + n + ":" + name); }
                    catch (Throwable t) { js("onDataSent", "nomail:" + n + ":" + name); }
                });
            } catch (Throwable t) { js("onDataSent", "errore: " + t); }
        }, "send").start();
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.handleAndroidBack && window.handleAndroidBack()", v -> {
            if (!"true".equals(v)) runOnUiThread(MainActivity.super::onBackPressed);
        });
    }

    class Bridge {
        @JavascriptInterface
        public String deviceInfo() {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            Runtime rt = Runtime.getRuntime();
            return "RAM " + (mi.totalMem >> 20) + " MB, app " + (rt.maxMemory() >> 20) + " MB, core " + rt.availableProcessors();
        }

        @JavascriptInterface
        public void prepare() {
            bg(() -> {
                try { extractRes(); } catch (IOException e) { throw new RuntimeException(e); }
                js("onStatus", "Avvio il motore Forge...");
                String r = it.simone.forgearena.SimRunner.init(forgeDir());
                js("onReady", r);
            });
        }

        /** Before prepare: how the expert level thinks (see SimRunner.pilot). */
        @JavascriptInterface
        public void options(final boolean deep) {
            try { it.simone.forgearena.SimRunner.pilot(deep); } catch (Throwable ignored) { }
        }

        @JavascriptInterface
        public void startTraining(final String myDeck, final String aiDeck, final String profile, final boolean training) {
            bg(() -> it.simone.forgearena.ArenaMatch.start(myDeck, aiDeck, "Tu", profile, training, MainActivity.this::push));
        }

        @JavascriptInterface
        public void training(final String text) {
            try { it.simone.forgearena.GameRecorder.training(text); } catch (Throwable ignored) { }
        }

        /** "12,3": games not sent yet, and how many of them are training games. */
        @JavascriptInterface
        public String unsent() {
            try { return it.simone.forgearena.GameRecorder.unsent(); } catch (Throwable t) { return "0,0"; }
        }

        @JavascriptInterface
        public void sendUnsent() { MainActivity.this.sendUnsent(); }

        @JavascriptInterface
        public int markSent() {
            try { return it.simone.forgearena.GameRecorder.markSent(); } catch (Throwable t) { return 0; }
        }

        @JavascriptInterface
        public void start(final String myDeck, final String aiDeck, final String profile) {
            bg(() -> it.simone.forgearena.ArenaMatch.start(myDeck, aiDeck, "Tu", profile, MainActivity.this::push));
        }

        @JavascriptInterface
        public void action(final String json) {
            it.simone.forgearena.ArenaMatch.action(json);
        }

        @JavascriptInterface
        public boolean trained(final String deck) {
            try { return it.simone.forgearena.ArenaMatch.trained(deck); } catch (Throwable t) { return false; }
        }

        @JavascriptInterface
        public int logCount() {
            try { return it.simone.forgearena.GameRecorder.count(); } catch (Throwable t) { return 0; }
        }

        @JavascriptInterface
        public void exportLogs() {
            runOnUiThread(() -> {
                try {
                    android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(android.content.Intent.CATEGORY_OPENABLE);
                    i.setType("application/zip");
                    i.putExtra(android.content.Intent.EXTRA_TITLE, "taverna-arena-partite-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.ROOT).format(new java.util.Date()) + ".zip");
                    startActivityForResult(i, REQ_EXPORT);
                } catch (Throwable t) { js("onLogsExported", "errore: " + t); }
            });
        }

        @JavascriptInterface
        public int clearLogs() {
            try { return it.simone.forgearena.GameRecorder.clear(); } catch (Throwable t) { return 0; }
        }

        /** A bug reported while playing: goes into the game's file with the position of that moment. */
        @JavascriptInterface
        public boolean bug(final String text, final String shown) {
            try { return it.simone.forgearena.GameRecorder.bug(text, shown); } catch (Throwable ignored) { return false; }
        }

        @JavascriptInterface
        public void note(final String text) {
            try { it.simone.forgearena.GameRecorder.note(text); } catch (Throwable ignored) { }
        }

        @JavascriptInterface
        public String cardInfo(final String namesJson) {
            try { return it.simone.forgearena.CardInfo.lookup(namesJson); }
            catch (Throwable t) { return "{}"; }
        }
    }
}
