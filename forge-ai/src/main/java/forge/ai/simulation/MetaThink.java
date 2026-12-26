package forge.ai.simulation;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import forge.ai.ComputerUtilAbility;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * The thought of Oswald's pilot given to every other deck: before a cast from the hand in its first main phase, the
 * AI plays the game on in copies with its own pick and with the two other spells of the hand it could cast, and casts
 * the one that won clearly more (-Dmeta.think=true).
 */
public final class MetaThink {
    private MetaThink() {
    }

    static List<SpellAbility> available(final Player p) {
        final CardCollection cards = ComputerUtilAbility.getAvailableCards(p.getGame(), p);
        return ComputerUtilAbility.getSpellAbilities(cards, p);
    }

    /** A spell from the hand in the player's own turn with nothing on the stack: what "waiting" holds back. */
    private static boolean handSpell(final Player p, final SpellAbility sa) {
        final Card h = sa == null ? null : sa.getHostCard();
        final Game g = p.getGame();
        return h != null && sa.isSpell() && h.isInZone(ZoneType.Hand) && !h.isLand() && g.getStack().isEmpty()
                && g.getPhaseHandler().isPlayerTurn(p);
    }

    /** True when the pick must stay in the hand: the player is waiting this turn (a copy under test, or the copies' choice). */
    public static boolean heldByWait(final Player p, final SpellAbility pick) {
        return (OswaldBranch.THINKING || Timing.ON || p.getGame().isSimulationCopy()) && handSpell(p, pick) && OswaldBranch.waiting(p.getGame(), p);
    }

    /** In a copy of a study: the cast under test, the first time the player who is thinking decides. */
    public static SpellAbility forced(final Player p) {
        final Game g = p.getGame();
        if (!g.isSimulationCopy() || !OswaldBranch.META_THINK) {
            return null;
        }
        final String name = OswaldBranch.takeForcedPlay(g, p);
        if (name == null) {
            return null;
        }
        final SpellAbility s = OswaldPilot.spellOf(available(p), name);
        if (s != null && OswaldPilot.playable(p, s)) {
            OswaldBranch.used(g);
            return s;
        }
        return null;
    }

    /** Casts learned by the thoughts of a deck in the leagues and approved by Simone, by the deck's own commander. */
    static final java.util.Map<String, List<String>> LEARNED_FIRST = new java.util.HashMap<>();
    static {
        // 2026-12-25, league 1: Sword of Fire and Ice +8 (17 thoughts), Umezawa's Jitte +6 (28 thoughts)
        LEARNED_FIRST.put("Cloud, Midgar Mercenary", java.util.Arrays.asList("Sword of Fire and Ice", "Umezawa's Jitte"));
    }

    static boolean learnedFirst(final Player p, final String card) {
        for (final Card c : p.getCommanders()) {
            if (LEARNED_FIRST.getOrDefault(c.getName(), java.util.Collections.emptyList()).contains(card)) {
                return true;
            }
        }
        return false;
    }

    private static final java.util.Map<Game, Set<String>> TIMED = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    static boolean timed(final Game g, final String key) {
        return TIMED.computeIfAbsent(g, k -> new HashSet<>()).add(key);
    }

    /**
     * In a real game: the pick of the AI, or a cast that the copies found clearly better. The choice goes through the
     * areas of the brain in the order of the scheme: see {@link Brain#cast}.
     */
    public static SpellAbility think(final Player p, final SpellAbility pick) {
        return Brain.cast(p, pick);
    }
}
