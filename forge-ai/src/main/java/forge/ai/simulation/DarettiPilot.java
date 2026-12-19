package forge.ai.simulation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import forge.ai.ComputerUtilMana;
import forge.game.Game;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardCollectionView;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * A pilot for Simone's mono-red Daretti, Scrap Savant deck (Duel Commander): Painter's Servant + Grindstone as the
 * kill, Goblin Welder / Goblin Engineer / Daretti / Trash for Treasure as the engine that brings back big artifacts
 * and lost combo pieces, Wildfire and the moon cards as the land-denial fallback.
 *
 * Active only for a player whose commander is Daretti, Scrap Savant. Many of the deck's cards are marked
 * AI:RemoveDeck:All (Daretti himself, Welder, Trash for Treasure, Faithless Looting), so the default AI never casts
 * them: this pilot casts and activates them explicitly. Log lines with -Ddaretti.log=1.
 */
public final class DarettiPilot {
    private DarettiPilot() {
    }

    static final String DARETTI = OswaldPilot.DARETTI;
    static final String SERVANT = "Painter's Servant";
    static final String GRINDSTONE = "Grindstone";
    static final String WELDER = "Goblin Welder";
    static final String ENGINEER = "Goblin Engineer";
    static final String TRASH = "Trash for Treasure";
    static final boolean LOG = System.getProperty("daretti.log") != null;

    /** Big artifacts worth bringing back, by how much the pilot wants them on the table. */
    static final Map<String, Integer> FATTY = new HashMap<>();
    static {
        FATTY.put("Wurmcoil Engine", 150);
        FATTY.put("Portal to Phyrexia", 140);
        FATTY.put("Myr Battlesphere", 130);
        FATTY.put("Combustible Gearhulk", 120);
        FATTY.put("Darksteel Juggernaut", 110);
        FATTY.put("Phyrexian Dragon Engine", 100);
        FATTY.put("Spine of Ish Sah", 100);
        FATTY.put("Memory Jar", 90);
        FATTY.put("Soul of New Phyrexia", 110);
        FATTY.put("Mindslaver", 100);
        FATTY.put("Cityscape Leveler", 110);
        FATTY.put("Extinguisher Battleship", 100);
    }
    static final Set<String> ROCKS = new HashSet<>(Arrays.asList("Arcane Signet", "Fellwar Stone", "Fire Diamond",
            "Mind Stone", "Prismatic Lens", "Basalt Monolith", "Worn Powerstone", "Thran Dynamo", "Everflowing Chalice",
            "Jeweled Amulet", "Glittering Stockpile", "Cursed Mirror"));
    static final Set<String> LOCKS = new HashSet<>(Arrays.asList("Tangle Wire", "Winter Orb", "Winter Moon",
            "Crucible of Worlds", "Defense Grid", "Pithing Needle", "Disruptor Flute", "Lightning Greaves", "Lavaspur Boots",
            "Mana Web", "Smokestack"));
    static final Set<String> SWEEPERS = new HashSet<>(Arrays.asList("Pyroclasm", "Anger of the Gods", "Brotherhood's End",
            "Sweltering Suns", "Kozilek's Return"));
    static final Set<String> LAND_DENIAL = new HashSet<>(Arrays.asList("Wildfire", "Burning of Xinye", "Devastation",
            "Destructive Force", "Obliterate"));

    static final Set<String> KEEP = new HashSet<>(Arrays.asList(SERVANT, GRINDSTONE, WELDER, ENGINEER, TRASH,
            "Urza's Saga", "Inventors' Fair"));

    /** Welder untapped in play or Daretti with 2 loyalty: a fatty in the graveyard comes back next. */
    static boolean reanimatorReady(final Player ai) {
        final Card w = mine(ai, WELDER);
        final Card d = mine(ai, DARETTI);
        return w != null && fodder(ai, null) != null
                || d != null && d.getCounters(forge.game.card.CounterEnumType.LOYALTY) >= 2 && fodder(ai, null) != null;
    }

    /** The engine creatures do not attack into blockers: Welder, Engineer and the Servant stay home. */
    public static boolean staysHome(final Player ai, final Card c) {
        if (!active(ai) || c == null) {
            return false;
        }
        final String n = c.getName();
        if (!WELDER.equals(n) && !ENGINEER.equals(n) && !SERVANT.equals(n)) {
            return false;
        }
        return true;
    }

    /** Needle / Flute name: their planeswalker in play, then their commander (Flute taxes any), then a card with an
     *  activated ability they have in play; never a card of our own list. */
    static String nameFor(final Player ai, final SpellAbility sa, final java.util.Set<String> taken) {
        final java.util.Set<String> ownNames = new java.util.HashSet<>();
        for (final Card c : ai.getAllCards()) {
            ownNames.add(c.getName());
        }
        final boolean flute = "Disruptor Flute".equals(sa.getHostCard().getName());
        final Player o = OswaldPilot.opponent(ai);
        final List<String> order = new ArrayList<>();
        for (final Card c : o.getCardsIn(ZoneType.Battlefield)) {
            if (c.isPlaneswalker()) {
                order.add(c.getName());
            }
        }
        for (final Card c : o.getCommanders()) {
            if (flute || hasActivated(c)) {
                order.add(c.getName());
            }
        }
        for (final Card c : o.getCardsIn(ZoneType.Battlefield)) {
            if (!c.isLand() && hasActivated(c)) {
                order.add(c.getName());
            }
        }
        for (final String n : order) {
            if (!taken.contains(n) && !ownNames.contains(n)) {
                return n;
            }
        }
        return null;
    }

    static boolean hasActivated(final Card c) {
        for (final SpellAbility a : c.getSpellAbilities()) {
            if (a.isActivatedAbility() && !a.isManaAbility()) {
                return true;
            }
        }
        return false;
    }

    /** Needle and Flute come down once they have a good name (the default AI never casts the Flute). */
    static SpellAbility namer(final Player ai, final List<SpellAbility> all) {
        for (final String n : new String[] {"Disruptor Flute", "Pithing Needle"}) {
            final SpellAbility sa = spell(all, n);
            if (sa != null && nameFor(ai, sa, new java.util.HashSet<>()) != null && playable(ai, sa)) {
                log(ai, "casts " + n);
                return sa;
            }
        }
        return null;
    }

    public static boolean active(final Player ai) {
        if (ai == null || !MetaPilot.enabled) {
            return false;
        }
        for (final Card c : ai.getCommanders()) {
            if (DARETTI.equals(c.getName())) {
                return true;
            }
        }
        return false;
    }

    static void log(final Player ai, final String what) {
        if (LOG) {
            System.out.println("[Daretti] T" + ai.getGame().getPhaseHandler().getTurn() + " " + what);
        }
        VetoLog.note(ai, "daretti | " + what);
    }

    // ------------------------------------------------------------------------------------ helpers

    static Card mine(final Player ai, final String name) {
        return OswaldPilot.mine(ai, name);
    }

    static Card inZone(final Player ai, final ZoneType z, final String name) {
        for (final Card c : ai.getCardsIn(z)) {
            if (name.equals(c.getName())) {
                return c;
            }
        }
        return null;
    }

    static boolean owns(final Player ai, final String name) {
        return mine(ai, name) != null || inZone(ai, ZoneType.Hand, name) != null;
    }

    static int mana(final Player ai) {
        try {
            return ComputerUtilMana.getAvailableManaEstimate(ai, false);
        } catch (final RuntimeException e) {
            return 0;
        }
    }

    static boolean myMain(final Player ai) {
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        return ph.isPlayerTurn(ai) && (ph.is(PhaseType.MAIN1) || ph.is(PhaseType.MAIN2)) && ai.getGame().getStack().isEmpty();
    }

    /** The other half of the kill is on the battlefield or in the hand. */
    static boolean partnerNear(final Player ai, final String piece) {
        final String other = SERVANT.equals(piece) ? GRINDSTONE : SERVANT;
        return owns(ai, other) || inZone(ai, ZoneType.Graveyard, other) != null
                && (mine(ai, WELDER) != null || mine(ai, ENGINEER) != null || mine(ai, DARETTI) != null || owns(ai, TRASH));
    }

    /** How much the pilot wants this artifact on its battlefield (to keep it, or to bring it back). */
    static int value(final Player ai, final Card c) {
        final String n = c.getName();
        if (SERVANT.equals(n) || GRINDSTONE.equals(n)) {
            return partnerNear(ai, n) ? 300 : 90;
        }
        if (FATTY.containsKey(n)) {
            return FATTY.get(n);
        }
        if ("Ensnaring Bridge".equals(n)) {
            return 80;
        }
        if (LOCKS.contains(n)) {
            return 60;
        }
        if (c.isToken()) {
            if (c.isCreature()) {
                return 10 + 5 * Math.max(0, c.getNetPower());
            }
            return 2; // Treasure, Clue, Food
        }
        if (c.isLand()) {
            return 40; // Darksteel Citadel, Great Furnace, Treasure Vault: a land drop
        }
        if ("Thran Dynamo".equals(n)) {
            return 50;
        }
        if ("Worn Powerstone".equals(n)) {
            return 45;
        }
        if (ROCKS.contains(n)) {
            return 35;
        }
        switch (n) {
            case "Phyrexian Walker":
                return 4;
            case "Shield Sphere":
                return 8;
            case "Arcum's Astrolabe":
                return 10;
            case "Pyrite Spellbomb":
                return 12;
            case "Walking Ballista":
                return 15 + 5 * c.getCounters(forge.game.card.CounterEnumType.P1P1);
            case "Tezzeret, Cruel Captain":
                return 70;
            default:
                return 30;
        }
    }

    /** The cheapest artifact to give up, or null; never the card that is also the target, never a needed combo piece. */
    static Card fodder(final Player ai, final Card except) {
        Card best = null;
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            if (!c.isArtifact() || c.equals(except) || SERVANT.equals(c.getName()) || GRINDSTONE.equals(c.getName())) {
                continue;
            }
            if (c.isLand() && landCount(ai) <= 4) {
                continue;
            }
            if (best == null || value(ai, c) < value(ai, best)) {
                best = c;
            }
        }
        return best;
    }

    /** The best artifact card to bring back from the own graveyard (MV <= maxCmc), or null. */
    static Card bestTarget(final Player ai, final int maxCmc) {
        Card best = null;
        for (final Card c : ai.getCardsIn(ZoneType.Graveyard)) {
            if (!c.isArtifact() || c.getCMC() > maxCmc) {
                continue;
            }
            if (best == null || value(ai, c) > value(ai, best)) {
                best = c;
            }
        }
        return best;
    }

    static int landCount(final Player ai) {
        int n = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            n += c.isLand() ? 1 : 0;
        }
        return n;
    }

    static boolean worthSwap(final Player ai, final Card target, final Card fodder) {
        return target != null && fodder != null && value(ai, target) >= 90 && value(ai, target) - value(ai, fodder) >= 40;
    }

    static boolean playable(final Player ai, final SpellAbility sa) {
        return OswaldPilot.playable(ai, sa);
    }

    // ------------------------------------------------------------------------------------ what to play

    public static SpellAbility sureCast(final Player ai, final List<SpellAbility> all) {
        if (!active(ai) || all == null || all.isEmpty()) {
            return null;
        }
        try {
            final SpellAbility r = plan(ai, all);
            if (r != null && ai.getController() instanceof forge.ai.PlayerControllerAi
                    && ((forge.ai.PlayerControllerAi) ai.getController()).getAi().hasFailedToCast(r)) {
                return null;
            }
            return r;
        } catch (final RuntimeException e) {
            if (LOG) {
                System.out.println("[Daretti] ERROR " + e);
                e.printStackTrace(System.out);
            }
            return null;
        }
    }

    static SpellAbility plan(final Player ai, final List<SpellAbility> all) {
        if (!myMain(ai)) {
            return null;
        }
        SpellAbility sa = kill(ai, all);
        if (sa == null && STAX_FIRST) {
            sa = staxFirst(ai, all);
        }
        if (sa == null) {
            sa = shieldFirst(ai, all);
        }
        if (sa == null) {
            sa = assemble(ai, all);
        }
        if (sa == null) {
            sa = recoverPiece(ai, all);
        }
        if (sa == null) {
            sa = castCommander(ai, all);
        }
        if (sa == null) {
            sa = dareti(ai, all);
        }
        if (sa == null) {
            sa = welder(ai, all);
        }
        if (sa == null) {
            sa = engineerAbility(ai, all);
        }
        if (sa == null) {
            sa = trash(ai, all);
        }
        if (sa == null) {
            sa = engine(ai, all);
        }
        if (sa == null) {
            sa = landDenial(ai, all);
        }
        if (sa == null) {
            sa = namer(ai, all);
        }
        return sa;
    }

    static SpellAbility kill(final Player ai, final List<SpellAbility> all) {
        final Card servant = mine(ai, SERVANT);
        final Card grind = mine(ai, GRINDSTONE);
        if (servant == null || grind == null || grind.isTapped()) {
            return null;
        }
        final SpellAbility act = OswaldPilot.abilityOf(all, grind, ApiType.Repeat);
        if (act != null && OswaldPilot.targetOpponent(ai, act) && playable(ai, act)) {
            log(ai, "KILL: Grindstone with Painter's Servant");
            return act;
        }
        return null;
    }

    static SpellAbility spell(final List<SpellAbility> all, final String name) {
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h != null && sa.isSpell() && name.equals(h.getName())
                    && (h.isInZone(ZoneType.Hand) || h.isInZone(ZoneType.Command))) {
                return sa;
            }
        }
        return null;
    }

    static final boolean STAX_FIRST = System.getProperty("daretti.stax") != null;

    /** Stax mode: rocks first, then the locks, then the protected combo (unless the kill is on this turn). */
    static SpellAbility staxFirst(final Player ai, final List<SpellAbility> all) {
        final int m = mana(ai);
        final boolean killNow = (mine(ai, SERVANT) != null && owns(ai, GRINDSTONE) && m >= 4)
                || (mine(ai, GRINDSTONE) != null && owns(ai, SERVANT) && m >= 4) || owns(ai, SERVANT) && owns(ai, GRINDSTONE) && m >= 5;
        if (killNow) {
            return null;
        }
        final SpellAbility dar = castCommander(ai, all); // Daretti as soon as possible
        if (dar != null) {
            return dar;
        }
        for (final SpellAbility sa : all) {
            final Card h = sa.getHostCard();
            if (h != null && sa.isSpell() && h.isInZone(ZoneType.Hand) && ROCKS.contains(h.getName()) && playable(ai, sa)) {
                log(ai, "stax mode: rock " + h.getName());
                return sa;
            }
        }
        int rocks = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            rocks += c.isArtifact() && !c.isLand() && !c.getManaAbilities().isEmpty() ? 1 : 0;
        }
        final List<String> locks = new ArrayList<>(Arrays.asList("Magus of the Moon", "Winter Moon", "Tangle Wire"));
        if (rocks >= 2) {
            locks.add(0, "Winter Orb");
        }
        if (ai.getCardsIn(ZoneType.Hand).size() <= 3) {
            locks.add("Ensnaring Bridge");
        }
        for (final String n : locks) {
            final SpellAbility sa = spell(all, n);
            if (sa != null && mine(ai, n) == null && playable(ai, sa)
                    && !("Magus of the Moon".equals(n) || "Winter Moon".equals(n)) || sa != null && mine(ai, n) == null
                    && mine(ai, "Urza's Saga") == null && playable(ai, sa)) {
                log(ai, "stax mode: lock " + n);
                return sa;
            }
        }
        return null;
    }

    /** Both halves owned: Hexing Squelcher, Defense Grid or Greaves come down first when the mana allows both. */
    static SpellAbility shieldFirst(final Player ai, final List<SpellAbility> all) {
        if (!owns(ai, SERVANT) || !owns(ai, GRINDSTONE) || mine(ai, SERVANT) != null && mine(ai, GRINDSTONE) != null) {
            return null;
        }
        final int m = mana(ai);
        for (final String n : new String[] {"Hexing Squelcher", "Defense Grid", "Lightning Greaves"}) {
            final SpellAbility sa = spell(all, n);
            if (sa != null && mine(ai, n) == null && playable(ai, sa)
                    && (m >= 5 + sa.getPayCosts().getTotalMana().getCMC() || m <= 4)) {
                log(ai, "shield before the combo: " + n);
                return sa;
            }
        }
        return null;
    }

    /** The pieces come down in the order that leaves the Servant on the table the shortest time. */
    static SpellAbility assemble(final Player ai, final List<SpellAbility> all) {
        final int m = mana(ai);
        final boolean servantIn = mine(ai, SERVANT) != null;
        final boolean grindIn = mine(ai, GRINDSTONE) != null;
        final SpellAbility g = spell(all, GRINDSTONE);
        final SpellAbility s = spell(all, SERVANT);
        if (servantIn && g != null && m >= 4 && playable(ai, g)) {
            log(ai, "combo: Grindstone with the Servant in play");
            return g;
        }
        if (grindIn && s != null && m >= 5 && !mine(ai, GRINDSTONE).isTapped() && playable(ai, s)) {
            log(ai, "combo: Servant with the Grindstone in play");
            return s;
        }
        if (!grindIn && g != null && s != null && m >= 1 && playable(ai, g)) {
            log(ai, "combo: both in hand, Grindstone first");
            return g;
        }
        return null;
    }

    /** A combo piece in the graveyard with the other half near: Daretti -2, Welder, Engineer or Trash bring it back. */
    static SpellAbility recoverPiece(final Player ai, final List<SpellAbility> all) {
        final Card t = bestTarget(ai, 99);
        if (t == null || value(ai, t) < 300) {
            return null;
        }
        SpellAbility sa = engineerAbility(ai, all);
        if (sa == null) {
            sa = welder(ai, all);
        }
        if (sa == null) {
            sa = daretiMinus(ai, all);
        }
        if (sa == null) {
            sa = trash(ai, all);
        }
        if (sa != null) {
            log(ai, "recovers " + t.getName());
        }
        return sa;
    }

    static SpellAbility castCommander(final Player ai, final List<SpellAbility> all) {
        final SpellAbility d = spell(all, DARETTI);
        if (d == null || !d.getHostCard().isInZone(ZoneType.Command) && !d.getHostCard().isInZone(ZoneType.Hand)) {
            return null;
        }
        if (playable(ai, d)) {
            log(ai, "casts Daretti");
            return d;
        }
        return null;
    }

    static SpellAbility daretiMinus(final Player ai, final List<SpellAbility> all) {
        final Card d = mine(ai, DARETTI);
        if (d == null) {
            return null;
        }
        final Card t = bestTarget(ai, 99);
        final Card f = fodder(ai, null);
        if (!worthSwap(ai, t, f) || value(ai, t) < 100 || d.getCounters(forge.game.card.CounterEnumType.LOYALTY) < 2) {
            return null;
        }
        for (final SpellAbility sa : all) {
            if (d.equals(sa.getHostCard()) && sa.getApi() == ApiType.Sacrifice) {
                final SpellAbility sub = sa.getSubAbility();
                if (sub == null) {
                    return null;
                }
                sub.resetTargets();
                if (sub.canTarget(t) && sub.getTargets().add(t) && playable(ai, sa)) {
                    log(ai, "Daretti -2: " + f.getName() + " for " + t.getName());
                    return sa;
                }
                sub.resetTargets();
            }
        }
        return null;
    }

    /** Daretti: -2 when a good swap is there, otherwise +2 (the discard keeps the fatties for the graveyard). */
    static SpellAbility dareti(final Player ai, final List<SpellAbility> all) {
        final SpellAbility minus = daretiMinus(ai, all);
        if (minus != null) {
            return minus;
        }
        final Card d = mine(ai, DARETTI);
        if (d == null) {
            return null;
        }
        for (final SpellAbility sa : all) {
            if (d.equals(sa.getHostCard()) && sa.getApi() == ApiType.Discard && playable(ai, sa)) {
                log(ai, "Daretti +2");
                return sa;
            }
        }
        return null;
    }

    static SpellAbility welder(final Player ai, final List<SpellAbility> all) {
        final Card w = mine(ai, WELDER);
        if (w == null || w.isTapped() || w.isSick()) {
            return null;
        }
        final Card t = bestTarget(ai, 99);
        final Card f = fodder(ai, null);
        if (!worthSwap(ai, t, f)) {
            return null;
        }
        for (final SpellAbility sa : all) {
            if (w.equals(sa.getHostCard()) && sa.getApi() == ApiType.TargetOnly) {
                final SpellAbility sub = sa.getSubAbility();
                sa.resetTargets();
                if (sub == null) {
                    return null;
                }
                sub.resetTargets();
                if (sa.canTarget(f) && sa.getTargets().add(f) && sub.canTarget(t) && sub.getTargets().add(t)
                        && playable(ai, sa)) {
                    log(ai, "Welder: " + f.getName() + " for " + t.getName());
                    return sa;
                }
                sa.resetTargets();
                sub.resetTargets();
            }
        }
        return null;
    }

    static SpellAbility engineerAbility(final Player ai, final List<SpellAbility> all) {
        final Card e = mine(ai, ENGINEER);
        if (e == null || e.isTapped() || e.isSick()) {
            return null;
        }
        final Card t = bestTarget(ai, 3);
        final Card f = fodder(ai, null);
        if (t == null || f == null || value(ai, t) < 60 || value(ai, t) - value(ai, f) < 40) {
            return null;
        }
        for (final SpellAbility sa : all) {
            if (e.equals(sa.getHostCard()) && sa.getApi() == ApiType.ChangeZone && sa.isAbility()) {
                sa.resetTargets();
                if (sa.canTarget(t) && sa.getTargets().add(t) && playable(ai, sa)) {
                    log(ai, "Engineer: " + f.getName() + " for " + t.getName());
                    return sa;
                }
                sa.resetTargets();
            }
        }
        return null;
    }

    static SpellAbility trash(final Player ai, final List<SpellAbility> all) {
        final SpellAbility sa = spell(all, TRASH);
        if (sa == null) {
            return null;
        }
        final Card t = bestTarget(ai, 99);
        final Card f = fodder(ai, null);
        if (!worthSwap(ai, t, f) || value(ai, t) < 110) {
            return null;
        }
        sa.resetTargets();
        if (sa.canTarget(t) && sa.getTargets().add(t) && playable(ai, sa)) {
            log(ai, "Trash for Treasure: " + f.getName() + " for " + t.getName());
            return sa;
        }
        sa.resetTargets();
        return null;
    }

    /** Wildfire / Burning of Xinye when our rocks keep us ahead after the lands go (fatties survive the 4 damage). */
    static SpellAbility landDenial(final Player ai, final List<SpellAbility> all) {
        if (mine(ai, SERVANT) != null || owns(ai, SERVANT) && owns(ai, GRINDSTONE)) {
            return null;
        }
        int rocks = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            if (c.isArtifact() && !c.isLand() && !c.getManaAbilities().isEmpty()) {
                rocks++;
            }
        }
        int theirRocks = 0;
        int theirLands = 0;
        for (final Card c : OswaldPilot.opponent(ai).getCardsIn(ZoneType.Battlefield)) {
            theirLands += c.isLand() ? 1 : 0;
            theirRocks += c.isArtifact() && !c.isLand() && !c.getManaAbilities().isEmpty() ? 1 : 0;
        }
        if (rocks < 2 || rocks - theirRocks < 2 || theirLands < 4) {
            return null;
        }
        for (final String n : new String[] {"Burning of Xinye", "Wildfire"}) {
            final SpellAbility sa = spell(all, n);
            if (sa != null && playable(ai, sa)) {
                log(ai, "land denial: " + n + " with " + rocks + " rocks");
                return sa;
            }
        }
        return null;
    }

    /** The engine creatures and the looter: the default AI never casts them (AI:RemoveDeck:All). */
    static SpellAbility engine(final Player ai, final List<SpellAbility> all) {
        for (final String n : new String[] {WELDER, ENGINEER}) {
            final SpellAbility sa = spell(all, n);
            if (sa != null && mine(ai, n) == null && playable(ai, sa)) {
                log(ai, "casts " + n);
                return sa;
            }
        }
        final SpellAbility loot = spell(all, "Faithless Looting");
        if (loot != null && (fattyInHand(ai) != null || ai.getCardsIn(ZoneType.Hand).size() >= 4) && playable(ai, loot)) {
            log(ai, "Faithless Looting");
            return loot;
        }
        return null;
    }

    static Card fattyInHand(final Player ai) {
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            if (FATTY.containsKey(c.getName())) {
                return c;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------ what not to play

    public static boolean vetoed(final Player ai, final SpellAbility sa) {
        if (!active(ai) || sa == null || sa.getHostCard() == null) {
            return false;
        }
        try {
            final String n = sa.getHostCard().getName();
            if (GRINDSTONE.equals(n) && sa.getApi() == ApiType.Repeat && mine(ai, SERVANT) == null) {
                return true; // two cards milled are nothing: the Grindstone waits for the Servant
            }
            if ((WELDER.equals(n) && sa.getApi() == ApiType.TargetOnly) || (ENGINEER.equals(n) && sa.isAbility())) {
                return true; // the swaps are the pilot's (welder, engineerAbility), never the default AI's
            }
            if (("Gamble".equals(n) || "Reckless Handling".equals(n)) && sa.isSpell()) {
                final CardCollectionView h = ai.getCardsIn(ZoneType.Hand);
                boolean key = false;
                for (final Card c : h) {
                    key |= KEEP.contains(c.getName());
                }
                if (key && h.size() < 6 || h.size() < 5 && !reanimatorReady(ai)) {
                    return true; // the random discard would take a key card or the one just found
                }
            }
            if ("Brotherhood's End".equals(n) && sa.isSpell() && mine(ai, DARETTI) != null
                    && mine(ai, DARETTI).getCounters(forge.game.card.CounterEnumType.LOYALTY) <= 3) {
                return true;
            }
            if (SERVANT.equals(n) && sa.isSpell() && mine(ai, GRINDSTONE) == null) {
                return true; // the Servant comes down with the Grindstone (assemble), not alone to be removed
            }
            if (LAND_DENIAL.contains(n) && sa.isSpell()) {
                return !landDenialTime(ai);
            }
            if (("Winter Orb".equals(n) || "Tangle Wire".equals(n)) && sa.isSpell() && !STAX_FIRST) {
                if (owns(ai, SERVANT) || owns(ai, GRINDSTONE)) {
                    return true; // the kill needs open mana
                }
                if ("Winter Orb".equals(n) && !landDenialTime(ai)) {
                    return true;
                }
                if ("Tangle Wire".equals(n) && ai.getCardsIn(ZoneType.Battlefield).size()
                        >= OswaldPilot.opponent(ai).getCardsIn(ZoneType.Battlefield).size()) {
                    return true;
                }
            }
            if ("Winter Moon".equals(n) && sa.isSpell() && mine(ai, "Urza's Saga") != null) {
                return true;
            }
            if ("Magus of the Moon".equals(n) && sa.isSpell() && mine(ai, "Urza's Saga") != null) {
                return true; // the Saga would die at once
            }
            if (SWEEPERS.contains(n) && sa.isSpell()) {
                int theirs = 0;
                for (final Card c : OswaldPilot.opponent(ai).getCreaturesInPlay()) {
                    theirs += c.getNetToughness() <= 3 ? 1 : 0;
                }
                int ours = 0;
                for (final Card c : ai.getCreaturesInPlay()) {
                    if (c.getNetToughness() <= 3 && !c.isToken()) {
                        final String cn = c.getName();
                        ours += WELDER.equals(cn) || ENGINEER.equals(cn) || SERVANT.equals(cn) ? 3 : 1;
                    }
                }
                if (theirs == 0 || theirs <= ours) {
                    return true; // the sweeper would hit our goblins and Servant as hard as theirs
                }
            }
            if (LAND_DENIAL.contains(n) && sa.isSpell() && mine(ai, SERVANT) != null) {
                return true; // Wildfire kills the Servant
            }
            if (LAND_DENIAL.contains(n) && sa.isSpell() && (mine(ai, WELDER) != null || mine(ai, ENGINEER) != null)
                    && bestTarget(ai, 99) != null && value(ai, bestTarget(ai, 99)) >= 100) {
                return true; // the goblin brings the fatty back first, Wildfire after
            }
            if ("Ensnaring Bridge".equals(n) && sa.isSpell() && ai.getCardsIn(ZoneType.Hand).size() > 3) {
                return true;
            }
        } catch (final RuntimeException e) {
            return false;
        }
        return false;
    }

    /** Wildfire and its kin: our mana must survive (rocks) and the combo must not be near. */
    static boolean landDenialTime(final Player ai) {
        if (mine(ai, SERVANT) != null && owns(ai, GRINDSTONE)) {
            return false;
        }
        int rocks = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            if (c.isArtifact() && !c.isLand() && !c.getManaAbilities().isEmpty()) {
                rocks++;
            }
        }
        int mine = 0;
        int theirs = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            mine += c.isLand() ? 1 : 0;
        }
        for (final Card c : OswaldPilot.opponent(ai).getCardsIn(ZoneType.Battlefield)) {
            theirs += c.isLand() ? 1 : 0;
        }
        return rocks >= 2 || theirs > mine + 1;
    }

    // ------------------------------------------------------------------------------------ choices

    /** Tutors: the missing half of the kill; Engineer's search: a fatty for the Welder, or the piece it returns. */
    public static Card pick(final Player ai, final SpellAbility sa, final ZoneType destination, final CardCollection options) {
        if (!active(ai) || options == null || options.isEmpty() || sa == null || sa.getHostCard() == null) {
            return null;
        }
        try {
            final String host = sa.getHostCard().getName();
            if (destination == ZoneType.Graveyard && ENGINEER.equals(host)) {
                if (owns(ai, SERVANT) ^ owns(ai, GRINDSTONE)) {
                    final Card p0 = missingPiece(ai, options);
                    if (p0 != null) {
                        return choose(ai, p0, sa);
                    }
                }
                final boolean reanimator = mine(ai, WELDER) != null || mine(ai, DARETTI) != null || owns(ai, TRASH);
                if (reanimator) {
                    for (final String f : new String[] {"Wurmcoil Engine", "Portal to Phyrexia", "Myr Battlesphere",
                            "Combustible Gearhulk", "Darksteel Juggernaut"}) {
                        final Card c = named(options, f);
                        if (c != null) {
                            return choose(ai, c, sa);
                        }
                    }
                }
                final Card p = missingPiece(ai, options);
                return p == null ? null : choose(ai, p, sa);
            }
            if (destination == ZoneType.Hand && ("Gamble".equals(host) || "Reckless Handling".equals(host))
                    && reanimatorReady(ai) && ai.getCardsIn(ZoneType.Hand).size() < 5) {
                for (final String f : new String[] {"Wurmcoil Engine", "Myr Battlesphere", "Portal to Phyrexia",
                        "Combustible Gearhulk", "Darksteel Juggernaut"}) {
                    if (named(options, f) != null) {
                        return choose(ai, named(options, f), sa);
                    }
                }
            }
            if (destination == ZoneType.Hand || destination == ZoneType.Battlefield) {
                if (!owns(ai, SERVANT) && !owns(ai, GRINDSTONE) && named(options, GRINDSTONE) == null) {
                    for (final String g : new String[] {ENGINEER, WELDER}) {
                        if (named(options, g) != null && !owns(ai, g)) {
                            return choose(ai, named(options, g), sa);
                        }
                    }
                }
                final Card p = missingPiece(ai, options);
                if (p != null) {
                    return choose(ai, p, sa);
                }
                if (named(options, WELDER) != null && !owns(ai, WELDER)) {
                    return choose(ai, named(options, WELDER), sa);
                }
                if (named(options, "Urza's Saga") != null && !owns(ai, "Urza's Saga")) {
                    return choose(ai, named(options, "Urza's Saga"), sa);
                }
            }
        } catch (final RuntimeException e) {
            return null;
        }
        return null;
    }

    static Card choose(final Player ai, final Card c, final SpellAbility sa) {
        log(ai, sa.getHostCard().getName() + " finds " + c.getName());
        return c;
    }

    static Card named(final CardCollectionView cards, final String name) {
        for (final Card c : cards) {
            if (name.equals(c.getName())) {
                return c;
            }
        }
        return null;
    }

    /** The half of the kill the pilot does not have in hand or play; the Grindstone first when it has neither. */
    static Card missingPiece(final Player ai, final CardCollectionView options) {
        final boolean haveS = owns(ai, SERVANT);
        final boolean haveG = owns(ai, GRINDSTONE);
        if (haveS && !haveG) {
            return named(options, GRINDSTONE);
        }
        if (haveG && !haveS) {
            return named(options, SERVANT);
        }
        if (!haveS && !haveG) {
            final Card sv = named(options, SERVANT); // the hard half: Saga and Map find the Grindstone later
            return sv != null ? sv : named(options, GRINDSTONE);
        }
        return null;
    }

    /** Discards: the fatties first (they come back), then extra lands; never a combo piece or the engine. */
    public static CardCollection discards(final Player ai, final CardCollectionView valid, final int min, final int max,
            final SpellAbility sa) {
        if (!active(ai) || valid == null || sa == null) {
            return null;
        }
        try {
            final List<Card> order = new ArrayList<>();
            for (final Card c : valid) {
                if (FATTY.containsKey(c.getName())) {
                    order.add(c);
                }
            }
            int lands = 0;
            for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
                lands += c.isLand() ? 1 : 0;
            }
            final List<Card> handLands = new ArrayList<>();
            for (final Card c : valid) {
                if (c.isLand()) {
                    handLands.add(c);
                }
            }
            if (lands >= 4) {
                order.addAll(handLands);
            } else if (handLands.size() > 1) {
                order.addAll(handLands.subList(1, handLands.size()));
            }
            order.removeIf(c -> KEEP.contains(c.getName()));
            if (order.size() < min && sa.getApi() != null && sa.getApi() != ApiType.Discard && sa.getApi() != ApiType.Draw) {
                return null; // a cost or another effect: the default AI decides
            }
            if (order.size() < min) {
                final List<Card> rest = new ArrayList<>();
                for (final Card c : valid) {
                    if (!order.contains(c) && !KEEP.contains(c.getName())) {
                        rest.add(c);
                    }
                }
                rest.sort((a, b) -> Integer.compare(b.getCMC(), a.getCMC()));
                order.addAll(rest);
                for (final Card c : valid) {
                    if (!order.contains(c)) {
                        order.add(c); // only keys left: the default order of the hand
                    }
                }
            }
            final CardCollection out = new CardCollection();
            for (final Card c : order) {
                if (out.size() < max) {
                    out.add(c);
                }
            }
            if (out.size() < min) {
                return null;
            }
            if (!out.isEmpty()) {
                log(ai, "discards " + out);
            }
            return out;
        } catch (final RuntimeException e) {
            return null;
        }
    }

    /** Sacrifices (costs and effects): the cheapest artifact first, by the pilot's values. */
    public static CardCollection sacrifice(final Player ai, final CardCollectionView valid, final int amount) {
        if (!active(ai) || valid == null || valid.size() < amount) {
            return null;
        }
        for (final Card c : valid) {
            if (!c.isArtifact()) {
                return null; // not an artifact choice: the default AI decides
            }
        }
        final List<Card> sorted = new ArrayList<>();
        for (final Card c : valid) {
            sorted.add(c);
        }
        sorted.sort((a, b) -> Integer.compare(value(ai, a), value(ai, b)));
        final CardCollection out = new CardCollection();
        for (int i = 0; i < amount; i++) {
            out.add(sorted.get(i));
        }
        log(ai, "sacrifices " + out);
        return out;
    }

    static Game game(final Player ai) {
        return ai.getGame();
    }
}
