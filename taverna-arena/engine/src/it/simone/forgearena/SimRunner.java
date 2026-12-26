package it.simone.forgearena;

import forge.deck.Deck;
import forge.deck.io.DeckSerializer;
import forge.game.Game;
import forge.game.GameLogEntry;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.Match;
import forge.game.player.RegisteredPlayer;
import forge.gui.GuiBase;
import forge.model.FModel;
import forge.player.GamePlayerUtil;
import forge.util.FileSection;

import java.util.*;

/** Proof step: plays one Duel Commander game AI vs AI inside the app and returns the log. */
public final class SimRunner {
    private static boolean initialized = false;

    /**
     * How the expert level thinks. The pilots read these once, when their classes load, so this must come before
     * {@link #init}: a change is taken at the next start of the app. Always on: reading the opponent from the
     * typical lists of their commander, card roles, the thoughts on the right moment. deep: before a decisive
     * play the pilot also tries the choices on copies of the game (slow on a phone).
     */
    public static synchronized void pilot(boolean deep) {
        if (initialized) return;
        for (String k : new String[] {"oswald.read", "oswald.tags", "meta.read", "pilot.timing"}) System.setProperty(k, "true");
        if (deep) {
            System.setProperty("meta.think", "true");
            System.setProperty("oswald.think", "true");
            System.setProperty("oswald.decisive", "true");
            System.setProperty("meta.branch", "2");
            System.setProperty("oswald.branch", "2");
            System.setProperty("oswald.branchTurns", "8");
            System.setProperty("oswald.branchPoints", "1");
            System.setProperty("oswald.branchPlays", "2");
        }
    }

    public static synchronized String init(String assetsDir) {
        if (initialized) return "già pronto";
        long t = System.currentTimeMillis();
        if (!assetsDir.endsWith("/")) assetsDir += "/";
        java.io.File prefs = new java.io.File(assetsDir + "data/preferences/forge.preferences");
        if (!prefs.exists()) {
            prefs.getParentFile().mkdirs();
            try (java.io.Writer w = new java.io.FileWriter(prefs)) {
                w.write("DECKGEN_CARDBASED=false\nUI_LANGUAGE=it-IT\n");
            } catch (java.io.IOException e) { throw new RuntimeException(e); }
        }
        GameRecorder.init(new java.io.File(assetsDir).getParent());
        GuiBase.setInterface(new ArenaGui(assetsDir));
        FModel.initialize(null, null);
        forge.localinstance.properties.ForgePreferences fp = FModel.getPreferences();
        fp.setPref(forge.localinstance.properties.ForgePreferences.FPref.UI_RECORD_REPLAYS, false);
        // our page has no library panel: let Forge ask library/revealed-hand/scry choices through choice lists
        fp.setPref(forge.localinstance.properties.ForgePreferences.FPref.UI_SELECT_FROM_CARD_DISPLAYS, false);
        fp.setPref(forge.localinstance.properties.ForgePreferences.FPref.UI_SHOW_ACTIONABLE_HIGHLIGHTS, true);
        fp.setPref(forge.localinstance.properties.ForgePreferences.FPref.UI_SHOW_AUTOTAP_PREVIEW, true);
        fp.save();
        initialized = true;
        return "Motore pronto in " + (System.currentTimeMillis() - t) + " ms";
    }

    /** Printings whose own name is the asked name. Forge also indexes cards by an alternate face
     *  (e.g. "Seething Song" also finds "Blazing Firesinger"), which must never replace the real card. */
    static List<forge.item.PaperCard> exactPrints(String name) {
        List<forge.item.PaperCard> all;
        try { all = FModel.getMagicDb().getCommonCards().getAllCards(name); } catch (Exception e) { return new ArrayList<>(); }
        if (all == null) return new ArrayList<>();
        List<forge.item.PaperCard> exact = new ArrayList<>();
        for (forge.item.PaperCard pc : all) {
            String n = pc.getName();
            if (n.equalsIgnoreCase(name) || n.toLowerCase().startsWith(name.toLowerCase() + " // ")) exact.add(pc);
        }
        return exact.isEmpty() ? all : exact;
    }

    /** Keeps "Name|SET|[num]" only when the engine knows that printing of that exact card;
     *  otherwise falls back to the set, to an exact-name printing, or to the name. */
    static String sanitizeLine(String line) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+)\\s*x?\\s+([^|]+?)(?:\\|([^|]+?)(?:\\|\\[?([^\\]]+?)\\]?)?)?\\s*$").matcher(line.trim());
        if (!m.matches()) return line;
        String qty = m.group(1), name = m.group(2).trim(), set = m.group(3) == null ? null : m.group(3).trim(), num = m.group(4);
        try {
            List<forge.item.PaperCard> all = FModel.getMagicDb().getCommonCards().getAllCards(name);
            List<forge.item.PaperCard> exact = exactPrints(name);
            if (exact.isEmpty()) return line;
            String real = exact.get(0).getName();
            if (set != null) {
                boolean setOk = false;
                for (forge.item.PaperCard pc : exact) {
                    if (!pc.getEdition().equalsIgnoreCase(set)) continue;
                    setOk = true;
                    if (num != null && num.equalsIgnoreCase(pc.getCollectorNumber())) return qty + " " + real + "|" + pc.getEdition() + "|[" + pc.getCollectorNumber() + "]";
                }
                if (setOk) return qty + " " + real + "|" + set.toUpperCase();
            }
            if (all != null && all.size() > exact.size()) {
                // the name is shared with an alternate face: pin an exact printing so Forge cannot pick the other card
                forge.item.PaperCard pc = exact.get(0);
                return qty + " " + real + "|" + pc.getEdition() + "|[" + pc.getCollectorNumber() + "]";
            }
            return qty + " " + real;
        } catch (Exception ignored) { }
        return qty + " " + name;
    }

    public static Deck parseDeck(String text) {
        List<String> lines = new ArrayList<>();
        for (String l : text.split("\\r?\\n")) lines.add(l.startsWith("[") || l.contains("=") ? l : sanitizeLine(l));
        return DeckSerializer.fromSections(FileSection.parseSections(lines));
    }

    public static synchronized String playAiVsAi(String deck1, String deck2, long seed) {
        StringBuilder out = new StringBuilder();
        long t = System.currentTimeMillis();
        forge.util.MyRandom.setRandom(new Random(seed));
        GameType type = GameType.DuelCommander;
        GameRules rules = new GameRules(type);
        rules.setAppliedVariants(EnumSet.of(type));
        List<RegisteredPlayer> pp = new ArrayList<>();
        String[] decks = {deck1, deck2};
        for (int i = 0; i < 2; i++) {
            Deck d = parseDeck(decks[i]);
            RegisteredPlayer rp = RegisteredPlayer.forVariants(2, EnumSet.of(type), d, null, false, null, null);
            rp.setPlayer(GamePlayerUtil.createAiPlayer("IA " + (i + 1) + " (" + d.getName() + ")", i, ""));
            pp.add(rp);
        }
        Match mc = new Match(rules, pp, "Prova");
        Game g = mc.createGame();
        g.setNoGUIUser();
        mc.startGame(g);
        List<GameLogEntry> log = g.getGameLog().getLogEntries(null);
        Collections.reverse(log);
        for (GameLogEntry l : log) out.append(l).append('\n');
        out.append("\nDurata: ").append(System.currentTimeMillis() - t).append(" ms\n");
        if (g.getOutcome() != null && !g.getOutcome().isDraw())
            out.append("Vince: ").append(g.getOutcome().getWinningLobbyPlayer().getName()).append('\n');
        return out.toString();
    }

    public static void main(String[] a) throws Exception {
        System.out.println(init(a[0]));
        String d1 = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(a[1])), "UTF-8");
        String d2 = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(a[2])), "UTF-8");
        String r = playAiVsAi(d1, d2, 7);
        System.out.println(r.substring(Math.max(0, r.length() - 600)));
    }
}
