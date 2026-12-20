package forge.ai.simulation;

import java.util.List;

import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.cost.CostTapType;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * Magda, Brazen Outlaw (Duel Commander dwarves). Guides: every Dwarf that becomes tapped makes a Treasure, so the
 * Dwarves that cannot attack this turn (summoning sick) tap anyway to crew a Vehicle or station a Spacecraft; five
 * Treasures fetch the best artifact or Dragon (Roaming Throne naming Dwarf doubles the engine, then the finishers).
 */
public final class MagdaPilot {
    public static final String MAGDA = "Magda, Brazen Outlaw";
    static final boolean LOG = System.getProperty("magda.log") != null;

    private MagdaPilot() {
    }

    public static boolean active(final Player ai) {
        if (ai == null || !MetaPilot.enabled) {
            return false;
        }
        for (final Card c : ai.getCommanders()) {
            if (MAGDA.equals(c.getName())) {
                return true;
            }
        }
        return false;
    }

    static void log(final Player ai, final String what) {
        if (LOG) {
            System.out.println("[Magda] T" + ai.getGame().getPhaseHandler().getTurn() + " " + what);
        }
    }

    static boolean main1(final Player ai) {
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        return ph.isPlayerTurn(ai) && ph.is(PhaseType.MAIN1) && ai.getGame().getStack().isEmpty();
    }

    static boolean magdaInPlay(final Player ai) {
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            if (MAGDA.equals(c.getName())) {
                return true;
            }
        }
        return false;
    }

    static int treasures(final Player ai) {
        int n = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            n += c.getType().hasSubtype("Treasure") ? 1 : 0;
        }
        return n;
    }

    /** A Dwarf that taps for value now: untapped, and it could not attack this turn anyway. */
    static boolean idleDwarf(final Card c) {
        return c.isCreature() && c.getType().hasCreatureType("Dwarf") && c.isUntapped() && c.isSick()
                && c.getNetPower() > 0;
    }

    public static SpellAbility sureCast(final Player ai, final List<SpellAbility> all) {
        if (!active(ai) || all == null || all.isEmpty()) {
            return null;
        }
        try {
            if (!main1(ai) || !magdaInPlay(ai)) {
                return null;
            }
            // five Treasures: fetch now (the engine card first), before they go to pay for spells
            if (treasures(ai) >= 5) {
                for (final SpellAbility sa : all) {
                    final Card h = sa.getHostCard();
                    if (h != null && MAGDA.equals(h.getName()) && sa.isAbility()
                            && OswaldPilot.playable(ai, sa)) {
                        log(ai, "Magda: five Treasures fetch");
                        return sa;
                    }
                }
            }
            // a summoning-sick Dwarf crews or stations: a Treasure for free
            boolean idle = false;
            for (final Card c : ai.getCreaturesInPlay()) {
                idle |= idleDwarf(c);
            }
            if (idle) {
                for (final SpellAbility sa : all) {
                    final Card h = sa.getHostCard();
                    if (h == null || !sa.isAbility() || sa.getPayCosts() == null
                            || !sa.getPayCosts().hasSpecificCostType(CostTapType.class)) {
                        continue;
                    }
                    final boolean crew = sa.isCrew() && !h.isCreature();
                    final boolean station = h.getType().hasSubtype("Spacecraft");
                    if ((crew || station) && OswaldPilot.playable(ai, sa)) {
                        log(ai, (crew ? "crews " : "stations ") + h.getName() + " with a sick Dwarf");
                        return sa;
                    }
                }
            }
        } catch (final RuntimeException e) {
            return null;
        }
        return null;
    }

    /** Crew and Station: the sick Dwarves tap first (they make Treasures and could not attack). */
    public static void orderTappers(final Player ai, final CardCollection list) {
        if (!active(ai) || list == null || list.size() < 2) {
            return;
        }
        final CardCollection first = new CardCollection();
        for (final Card c : list) {
            if (idleDwarf(c)) {
                first.add(c);
            }
        }
        if (first.isEmpty()) {
            return;
        }
        list.removeAll(first);
        list.addAll(0, first);
    }

    /** Magda's fetch: Roaming Throne first (it doubles the Treasures), then the Dragons, then the Vehicles. */
    public static Card pick(final Player ai, final SpellAbility sa, final ZoneType destination, final CardCollection options) {
        if (!active(ai) || sa == null || sa.getHostCard() == null || options == null || options.isEmpty()
                || !MAGDA.equals(sa.getHostCard().getName())) {
            return null;
        }
        final Player opp = OswaldPilot.opponent(ai);
        final String[] order;
        if (OswaldPilot.painterDeck(opp)) {
            order = new String[] {"Pithing Needle", "Disruptor Flute", "Roaming Throne", "Smaug the Magnificent"};
        } else {
            order = new String[] {"Roaming Throne", "Smaug the Magnificent", "Summon: Bahamut", "Smuggler's Copter",
                    "Clown Car", "Universal Automaton", "Tangle Wire", "High-Speed Hoverbike"};
        }
        for (final String n : order) {
            if (OswaldPilot.mine(ai, n) != null) {
                continue;
            }
            for (final Card c : options) {
                if (n.equals(c.getName())) {
                    log(ai, "Magda fetches " + n);
                    return c;
                }
            }
        }
        return null;
    }
}
