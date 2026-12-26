package forge.ai.simulation;

import forge.ai.PlayerControllerAi;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.util.AITimeoutTracker;
import forge.util.MyRandom;

import java.util.*;

/**
 * Phase 1 of teaching the pilot by playing: the same position played again with a different choice.
 * <p>
 * When Oswald can fetch two or more different artifacts, the real game stops for a moment: for each choice the game is
 * copied, the cards the pilot cannot see are dealt again ({@link HiddenInfoShuffler}, the same seeds for every choice so
 * that only the choice differs), Oswald is made to fetch that artifact and the copy is played on by the normal AI and
 * pilots for some turns. The wins of each choice are written in one line ({@code [Branch] ...}) for the study; the real
 * game then goes on with the pilot's own choice, so the rounds stay comparable.
 * <p>
 * Off unless {@code -Doswald.branch=N} (N copies per choice). {@code -Doswald.branchTurns} (default 10) is how many
 * turns a copy is played, {@code -Doswald.branchPoints} (default 2) how many positions of a game are studied.
 */
public final class OswaldBranch {
    static final int ROLLOUTS = Integer.getInteger("oswald.branch", 0);
    static final int TURNS = Integer.getInteger("oswald.branchTurns", 10);
    static final int POINTS = Integer.getInteger("oswald.branchPoints", 2);
    /** Positions of a game where the cast from the hand is studied (-Doswald.branchPlays). */
    static final int PLAY_POINTS = Integer.getInteger("oswald.branchPlays", 3);
    static final int MAX_CHOICES = 3;
    /**
     * Simone: one thought every time an action is decisive, not at the first occasions of the game
     * (-Doswald.decisive=true; give it a larger budget with branchPoints/branchPlays).
     */
    static final boolean DECISIVE = Boolean.getBoolean("oswald.decisive");

    /**
     * Why this choice is decisive, or null: the kill is one step away, a combo piece is among the choices (can it be
     * played protected?), the opponent presses on the life total or has a threat on the table.
     */
    static String decisive(final Player ai, final List<String> choices) {
        if (!DECISIVE) {
            return "";
        }
        final Player o = OswaldPilot.opponent(ai);
        if (o == null) {
            return null;
        }
        if (OswaldPilot.active(ai)) {
            if (OswaldPilot.killStep(ai)) {
                return "kill one step away";
            }
            for (final String c : choices) {
                if (OswaldPilot.SERVANT.equals(c) || OswaldPilot.GRINDSTONE.equals(c) || OswaldPilot.HELM.equals(c)
                        || OswaldPilot.OSWALD.equals(c)) {
                    return "combo piece " + c + ", counter odds " + Math.round(100 * OppRead.counterOdds(o)) + "%";
                }
            }
        } else {
            // any deck: a choice that is half of a known combo whose other half this player already holds or has
            // on the table, or its own commander
            for (final String c : choices) {
                for (final Card k : ai.getCommanders()) {
                    if (k.getName().equals(c)) {
                        return "commander " + c;
                    }
                }
                for (final String partner : OppRead.partners(c)) {
                    for (final Card k : ai.getCardsIn(Arrays.asList(ZoneType.Battlefield, ZoneType.Hand, ZoneType.Command))) {
                        if (k.getName().equals(partner)) {
                            return "combo piece " + c + " with " + partner;
                        }
                    }
                }
            }
        }
        int power = 0;
        for (final Card c : o.getCreaturesInPlay()) {
            power += Math.max(0, c.getNetPower());
        }
        if (power > 0 && power * 3 >= ai.getLife()) {
            return "under pressure: power " + power + " against life " + ai.getLife();
        }
        for (final Card c : o.getCardsIn(ZoneType.Battlefield)) {
            if (!c.isLand() && !c.isToken() && OppRead.threat(o, c.getName())) {
                return "threat on the table: " + c.getName();
            }
        }
        return null;
    }
    /**
     * Simone: the copy is exact, hidden cards included (the opponent's hand, the order of both libraries), so the study
     * says what would really have happened in this game. Study only: in a real game the pilot must not look at them.
     */
    static final boolean EXACT = Boolean.getBoolean("oswald.branchExact");
    /** Phase 2: the real game takes the choice that won most in the copies (-Doswald.think=true). */
    static final boolean THINK = Boolean.getBoolean("oswald.think");
    /** The meta decks think too, at their casts from the hand (-Dmeta.think=true; rollouts from -Dmeta.branch). */
    static final boolean META_THINK = Boolean.getBoolean("meta.think");
    static final int META_ROLLOUTS = Integer.getInteger("meta.branch", 6);
    /** Copies played while thinking (Oswald's or a meta deck's): the pilot's choice can change. */
    static final boolean THINKING = THINK || META_THINK;
    /** How much better (share of the copies won) another choice must be to replace the pilot's own. */
    static final double MARGIN = Double.parseDouble(System.getProperty("oswald.thinkMargin", "0.2"));

    /** The choice to play: the pilot's own unless another won clearly more in the copies. */
    static String decide(final Map<String, Tally> out, final String pilot) {
        final Tally mine = out.get(pilot);
        if (!THINKING || mine == null || mine.wins + mine.losses + mine.open < 3) {
            return pilot;
        }
        String best = pilot;
        double bestValue = mine.value() + MARGIN;
        for (final Map.Entry<String, Tally> e : out.entrySet()) {
            final Tally t = e.getValue();
            if (t.wins + t.losses + t.open >= 3 && t.value() > bestValue) {
                best = e.getKey();
                bestValue = t.value();
            }
        }
        return best;
    }
    static final int PLAYS_PER_PHASE = 25;
    /** Phase 2 faster: stop the copies once the answer can no longer change (-Doswald.thinkPrune=false to turn off). */
    static final boolean PRUNE = !"false".equals(System.getProperty("oswald.thinkPrune"));

    /** True when, with {@code left} copies still to play per choice, no other choice can beat the pilot's by the margin. */
    static boolean settled(final Map<String, Tally> out, final String pilot, final int left) {
        final Tally mine = out.get(pilot);
        if (mine == null) {
            return true;
        }
        final int pn = mine.wins + mine.losses + mine.open;
        if (pn >= 3 && out.values().stream().allMatch(t -> t == mine || t.value() <= mine.value())) {
            return true; // half the copies played and nothing does better than the pilot so far: no need to go on
        }
        final double worst = pn + left == 0 ? 0 : (mine.wins + 0.5 * mine.open) / (pn + left);
        for (final Map.Entry<String, Tally> e : out.entrySet()) {
            if (e.getKey().equals(pilot)) {
                continue;
            }
            final Tally t = e.getValue();
            final int n = t.wins + t.losses + t.open;
            if (n + left < 3) {
                continue;
            }
            final double best = (t.wins + 0.5 * t.open + left) / (n + left);
            if (best > worst + MARGIN) {
                return false;
            }
        }
        return true;
    }

    private static final Map<Game, String> FORCED = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<Game> USED = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Map<Game, Integer> DONE = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Game, String> FORCED_PLAY = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Game, Integer> FORCED_WHO = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Game, Map<Integer, Integer>> DONE_PLAY = Collections.synchronizedMap(new WeakHashMap<>());

    static boolean activePlay(final Game g) {
        return ROLLOUTS > 0 && !g.isSimulationCopy() && donePlays(g, -1) < PLAY_POINTS;
    }

    /** A meta deck's budget of thought casts, counted apart from Oswald's. */
    static boolean activePlay(final Game g, final Player p) {
        return META_THINK && META_ROLLOUTS > 0 && !g.isSimulationCopy() && donePlays(g, p.getId()) < PLAY_POINTS;
    }

    private static int donePlays(final Game g, final int who) {
        final Map<Integer, Integer> m = DONE_PLAY.get(g);
        return m == null ? 0 : m.getOrDefault(who, 0);
    }

    /** The choice "cast nothing from the hand this turn": Simone, wait for what the library may bring or not. */
    static final String WAIT = "(aspetto)";
    static final boolean WAIT_OPTION = !"false".equals(System.getProperty("oswald.thinkWait"));
    private static final Map<Game, Integer> WAIT_TURN = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Game, int[]> REAL_WAIT = Collections.synchronizedMap(new WeakHashMap<>());

    /** The two choices of a thought on an answer in the opponent's turn: the spell on the stack is copied too. */
    static final String COUNTER = "(neutralizzo)";
    static final String PASS = "(lascio passare)";
    private static final Map<Game, int[]> FORCED_RESPONSE = Collections.synchronizedMap(new WeakHashMap<>());

    /** In a copy of a thought on an answer: counter it or not, for the player who is thinking; null elsewhere. */
    static Boolean forcedResponse(final Game g, final Player p) {
        if (!g.isSimulationCopy()) {
            return null;
        }
        final int[] f = FORCED_RESPONSE.get(g);
        return f == null || f[0] != p.getId() ? null : f[1] == 1;
    }

    /** The card this copy must cast with its first decision (taken once, by the player who is thinking). */
    static String takeForcedPlay(final Game g, final Player p) {
        if (!g.isSimulationCopy()) {
            return null;
        }
        final Integer who = FORCED_WHO.get(g);
        if (who != null && who != p.getId()) {
            return null;
        }
        if (WAIT.equals(FORCED_PLAY.get(g))) {
            return null; // not a card: see waiting()
        }
        FORCED_WHO.remove(g);
        return FORCED_PLAY.remove(g);
    }

    /** True while this player casts nothing from the hand: the turn under test in a copy, or the turn the copies chose. */
    static boolean waiting(final Game g, final Player p) {
        final int turn = g.getPhaseHandler().getTurn();
        if (!g.isSimulationCopy()) {
            final int[] w = REAL_WAIT.get(g);
            return w != null && w[0] == p.getId() && w[1] == turn;
        }
        if (!WAIT.equals(FORCED_PLAY.get(g))) {
            return false;
        }
        final Integer who = FORCED_WHO.get(g);
        if (who == null || who != p.getId()) {
            return false;
        }
        final Integer t = WAIT_TURN.get(g);
        if (t == null || t != turn) {
            FORCED_PLAY.remove(g);
            FORCED_WHO.remove(g);
            WAIT_TURN.remove(g);
            return false;
        }
        USED.add(g);
        return true;
    }

    /** The copies chose to wait: nothing more from the hand for the rest of this turn of the real game. */
    static void waitThisTurn(final Game g, final Player p) {
        REAL_WAIT.put(g, new int[] {p.getId(), g.getPhaseHandler().getTurn()});
    }

    private OswaldBranch() {
    }

    static boolean active(final Game g) {
        return ROLLOUTS > 0 && !g.isSimulationCopy() && DONE.getOrDefault(g, 0) < POINTS;
    }

    /** The artifact this copy must fetch with its next activation of Oswald (taken once). */
    static String takeForced(final Game g) {
        return g.isSimulationCopy() ? FORCED.remove(g) : null;
    }

    /** The copy really fetched the artifact under test. */
    static void used(final Game g) {
        USED.add(g);
    }

    /** The outcome of one choice over the copies. */
    static final class Tally {
        int wins, losses, open, missed;
        long evalSum;

        double value() {
            final int n = wins + losses + open;
            return n == 0 ? 0 : (wins + 0.5 * open) / n;
        }

        @Override
        public String toString() {
            return wins + "W " + losses + "L " + open + "open" + (missed > 0 ? " " + missed + "missed" : "");
        }
    }

    /**
     * Plays the position again for each of the choices and prints the result.
     *
     * @param choices the artifacts Oswald could fetch, best by the pilot's score first
     * @param pilot   the one the pilot picks
     */
    static Map<String, Tally> study(final Player ai, final List<String> choices, final String pilot, final String why) {
        return study(ai, choices, pilot, why, false);
    }

    /** @param play true: the choices are cards to cast from the hand; false: artifacts for Oswald to fetch */
    static Map<String, Tally> study(final Player ai, final List<String> choices, final String pilot, final String why,
                                    final boolean play) {
        final Game game = ai.getGame();
        final boolean meta = play && !OswaldPilot.active(ai);
        if (play) {
            DONE_PLAY.computeIfAbsent(game, k -> new java.util.HashMap<>()).merge(meta ? ai.getId() : -1, 1, Integer::sum);
        } else {
            DONE.merge(game, 1, Integer::sum);
        }
        final int rollouts = meta ? META_ROLLOUTS : ROLLOUTS;
        final Map<String, Tally> out = new LinkedHashMap<>();
        final long start = System.nanoTime();
        final Object token = AITimeoutTracker.suspend(); // the study is not the AI thinking: no deadline of the decision
        try {
            final long base = new Random().nextLong();
            for (final String choice : choices) {
                out.put(choice, new Tally());
            }
            // round by round, the same seed for every choice; while thinking in a real game it stops as soon as no
            // other choice can still beat the pilot's by the margin, whatever the copies left would say
            for (int i = 0; i < rollouts; i++) {
                for (final String choice : choices) {
                    rollout(ai, choice, base + 7919L * i, out.get(choice), play);
                }
                if (THINKING && PRUNE && i >= 1 && settled(out, pilot, rollouts - i - 1)) {
                    break;
                }
            }
        } finally {
            AITimeoutTracker.disarm(token);
        }
        final StringBuilder line = new StringBuilder(play ? "[BranchPlay] T" : "[Branch] T").append(game.getPhaseHandler().getTurn());
        if (meta) {
            line.append(" meta=").append(ai.getName());
        }
        if (EXACT && !THINKING) {
            line.append(" exact");
        }
        for (final Card c : OswaldPilot.opponent(ai).getCommanders()) {
            line.append(" vs=").append(c.getName());
        }
        line.append(" life=").append(ai.getLife()).append("/").append(OswaldPilot.opponent(ai).getLife());
        line.append(" lands=").append(ai.getCardsIn(ZoneType.Battlefield).stream().filter(Card::isLand).count());
        line.append(" mana=").append(forge.ai.ComputerUtilMana.getAvailableManaEstimate(ai, false));
        line.append(" theirOpen=").append(OswaldPilot.opponent(ai).getCardsIn(ZoneType.Battlefield).stream()
                .filter(c -> c.isLand() && !c.isTapped()).count());
        line.append(" theirHand=").append(OswaldPilot.opponent(ai).getCardsIn(ZoneType.Hand).size());
        line.append(" board=").append(names(ai.getCardsIn(ZoneType.Battlefield), false));
        line.append(" hand=").append(names(ai.getCardsIn(ZoneType.Hand), true));
        line.append(" theirs=").append(names(OswaldPilot.opponent(ai).getCardsIn(ZoneType.Battlefield), false));
        line.append(" | pilot=").append(pilot).append(" (").append(why).append(")");
        for (final Map.Entry<String, Tally> e : out.entrySet()) {
            line.append(" | ").append(e.getKey()).append(": ").append(e.getValue());
        }
        line.append(" | ").append((System.nanoTime() - start) / 1_000_000_000L).append("s");
        if (THINKING) {
            line.append(" | plays=").append(decide(out, pilot));
        }
        System.out.println(line);
        return out;
    }

    static String names(final Iterable<Card> cards, final boolean all) {
        final List<String> n = new ArrayList<>();
        for (final Card c : cards) {
            if (all || !c.isLand() || c.isArtifact()) {
                n.add(c.getName());
            }
        }
        return "[" + String.join("; ", n) + "]";
    }

    private static void rollout(final Player ai, final String choice, final long seed, final Tally t, final boolean play) {
        final Random saved = MyRandom.getRandom();
        try {
            ROLLING = true;
            MyRandom.setRandom(new Random(seed));
            final boolean response = COUNTER.equals(choice) || PASS.equals(choice);
            final GameSimulator sim = GameSimulator.forRollout(ai.getGame(), ai, response);
            final Game g = sim.getSimulatedGameState();
            final Player me = sim.getSimulatedAiPlayer();
            g.AI_TIMEOUT = Math.min(g.AI_TIMEOUT, 2);
            g.AI_FLAT_MONTE_CARLO = false;
            if (!EXACT || THINKING) {
                HiddenInfoShuffler.shuffle(g, sim.getGameCopier(), ai, new Random(seed ^ 0x5DEECE66DL));
                if (OppRead.ON && OswaldPilot.active(ai) || OppRead.ALL) {
                    // by default the meta decks still think on the real list of their opponent; with meta.read every
                    // thinker imagines it from the commander and the cards seen
                    OppRead.dealImagined(g, sim.getGameCopier(), ai, new Random(seed ^ 0x2545F491L));
                }
            }
            if (response) {
                // the answer under test, then the spell on the stack resolves (or not) and the game goes on
                final Player other = me.getWeakestOpponent();
                if (COUNTER.equals(choice) && me.getController() instanceof PlayerControllerAi pc) {
                    FORCED_RESPONSE.put(g, new int[] {me.getId(), 1});
                    g.getPhaseHandler().setPriority(me); // the copy starts with the caster's priority: the answer is ours
                    SpellAbility answer = null;
                    final List<SpellAbility> next = pc.chooseSpellAbilityToPlay();
                    if (next != null && !next.isEmpty() && next.get(0).getApi() == forge.game.ability.ApiType.Counter) {
                        answer = next.get(0);
                    } else {
                        // the AI of the copy picked something else or nothing: the counterspell itself, if it can be cast
                        for (final SpellAbility sa : MetaThink.available(me)) {
                            if (sa != null && sa.isSpell() && sa.getApi() == forge.game.ability.ApiType.Counter) {
                                sa.setActivatingPlayer(me);
                                final forge.ai.AiPlayDecision d = pc.getAi().canPlaySa(sa);
                                if (Boolean.getBoolean("pilot.debug")) {
                                    System.out.println("[BranchDbg] " + sa.getHostCard() + " -> " + d + " top=" + g.getStack().peekAbility());
                                }
                                if (d == forge.ai.AiPlayDecision.WillPlay) {
                                    answer = sa;
                                    break;
                                }
                            }
                        }
                    }
                    if (answer != null) {
                        pc.playChosenSpellAbility(answer);
                        USED.add(g);
                    }
                } else if (PASS.equals(choice)) {
                    USED.add(g);
                }
                FORCED_RESPONSE.remove(g);
                if (USED.contains(g) && other != null) {
                    GameSimulator.resolveStack(g, other);
                }
            } else {
                (play ? FORCED_PLAY : FORCED).put(g, choice);
            }
            if (play && !response) {
                FORCED_WHO.put(g, me.getId());
                if (WAIT.equals(choice)) {
                    WAIT_TURN.put(g, g.getPhaseHandler().getTurn());
                }
            }
            playTurns(g, TURNS);
            if (!USED.remove(g)) {
                t.missed++; // the copy never fetched it (the line went elsewhere): it says nothing about the choice
            } else if (g.isGameOver() || !me.isInGame()) {
                if (me.hasWon()) {
                    t.wins++;
                } else {
                    t.losses++;
                }
            } else {
                t.open++;
                t.evalSum += new GameStateEvaluator().getScoreForGameState(g, me).value;
            }
            FORCED.remove(g);
            FORCED_PLAY.remove(g);
            FORCED_WHO.remove(g);
            WAIT_TURN.remove(g);
            sim.releaseCopier();
        } catch (final RuntimeException | StackOverflowError e) {
            // a copy that cannot be played on says nothing: it is left out
            if (Boolean.getBoolean("pilot.debug")) {
                System.out.println("[BranchDbg] copy dropped for " + choice + ": " + e);
                e.printStackTrace(System.out);
            }
        } finally {
            ROLLING = false;
            MyRandom.setRandom(saved);
        }
    }

    /** True while a copy of a thought is being played: the guard against runaway copies in GameSimulator reads it. */
    static volatile boolean ROLLING;

    /** Both players play by their AI and pilots, turn after turn. */
    static void playTurns(final Game g, final int turns) {
        final PhaseHandler ph = g.getPhaseHandler();
        final int last = ph.getTurn() + turns;
        int guard = 0;
        while (!g.isGameOver() && ph.getTurn() < last && ++guard < turns + 4) {
            final Player active = ph.getPlayerTurn();
            final Player other = active.getWeakestOpponent();
            if (other == null) {
                return;
            }
            final Runnable resolve = () -> GameSimulator.resolveStack(g, other);
            if (ph.getPhase().isBefore(PhaseType.MAIN1)) {
                ph.devAdvanceToPhase(PhaseType.MAIN1, resolve);
            }
            playOut(g, active, other);
            if (!g.isGameOver() && ph.getPhase().isBefore(PhaseType.MAIN2)) {
                ph.devAdvanceToPhase(PhaseType.MAIN2, resolve);
                playOut(g, active, other);
            }
            if (g.isGameOver() || !ph.devAdvanceThroughTurnEnd(PhaseType.UPKEEP, resolve)) {
                return;
            }
        }
    }

    private static void playOut(final Game g, final Player p, final Player other) {
        if (!(p.getController() instanceof PlayerControllerAi pc)) {
            return;
        }
        for (int i = 0; i < PLAYS_PER_PHASE && !g.isGameOver(); i++) {
            if (g.getCardsIn(ZoneType.Battlefield).size() > 250) {
                throw new IllegalStateException("runaway copy");
            }
            final List<SpellAbility> next = pc.chooseSpellAbilityToPlay();
            if (next == null || next.isEmpty()) {
                return;
            }
            pc.playChosenSpellAbility(next.get(0));
            GameSimulator.resolveStack(g, other);
        }
    }
}
