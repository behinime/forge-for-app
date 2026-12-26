package it.simone.forgearena;

import forge.game.Game;
import forge.game.GameLogEntry;
import forge.game.GameLogEntryType;
import forge.game.GameState;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.zone.ZoneType;

import com.google.common.eventbus.Subscribe;
import forge.game.card.CardView;
import forge.game.event.GameEventCardChangeZone;
import forge.game.zone.ZoneView;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Saves every game to a text file: the two decks, the engine's log line by line, the thoughts the AI pilots print
 * while they decide, the hands at the start of each turn and the result. The files are the material from which
 * the pilots are improved later, so they are written as the game goes: a game that is cut short is kept too.
 */
public final class GameRecorder {
    /** Bump when the layout of the file changes, so the reading tools can tell. */
    static final int FORMAT = 3;
    static final int KEEP = 400;
    private static File dir;
    private static PrintStream realOut;
    private static volatile GameRecorder current;

    private final File file;
    private Writer out;
    private Game game;
    private int written;
    private boolean closed;

    /** Where the files go; also turns the pilots' printing on and listens to it. Call before any AI class loads. */
    public static synchronized void init(String baseDir) {
        if (dir != null) return;
        dir = new File(baseDir, "partite");
        dir.mkdirs();
        System.setProperty("oswald.log", "1");
        realOut = System.out;
        System.setOut(new PrintStream(new OutputStream() {
            private final ByteArrayOutputStream line = new ByteArrayOutputStream();
            @Override public synchronized void write(int b) {
                if (b == '\n') {
                    String s = new String(line.toByteArray(), StandardCharsets.UTF_8);
                    line.reset();
                    GameRecorder r = current;
                    if (r != null && thought(s)) r.line("P " + s);
                    else realOut.println(s);
                } else if (b != '\r') line.write(b);
            }
        }, true));
    }

    /** The lines the pilots print while they decide: thoughts, the reading of the moment, what the memory keeps. */
    private static boolean thought(String s) {
        return s.startsWith("[Oswald]") || s.startsWith("[Meta]") || s.startsWith("[Timing]") || s.startsWith("[Memo]")
                || s.startsWith("[Branch");
    }

    public static File dir() { return dir; }

    private static File[] games() {
        File[] f = dir == null ? null : dir.listFiles((d, n) -> n.endsWith(".txt"));
        if (f == null) return new File[0];
        Arrays.sort(f);
        return f;
    }

    /** The names of the games already sent to who trains the pilots. */
    private static Set<String> sent() {
        Set<String> names = new HashSet<>();
        File f = new File(dir, "inviate.lst");
        if (!f.exists()) return names;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String l;
            while ((l = r.readLine()) != null) if (!l.trim().isEmpty()) names.add(l.trim());
        } catch (IOException ignored) { }
        return names;
    }

    /** The finished games not sent yet. */
    private static List<File> unsentFiles() {
        List<File> list = new ArrayList<>();
        if (dir == null) return list;
        Set<String> done = sent();
        GameRecorder r = current;
        for (File f : games()) {
            if (r != null && r.file.equals(f)) continue;
            if (!done.contains(f.getName())) list.add(f);
        }
        return list;
    }

    /** How many games wait to be sent, and how many of them were played in training mode: "12,3". */
    public static synchronized String unsent() {
        int n = 0, t = 0;
        for (File f : unsentFiles()) { n++; if (f.getName().contains("-training")) t++; }
        return n + "," + t;
    }

    private static List<String> batch = new ArrayList<>();

    /** One zip with the games not sent yet; they are marked as sent only when {@link #markSent()} is called. */
    public static synchronized int exportUnsent(OutputStream to) throws IOException {
        List<File> files = unsentFiles();
        List<String> names = new ArrayList<>();
        try (ZipOutputStream z = new ZipOutputStream(to)) {
            byte[] buf = new byte[1 << 15];
            for (File f : files) {
                z.putNextEntry(new ZipEntry(f.getName()));
                try (InputStream in = new FileInputStream(f)) { int k; while ((k = in.read(buf)) > 0) z.write(buf, 0, k); }
                z.closeEntry();
                names.add(f.getName());
            }
        }
        batch = names;
        return names.size();
    }

    /** The person confirms the last zip went out: its games are not offered again. */
    public static synchronized int markSent() {
        if (dir == null || batch.isEmpty()) return 0;
        Set<String> done = sent();
        done.addAll(batch);
        Set<String> alive = new TreeSet<>();
        for (File f : games()) if (done.contains(f.getName())) alive.add(f.getName());
        try (Writer w = new OutputStreamWriter(new FileOutputStream(new File(dir, "inviate.lst")), StandardCharsets.UTF_8)) {
            for (String n : alive) w.write(n + "\n");
        } catch (IOException e) { return 0; }
        int n = batch.size();
        batch = new ArrayList<>();
        return n;
    }

    public static synchronized int count() {
        File[] f = dir == null ? null : dir.listFiles((d, n) -> n.endsWith(".txt"));
        return f == null ? 0 : f.length;
    }

    /** Starts the file of a new game; the previous one, if still open, is closed as it stands. */
    public static synchronized void begin(String myDeck, String aiDeck, String profile, boolean pilots, String version, boolean training) {
        end("interrotta");
        if (dir == null) return;
        prune();
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
        GameRecorder r = new GameRecorder(new File(dir, "partita-" + stamp + (training ? "-training" : "") + ".txt"));
        try {
            r.out = new OutputStreamWriter(new FileOutputStream(r.file), StandardCharsets.UTF_8);
            r.raw("# DCTrainer, partita salvata\nformato=" + FORMAT + "\napp=" + version + "\ndata=" + stamp
                    + "\nprofilo=" + profile + "\npiloti=" + pilots + "\ntraining=" + training + "\ncomandante_umano=" + commander(myDeck)
                    + "\ncomandante_ia=" + commander(aiDeck) + "\n\n[MAZZO UMANO]\n" + myDeck.trim()
                    + "\n\n[MAZZO IA]\n" + aiDeck.trim()
                    + "\n\n[EVENTI]\n# L = registro del motore, P = pensiero del pilota, S = stato a inizio turno e a fine partita, C = carte spostate (nomi inglesi), B = bug segnalato dal giocatore (poi B+ = cosa vedeva, B= = partita in quel momento)\n");
            r.flush();
            current = r;
        } catch (IOException e) { current = null; }
    }

    /** Follows the game's log from now on. */
    public static void attach(Game g) {
        GameRecorder r = current;
        if (r == null || g == null) return;
        r.game = g;
        r.opening();
        g.subscribeToEvents(r);
        g.getGameLog().addObserver((o, arg) -> r.pump());
        r.pump();
    }

    /** Closes the file with the result. Safe to call twice. */
    public static synchronized void end(String how) {
        GameRecorder r = current;
        current = null;
        if (r != null) r.close(how);
    }

    /** One zip with every saved game, written to the stream (the page's "Esporta"). */
    public static synchronized int export(OutputStream to) throws IOException {
        File[] files = dir == null ? null : dir.listFiles((d, n) -> n.endsWith(".txt"));
        int n = 0;
        try (ZipOutputStream z = new ZipOutputStream(to)) {
            if (files != null) {
                Arrays.sort(files);
                byte[] buf = new byte[1 << 15];
                for (File f : files) {
                    GameRecorder r = current;
                    if (r != null && r.file.equals(f)) r.flush();
                    z.putNextEntry(new ZipEntry(f.getName()));
                    try (InputStream in = new FileInputStream(f)) { int k; while ((k = in.read(buf)) > 0) z.write(buf, 0, k); }
                    z.closeEntry();
                    n++;
                }
            }
        }
        return n;
    }

    /** Deletes the saved games (after an export, when the person asks). */
    public static synchronized int clear() {
        File[] files = dir == null ? null : dir.listFiles((d, n) -> n.endsWith(".txt"));
        int n = 0;
        if (files != null) for (File f : files) {
            GameRecorder r = current;
            if (r != null && r.file.equals(f)) continue;
            if (f.delete()) n++;
        }
        return n;
    }

    /** A note of the person about the game just played: appended to the newest file. */
    public static synchronized void note(String text) {
        File[] files = dir == null ? null : dir.listFiles((d, n) -> n.endsWith(".txt"));
        if (files == null || files.length == 0 || text == null || text.trim().isEmpty()) return;
        Arrays.sort(files);
        GameRecorder r = current;
        if (r != null) { r.line("N " + text.trim().replace('\n', ' ')); return; }
        try (Writer w = new OutputStreamWriter(new FileOutputStream(files[files.length - 1], true), StandardCharsets.UTF_8)) {
            w.write("\n[NOTA]\n" + text.trim() + "\n");
        } catch (IOException ignored) { }
    }

    /**
     * A bug the person reports while playing: written at once in the game's file, with what the page was showing
     * and the whole position in the engine's own state format, so it can be set up again on the bench.
     */
    public static synchronized boolean bug(String text, String shown) {
        GameRecorder r = current;
        if (r == null) return false;
        r.pump();
        r.flushMoves();
        r.line("B " + (text == null || text.trim().isEmpty() ? "(senza descrizione)" : text.trim().replace('\n', ' ')));
        if (shown != null) for (String l : shown.split("\n")) if (!l.trim().isEmpty()) r.line("B+ " + l.trim());
        try {
            GameState st = new GameState();
            st.initFromGame(r.game);
            for (String l : st.toString().split("\n")) if (!l.trim().isEmpty()) r.line("B= " + l.trim());
        } catch (Throwable t) { r.line("B= stato non disponibile: " + t); }
        r.flush();
        return true;
    }

    /** The person's answers to the training questions about the game just played: appended to the newest file. */
    public static synchronized void training(String text) {
        File[] files = games();
        if (files.length == 0 || text == null || text.trim().isEmpty()) return;
        GameRecorder r = current;
        if (r != null) { r.raw("\n[TRAINING]\n" + text.trim() + "\n"); r.flush(); return; }
        try (Writer w = new OutputStreamWriter(new FileOutputStream(files[files.length - 1], true), StandardCharsets.UTF_8)) {
            w.write("\n[TRAINING]\n" + text.trim() + "\n");
        } catch (IOException ignored) { }
    }

    static String commander(String deck) {
        boolean in = false;
        StringBuilder sb = new StringBuilder();
        for (String l : deck.split("\\r?\\n")) {
            l = l.trim();
            if (l.startsWith("[")) { in = l.equalsIgnoreCase("[Commander]"); continue; }
            if (!in || l.isEmpty()) continue;
            String n = l.replaceFirst("^\\d+\\s*x?\\s+", "").replaceFirst("\\|.*$", "").trim();
            if (sb.length() > 0) sb.append(" + ");
            sb.append(n);
        }
        return sb.toString();
    }

    private GameRecorder(File file) { this.file = file; }

    private static void prune() {
        File[] files = dir.listFiles((d, n) -> n.endsWith(".txt"));
        if (files == null || files.length < KEEP) return;
        Arrays.sort(files);
        for (int i = 0; i <= files.length - KEEP; i++) files[i].delete();
    }

    private synchronized void raw(String s) {
        if (closed || out == null) return;
        try { out.write(s); } catch (IOException ignored) { }
    }

    private synchronized void line(String s) {
        raw(s + "\n");
    }

    private synchronized void flush() {
        try { if (out != null && !closed) out.flush(); } catch (IOException ignored) { }
    }

    /** Writes the log entries that came since the last call (the engine lists the newest first). */
    private synchronized void pump() {
        if (closed || game == null) return;
        try {
            List<GameLogEntry> all = game.getGameLog().getLogEntries(null);
            int fresh = all.size() - written;
            for (int i = fresh - 1; i >= 0; i--) {
                GameLogEntry e = all.get(i);
                String l = "L " + e.type() + " | " + String.valueOf(e.message()).replace('\n', ' ');
                // a step where nothing happens is not worth a line: it is written only when something follows
                if (e.type() == GameLogEntryType.PHASE) { flushMoves(); phase = l; continue; }
                if (e.type() == GameLogEntryType.TURN) { flushMoves(); phase = null; } else event();
                line(l);
                if (e.type() == GameLogEntryType.TURN) state();
            }
            written = all.size();
            if (fresh > 0) flush();
        } catch (Throwable ignored) { }
    }

    private String phase, moveKey;
    private final List<String> moved = new ArrayList<>();

    /** Before writing something that happened: the step it happened in, then the cards that moved before it. */
    private void event() {
        if (phase != null) { line(phase); phase = null; }
        flushMoves();
    }

    private void flushMoves() {
        if (moved.isEmpty()) return;
        if (phase != null) { line(phase); phase = null; }
        line("C " + moveKey + ": " + String.join("; ", moved));
        moved.clear();
    }

    /** The hands dealt before the recorder was listening. */
    private synchronized void opening() {
        for (Player p : game.getPlayers()) {
            if (p.getCardsIn(ZoneType.Hand).isEmpty()) continue;
            List<String> names = new ArrayList<>();
            for (Card c : p.getCardsIn(ZoneType.Hand)) names.add(c.getName());
            line("C " + p.getName() + " mano iniziale: " + String.join("; ", names));
        }
    }

    /** Draws, searches, exiles, hands put back by a mulligan: the engine's log does not name those cards. */
    @Subscribe
    public synchronized void onMove(GameEventCardChangeZone ev) {
        try {
            if (closed || ev.card() == null || ev.to() == null) return;
            ZoneType from = ev.from() == null ? null : ev.from().zoneType(), to = ev.to().zoneType();
            if (from == to || from == ZoneType.Stack || to == ZoneType.Stack) return;
            ZoneView owner = ev.from() == null ? ev.to() : ev.from();
            String key = (owner.player() == null ? "?" : owner.player().getName()) + " " + (from == null ? "nuova" : from) + ">" + to;
            pump();
            if (!key.equals(moveKey)) flushMoves();
            moveKey = key;
            CardView c = ev.card();
            moved.add(c.getOracleName());
        } catch (Throwable ignored) { }
    }

    /** Both hands and the table in numbers: what the log alone does not say. */
    private void state() {
        try {
            StringBuilder sb = new StringBuilder("S T").append(game.getPhaseHandler().getTurn());
            for (Player p : game.getPlayers()) {
                sb.append(" | ").append(p.getName()).append(" vita=").append(p.getLife())
                        .append(" terre=").append(p.getLandsInPlay().size())
                        .append(" mazzo=").append(p.getCardsIn(ZoneType.Library).size()).append(" mano=[");
                boolean first = true;
                for (Card c : p.getCardsIn(ZoneType.Hand)) {
                    if (!first) sb.append("; ");
                    sb.append(c.getName());
                    first = false;
                }
                sb.append("] tavolo=[");
                first = true;
                for (Card c : p.getCardsIn(ZoneType.Battlefield)) {
                    if (c.isLand()) continue;
                    if (!first) sb.append("; ");
                    sb.append(c.getName());
                    first = false;
                }
                sb.append(']');
            }
            line(sb.toString());
        } catch (Throwable ignored) { }
    }

    private synchronized void close(String how) {
        if (closed) return;
        pump();
        flushMoves();
        if (game != null) state();
        StringBuilder sb = new StringBuilder("\n[ESITO]\nfine=").append(how).append('\n');
        try {
            if (game != null) {
                sb.append("turno=").append(game.getPhaseHandler().getTurn()).append('\n');
                if (game.getOutcome() != null) {
                    sb.append("vincitore=").append(game.getOutcome().isDraw() ? "pareggio"
                            : game.getOutcome().getWinningLobbyPlayer() == null ? "?" : game.getOutcome().getWinningLobbyPlayer().getName()).append('\n');
                }
                for (Player p : game.getRegisteredPlayers()) sb.append(p.getName()).append(" vita=").append(p.getLife()).append('\n');
            }
        } catch (Throwable ignored) { }
        raw(sb.toString());
        try { out.close(); } catch (IOException ignored) { }
        closed = true;
    }
}
