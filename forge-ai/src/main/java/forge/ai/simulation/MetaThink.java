package forge.ai.simulation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import forge.ai.ComputerUtilAbility;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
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

    private static List<SpellAbility> available(final Player p) {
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

    private static boolean timed(final Game g, final String key) {
        return TIMED.computeIfAbsent(g, k -> new HashSet<>()).add(key);
    }

    /** In a real game: the pick of the AI, or a cast that the copies found clearly better. */
    public static SpellAbility think(final Player p, final SpellAbility pick) {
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
        final List<SpellAbility> all = available(p);
        final List<Card> others = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        seen.add(host.getName());
        for (final SpellAbility s : all) {
            final Card h = s == null ? null : s.getHostCard();
            if (h != null && s.isSpell() && h.isInZone(ZoneType.Hand) && !h.isLand() && seen.add(h.getName())
                    && OswaldPilot.playable(p, s)) {
                others.add(h);
            }
        }
        // what is done without a thought: the AI's pick, or what the thoughts on the right moment say instead
        String habit = host.getName();
        String habitWhy = "ai";
        String situation = null;
        if (Timing.ON && !OppRead.BLIND) {
            // the right moment by role: a card that should be kept gives way to one whose moment is now
            final Player opp = OswaldPilot.opponent(p);
            if (opp != null) {
                final Timing.Sight sight = new Timing.Sight(p, opp);
                final Timing.Verdict mine = Timing.judge(sight, host);
                final java.util.Map<Card, Integer> score = new java.util.HashMap<>();
                Timing.Verdict best = mine;
                Card bestCard = null;
                for (final Card h : others) {
                    final Timing.Verdict v = Timing.judge(sight, h);
                    score.put(h, v.score);
                    if (v.score > best.score) {
                        best = v;
                        bestCard = h;
                    }
                }
                others.sort((a, b) -> Integer.compare(score.get(b), score.get(a)));
                final boolean thinks = OswaldBranch.META_THINK && OswaldBranch.activePlay(g, p);
                situation = mine.toString();
                if (thinks && bestCard != null && (mine.score < 0 || best.score - mine.score >= 2)) {
                    // Simone: thought and right moment work together. The moment proposes, the copies test it
                    habit = bestCard.getName();
                    habitWhy = "timing: " + best + " before " + host.getName() + " " + mine;
                    situation = best.toString();
                } else if (thinks && bestCard == null && mine.score < 0) {
                    habit = OswaldBranch.WAIT;
                    habitWhy = "timing: " + host.getName() + " " + mine;
                }
                if (!thinks && bestCard != null && (mine.score < 0 || best.score - mine.score >= 2)) {
                    final SpellAbility now = OswaldPilot.spellOf(all, bestCard.getName());
                    // once a turn per card: a cast the AI then could not make must not be asked for again
                    if (now != null && timed(g, ph.getTurn() + ":" + bestCard.getName())) {
                        System.out.println("[Meta] T" + ph.getTurn() + " TIMING: " + bestCard.getName() + " " + best
                                + " before " + host.getName() + " " + mine);
                        return now;
                    }
                }
                if (!thinks && bestCard == null && mine.score < 0 && timed(g, ph.getTurn() + ":keep")) {
                    System.out.println("[Meta] T" + ph.getTurn() + " TIMING: " + host.getName() + " " + mine);
                    OswaldBranch.waitThisTurn(g, p);
                    return null;
                }
            }
        }
        if (others.isEmpty()) {
            return null;
        }
        // memory: a cast that the thoughts of this deck learned and Simone approved goes first, without a new thought
        if (!OppRead.BLIND && !learnedFirst(p, host.getName())) {
            for (final Card h : others) {
                final SpellAbility first = learnedFirst(p, h.getName()) ? OswaldPilot.spellOf(all, h.getName()) : null;
                if (first != null) {
                    System.out.println("[Meta] T" + ph.getTurn() + " LEARNED: " + h.getName() + " before " + host.getName());
                    return first;
                }
            }
        }
        if (!OswaldBranch.META_THINK || !OswaldBranch.activePlay(g, p)) {
            return null;
        }
        // the heaviest spells first: the AI's own order of what matters, without a pilot's scores
        if (!Timing.ON) {
            others.sort((a, b) -> Integer.compare(b.getCMC(), a.getCMC()));
        }
        if (OppRead.TAGS && !Timing.ON) {
            // with the roles on: first what matters against this kind of deck (a stable sort keeps the heaviest first)
            final Player o = OswaldPilot.opponent(p);
            if (o != null) {
                others.sort((a, b) -> Integer.compare(OppRead.weight(o, b.getName()), OppRead.weight(o, a.getName())));
            }
        }
        final boolean doubt = !habit.equals(host.getName());
        final List<String> choices = new ArrayList<>();
        choices.add(host.getName());
        for (int i = 0; i < others.size() && choices.size() < OswaldBranch.MAX_CHOICES; i++) {
            choices.add(others.get(i).getName());
        }
        if (doubt && !OswaldBranch.WAIT.equals(habit) && !choices.contains(habit)) {
            choices.set(choices.size() - 1, habit);
        }
        // the moment in doubt is decisive by itself: now or keep it is the choice the copies are for
        final String decisive = doubt ? "the right moment is in doubt" : OswaldBranch.decisive(p, choices);
        if (decisive == null) {
            return null; // Simone: a thought only when the action is decisive
        }
        if (!decisive.isEmpty()) {
            System.out.println("[Meta] T" + ph.getTurn() + " THINK decisive cast: " + decisive);
        }
        if (OswaldBranch.WAIT_OPTION || Timing.ON) {
            choices.add(OswaldBranch.WAIT);
        }
        final java.util.Map<String, OswaldBranch.Tally> out = OswaldBranch.study(p, choices, habit, habitWhy, true);
        final String better = OswaldBranch.decide(out, habit);
        pick.setActivatingPlayer(p);
        if (situation != null) {
            // the memory by situation: what the copies said of this kind of card in this moment against this deck
            final Card subject = OswaldBranch.WAIT.equals(habit) || !doubt ? host : OswaldPilot.spellOf(all, habit).getHostCard();
            Timing.remember(p, subject, situation, habit, better, out);
        }
        if (doubt) {
            System.out.println("[Meta] T" + ph.getTurn() + " THINK on the right moment: " + habitWhy + ", the copies "
                    + (better.equals(habit) ? "agree" : "prefer " + better));
        }
        if (better.equals(host.getName())) {
            return null;
        }
        if (OswaldBranch.WAIT.equals(better)) {
            System.out.println("[Meta] T" + ph.getTurn() + " THINK the copies prefer waiting to casting " + host.getName());
            OswaldBranch.waitThisTurn(g, p);
            return null; // the wrapper holds the pick back
        }
        final SpellAbility alt = OswaldPilot.spellOf(available(p), better);
        if (alt != null && OswaldPilot.playable(p, alt)) {
            System.out.println("[Meta] T" + ph.getTurn() + " THINK the copies prefer casting " + better + " to " + host.getName());
            return alt;
        }
        pick.setActivatingPlayer(p);
        return null;
    }
}
