package forge.ai.simulation;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import forge.ai.ComputerUtilMana;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * The right moment of a card, by its role (Simone, 2026-12-26: "play this card first" is too simple; a removal is kept
 * for the threats that may come, the commander comes down when it is protected, a counterspell waits for the right
 * spell of that opponent). One thought per role tag of the catalogue: each looks at the table and at what the
 * opponent's typical list still holds, and says "now" or "keep it", with the reason. The statistics of the thoughts
 * say which cards are strong; these thoughts say when.
 *
 * Off unless -Dpilot.timing=true, until Simone has read and approved the thoughts.
 */
public final class Timing {
    static final boolean ON = Boolean.getBoolean("pilot.timing");

    private Timing() {
    }

    /** What a thought says of casting a card now: above zero now, below zero keep it, zero no opinion. */
    public static final class Verdict {
        public final int score;
        public final String why;

        Verdict(final int score, final String why) {
            this.score = score;
            this.why = why;
        }

        @Override
        public String toString() {
            return (score > 0 ? "now" : score < 0 ? "keep" : "free") + " (" + why + ")";
        }
    }

    private static final Verdict FREE = new Verdict(0, "no reason to hurry or to wait");

    /** What the player sees and expects when it weighs a card. */
    static final class Sight {
        final Player me;
        final Player o;
        final String theirGroup;
        final String myGroup;
        int theirPower;
        int theirCreatures;
        int myCreatures;
        int myThreats; // our commander or a threat of ours on the table
        Card worstOnTable; // their most dangerous permanent on the table
        int worstValue;
        double threatsToCome; // threats their list still holds, not seen yet
        double worstToCome; // the mana value of the heaviest threat that is likely to come (odds 40% or more)
        double sweepersToCome;
        double recursionToCome;
        double removalLeft;
        double countersLeft;
        double counterOdds;
        boolean theirCommanderOut;
        int mana;
        int lands;
        int turn;
        int theirHand;
        boolean pressure;
        int theirOpen; // their untapped lands
        int theirLands;

        Sight(final Player me, final Player o) {
            this.me = me;
            this.o = o;
            theirGroup = o.getCommanders().isEmpty() ? "midrange" : OppRead.group(o);
            myGroup = me.getCommanders().isEmpty() ? "midrange" : OppRead.group(me);
            for (final Card c : o.getCardsIn(ZoneType.Battlefield)) {
                if (c.isCreature()) {
                    theirCreatures++;
                    theirPower += Math.max(0, c.getNetPower());
                }
                theirOpen += c.isLand() && !c.isTapped() ? 1 : 0;
                theirLands += c.isLand() ? 1 : 0;
                if (c.isLand() || c.isToken()) {
                    continue;
                }
                final int v = danger(o, c);
                if (v > worstValue) {
                    worstValue = v;
                    worstOnTable = c;
                }
                theirCommanderOut |= c.isCommander();
            }
            for (final Card c : me.getCardsIn(ZoneType.Battlefield)) {
                myCreatures += c.isCreature() ? 1 : 0;
                myThreats += !c.isLand() && (c.isCommander() || OppRead.is(c.getName(), "minaccia")) ? 1 : 0;
                lands += c.isLand() ? 1 : 0;
            }
            final Set<String> seen = OppRead.seen(o);
            for (final Map.Entry<String, Double> e : OppRead.expected(o).entrySet()) {
                if (seen.contains(e.getKey())) {
                    continue;
                }
                final List<String> r = OppRead.roles(e.getKey());
                if (r.contains("minaccia")) {
                    threatsToCome += e.getValue();
                }
                sweepersToCome += r.contains("rimozione-di-massa") ? e.getValue() : 0;
                recursionToCome += r.contains("ricorsione") ? e.getValue() : 0;
            }
            if (!theirCommanderOut && !o.getCommanders().isEmpty()) {
                threatsToCome += 1; // the commander is always still to come
                worstToCome = 6;
            } else if (threatsToCome >= 2) {
                worstToCome = 5;
            } else if (threatsToCome >= 0.8) {
                worstToCome = 3;
            }
            final double[] left = OppRead.answersLeft(o);
            countersLeft = left[0];
            removalLeft = left[1];
            counterOdds = OppRead.counterOdds(o);
            mana = ComputerUtilMana.getAvailableManaEstimate(me);
            turn = me.getGame().getPhaseHandler().getTurn();
            theirHand = o.getCardsIn(ZoneType.Hand).size();
            pressure = theirPower > 0 && theirPower * 3 >= me.getLife();
        }

        /** A card in our hand with this role that we could still pay for after spending {@code spent} mana. */
        boolean holds(final String role, final Card but, final int spent) {
            for (final Card c : me.getCardsIn(ZoneType.Hand)) {
                if (c != but && OppRead.is(c.getName(), role) && c.getCMC() <= mana - spent) {
                    return true;
                }
            }
            return false;
        }

        boolean inHand(final String role, final Card but) {
            for (final Card c : me.getCardsIn(ZoneType.Hand)) {
                if (c != but && !c.isLand() && OppRead.is(c.getName(), role)) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * How dangerous a permanent of the opponent is, as a player rates it at a glance (about its mana value; 4 and
     * more deserves a removal). Simone, 2026-12-26: small things can be threats too, so the card is crossed with the
     * typical list of that deck: a small permanent that the lists of this commander usually play and that works as an
     * engine there (draws, protects, brakes, feeds a combo, speeds a ramp or combo deck up early) counts as a threat.
     */
    static int danger(final Player o, final Card c) {
        int v = 0;
        if (c.isCommander()) {
            v = Math.max(4, c.getCMC() + 1);
        }
        if (OppRead.threat(o, c.getName())) {
            v = Math.max(v, Math.max(4, c.getCMC())); // a threat of that deck is always worth a removal
        }
        if (c.isCreature()) {
            v = Math.max(v, Math.min(7, Math.max(0, c.getNetPower())));
        }
        if (v < 4 && keyCard(o, c) != null) {
            v = 4;
        }
        return v;
    }

    /** Why a small permanent is a key card of that opponent's typical list, or null. */
    static String keyCard(final Player o, final Card c) {
        if (c.isLand() || c.isToken() || !OppRead.core(o).contains(c.getName())) {
            return null;
        }
        final List<String> r = OppRead.roles(c.getName());
        if (isStax(r)) {
            return "their brake";
        }
        if (r.contains("pesca")) {
            return "their card engine";
        }
        if (r.contains("protezione")) {
            return "it protects their threats";
        }
        if (r.contains("sacrificio") || r.contains("ricorsione")) {
            return "an engine of their deck";
        }
        final String type = OppRead.deckType(o);
        if (r.contains("mana") && c.isCreature() && type != null && (type.startsWith("combo") || type.contains("ramp"))
                && o.getGame().getPhaseHandler().getTurn() <= 10) {
            return "early mana of a deck that lives on it";
        }
        return null;
    }

    /** The order in which the roles speak: the first one with an opinion decides. */
    private static final List<String> ORDER = Arrays.asList("counter", "rimozione-di-massa", "rimozione", "protezione",
            "minaccia", "stax", "hate", "mana", "tutore", "pesca", "scarto", "blocco", "pedine", "ricorsione",
            "danno-diretto", "sacrificio", "cura", "velocita", "utility");

    /** The thought of the moment for a card in the hand of {@code me}. */
    public static Verdict judge(final Player me, final Card card) {
        final Player o = OswaldPilot.opponent(me);
        if (o == null || card == null) {
            return FREE;
        }
        return judge(new Sight(me, o), card);
    }

    static Verdict judge(final Sight s, final Card card) {
        final List<String> roles = OppRead.roles(card.getName());
        if (card.isCommander()) {
            final Verdict v = threat(s, card, true);
            if (v.score != 0) {
                return v;
            }
        }
        for (final String role : ORDER) {
            if (!roles.contains(role) && !(role.equals("stax") && isStax(roles))) {
                continue;
            }
            final Verdict v = byRole(s, card, role, roles);
            if (v.score != 0) {
                return v;
            }
        }
        return FREE;
    }

    private static boolean isStax(final List<String> roles) {
        for (final String r : roles) {
            if (r.startsWith("stax")) {
                return true;
            }
        }
        return false;
    }

    private static Verdict byRole(final Sight s, final Card card, final String role, final List<String> roles) {
        switch (role) {
        case "counter":
            return counter(s, card);
        case "rimozione-di-massa":
            return sweeper(s);
        case "rimozione":
            return removal(s, card);
        case "protezione":
            return protection(s, card);
        case "minaccia":
            return threat(s, card, false);
        case "stax":
            return stax(s, roles);
        case "hate":
            return hate(s);
        case "mana":
            return mana(s, card);
        case "tutore":
            return tutor(s, card);
        case "pesca":
            return draw(s, card);
        case "scarto":
            return discard(s);
        case "blocco":
            return wall(s);
        case "pedine":
            return tokens(s);
        case "ricorsione":
            return recursion(s);
        case "danno-diretto":
            return burn(s, card);
        case "sacrificio":
            return sacrifice(s);
        case "cura":
            return life(s);
        case "velocita":
            return haste(s, card);
        default:
            return utility(s, card);
        }
    }

    /** Counter: never thrown away in our own turn; it waits, with its mana, for the spell that matters. */
    private static Verdict counter(final Sight s, final Card card) {
        return new Verdict(-2, "a counterspell waits for the right spell of the opponent");
    }

    /**
     * The spell on the stack is worth a counterspell: their commander, a threat or a combo piece of that deck, a
     * sweeper against our table, a removal aimed at our commander or at our threat, a counterspell against ours.
     * Null: no opinion, the AI decides as it always did.
     */
    public static Boolean counterThis(final Player me, final SpellAbility counter, final SpellAbility target) {
        if (!ON || !MetaPilot.enabled || me == null || target == null || target.getHostCard() == null) {
            return null;
        }
        final Boolean forced = OswaldBranch.forcedResponse(me.getGame(), me);
        if (forced != null) {
            return forced; // a copy of a thought: the answer under test
        }
        final Player o = target.getActivatingPlayer();
        if (o == null || o == me || OswaldPilot.active(me)) {
            return null;
        }
        final Card c = target.getHostCard();
        final List<String> r = OppRead.roles(o, c.getName());
        String why = null;
        final Sight s = new Sight(me, o);
        if (c.isCommander() && target.isSpell()) {
            why = commanderWorthIt(o, c, s);
        } else if (r.contains("minaccia")) {
            why = "a threat of their deck";
        } else if (r.contains("rimozione-di-massa") && me.getCreaturesInPlay().size() >= 2) {
            why = "a sweeper against our table";
        } else if (r.contains("counter")) {
            why = "it protects our spell";
        } else if (r.contains("rimozione") && target.usesTargeting() && target.getTargets() != null) {
            for (final Card t : target.getTargets().getTargetCards()) {
                if (t.getController() == me && (t.isCommander() || OppRead.is(t.getName(), "minaccia"))) {
                    why = "it saves " + t.getName();
                }
            }
        }
        // Simone, 26 Dec: the right spell is wider than commander and threats
        final boolean keySpell = why != null;
        if (why == null && target.isSpell()) {
            why = widerReason(me, o, c, r, target, s);
        }
        int counters = 0;
        for (final Card h : me.getCardsIn(ZoneType.Hand)) {
            counters += OppRead.is(h.getName(), "counter") ? 1 : 0;
        }
        final boolean free = counter != null && counter.isSpell() && counter.getPayCosts() != null
                && counter.getPayCosts().getTotalMana().isZero() && counter.getHostCard().getCMC() >= 2;
        final boolean soft = counter != null && counter.hasParam("UnlessCost");
        if (why == null && !free && target.isSpell()) {
            if (soft && s.turn <= 6 && c.getCMC() >= 2) {
                why = "a soft counterspell bites only early";
            } else if (s.theirHand == 0 && c.getCMC() >= 2) {
                why = "they play off the top: this spell is their whole turn";
            } else if (counters >= 2 && c.getCMC() >= 3 || s.threatsToCome < 0.8 && c.getCMC() >= 2) {
                why = counters >= 2 ? "a second counterspell is in hand" : "their list has little left that is worse";
            }
        }
        // the Aragorn guide: with more counterspells in hand, the most specific one goes first
        if (why != null && counter != null && !counter.hasParam("UnlessCost") && generic(counter)) {
            for (final Card h : me.getCardsIn(ZoneType.Hand)) {
                if (h == counter.getHostCard() || !OppRead.is(h.getName(), "counter")) {
                    continue;
                }
                for (final SpellAbility other : h.getSpellAbilities()) {
                    if (other.getApi() == forge.game.ability.ApiType.Counter && !generic(other) && other.usesTargeting()
                            && other.canTarget(target) && !other.getPayCosts().getTotalMana().isZero()
                            && forge.ai.ComputerUtilMana.canPayManaCost(other, me, 0, false)) {
                        if (!me.getGame().isSimulationCopy()) {
                            System.out.println("[Timing] T" + s.turn + " counter on " + c.getName() + ": "
                                    + h.getName() + " first, the general counterspell stays in hand");
                        }
                        return false;
                    }
                }
            }
        }
        // the trade of mana: two or three mana are not spent on a one drop, unless it is a key card
        if (why != null && !keySpell && !free && !soft && c.getCMC() <= 1 && counter != null
                && counter.getHostCard().getCMC() >= 2 && !isStaxSpells(r)) {
            if (!me.getGame().isSimulationCopy()) {
                System.out.println("[Timing] T" + s.turn + " counter on " + c.getName() + ": kept, a bad trade of mana (" + why + ")");
            }
            why = null;
            return false;
        }
        if (!me.getGame().isSimulationCopy()) {
            System.out.println("[Timing] T" + s.turn + " counter on " + c.getName() + ": "
                    + (why == null ? "kept, threats still to come " + String.format("%.1f", s.threatsToCome) : why));
        }
        if (why2(me, o, c, s, counters, why != null)) {
            // Simone: thought and right moment together, also for the answers in the opponent's turn
            final String key = s.turn + ":" + target.getId();
            final java.util.Map<String, Boolean> done = THOUGHT.computeIfAbsent(me.getGame(), k -> new java.util.HashMap<>());
            if (!done.containsKey(key)) {
                final String habit = why != null ? OswaldBranch.COUNTER : OswaldBranch.PASS;
                final List<String> choices = Arrays.asList(habit, why != null ? OswaldBranch.PASS : OswaldBranch.COUNTER);
                final String sit = why != null ? "counter now: " + why : "counter kept: threats still to come";
                final java.util.Map<String, OswaldBranch.Tally> out = OswaldBranch.study(me, choices, habit,
                        "timing: " + sit + " on " + c.getName(), true);
                final String better = OswaldBranch.decide(out, habit);
                remember(me, counter.getHostCard(), sit, habit, better, out);
                System.out.println("[Meta] T" + s.turn + " THINK on the answer to " + c.getName() + ": " + sit
                        + ", the copies " + (better.equals(habit) ? "agree" : "prefer " + better));
                done.put(key, OswaldBranch.COUNTER.equals(better));
            }
            // Simone, 26 Dec: for the answers the copies say too little to decide; they stay as memory
        }
        return why != null;
    }

    /** A counterspell that takes any spell. */
    private static boolean generic(final SpellAbility counter) {
        final String v = counter.getParamOrDefault("ValidTgts", "Card");
        return v.equals("Card") || v.equals("Card,Emblem") || v.startsWith("Card.inZone") || v.equals("Spell");
    }

    private static boolean isStaxSpells(final List<String> r) {
        return r.contains("stax-magie");
    }

    /**
     * Simone: a commander is countered by how dangerous it is and by how much the counterspell slows them down.
     * An expensive one always; a cheap one (two mana or less) only when it is a threat of that deck or when casting it
     * again would eat their whole next turn.
     */
    private static String commanderWorthIt(final Player o, final Card c, final Sight s) {
        if (c.getCMC() >= 3) {
            return "their commander";
        }
        if (OppRead.threat(o, c.getName()) || keyCard(o, c) != null) {
            return "their commander, cheap but a threat";
        }
        final int again = c.getCMC() + 2 * (o.getCommanderCast(c) + 1);
        if (again >= s.theirLands + 1) {
            return "their commander: casting it again costs them the next turn";
        }
        return null;
    }

    /** The spells that are worth a counterspell beside commander and threats, read on the typical list. */
    private static String widerReason(final Player me, final Player o, final Card c, final List<String> r,
                                      final SpellAbility target, final Sight s) {
        if (r.contains("stax-magie")) {
            return "it would switch our counterspells off";
        }
        if (r.contains("equip") && (s.theirCreatures >= 1 || s.theirGroup.startsWith("aggro"))
                && (r.contains("rimozione") || r.contains("pesca") || r.contains("minaccia"))) {
            return "an equipment that wins the fights";
        }
        if (target.usesTargeting() && target.getTargets() != null) {
            for (final Card t : target.getTargets().getTargetCards()) {
                if (t.isInZone(ZoneType.Graveyard) && t.isCreature() && (t.getCMC() >= 4 || danger(o, t) >= 4)) {
                    return "it brings " + t.getName() + " back from the graveyard";
                }
            }
        }
        if (r.contains("tutore") && !c.isLand() && s.theirGroup.startsWith("combo")) {
            return "a tutor of a combo deck";
        }
        if (keyCard(o, c) != null && c.getCMC() >= 2) {
            return "a key card of their list: " + keyCard(o, c);
        }
        return null;
    }

    private static final java.util.Map<forge.game.Game, java.util.Map<String, Boolean>> THOUGHT =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** An answer worth a thought: a heavy spell let through, or the only counterspell spent with worse still to come. */
    private static boolean why2(final Player me, final Player o, final Card c, final Sight s, final int counters,
                                final boolean counterIt) {
        if (me.getGame().isSimulationCopy() || !OswaldBranch.activePlay(me.getGame(), me)) {
            return false;
        }
        return counterIt ? counters <= 1 && s.threatsToCome >= 1 : c.getCMC() >= 3;
    }

    /**
     * The memory by situation (the second branch of the memory, beside the one by card): one line for each thought
     * on the right moment, with the kind of card, the moment, the deck in front and what the copies said. The lines
     * are only collected; nothing changes in the pilot until Simone approves what they show.
     */
    static void remember(final Player me, final Card card, final String situation, final String habit,
                         final String chosen, final java.util.Map<String, OswaldBranch.Tally> out) {
        final Player o = OswaldPilot.opponent(me);
        if (o == null || card == null || me.getGame().isSimulationCopy()) {
            return;
        }
        final List<String> roles = OppRead.roles(card.getName());
        final StringBuilder line = new StringBuilder("[Memo] T").append(me.getGame().getPhaseHandler().getTurn());
        String role = card.isCommander() ? "comandante" : "nessuno";
        for (final String r : ORDER) {
            if (!card.isCommander() && (roles.contains(r) || r.equals("stax") && isStax(roles))) {
                role = r; // the same role the thought judged the card by
                break;
            }
        }
        line.append(" role=").append(role);
        for (final Card k : me.getCommanders()) {
            line.append(" | me=").append(k.getName());
        }
        for (final Card k : o.getCommanders()) {
            line.append(" | vs=").append(k.getName());
        }
        line.append(" | group=").append(OppRead.group(o)).append(" | card=").append(card.getName());
        line.append(" | situation=").append(situation).append(" | habit=").append(habit).append(" | chosen=").append(chosen);
        // Simone: keep as much as possible, the situation and the cards
        final Sight v = new Sight(me, o);
        line.append(" | myGroup=").append(v.myGroup).append(" | life=").append(me.getLife()).append("/").append(o.getLife());
        line.append(" | lands=").append(v.lands).append(" | mana=").append(v.mana).append(" | theirOpen=").append(v.theirOpen);
        line.append(" | myHand=").append(me.getCardsIn(ZoneType.Hand).size()).append(" | theirHand=").append(v.theirHand);
        line.append(" | creatures=").append(v.myCreatures).append("/").append(v.theirCreatures);
        line.append(" | theirPower=").append(v.theirPower).append(" | pressure=").append(v.pressure);
        line.append(" | worst=").append(v.worstOnTable == null ? "-" : v.worstOnTable.getName());
        line.append(String.format(java.util.Locale.ROOT,
                " | threatsToCome=%.1f | removalLeft=%.1f | countersLeft=%.1f | counterOdds=%.2f | sweepersToCome=%.1f",
                v.threatsToCome, v.removalLeft, v.countersLeft, v.counterOdds, v.sweepersToCome));
        line.append(" | stack=").append(me.getGame().getStack().isEmpty() ? "-"
                : String.valueOf(me.getGame().getStack().peekAbility().getHostCard()));
        line.append(" | hand=").append(OswaldBranch.names(me.getCardsIn(ZoneType.Hand), true));
        line.append(" | board=").append(OswaldBranch.names(me.getCardsIn(ZoneType.Battlefield), false));
        line.append(" | theirs=").append(OswaldBranch.names(o.getCardsIn(ZoneType.Battlefield), false));
        line.append(" | theirSeen=[").append(String.join("; ", OppRead.seen(o))).append("]");
        line.append(" | results");
        for (final java.util.Map.Entry<String, OswaldBranch.Tally> e : out.entrySet()) {
            line.append(" | ").append(e.getKey()).append(": ").append(e.getValue());
        }
        System.out.println(line);
    }

    /** Sweeper: when it takes more from them than from us, or when we are dying on the table. */
    private static Verdict sweeper(final Sight s) {
        if (s.theirCreatures >= s.myCreatures + 2 || s.pressure && s.theirCreatures > s.myCreatures) {
            return new Verdict(2, "sweeper: their creatures " + s.theirCreatures + " against ours " + s.myCreatures);
        }
        return new Verdict(-2, "sweeper kept: it would not take more from them than from us");
    }

    /** Removal: for the worst thing they have, unless their list still holds something clearly worse. */
    private static Verdict removal(final Sight s, final Card card) {
        if (s.worstOnTable == null) {
            return new Verdict(-2, "removal kept: nothing on their table");
        }
        if (s.pressure) {
            return new Verdict(2, "removal now: we are under pressure");
        }
        if (s.worstValue >= 4 || s.worstValue >= s.worstToCome) {
            final String key = keyCard(s.o, s.worstOnTable);
            return new Verdict(2, "removal now on " + s.worstOnTable.getName() + ": "
                    + (key != null ? "a key card of their list (" + key + ")" : "nothing worse is expected"));
        }
        if (s.inHand("rimozione", card) || s.inHand("rimozione-di-massa", card)) {
            return new Verdict(1, "removal now: another one stays in hand for the worse threat");
        }
        return new Verdict(-1, "removal kept for a worse threat: only " + s.worstOnTable.getName()
                + " is out and " + String.format("%.1f", s.threatsToCome) + " threats are still to come");
    }

    /** Protection: a permanent when there is something to protect; an instant stays in hand for the answer. */
    private static Verdict protection(final Sight s, final Card card) {
        if (card.isInstant() || card.hasKeyword(forge.game.keyword.Keyword.FLASH)) {
            return new Verdict(-2, "protection kept for their answer");
        }
        if (s.myThreats > 0 && s.removalLeft >= 1) {
            return new Verdict(2, "protection now: there is something to protect and they have removal left");
        }
        if (s.myThreats == 0) {
            return new Verdict(-1, "protection waits for something to protect");
        }
        return FREE;
    }

    /** Threat and commander: when it is protected, or when they cannot answer; else first the protection. */
    private static Verdict threat(final Sight s, final Card card, final boolean commander) {
        final String what = commander ? "commander" : "threat";
        final boolean guarded = s.holds("protezione", card, card.getCMC()) || s.holds("counter", card, card.getCMC());
        if (guarded) {
            return new Verdict(2, what + " now: protected by a card in hand with its mana");
        }
        // Simone: also when the opponent cannot answer for some reason (our brake on its spells, no mana at all)
        for (final Card c : s.me.getCardsIn(ZoneType.Battlefield)) {
            if (OppRead.is(c.getName(), "stax-magie")) {
                return new Verdict(2, what + " now: under " + c.getName() + " they cannot answer");
            }
        }
        if (s.theirOpen == 0 && s.counterOdds < 0.2) {
            return new Verdict(2, what + " now: they are tapped out");
        }
        final double answers = s.removalLeft + s.countersLeft;
        // Simone: or as a bait for their removal, when something better follows (this turn or later)
        if (answers >= 2 && !commander) {
            final Card better = better(s, card);
            if (better != null) {
                return new Verdict(2, what + " now as a bait: " + better.getName() + " follows");
            }
        }
        if (s.counterOdds < 0.2 && answers < 2) {
            return new Verdict(2, what + " now: they have few answers left");
        }
        if ("aggro".equals(s.myGroup) || s.pressure) {
            return new Verdict(1, what + " now: our deck wins by speed");
        }
        final boolean guardNextTurn = s.inHand("protezione", card) || s.inHand("counter", card);
        if (guardNextTurn && (s.counterOdds >= 0.35 || s.removalLeft >= 4) && s.lands < card.getCMC() + 3) {
            return new Verdict(-1, what + " waits one turn for the mana of its protection (counter odds "
                    + Math.round(100 * s.counterOdds) + "%, removal left " + Math.round(s.removalLeft) + ")");
        }
        return new Verdict(1, what + " now: waiting gains nothing");
    }

    /** A threat of ours still to play that matters more than this one: the commander or a heavier threat in hand. */
    private static Card better(final Sight s, final Card card) {
        for (final Card c : s.me.getCardsIn(Arrays.asList(ZoneType.Hand, ZoneType.Command))) {
            if (c != card && !c.isLand() && (c.isCommander() || OppRead.is(c.getName(), "minaccia"))
                    && c.getCMC() > card.getCMC()) {
                return c;
            }
        }
        return null;
    }

    /** Stax: early and against the right kind of deck; a lock that hurts us as much waits until we are ahead. */
    private static Verdict stax(final Sight s, final List<String> roles) {
        final boolean fits = roles.contains("stax-attacco") && ("aggro".equals(s.theirGroup) || s.theirCreatures >= 2)
                || roles.contains("stax-magie") && ("combo".equals(s.theirGroup) || "control".equals(s.theirGroup))
                || roles.contains("stax-abilita") && "combo".equals(s.theirGroup);
        if (fits) {
            return new Verdict(2, "brake now: it stops what this " + s.theirGroup + " deck does");
        }
        if (roles.contains("stax-mana") || roles.contains("stax-stap")) {
            return s.myThreats > 0 || s.myCreatures > s.theirCreatures
                    ? new Verdict(1, "brake on mana now: we are ahead on the table")
                    : new Verdict(-1, "brake on mana waits: it would stop us as much as them");
        }
        return s.turn <= 8 ? new Verdict(1, "brake early") : FREE;
    }

    /** Graveyard hate: at once against a deck that lives off the graveyard, else when the mana is free. */
    private static Verdict hate(final Sight s) {
        final String type = OppRead.deckType(s.o);
        final boolean yard = type != null && (type.contains("reanimator") || type.contains("cimitero"))
                || s.recursionToCome >= 3 || s.o.getCardsIn(ZoneType.Graveyard).size() >= 8 && s.recursionToCome >= 1;
        return yard ? new Verdict(2, "graveyard hate now: this deck uses its graveyard") : new Verdict(-1,
                "graveyard hate waits: their graveyard is no danger yet");
    }

    /** Mana: before anything else in the first turns; late it is only a card. */
    private static Verdict mana(final Sight s, final Card card) {
        if (s.lands <= 4 && card.getCMC() <= 3) {
            return new Verdict(2, "mana first: it speeds up every turn after this");
        }
        return FREE;
    }

    /** Tutor: when we know what is missing and can use it soon; not while a threat or an answer is more urgent. */
    private static Verdict tutor(final Sight s, final Card card) {
        if (s.pressure && s.mana - card.getCMC() < 2) {
            return new Verdict(-1, "tutor waits: under pressure the mana goes to the table");
        }
        return "combo".equals(s.myGroup) ? new Verdict(1, "tutor now: our deck needs its pieces") : FREE;
    }

    /** Draw: when the hand is thin or the mana is free; not when it leaves the answer in hand without mana. */
    private static Verdict draw(final Sight s, final Card card) {
        final int left = s.mana - card.getCMC();
        if ((s.inHand("counter", card) || s.inHand("protezione", card)) && left < 2 && !"aggro".equals(s.theirGroup)
                && card.isInstant()) {
            return new Verdict(-1, "draw waits for their end step: the mana stays up for the answer");
        }
        if (s.me.getCardsIn(ZoneType.Hand).size() <= 3) {
            return new Verdict(1, "draw now: the hand is thin");
        }
        return FREE;
    }

    /** Discard: early, while their hand is full, and before our threat to clear its way. */
    private static Verdict discard(final Sight s) {
        if (s.theirHand == 0) {
            return new Verdict(-2, "discard kept: their hand is empty");
        }
        if (s.theirHand >= 3 && !"aggro".equals(s.theirGroup)) {
            return new Verdict(2, "discard now: it takes their answer before our threat comes down");
        }
        return FREE;
    }

    /** Wall: at once against creatures; against the others it is the last thing to play. */
    private static Verdict wall(final Sight s) {
        if ("aggro".equals(s.theirGroup) || s.theirCreatures >= 2 || s.pressure) {
            return new Verdict(2, "wall now: their creatures are the danger");
        }
        return new Verdict(-1, "wall waits: no creature to stop");
    }

    /** Tokens: wide against spot removal; not all in front of a sweeper their list still holds. */
    private static Verdict tokens(final Sight s) {
        if (s.sweepersToCome >= 1.5 && s.myCreatures >= 3) {
            return new Verdict(-1, "tokens wait: their list still holds sweepers and our table is already wide");
        }
        return new Verdict(1, "tokens now: more bodies than their removal");
    }

    /** Recursion: only when the graveyard holds something worth it. */
    private static Verdict recursion(final Sight s) {
        for (final Card c : s.me.getCardsIn(ZoneType.Graveyard)) {
            if (!c.isLand() && (OppRead.is(c.getName(), "minaccia") || c.getCMC() >= 4)) {
                return new Verdict(1, "recursion now: " + c.getName() + " is in the graveyard");
            }
        }
        return new Verdict(-2, "recursion kept: nothing worth it in the graveyard yet");
    }

    /** Burn: to the face when it closes the game or our deck races; else it is a removal and follows that thought. */
    private static Verdict burn(final Sight s, final Card card) {
        if (s.o.getLife() <= 6 || "aggro".equals(s.myGroup) && s.worstOnTable == null) {
            return new Verdict(1, "burn now: their life is the target");
        }
        return OppRead.is(card.getName(), "rimozione") ? removal(s, card) : FREE;
    }

    /** Sacrifice outlet: when there is something to feed it. */
    private static Verdict sacrifice(final Sight s) {
        return s.myCreatures >= 2 ? new Verdict(1, "sacrifice outlet now: there is fodder") : new Verdict(-1,
                "sacrifice outlet waits for fodder");
    }

    /** Life gain: against a race, not before. */
    private static Verdict life(final Sight s) {
        if (s.pressure || "aggro".equals(s.theirGroup) && s.me.getLife() <= 12) {
            return new Verdict(2, "life now: it wins the race");
        }
        return FREE;
    }

    /** Haste: the turn the creature it speeds up comes down, or when one is already there. */
    private static Verdict haste(final Sight s, final Card card) {
        if (s.myThreats > 0 || s.myCreatures > 0) {
            return new Verdict(1, "haste now: a creature is there to use it");
        }
        return card.isCreature() ? FREE : new Verdict(-1, "haste waits for the creature it speeds up");
    }

    /** Utility: with the mana nothing else wants. */
    private static Verdict utility(final Sight s, final Card card) {
        return FREE;
    }
}
