package it.simone.forgearena;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Plays a whole game as the "human" through the JSON bridge, with simple random choices. */
public class BotDriver {
    public static void main(String[] a) throws Exception {
        System.out.println(SimRunner.init(a[0]));
        String d1 = new String(Files.readAllBytes(Paths.get(a[1])), "UTF-8");
        String d2 = new String(Files.readAllBytes(Paths.get(a[2])), "UTF-8");
        long seed = a.length > 3 ? Long.parseLong(a[3]) : 1;
        Random rnd = new Random(seed);
        forge.util.MyRandom.setRandom(new Random(seed));
        BlockingQueue<String> q = new LinkedBlockingQueue<>();
        ArenaMatch.start(d1, d2, "Tu", System.getProperty("prof", "Default"), q::add);
        Map<String,Integer> kinds = new TreeMap<>();
        Set<String> prompts = new TreeSet<>();
        long t0 = System.currentTimeMillis(); int actions = 0; JsonObject last = null; int idle = 0;
        while (System.currentTimeMillis() - t0 < 240_000) {
            String m = q.poll(1500, TimeUnit.MILLISECONDS);
            if (m == null) {
                // nothing new: act on last state
                if (last != null && ++idle < 50) { act(last, rnd); actions++; }
                else if (idle >= 50) { System.out.println("STALL, last prompt: " + (last == null ? null : last.get("prompt"))); break; }
                continue;
            }
            idle = 0;
            JsonObject o = JsonParser.parseString(m).getAsJsonObject();
            String t = o.get("t").getAsString();
            kinds.merge(t + (t.equals("ask") ? ":" + o.get("kind").getAsString() : ""), 1, Integer::sum);
            if (t.equals("error")) { System.out.println("ERROR " + o.get("msg").getAsString()); }
            if (t.equals("message")) System.out.println("MSG " + o.get("message").getAsString());
            if (t.equals("gameover")) { System.out.println("GAMEOVER " + o); break; }
            if (t.equals("state")) { last = o; prompts.add(o.get("prompt").getAsString().replace('\n',' ')); }
            if (t.equals("ask")) {
                prompts.add("ASK " + o.get("kind").getAsString() + ": " + o.get("title").getAsString());
                JsonElement v = answer(o, rnd);
                JsonObject ans = new JsonObject(); ans.addProperty("a", "answer"); ans.add("q", o.get("q")); ans.add("v", v);
                ArenaMatch.action(ans.toString()); actions++;
            }
        }
        System.out.println("time " + (System.currentTimeMillis() - t0) + " ms, actions " + actions);
        System.out.println("messages " + kinds);
        if (last != null) {
            for (JsonElement p : last.getAsJsonArray("players")) { JsonObject pj = p.getAsJsonObject(); System.out.println(pj.get("name") + " life " + pj.get("life") + " bf " + pj.getAsJsonArray("battlefield").size()); }
            System.out.println("turn " + last.get("turn") + " phase " + last.get("phase"));
        }
        System.out.println("PROMPTS:"); int i = 0; for (String p : prompts) { if (i++ < 60) System.out.println("  " + p); }
        System.exit(0);
    }

    static void act(JsonObject s, Random rnd) {
        JsonObject b = s.getAsJsonObject("buttons");
        List<Integer> act = new ArrayList<>(), sel = new ArrayList<>();
        for (JsonElement p : s.getAsJsonArray("players")) {
            JsonObject pj = p.getAsJsonObject();
            for (String z : new String[]{"hand", "battlefield", "command"})
                for (JsonElement c : pj.getAsJsonArray(z)) {
                    JsonObject cj = c.getAsJsonObject();
                    if (cj.get("act").getAsBoolean()) act.add(cj.get("id").getAsInt());
                    if (cj.get("sel").getAsBoolean()) sel.add(cj.get("id").getAsInt());
                }
        }
        JsonObject a = new JsonObject();
        int r = rnd.nextInt(10);
        if (!sel.isEmpty() && r < 4) { a.addProperty("a", "card"); a.addProperty("id", sel.get(rnd.nextInt(sel.size()))); }
        else if (!act.isEmpty() && r < 6) { a.addProperty("a", "card"); a.addProperty("id", act.get(rnd.nextInt(act.size()))); }
        else if (b.get("e1").getAsBoolean() && r < 9) a.addProperty("a", "ok");
        else if (b.get("e2").getAsBoolean()) a.addProperty("a", "cancel");
        else if (b.get("e1").getAsBoolean()) a.addProperty("a", "ok");
        else { a.addProperty("a", "refresh"); }
        ArenaMatch.action(a.toString());
    }

    static JsonElement answer(JsonObject o, Random rnd) {
        String k = o.get("kind").getAsString();
        switch (k) {
            case "choose": {
                int n = o.getAsJsonArray("options").size(), min = o.get("min").getAsInt(), max = o.get("max").getAsInt();
                int cnt = Math.min(n, Math.max(min, Math.min(max, min == 0 ? rnd.nextInt(2) : min)));
                List<Integer> idx = new ArrayList<>(); for (int i = 0; i < n; i++) idx.add(i); Collections.shuffle(idx, rnd);
                JsonArray r = new JsonArray(); for (int i = 0; i < cnt; i++) r.add(idx.get(i)); return r;
            }
            case "order": { int n = o.getAsJsonArray("options").size(); JsonArray r = new JsonArray(); for (int i = n - 1; i >= 0; i--) r.add(i); return r; }
            case "buttons": return new JsonPrimitive(rnd.nextInt(o.getAsJsonArray("choices").size()));
            case "distribute": { JsonArray r = new JsonArray(); for (JsonElement t : o.getAsJsonArray("targets")) r.add(t.getAsJsonObject().get("value")); return r; }
            case "input": return o.has("choices") ? o.getAsJsonArray("choices").get(0) : new JsonPrimitive(o.get("initial").getAsString().isEmpty() ? "1" : o.get("initial").getAsString());
        }
        return JsonNull.INSTANCE;
    }
}
