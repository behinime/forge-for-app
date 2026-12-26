package it.simone.forgearena;

import com.sun.net.httpserver.*;
import java.io.*;
import java.net.InetSocketAddress;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Desktop test bench: serves the web UI and bridges it to the real engine over HTTP (long polling). */
public class DevServer {
    static final BlockingQueue<String> outbox = new LinkedBlockingQueue<>();
    public static void main(String[] a) throws Exception {
        Path web = Paths.get(a[1]);
        SimRunner.pilot(Boolean.getBoolean("arena.deep"));
        System.out.println(SimRunner.init(a[0]));
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", Integer.parseInt(a[2])), 0);
        s.setExecutor(Executors.newCachedThreadPool());
        s.createContext("/api/poll", ex -> {
            List<String> msgs = new ArrayList<>();
            try { String m = outbox.poll(20, TimeUnit.SECONDS); if (m != null) { msgs.add(m); outbox.drainTo(msgs); } } catch (InterruptedException ignored) {}
            reply(ex, 200, "application/json", ("[" + String.join(",", msgs) + "]").getBytes("UTF-8"));
        });
        s.createContext("/api/call", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), "UTF-8");
            String path = ex.getRequestURI().getPath();
            String res = "";
            try {
                com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(body).getAsJsonObject();
                String fn = o.get("fn").getAsString();
                if (fn.equals("start")) {
                    final String d1 = o.get("my").getAsString(), d2 = o.get("ai").getAsString(), prof = o.has("profile") ? o.get("profile").getAsString() : "Default";
                    final boolean tr = o.has("training") && o.get("training").getAsBoolean();
                    new Thread(null, () -> ArenaMatch.start(d1, d2, "Tu", prof, tr, outbox::add), "starter", 64L << 20).start();
                } else if (fn.equals("action")) {
                    ArenaMatch.action(o.get("json").getAsString());
                } else if (fn.equals("state")) {
                    forge.game.GameState st = new forge.game.GameState();
                    st.parse(java.util.Arrays.asList(o.get("text").getAsString().split("\n")));
                    forge.game.Game g = ArenaMatch.getMatch().getGame();
                    st.applyToGame(g);
                    ArenaMatch.getGui().refreshField();
                    res = "{\"ok\":true}";
                } else if (fn.equals("trained")) {
                    res = String.valueOf(ArenaMatch.trained(o.get("deck").getAsString()));
                } else if (fn.equals("logCount")) {
                    res = String.valueOf(GameRecorder.count());
                } else if (fn.equals("clearLogs")) {
                    res = String.valueOf(GameRecorder.clear());
                } else if (fn.equals("note")) {
                    GameRecorder.note(o.get("text").getAsString());
                } else if (fn.equals("bug")) {
                    res = String.valueOf(GameRecorder.bug(o.get("text").getAsString(), o.get("shown").getAsString()));
                } else if (fn.equals("training")) {
                    GameRecorder.training(o.get("text").getAsString());
                } else if (fn.equals("unsent")) {
                    res = "\"" + GameRecorder.unsent() + "\"";
                } else if (fn.equals("sendUnsent")) {
                    java.io.File z = new java.io.File(GameRecorder.dir(), "../da-inviare.zip");
                    try (java.io.OutputStream os = new java.io.FileOutputStream(z)) { res = "\"ok:" + GameRecorder.exportUnsent(os) + ":da-inviare.zip\""; }
                } else if (fn.equals("markSent")) {
                    res = String.valueOf(GameRecorder.markSent());
                } else if (fn.equals("exportLogs")) {
                    java.io.File z = new java.io.File(GameRecorder.dir(), "../partite.zip");
                    try (java.io.OutputStream os = new java.io.FileOutputStream(z)) { res = "\"ok:" + GameRecorder.export(os) + "\""; }
                } else if (fn.equals("cardInfo")) {
                    res = CardInfo.lookup(o.get("names").getAsString());
                }
            } catch (Exception e) { res = "{\"error\":\"" + e + "\"}"; }
            reply(ex, 200, "application/json", res.getBytes("UTF-8"));
        });
        s.createContext("/", ex -> {
            String p = ex.getRequestURI().getPath();
            if (p.equals("/")) p = "/index.html";
            Path f = web.resolve(p.substring(1)).normalize();
            if (!f.startsWith(web) || !Files.exists(f)) { reply(ex, 404, "text/plain", "no".getBytes()); return; }
            String mime = p.endsWith(".html") ? "text/html" : p.endsWith(".js") ? "application/javascript" : p.endsWith(".css") ? "text/css" : p.endsWith(".dck") ? "text/plain" : "application/octet-stream";
            reply(ex, 200, mime + "; charset=utf-8", Files.readAllBytes(f));
        });
        s.start();
        System.out.println("DevServer on " + a[2]);
    }
    static void reply(HttpExchange ex, int code, String type, byte[] b) throws IOException {
        ex.getResponseHeaders().add("Content-Type", type);
        ex.sendResponseHeaders(code, b.length);
        try (OutputStream o = ex.getResponseBody()) { o.write(b); }
    }
}
