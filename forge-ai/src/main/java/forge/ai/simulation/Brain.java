package forge.ai.simulation;

import forge.game.card.Card;
import forge.game.player.Player;

import java.util.List;
import java.util.Map;

/**
 * The pilot's brain by functional areas (Simone, 2026-12-25). Every area is one job; the areas talk to each other
 * only through the calls below, so one area can be improved, measured or handed to a different author without
 * touching the others. The identity card of a deck (tools: img/cervello_aree.py) shows how far each area is filled.
 *
 * <pre>
 *  Lettura (occipital lobe)  ──►  Mazzi noti (temporal lobe)  ──►  Smistamento (thalamus): the plan of the turn
 *        │                              │                                   │
 *        └──────────────┬───────────────┘                                   ▼
 *                       ▼                                    Regole (cerebellum): a score for every play
 *              Allarme (amygdala): is this choice decisive?                 │
 *                       │ yes                                               │  + Memoria (hippocampus):
 *                       ▼                                                   │    approved learned rules
 *              Pensiero (frontal lobe): tries the choices against hands dealt from the typical list
 *                       │            ▲
 *                       │            └── Sinergie (parietal lobe): adds the combined plays to try (protection first)
 *                       ▼
 *              the play; everything not covered falls to Istinto (brainstem): the engine's own AI
 * </pre>
 *
 * The methods delegate to the code that already does the job (OppRead, OswaldPilot, MetaPilot, OswaldBranch,
 * MetaThink): this class is the map, the behaviour is unchanged.
 */
public final class Brain {
    private Brain() {
    }

    /** Occipital lobe: reads what is seen. The roles of a card against this opponent and the kind of deck in front. */
    public static final class Lettura {
        private Lettura() {
        }

        public static List<String> roles(final Player opponent, final String card) {
            return OppRead.roles(opponent, card);
        }

        public static boolean threat(final Player opponent, final String card) {
            return OppRead.threat(opponent, card);
        }

        /** aggro, control, midrange or combo: known for a known commander, guessed from the roles otherwise. */
        public static String deckGroup(final Player opponent) {
            return OppRead.group(opponent);
        }
    }

    /** Temporal lobe: recognises the deck. What its typical list holds, card by card, and the answers still unseen. */
    public static final class MazziNoti {
        private MazziNoti() {
        }

        /** Card name to the odds that the opponent's deck holds it (seen cards are certain). */
        public static Map<String, Double> expectedDeck(final Player opponent) {
            return OppRead.expected(opponent);
        }

        /** {counters, removal} expected among the cards not seen yet. */
        public static double[] answersLeft(final Player opponent) {
            return OppRead.answersLeft(opponent);
        }

        /** Odds that the opponent holds a counter now: answers left, hand size, open mana. */
        public static double counterOdds(final Player opponent) {
            return OppRead.counterOdds(opponent);
        }
    }

    /** Hippocampus: what the thoughts learned and Simone approved, per deck faced. */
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

    /** Basal ganglia: the right moment of a card by its role (now, or keep it), with the reason. */
    public static final class Tempo {
        private Tempo() {
        }

        public static Timing.Verdict moment(final Player me, final Card card) {
            return Timing.judge(me, card);
        }
    }

    /** Amygdala: danger and decisive moments. Null when the choice is not worth a thought, else the reason. */
    public static final class Allarme {
        private Allarme() {
        }

        public static String decisive(final Player me, final List<String> choices) {
            return OswaldBranch.decisive(me, choices);
        }
    }

    /** Thalamus: routes the turn to a plan (for Oswald: wall, combo, protected combo, stax). */
    public static final class Smistamento {
        private Smistamento() {
        }

        public static String plan(final Player me) {
            return OswaldPilot.active(me) ? OswaldPilot.plan(OswaldPilot.opp(me)).name() : OppRead.group(me);
        }
    }

    /** Parietal lobe: plays that are worth more together. The other halves of a card's known combos. */
    public static final class Sinergie {
        private Sinergie() {
        }

        public static List<String> partners(final String card) {
            return OppRead.partners(card);
        }

        /** The role of a card against this kind of opponent, as a weight: what to try first. */
        public static int weight(final Player opponent, final String card) {
            return OppRead.weight(opponent, card);
        }
    }

    /** Frontal lobe: tries the choices on copies of the game and returns the one to play. */
    public static final class Pensiero {
        private Pensiero() {
        }

        public static String choose(final Player me, final List<String> choices, final String rulesPick, final boolean cast) {
            return OswaldBranch.decide(OswaldBranch.study(me, choices, rulesPick, "brain", cast), rulesPick);
        }
    }
}
