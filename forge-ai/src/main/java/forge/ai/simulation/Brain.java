package forge.ai.simulation;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The pilot's brain by functional areas, laid out on the real circuits of the human brain (Simone, 2026-12-26; the
 * first map was of 2026-12-25). Every area is one job and does in the pilot what it does in the brain; the areas talk
 * to each other only through the calls below, so one area can be improved, measured or handed to a different author
 * without touching the others. Pictures: img/cervello_vero.py (the circuits), img/cervello_vero2.py (the areas and
 * the identity card of a deck, which shows how far each area is filled).
 *
 * <pre>
 *  the game ──► Centralina (thalamus) ──1──► Vedo (occipital) ──► Riconosco (temporal)
 *                                                                        │2 Simone: what was recognised goes to the
 *         ┌──────────────────┬───────────────────┬─────────────────┬─────┴──────────────┐  areas below, in a row
 *         ▼                  ▼                   ▼                 ▼                    ▼
 *  Allarme (amygdala) ◄► Conto (parietal) ◄► Istinto (brainstem) ◄► Memoria (hippocampus) ◄► Automatismi (cerebellum)
 *         │                  │            rules, base AI           │   they work in parallel │ its own arrow:
 *         └──────────────────┴─────────┬─────────┴─────────────────┘   and talk to each other│ habits, sequences
 *                the four collected    ▼                                                     ▼
 *                    Penso e pianifico (prefrontal cortex)
 *                              ▲│3 the loop of the choice
 *                              │▼
 *                    Decido (anterior cingulate): now or keep it, habit or thought
 *                              │
 *                              ▼
 *                    Agisco (motor cortex) ──► the outcome ──4──► Ricompensa (dopamine): better or worse than expected?
 *                                                                      │4 Simone: no direct road to Decido; the signal
 *                                                                      ▼  goes through the memory
 *                                                                 Memoria (hippocampus), by card and by situation
 * </pre>
 *
 * Circuits (Simone's order, 2026-12-26): 1 the road of understanding, 2 the five areas in parallel, 3 the loop of the
 * choice, 4 learning from the outcome. The methods delegate to the code that already does the job (OppRead, OswaldPilot,
 * MetaPilot, OswaldBranch, MetaThink, Timing): this class is the map, the behaviour is unchanged.
 */
public final class Brain {
    private Brain() {
    }

    /** One choice (which spell to cast from the hand, or none) on its way through the areas. */
    public static final class Scelta {
        final Player me;
        final Game game;
        final int turn;
        final SpellAbility pick; // what the base AI would cast
        final Card host;
        Player opp;
        List<SpellAbility> all;
        final List<Card> others = new ArrayList<>(); // the other spells of the hand that can be cast now
        Timing.Sight sight;
        Timing.Verdict mine;
        Timing.Verdict best;
        Card bestCard;
        boolean thinks; // a thought on copies is allowed here
        String habit; // what is done without a thought
        String habitWhy = "ai";
        String situation; // the moment as the thought on the right moment named it
        SpellAbility learned; // a cast the memory by card puts first
        final List<String> choices = new ArrayList<>();
        String alarm; // why the choice is decisive; null when it is not
        Map<String, OswaldBranch.Tally> out; // what the copies said
        String chosen;
        boolean done; // an area settled the choice: act is the answer
        SpellAbility act;

        Scelta(final Player me, final SpellAbility pick) {
            this.me = me;
            this.game = me.getGame();
            this.turn = game.getPhaseHandler().getTurn();
            this.pick = pick;
            this.host = pick.getHostCard();
            this.habit = host.getName();
        }

        boolean doubt() {
            return !habit.equals(host.getName());
        }
    }

    /**
     * A cast of a deck that is not Oswald, through the areas in the order of the scheme. Circuit 1: Centralina, Vedo,
     * Riconosco. Circuit 2, the five areas side by side: Istinto, Conto, Automatismi, Memoria, Allarme. Circuit 3, the
     * loop of the choice: Decido proposes now or keep, Penso tests it on copies, Decido settles. Circuit 4: Ricompensa
     * notes what the copies said. Agisco is the spell returned to the engine.
     *
     * @return the spell to cast instead of the AI's pick, or null to leave the pick (held back when waiting was chosen)
     */
    public static SpellAbility cast(final Player p, final SpellAbility pick) {
        final Scelta s = Centralina.receive(p, pick);
        if (s == null) {
            return null;
        }
        Vedo.look(s);
        Riconosco.name(s);
        Istinto.offer(s);
        Conto.count(s);
        Automatismi.habit(s);
        Memoria.recall(s);
        Decido.moment(s);
        if (s.done) {
            return s.act; // no thought allowed here: the right moment alone decided
        }
        if (s.others.isEmpty() && !s.doubt()) {
            return null;
        }
        if (s.learned != null) {
            System.out.println("[Meta] T" + s.turn + " LEARNED: " + s.learned.getHostCard().getName() + " before " + s.host.getName());
            return s.learned;
        }
        if (!s.thinks) {
            return null;
        }
        Conto.rank(s);
        Allarme.feel(s);
        if (s.alarm == null) {
            return null; // Simone: a thought only when the action is decisive
        }
        Penso.think(s);
        Decido.settle(s);
        Ricompensa.note(s);
        return act(s);
    }

    /** Agisco (motor cortex): the choice becomes the spell the engine casts. */
    private static SpellAbility act(final Scelta s) {
        if (s.chosen.equals(s.host.getName())) {
            return null;
        }
        if (OswaldBranch.WAIT.equals(s.chosen)) {
            System.out.println("[Meta] T" + s.turn + " THINK the copies prefer waiting to casting " + s.host.getName());
            OswaldBranch.waitThisTurn(s.game, s.me);
            return null; // the wrapper holds the pick back
        }
        final SpellAbility alt = OswaldPilot.spellOf(MetaThink.available(s.me), s.chosen);
        if (alt != null && OswaldPilot.playable(s.me, alt)) {
            System.out.println("[Meta] T" + s.turn + " THINK the copies prefer casting " + s.chosen + " to " + s.host.getName());
            return alt;
        }
        s.pick.setActivatingPlayer(s.me);
        return null;
    }

    /** Thalamus: takes the state of the game in and routes it; here, the plan the turn is routed to. */
    public static final class Centralina {
        private Centralina() {
        }

        /** Takes the choice in: only a spell from the hand, in the first main phase of our turn, with an empty stack. */
        static Scelta receive(final Player p, final SpellAbility pick) {
            final Game g = p.getGame();
            if (pick == null || g.isSimulationCopy() || OswaldPilot.active(p)) {
                return null;
            }
            final Card host = pick.getHostCard();
            final PhaseHandler ph = g.getPhaseHandler();
            if (host == null || !pick.isSpell() || !host.isInZone(ZoneType.Hand) || host.isLand() || !g.getStack().isEmpty()
                    || !ph.isPlayerTurn(p) || !ph.is(PhaseType.MAIN1)) {
                return null;
            }
            final Scelta s = new Scelta(p, pick);
            s.thinks = OswaldBranch.META_THINK && OswaldBranch.activePlay(g, p);
            return s;
        }

        /** For Oswald: wall, combo, protected combo, stax. For any other deck: the group of its own deck. */
        public static String plan(final Player me) {
            return OswaldPilot.active(me) ? OswaldPilot.plan(OswaldPilot.opp(me)).name() : OppRead.group(me);
        }
    }

    /** Amygdala: danger and decisive moments, before any reasoning. Null when the choice is not worth a thought. */
    public static final class Allarme {
        private Allarme() {
        }

        /** The moment in doubt is decisive by itself: now or keep it is the choice the copies are for. */
        static void feel(final Scelta s) {
            s.alarm = s.doubt() ? "the right moment is in doubt" : OswaldBranch.decisive(s.me, s.choices);
            if (s.alarm != null && !s.alarm.isEmpty()) {
                System.out.println("[Meta] T" + s.turn + " THINK decisive cast: " + s.alarm);
            }
        }

        public static String decisive(final Player me, final List<String> choices) {
            return OswaldBranch.decisive(me, choices);
        }
    }

    /** Occipital lobe: what is seen. The opponent's cards shown so far this game. */
    public static final class Vedo {
        private Vedo() {
        }

        /** Who is in front of us. */
        static void look(final Scelta s) {
            s.opp = OswaldPilot.opponent(s.me);
        }

        public static Set<String> seen(final Player opponent) {
            return OppRead.seen(opponent);
        }
    }

    /** Temporal lobe: gives things a name. The kind of deck, its typical list, the role of a card in it. */
    public static final class Riconosco {
        private Riconosco() {
        }

        /** The table and the opponent's deck read by roles and typical list; nothing when playing blind. */
        static void name(final Scelta s) {
            if (Timing.ON && !OppRead.BLIND && s.opp != null) {
                s.sight = new Timing.Sight(s.me, s.opp);
            }
        }

        /** aggro, control, midrange or combo: known for a known commander, guessed from the roles otherwise. */
        public static String deckGroup(final Player opponent) {
            return OppRead.group(opponent);
        }

        /** Card name to the odds that the opponent's deck holds it (seen cards are certain). */
        public static Map<String, Double> expectedDeck(final Player opponent) {
            return OppRead.expected(opponent);
        }

        public static List<String> roles(final Player opponent, final String card) {
            return OppRead.roles(opponent, card);
        }

        public static boolean threat(final Player opponent, final String card) {
            return OppRead.threat(opponent, card);
        }

        /** The other halves of a card's known combos. */
        public static List<String> partners(final String card) {
            return OppRead.partners(card);
        }
    }

    /** Parietal lobe: quantities and odds. */
    public static final class Conto {
        private Conto() {
        }

        /** How good the moment is for the pick and for every other spell; the best moments first. */
        static void count(final Scelta s) {
            if (s.sight == null) {
                return;
            }
            s.mine = Timing.judge(s.sight, s.host);
            s.best = s.mine;
            final Map<Card, Integer> score = new HashMap<>();
            for (final Card h : s.others) {
                final Timing.Verdict v = Timing.judge(s.sight, h);
                score.put(h, v.score);
                if (v.score > s.best.score) {
                    s.best = v;
                    s.bestCard = h;
                }
            }
            s.others.sort((a, b) -> Integer.compare(score.get(b), score.get(a)));
            s.situation = s.mine.toString();
        }

        /** The choices worth a thought: the pick, then the others by what they weigh. */
        static void rank(final Scelta s) {
            if (!Timing.ON) {
                // the heaviest spells first: the AI's own order of what matters, without a pilot's scores
                s.others.sort((a, b) -> Integer.compare(b.getCMC(), a.getCMC()));
            }
            if (OppRead.TAGS && !Timing.ON && s.opp != null) {
                // with the roles on: first what matters against this kind of deck (a stable sort keeps the heaviest first)
                s.others.sort((a, b) -> Integer.compare(OppRead.weight(s.opp, b.getName()), OppRead.weight(s.opp, a.getName())));
            }
            s.choices.add(s.host.getName());
            for (int i = 0; i < s.others.size() && s.choices.size() < OswaldBranch.MAX_CHOICES; i++) {
                s.choices.add(s.others.get(i).getName());
            }
            if (s.doubt() && !OswaldBranch.WAIT.equals(s.habit) && !s.choices.contains(s.habit)) {
                s.choices.set(s.choices.size() - 1, s.habit);
            }
        }

        /** {counters, removal} expected among the cards not seen yet. */
        public static double[] answersLeft(final Player opponent) {
            return OppRead.answersLeft(opponent);
        }

        /** Odds that the opponent holds a counter now: answers left, hand size, open mana. */
        public static double counterOdds(final Player opponent) {
            return OppRead.counterOdds(opponent);
        }

        /** How much a card of ours weighs against this kind of opponent. */
        public static int weight(final Player opponent, final String card) {
            return OppRead.weight(opponent, card);
        }
    }

    /** Prefrontal cortex: holds the situation, imagines the futures on copies of the game, returns the play. */
    public static final class Penso {
        private Penso() {
        }

        /** Plays the game on in copies with each choice, and with waiting. */
        static void think(final Scelta s) {
            if (OswaldBranch.WAIT_OPTION || Timing.ON) {
                s.choices.add(OswaldBranch.WAIT);
            }
            s.out = OswaldBranch.study(s.me, s.choices, s.habit, s.habitWhy, true);
            s.pick.setActivatingPlayer(s.me);
        }

        public static String choose(final Player me, final List<String> choices, final String habit, final boolean cast) {
            return OswaldBranch.decide(OswaldBranch.study(me, choices, habit, "brain", cast), habit);
        }
    }

    /**
     * Anterior cingulate: weighs the options in conflict and lets one pass. Now or keep it (the right moment of a
     * card by its role), and habit or thought (the habit changes only when the thought wins by this margin).
     */
    public static final class Decido {
        private Decido() {
        }

        /**
         * The first half of the loop: the thought on the right moment proposes another card now, or to keep the pick.
         * Where a thought on copies is allowed the proposal becomes the habit to test; elsewhere it decides alone.
         */
        static void moment(final Scelta s) {
            if (s.sight == null) {
                return;
            }
            final boolean other = s.bestCard != null && (s.mine.score < 0 || s.best.score - s.mine.score >= 2);
            final boolean keep = s.bestCard == null && s.mine.score < 0;
            if (s.thinks && other) {
                s.habit = s.bestCard.getName();
                s.habitWhy = "timing: " + s.best + " before " + s.host.getName() + " " + s.mine;
                s.situation = s.best.toString();
            } else if (s.thinks && keep) {
                s.habit = OswaldBranch.WAIT;
                s.habitWhy = "timing: " + s.host.getName() + " " + s.mine;
            } else if (other) {
                final SpellAbility now = OswaldPilot.spellOf(s.all, s.bestCard.getName());
                // once a turn per card: a cast the AI then could not make must not be asked for again
                if (now != null && MetaThink.timed(s.game, s.turn + ":" + s.bestCard.getName())) {
                    System.out.println("[Meta] T" + s.turn + " TIMING: " + s.bestCard.getName() + " " + s.best
                            + " before " + s.host.getName() + " " + s.mine);
                    s.act = now;
                    s.done = true;
                }
            } else if (keep && MetaThink.timed(s.game, s.turn + ":keep")) {
                System.out.println("[Meta] T" + s.turn + " TIMING: " + s.host.getName() + " " + s.mine);
                OswaldBranch.waitThisTurn(s.game, s.me);
                s.done = true;
            }
        }

        /** The second half: the habit stays unless the copies liked another choice clearly more. */
        static void settle(final Scelta s) {
            s.chosen = OswaldBranch.decide(s.out, s.habit);
            if (s.doubt()) {
                System.out.println("[Meta] T" + s.turn + " THINK on the right moment: " + s.habitWhy + ", the copies "
                        + (s.chosen.equals(s.habit) ? "agree" : "prefer " + s.chosen));
            }
        }

        public static double margin() {
            return OswaldBranch.MARGIN;
        }

        public static Timing.Verdict moment(final Player me, final Card card) {
            return Timing.judge(me, card);
        }
    }

    /** Cerebellum: what is done without thinking. The cards the written rules of the deck put first. */
    public static final class Automatismi {
        private Automatismi() {
        }

        /** For a deck that is not Oswald the habit is the pick itself: the written rules of the deck already made it. */
        static void habit(final Scelta s) {
            s.habit = s.host.getName();
        }

        public static List<String> first(final Player me) {
            return OswaldPilot.active(me) ? OswaldPilot.priority(me, 0) : java.util.Collections.emptyList();
        }
    }

    /**
     * Midbrain dopamine: the outcome, better or worse than expected, strengthens or weakens a choice. Today the
     * outcomes of the thoughts are only collected in the logs (tools/impara_pensieri.py, tools/torneo_ris.py) and
     * change nothing by themselves: Simone approves first.
     */
    public static final class Ricompensa {
        private Ricompensa() {
        }

        /**
         * The outcome goes to the memory, for both its branches: every card tried with what the copies said of it, and
         * the whole situation (the kind of card, the moment, the deck in front, table, hands, mana, lives).
         */
        static void note(final Scelta s) {
            if (s.situation == null) {
                s.situation = "no thought on the moment";
            }
            final SpellAbility sa = OswaldBranch.WAIT.equals(s.habit) || !s.doubt() ? null : OswaldPilot.spellOf(s.all, s.habit);
            Timing.remember(s.me, sa == null ? s.host : sa.getHostCard(), s.situation, s.habit, s.chosen, s.out);
        }
    }

    /**
     * Hippocampus: the memory, in two branches. By card: the casts a deck learned to put first or to avoid, fixed once
     * Simone approved them. By situation: what the copies said of a kind of card in a given moment against a given
     * deck (the [Memo] lines of {@link Timing#remember}); collected, and read by a person before anything is fixed.
     */
    public static final class Memoria {
        private Memoria() {
        }

        /** By card: a cast that the thoughts of this deck learned and Simone approved goes first, without a new thought. */
        static void recall(final Scelta s) {
            if (OppRead.BLIND || MetaThink.learnedFirst(s.me, s.host.getName())) {
                return;
            }
            for (final Card h : s.others) {
                if (MetaThink.learnedFirst(s.me, h.getName())) {
                    s.learned = OswaldPilot.spellOf(s.all, h.getName());
                    if (s.learned != null) {
                        return;
                    }
                }
            }
        }

        public static boolean playFirst(final Player me, final String card) {
            return OswaldPilot.active(me) ? OswaldPilot.learnedRule(me, OswaldPilot.LEARNED_FIRST, card)
                    : MetaThink.learnedFirst(me, card);
        }

        public static boolean avoid(final Player me, final String card) {
            return OswaldPilot.active(me) && OswaldPilot.learnedRule(me, OswaldPilot.LEARNED_AVOID, card);
        }
    }

    /** Brainstem: what the rules of the game allow right now. The other spells of the hand that can really be cast. */
    public static final class Istinto {
        private Istinto() {
        }

        static void offer(final Scelta s) {
            s.all = MetaThink.available(s.me);
            final Set<String> seen = new HashSet<>();
            seen.add(s.host.getName());
            for (final SpellAbility sa : s.all) {
                final Card h = sa == null ? null : sa.getHostCard();
                if (h != null && sa.isSpell() && h.isInZone(ZoneType.Hand) && !h.isLand() && seen.add(h.getName())
                        && OswaldPilot.playable(s.me, sa)) {
                    s.others.add(h);
                }
            }
        }
    }

    // Agisco (motor cortex: casts the card, chooses the targets) is Brain.act and, for everything the areas above do not
    // decide, the engine itself, forge.ai.AiController.
}
