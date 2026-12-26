package forge.ai.simulation;

import forge.game.card.Card;
import forge.game.player.Player;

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
 *  the game ──► Centralina (thalamus) ──1──► Allarme (amygdala) ──1──► wakes Penso, tells Memoria to keep this moment
 *                    │2
 *                    ▼
 *  Vedo (occipital) ──► Riconosco (temporal) ──► Conto (parietal)          Memoria (hippocampus) ◄──► Riconosco
 *                              │                     │                          │5 consolidates, once approved,
 *                              ▼                     ▼                          ▼  into Riconosco and Automatismi
 *                    Penso e pianifico (prefrontal cortex) ◄──► Dubbio (anterior cingulate): change the habit?
 *                              ▲│3 the loop of the choice, back through the thalamus
 *                              │▼
 *  Ricompensa (dopamine) ─4─► Adesso o la tengo? (basal ganglia) ◄── Automatismi (cerebellum): habits and sequences
 *        ▲                     │
 *        │4                    ▼
 *     the outcome ◄── Agisco (motor cortex) ◄── Istinto (brainstem): the engine, always on
 * </pre>
 *
 * Circuits: 1 the fast road of the alarm, 2 the road of understanding, 3 the loop of the choice, 4 learning from the
 * outcome, 5 consolidation. The methods delegate to the code that already does the job (OppRead, OswaldPilot,
 * MetaPilot, OswaldBranch, MetaThink, Timing): this class is the map, the behaviour is unchanged.
 */
public final class Brain {
    private Brain() {
    }

    /** Thalamus: takes the state of the game in and routes it; here, the plan the turn is routed to. */
    public static final class Centralina {
        private Centralina() {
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

        public static String decisive(final Player me, final List<String> choices) {
            return OswaldBranch.decisive(me, choices);
        }
    }

    /** Occipital lobe: what is seen. The opponent's cards shown so far this game. */
    public static final class Vedo {
        private Vedo() {
        }

        public static Set<String> seen(final Player opponent) {
            return OppRead.seen(opponent);
        }
    }

    /** Temporal lobe: gives things a name. The kind of deck, its typical list, the role of a card in it. */
    public static final class Riconosco {
        private Riconosco() {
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

        public static String choose(final Player me, final List<String> choices, final String habit, final boolean cast) {
            return OswaldBranch.decide(OswaldBranch.study(me, choices, habit, "brain", cast), habit);
        }
    }

    /** Anterior cingulate: habit and thought disagree; the habit changes only when the thought wins by this margin. */
    public static final class Dubbio {
        private Dubbio() {
        }

        public static double margin() {
            return OswaldBranch.MARGIN;
        }
    }

    /** Basal ganglia: of the plays proposed one passes, the others are held. The right moment of a card by its role. */
    public static final class Tempo {
        private Tempo() {
        }

        public static Timing.Verdict moment(final Player me, final Card card) {
            return Timing.judge(me, card);
        }
    }

    /** Cerebellum: what is done without thinking. The cards the written rules of the deck put first. */
    public static final class Automatismi {
        private Automatismi() {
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
    }

    /** Hippocampus: what the thoughts learned and Simone approved. */
    public static final class Memoria {
        private Memoria() {
        }

        public static boolean playFirst(final Player me, final String card) {
            return OswaldPilot.active(me) ? OswaldPilot.learnedRule(me, OswaldPilot.LEARNED_FIRST, card)
                    : MetaThink.learnedFirst(me, card);
        }

        public static boolean avoid(final Player me, final String card) {
            return OswaldPilot.active(me) && OswaldPilot.learnedRule(me, OswaldPilot.LEARNED_AVOID, card);
        }
    }

    // Agisco (motor cortex: casts the card, chooses the targets) and Istinto (brainstem: the rules of the game and the
    // base AI) are the engine itself, forge.ai.AiController: everything the areas above do not decide falls there.
}
