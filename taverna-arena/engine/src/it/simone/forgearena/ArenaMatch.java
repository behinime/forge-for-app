package it.simone.forgearena;

import forge.deck.Deck;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.player.RegisteredPlayer;
import forge.gamemodes.match.HostedMatch;
import forge.gui.GuiBase;
import forge.player.GamePlayerUtil;

import java.util.*;

/** Starts a Duel Commander game: the human (web page) against Forge's AI. */
public final class ArenaMatch {
    private static volatile HostedMatch current;
    private static volatile WebGuiGame gui;

    public static WebGuiGame getGui() { return gui; }
    public static HostedMatch getMatch() { return current; }

    /** aiProfile: "Cautious" (easy), "Default" (normal), "Hard" (hard)... */
    public static void start(String myDeck, String aiDeck, String myName, String aiProfile, WebGuiGame.Transport transport) {
        start(myDeck, aiDeck, myName, aiProfile, false, transport);
    }

    /** training: the person will answer the questions about the game at its end; the file is marked. */
    public static synchronized void start(String myDeck, String aiDeck, String myName, String aiProfile, boolean training, WebGuiGame.Transport transport) {
        if (gui != null) { try { gui.releasePending(); gui.concedeIfRunning(); gui.releasePending(); } catch (Throwable ignored) { } }
        if (current != null) { try { current.endCurrentGame(); } catch (Throwable ignored) { } }
        // "Experimental" is the expert level: Forge's search AI plus the pilots trained deck by deck
        final boolean expert = "Experimental".equals(aiProfile);
        forge.ai.simulation.MetaPilot.enabled = expert;
        GameRecorder.begin(myDeck, aiDeck, aiProfile == null || aiProfile.isEmpty() ? "Default" : aiProfile, expert && trained(aiDeck), VERSION, training && expert);
        GameType type = GameType.DuelCommander;
        GameRules rules = new GameRules(type);
        rules.setAppliedVariants(EnumSet.of(type));
        rules.setGamesPerMatch(1);
        rules.setWarnAboutAICards(false);
        Deck d1 = SimRunner.parseDeck(myDeck), d2 = SimRunner.parseDeck(aiDeck);
        RegisteredPlayer human = RegisteredPlayer.forVariants(2, EnumSet.of(type), d1, null, false, null, null);
        human.setPlayer(GamePlayerUtil.getGuiPlayer(myName == null ? "Tu" : myName, 0, 0, false));
        RegisteredPlayer ai = RegisteredPlayer.forVariants(2, EnumSet.of(type), d2, null, false, null, null);
        ai.setPlayer(GamePlayerUtil.createAiPlayer("IA", 1, aiProfile == null ? "" : aiProfile));
        gui = new WebGuiGame(transport);
        current = GuiBase.getInterface().hostMatch();
        final HostedMatch m = current;
        final WebGuiGame g = gui;
        Thread.setDefaultUncaughtExceptionHandler((th, ex) -> {
            WebGuiGame cur = gui;
            for (Throwable t = ex; t != null; t = t.getCause()) if (t instanceof WebGuiGame.Abandoned) return;
            if (g.isMuted() || g.isConceding() || cur != g) return;
            if (cur != null) { try { cur.sendError(ex); cur.message("La partita si è bloccata per un errore del motore. Puoi abbandonarla e iniziarne un'altra.", ""); } catch (Throwable ignored) { } }
        });
        m.startMatch(rules, EnumSet.of(type), Arrays.asList(human, ai), human, g);
        GameRecorder.attach(m.getGame());
    }

    public static final String VERSION = "2.13";

    /** True when the deck's commander is one the pilots were trained on (Oswald and the metagame decks). */
    public static boolean trained(String deckText) {
        for (String c : GameRecorder.commander(deckText).split(" \\+ ")) {
            if (forge.ai.simulation.MetaPilot.knows(c.trim())) return true;
        }
        return false;
    }

    public static void action(String json) {
        WebGuiGame g = gui;
        if (g != null) g.onAction(json);
    }
}
