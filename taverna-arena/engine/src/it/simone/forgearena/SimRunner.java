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
        GuiBase.setInterface(new ArenaGui(assetsDir));
        FModel.initialize(null, null);
        forge.localinstance.properties.ForgePreferences fp = FModel.getPreferences();
        fp.setPref(forge.localinstance.properties.ForgePreferences.FPref.UI_RECORD_REPLAYS, false);
        fp.setPref(forge.localinstance.properties.ForgePreferences.FPref.UI_SHOW_ACTIONABLE_HIGHLIGHTS, true);
        fp.setPref(forge.localinstance.properties.ForgePreferences.FPref.UI_SHOW_AUTOTAP_PREVIEW, true);
        fp.save();
        initialized = true;
        return "Motore pronto in " + (System.currentTimeMillis() - t) + " ms";
    }

    /** Keeps "Name|SET|[num]" only when the engine knows that printing; otherwise falls back to the set or to the name. */
    static String sanitizeLine(String line) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+)\\s+([^|]+)\\|([^|]+)(?:\\|\\[([^\\]]+)\\])?\\s*$").matcher(line.trim());
        if (!m.matches()) return line;
        String qty = m.group(1), name = m.group(2).trim(), set = m.group(3).trim(), num = m.group(4);
        try {
            List<forge.item.PaperCard> all = FModel.getMagicDb().getCommonCards().getAllCards(name);
            boolean setOk = false;
            for (forge.item.PaperCard pc : all) {
                if (!pc.getEdition().equalsIgnoreCase(set)) continue;
                setOk = true;
                if (num != null && num.equalsIgnoreCase(pc.getCollectorNumber())) return qty + " " + name + "|" + pc.getEdition() + "|[" + pc.getCollectorNumber() + "]";
            }
            if (setOk) return qty + " " + name + "|" + set.toUpperCase();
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
