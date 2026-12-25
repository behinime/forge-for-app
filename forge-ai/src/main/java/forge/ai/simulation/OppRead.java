package forge.ai.simulation;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import forge.StaticData;
import forge.card.ColorSet;
import forge.card.MagicColor;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CardFactory;
import forge.game.player.Player;
import forge.game.zone.ZoneType;
import forge.item.PaperCard;

/**
 * Reading the opponent without knowing its list: the role of every card (card-roles.txt), the other halves of the known
 * combos it belongs to, and what a commander's deck usually is and holds (commander-core.txt). The files are written by
 * tools/catalogo.py, tipo_mazzo.py and liste_tipiche.py. Every card of the opponent is noted the first time it shows on
 * the table, in a graveyard or in exile. With -Doswald.read=true the pilot's picture of the opponent (OswaldPilot.opp)
 * comes from here (expected) and no longer from the opponent's real list.
 */
public final class OppRead {
    private static final Map<String, List<String>> ROLES = new HashMap<>();
    private static final Map<String, List<String>> PARTNERS = new HashMap<>();
    private static final Map<String, String> TYPE = new HashMap<>();
    private static final Map<String, Set<String>> CORE = new HashMap<>();
    /** The recent lists of a commander: how many were read and in how many each card is (commander-odds.txt). */
    private static final class Lists {
        final int read;
        final Map<String, Integer> times = new HashMap<>();
        double cards;

        Lists(final int read) {
            this.read = read;
        }
    }

    /** The pilot plays on the reading instead of the opponent's whole list. */
    static boolean ON = Boolean.getBoolean("oswald.read");
    /** The rules that go by the roles of the catalogue instead of by card names (off until a round confirms them). */
    static boolean TAGS = Boolean.getBoolean("oswald.tags");
    /** Every deck that thinks imagines the opponent's deck in its copies, not only Oswald's pilot (-Dmeta.read=true). */
    static boolean ALL = Boolean.getBoolean("meta.read");
    /**
     * Measure of the base alone: no commander is known (no typical list, no group, no usual cards, no priorities
     * written for it); every deck is read from its colours and from the cards it shows (-Doswald.blind=true).
     */
    static boolean BLIND = Boolean.getBoolean("oswald.blind");
    private static final Map<String, Lists> ODDS = new HashMap<>();
    /** The single recent lists of a commander: the versions of its deck that go around (commander-lists.txt). */
    private static final Map<String, List<Set<String>>> VERSIONS = new HashMap<>();
    /** A card seen that a version does not play: how much less likely that version becomes. */
    private static final double OFF_LIST = 0.15;
    private static final Map<String, double[]> TRAITS = new ConcurrentHashMap<>();
    /** Per game and per player (by name: the same in the copies): the cards of that player seen so far. */
    private static final Map<Game, Map<String, Set<String>>> SEEN = Collections.synchronizedMap(new WeakHashMap<>());

    static {
        read("/card-roles.txt", f -> {
            ROLES.put(f[0], list(f[1], ","));
            if (f.length > 2) {
                PARTNERS.put(f[0], list(f[2], ";"));
            }
        });
        read("/commander-core.txt", f -> {
            TYPE.put(f[0], f[1]);
            CORE.put(f[0], new HashSet<>(f.length > 2 ? list(f[2], ";") : Collections.emptyList()));
        });
        read("/commander-odds.txt", f -> {
            final Lists l = new Lists(Integer.parseInt(f[1]));
            for (final String x : list(f[2], ";")) {
                final int sp = x.indexOf(' ');
                final int n = Integer.parseInt(x.substring(0, sp));
                l.times.put(x.substring(sp + 1), n);
                l.cards += (double) n / l.read;
            }
            ODDS.put(f[0], l);
        });
        read("/commander-lists.txt", f -> VERSIONS.computeIfAbsent(f[0], x -> new ArrayList<>())
                .add(new HashSet<>(list(f.length > 1 ? f[1] : "", ";"))));
    }

    private interface Line {
        void take(String[] fields);
    }

    private static void read(final String file, final Line line) {
        try (InputStream in = OppRead.class.getResourceAsStream(file)) {
            if (in == null) {
                return;
            }
            final BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String l = r.readLine(); l != null; l = r.readLine()) {
                final String[] f = l.split("\\|");
                if (f.length >= 2 && !l.startsWith("#")) {
                    line.take(f);
                }
            }
        } catch (final Exception e) {
            // without the files nothing is read
        }
    }

    private static List<String> list(final String s, final String sep) {
        final List<String> out = new ArrayList<>();
        for (final String x : s.split(sep)) {
            if (!x.trim().isEmpty()) {
                out.add(x.trim());
            }
        }
        return out;
    }

    /** The cards already written to the log. */
    private static final Map<Game, Set<String>> TOLD = Collections.synchronizedMap(new WeakHashMap<>());

    /** From this chance on, the other half of a combo counts as expected in the opponent's deck. */
    private static final double PARTNER_ODDS = 0.25;
    private static final Set<String> TYPES = new HashSet<>(java.util.Arrays.asList("creatura", "artefatto", "incantesimo",
            "istantaneo", "stregoneria", "planeswalker", "terra", "equip", "aura", "veicolo", "battaglia", "comandante"));

    private OppRead() {
    }

    /** The role labels of a card; empty when the catalogue does not know it. */
    public static List<String> roles(final String card) {
        return ROLES.getOrDefault(card, Collections.emptyList());
    }

    public static boolean is(final String card, final String role) {
        return roles(card).contains(role);
    }

    /** The cards that close a known combo together with this one. */
    public static List<String> partners(final String card) {
        return PARTNERS.getOrDefault(card, Collections.emptyList());
    }

    static String commanderKey(final Player p) {
        final List<String> names = new ArrayList<>();
        for (final Card c : p.getCommanders()) {
            names.add(c.getName());
        }
        final String both = String.join(" + ", names);
        if (TYPE.containsKey(both) || names.size() < 2) {
            return both;
        }
        Collections.reverse(names);
        return String.join(" + ", names);
    }

    /** The usual type of the deck of this commander (group and subtype, e.g. "aggro tribale (goblin)"); null when unknown. */
    public static String deckType(final Player p) {
        return BLIND ? null : TYPE.get(commanderKey(p));
    }

    /**
     * The group of the opponent's deck: aggro, control, midrange or combo. A known commander has the group Simone
     * accepted; an unknown one is guessed from the roles of the cards its deck is expected to hold (a rough guess:
     * about 7 in 10 of the known decks come out right this way).
     */
    public static String group(final Player p) {
        final String type = deckType(p);
        if (type != null) {
            return type.split("[ ,]")[0];
        }
        return group(expected(p));
    }

    static String group(final Map<String, Double> deck) {
        double creatures = 0;
        double counters = 0;
        double sweepers = 0;
        double tutors = 0;
        double combo = 0;
        for (final Map.Entry<String, Double> e : deck.entrySet()) {
            final List<String> r = roles(e.getKey());
            final double w = e.getValue();
            if (r.contains("creatura")) {
                creatures += w;
            }
            if (r.contains("counter")) {
                counters += w;
            }
            if (r.contains("rimozione-di-massa")) {
                sweepers += w;
            }
            if (r.contains("tutore") && !r.contains("terra")) {
                tutors += w;
            }
            for (final String other : partners(e.getKey())) {
                if (deck.getOrDefault(other, 0d) >= PARTNER_ODDS) {
                    combo += w;
                    break;
                }
            }
        }
        if (creatures <= 14) {
            return counters + sweepers >= 8 ? "control" : "combo";
        }
        if (combo >= 6 && tutors >= 6) {
            return "combo";
        }
        return counters >= 10 || tutors >= 7 ? "midrange" : "aggro";
    }

    /** The cards most tournament lists of this commander play. */
    public static Set<String> core(final Player p) {
        return BLIND ? Collections.emptySet() : CORE.getOrDefault(commanderKey(p), Collections.emptySet());
    }

    /** The opponent's cards already seen this game. */
    public static Set<String> seen(final Player o) {
        final Map<String, Set<String>> m = SEEN.get(o.getGame());
        final Set<String> s = m == null ? null : m.get(o.getName());
        return s == null ? Collections.emptySet() : s;
    }

    /** What a card known only by name counts for in the picture of a deck; null when Forge has no such card. */
    static double[] traits(final String name, final Game g) {
        double[] t = TRAITS.get(name);
        if (t == null) {
            final PaperCard pc = StaticData.instance().getCommonCards().getCard(name);
            if (pc == null) {
                return null;
            }
            // a card with a negative id gets no abilities; this one is in no zone and its id is never handed out by the game
            t = OswaldPilot.Tally.traits(CardFactory.getCard(pc, null, Integer.MAX_VALUE, g));
            TRAITS.put(name, t);
        }
        return t;
    }

    private static ColorSet identity(final Iterable<String> names) {
        ColorSet out = ColorSet.C;
        for (final String n : names) {
            final PaperCard pc = StaticData.instance().getCommonCards().getCard(n);
            if (pc != null) {
                out = ColorSet.combine(out, pc.getRules().getColorIdentity());
            }
        }
        return out;
    }

    /**
     * What the opponent's deck probably holds: card -> probability. The cards already seen are certain. The rest comes
     * from the recent lists of the commander; for a commander without lists it comes from the lists of all the others,
     * each weighing the more the closer its colours are and the more of the seen cards it plays.
     */
    static Map<String, Double> expected(final Player o) {
        return expected(commanderKey(o), seen(o));
    }

    static Map<String, Double> expected(final String commander, final Set<String> seen) {
        return expected(commander, seen, BLIND ? null : narrowed(commander, seen));
    }

    /** The versions of this commander's deck; empty when none is known. */
    static List<Set<String>> versions(final String commander) {
        return BLIND ? Collections.emptyList() : VERSIONS.getOrDefault(commander, Collections.emptyList());
    }

    /**
     * Which version the opponent is on, as a real player works it out: every card seen makes the lists that play it
     * more likely and the others less. The weights add up to 1.
     */
    static double[] versionOdds(final String commander, final Set<String> seen) {
        final List<Set<String>> v = versions(commander);
        final List<String> commanders = list(commander, " \\+ ");
        final double[] w = new double[v.size()];
        double sum = 0;
        for (int i = 0; i < w.length; i++) {
            w[i] = 1;
            for (final String c : seen) {
                if (!commanders.contains(c) && !v.get(i).contains(c)) {
                    w[i] *= OFF_LIST;
                }
            }
            sum += w[i];
        }
        for (int i = 0; i < w.length; i++) {
            w[i] /= sum;
        }
        return w;
    }

    /** The lists of the commander weighed by the cards seen: null when it has none. */
    private static Lists narrowed(final String commander, final Set<String> seen) {
        final List<Set<String>> v = versions(commander);
        if (v.size() < 2 || seen.isEmpty()) {
            return ODDS.get(commander);
        }
        final double[] w = versionOdds(commander, seen);
        final Lists l = new Lists(10000);
        for (int i = 0; i < w.length; i++) {
            final int share = (int) Math.round(w[i] * l.read);
            for (final String c : v.get(i)) {
                l.times.merge(c, share, Integer::sum);
            }
            l.cards += w[i] * v.get(i).size();
        }
        l.times.replaceAll((c, n) -> Math.min(n, l.read));
        return l;
    }

    /** One whole version drawn by its weight: the copies of the thinking play against a real list, not a blend. */
    private static Lists oneVersion(final String commander, final Set<String> seen, final Random rnd) {
        final List<Set<String>> v = versions(commander);
        if (v.isEmpty()) {
            return BLIND ? null : ODDS.get(commander);
        }
        final double[] w = versionOdds(commander, seen);
        double at = rnd.nextDouble();
        int pick = 0;
        for (int i = 0; i < w.length; i++) {
            pick = i;
            at -= w[i];
            if (at < 0) {
                break;
            }
        }
        final Lists l = new Lists(1);
        v.get(pick).forEach(c -> l.times.put(c, 1));
        l.cards = v.get(pick).size();
        return l;
    }

    /**
     * The answers the opponent may still have: how many counterspells and removal spells are expected among the cards
     * not seen yet (the ones already used are out). {counters, removal}.
     */
    static double[] answersLeft(final Player o) {
        final Set<String> seen = seen(o);
        final double[] left = new double[2];
        for (final Map.Entry<String, Double> e : expected(o).entrySet()) {
            if (seen.contains(e.getKey())) {
                continue;
            }
            final List<String> r = roles(e.getKey());
            left[0] += r.contains("counter") ? e.getValue() : 0;
            left[1] += r.contains("rimozione") ? e.getValue() : 0;
        }
        return left;
    }

    /**
     * The chance that the opponent holds a counterspell it can cast now, read as a player reads it: from how many it
     * has left, how many cards it holds, and the mana it left open (mana kept open on our turn speaks for an answer,
     * a tapped-out opponent can only have a free one).
     */
    static double counterOdds(final Player o) {
        final int hand = o.getCardsIn(ZoneType.Hand).size();
        final int hidden = hand + o.getCardsIn(ZoneType.Library).size();
        if (hand == 0 || hidden == 0) {
            return 0;
        }
        final double left = Math.min(hidden, answersLeft(o)[0]);
        double p = 1 - Math.pow(1 - left / hidden, hand);
        int open = 0;
        for (final Card c : o.getCardsIn(ZoneType.Battlefield)) {
            open += c.isLand() && !c.isTapped() ? 1 : 0;
        }
        final boolean theirTurn = o.getGame().getPhaseHandler().isPlayerTurn(o);
        if (open == 0) {
            p *= 0.15;
        } else if (open >= 2 && !theirTurn) {
            p = 2 * p / (1 + p); // twice the odds: who holds a counter keeps the mana for it
        }
        return p;
    }

    /** The commanders with lists that an unknown one may be playing like: how likely each is, adding up to 1. */
    private static Map<Lists, Double> alike(final List<String> commanders, final Set<String> seen) {
        final ColorSet colors = identity(commanders);
        final Map<Lists, Double> out = new LinkedHashMap<>();
        double best = Double.NEGATIVE_INFINITY;
        for (final String known : new TreeSet<>(ODDS.keySet())) { // a fixed order: the same seed draws the same deck
            final Lists l = ODDS.get(known);
            if (BLIND && known.equals(String.join(" + ", commanders))) {
                continue; // its own lists would give it away
            }
            final ColorSet other = identity(list(known, " \\+ "));
            final int common = Integer.bitCount(colors.getColor() & other.getColor());
            final int all = Integer.bitCount(colors.getColor() | other.getColor());
            double w = 4 * Math.log(0.05 + (all == 0 ? 1 : (double) common / all));
            for (final String c : seen) {
                w += Math.log((l.times.getOrDefault(c, 0) + 0.3) / (l.read + 1));
            }
            out.put(l, w);
            best = Math.max(best, w);
        }
        final double top = best;
        out.replaceAll((l, w) -> Math.exp(w - top));
        double sum = 0;
        for (final double w : out.values()) {
            sum += w;
        }
        final double total = sum;
        out.replaceAll((l, w) -> w / total);
        return out;
    }

    /** @param own the lists to read; null: a mix of the lists of all the commanders alike */
    private static Map<String, Double> expected(final String commander, final Set<String> seen, final Lists own) {
        final Map<String, Double> odds = new HashMap<>();
        final List<String> commanders = list(commander, " \\+ ");
        double size = 0;
        if (own != null) {
            own.times.forEach((c, n) -> odds.put(c, (double) n / own.read));
            size = own.cards;
        } else {
            for (final Map.Entry<Lists, Double> e : alike(commanders, seen).entrySet()) {
                size += e.getValue() * e.getKey().cards;
                e.getKey().times.forEach((c, n) -> odds.merge(c, e.getValue() * n / e.getKey().read, Double::sum));
            }
        }
        final ColorSet mine = identity(commanders);
        odds.keySet().removeIf(c -> !identity(Collections.singleton(c)).hasNoColorsExcept(mine));
        commanders.forEach(odds::remove);
        // what was seen is certain, what was not shares the places left
        double rest = 0;
        int certain = 0;
        for (final String c : seen) {
            certain += commanders.contains(c) ? 0 : 1;
        }
        for (final Map.Entry<String, Double> e : odds.entrySet()) {
            rest += seen.contains(e.getKey()) ? 0 : e.getValue();
        }
        final double scale = rest == 0 ? 0 : Math.max(0, size - certain) / rest;
        odds.replaceAll((c, w) -> Math.min(1, w * scale));
        seen.forEach(c -> odds.put(c, 1d));
        commanders.forEach(c -> odds.put(c, 1d));
        return odds;
    }

    /**
     * Draws a whole hidden part of a deck from {@link #expected}: each card is in it as often as its probability says,
     * and the slots no card takes are basic lands of the commander's colours.
     */
    static List<String> imagine(final String commander, final Set<String> seen, final int slots, final Random rnd) {
        Lists source = oneVersion(commander, seen, rnd);
        if (source == null) {
            // for an unknown commander one of the decks alike, not a mix of all: a mix has no plan and plays too weakly
            double at = rnd.nextDouble();
            for (final Map.Entry<Lists, Double> e : alike(list(commander, " \\+ "), seen).entrySet()) {
                source = e.getKey();
                at -= e.getValue();
                if (at < 0) {
                    break;
                }
            }
        }
        final Map<String, Double> odds = expected(commander, seen, source);
        if (BLIND || !ODDS.containsKey(commander)) {
            // the deck alike may have lost its cards of other colours: the holes are filled from all the decks alike
            double missing = source.cards;
            for (final double w : odds.values()) {
                missing -= w;
            }
            final Map<String, Double> others = expected(commander, seen);
            others.keySet().removeAll(odds.keySet());
            double sum = 0;
            for (final double w : others.values()) {
                sum += w;
            }
            if (missing > 0 && sum > 0) {
                final double share = missing / sum;
                others.forEach((c, w) -> odds.put(c, Math.min(1, w * share)));
            }
        }
        odds.keySet().removeAll(seen);
        odds.keySet().removeAll(list(commander, " \\+ "));
        final List<String> names = new ArrayList<>(odds.keySet());
        Collections.sort(names); // the same seed must give the same deck
        Collections.shuffle(names, rnd);
        double sum = 0;
        for (final double w : odds.values()) {
            sum += w;
        }
        final double scale = sum > slots ? slots / sum : 1;
        final List<String> out = new ArrayList<>();
        // systematic sampling: one starting point, then a card at every whole step of the summed probabilities
        double next = rnd.nextDouble();
        double reached = 0;
        for (final String n : names) {
            reached += odds.get(n) * scale;
            if (reached > next && out.size() < slots) {
                out.add(n);
                next++;
            }
        }
        final ColorSet colors = identity(list(commander, " \\+ "));
        final List<String> basics = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            if (colors.hasAnyColor(MagicColor.WUBRG[i])) {
                basics.add(MagicColor.Constant.BASIC_LANDS.get(i));
            }
        }
        for (int i = 0; out.size() < slots; i++) {
            out.add(basics.isEmpty() ? "Wastes" : basics.get(i % basics.size()));
        }
        Collections.shuffle(out, rnd);
        return out;
    }

    /**
     * In a copy of the game made for thinking, the opponent's cards the pilot cannot see are swapped for an imagined
     * deck, so that the copies do not tell what the opponent really plays. Cards seen before and hidden again (back in
     * the hand, shuffled in) are known to be in the deck and stay.
     *
     * @param viewer the thinking player, in the original game
     */
    static void dealImagined(final Game copy, final GameCopier copier, final Player viewer, final Random rnd) {
        final Player real = OswaldPilot.opponent(viewer);
        if (real == null || real.getCommanders().isEmpty()) {
            return;
        }
        look(viewer.getGame(), real);
        final Set<String> seen = new HashSet<>(seen(real));
        SEEN.computeIfAbsent(copy, x -> new java.util.concurrent.ConcurrentHashMap<>()).put(real.getName(), seen);
        final Player o = (Player) copier.find(real);
        final Map<ZoneType, List<Card>> cards = new EnumMap<>(ZoneType.class);
        final Map<ZoneType, List<Integer>> hidden = new EnumMap<>(ZoneType.class);
        int slots = 0;
        for (final ZoneType z : Arrays.asList(ZoneType.Hand, ZoneType.Library)) {
            final List<Card> in = new ArrayList<>(o.getCardsIn(z));
            final List<Integer> free = new ArrayList<>();
            for (int i = 0; i < in.size(); i++) {
                if (HiddenInfoShuffler.isHiddenFrom(in.get(i), copier, viewer.getView()) && !seen.contains(listName(in.get(i)))) {
                    free.add(i);
                }
            }
            slots += free.size();
            cards.put(z, in);
            hidden.put(z, free);
        }
        final List<String> dealt = imagine(commanderKey(real), seen, slots, rnd);
        // the hand is imagined as the open mana tells: with a counterspell as often as counterOdds says
        final int inHand = hidden.containsKey(ZoneType.Hand) && cards.keySet().iterator().next() == ZoneType.Hand
                ? hidden.get(ZoneType.Hand).size() : 0;
        if (inHand > 0 && inHand < dealt.size()) {
            final boolean holds = rnd.nextDouble() < counterOdds(real);
            int counterInHand = -1;
            int counterInLibrary = -1;
            int otherInHand = -1;
            for (int i = 0; i < dealt.size(); i++) {
                final boolean counter = is(dealt.get(i), "counter");
                if (i < inHand) {
                    counterInHand = counter && counterInHand < 0 ? i : counterInHand;
                    otherInHand = !counter && otherInHand < 0 ? i : otherInHand;
                } else if (counter && counterInLibrary < 0) {
                    counterInLibrary = i;
                }
            }
            if (holds && counterInHand < 0 && counterInLibrary >= 0 && otherInHand >= 0) {
                Collections.swap(dealt, otherInHand, counterInLibrary);
            } else if (!holds) {
                for (int i = 0, j = inHand; i < inHand; i++) {
                    if (!is(dealt.get(i), "counter")) {
                        continue;
                    }
                    while (j < dealt.size() && is(dealt.get(j), "counter")) {
                        j++;
                    }
                    if (j < dealt.size()) {
                        Collections.swap(dealt, i, j++);
                    }
                }
            }
        }
        final Iterator<String> deck = dealt.iterator();
        for (final ZoneType z : cards.keySet()) {
            for (final int i : hidden.get(z)) {
                final PaperCard pc = StaticData.instance().getCommonCards().getCard(deck.next());
                if (pc != null) {
                    final Card c = CardFactory.getCard(pc, o, copy);
                    c.setGameTimestamp(copy.getNextTimestamp());
                    cards.get(z).set(i, c);
                }
            }
            o.getZone(z).setCards(cards.get(z));
        }
    }

    private static final List<ZoneType> OPEN = Arrays.asList(ZoneType.Battlefield, ZoneType.Graveyard, ZoneType.Exile);

    /** The name the card has in the lists: the front face, also when it is transformed or a copy of something else. */
    private static String listName(final Card c) {
        final String n = c.getPaperCard() == null ? c.getName() : c.getPaperCard().getName();
        final int split = n.indexOf(" // ");
        return split < 0 ? n : n.substring(0, split);
    }

    /** A card of the opponent's own deck that everybody can see. */
    private static boolean shown(final Card c, final Player o) {
        return !c.isToken() && !c.isBasicLand() && !c.isFaceDown() && c.getOwner() == o;
    }

    /** Takes in the opponent's cards on the table, in the graveyard and in exile. */
    static void look(final Game g, final Player o) {
        final Set<String> seen = SEEN.computeIfAbsent(g, x -> new java.util.concurrent.ConcurrentHashMap<>())
                .computeIfAbsent(o.getName(), x -> Collections.synchronizedSet(new HashSet<>()));
        for (final Card c : o.getCardsIn(OPEN)) {
            if (shown(c, o)) {
                seen.add(listName(c));
            }
        }
    }

    /** Writes to the log the opponent's cards that showed up since the last time, once per turn of the real game. */
    /**
     * The other halves of this card's combos that this opponent's deck is expected to hold (seen already, or usual for
     * the commander). A combo of another deck is no threat here.
     */
    static List<String> expectedPartners(final Player o, final String card) {
        final List<String> out = new ArrayList<>();
        final List<String> all = partners(card);
        if (all.isEmpty()) {
            return out;
        }
        look(o.getGame(), o);
        final Map<String, Double> deck = expected(o);
        final String commander = commanderKey(o);
        for (final String p : all) {
            if (commander.contains(p) || deck.getOrDefault(p, 0d) >= PARTNER_ODDS) {
                out.add(p);
            }
        }
        return out;
    }

    /**
     * Simone, 2026-12-24: a combo piece is a threat only where the pilot expects to see the other pieces in that deck.
     * The roles of the card against this opponent: the catalogue's, plus "minaccia" in that case.
     */
    static List<String> roles(final Player o, final String card) {
        final List<String> r = roles(card);
        if (r.contains("minaccia") || expectedPartners(o, card).isEmpty()) {
            return r;
        }
        final List<String> out = new ArrayList<>(r);
        int at = 0;
        while (at < out.size() && TYPES.contains(out.get(at))) {
            at++;
        }
        out.add(at, "minaccia");
        return out;
    }

    /**
     * How much a card of ours matters against this opponent, from its roles and the group of the opponent's deck:
     * walls and removal against aggro, brakes and counters against combo, threats and protection against control.
     */
    static int weight(final Player o, final String card) {
        final List<String> r = roles(card);
        final String group = o.getCommanders().isEmpty() ? "midrange" : group(o);
        int w = 0;
        if ("aggro".equals(group)) {
            w += r.contains("blocco") || r.contains("stax-attacco") || r.contains("rimozione-di-massa") ? 3 : 0;
            w += r.contains("rimozione") ? 2 : 0;
            w += r.contains("cura") ? 1 : 0;
        } else if ("combo".equals(group)) {
            w += r.contains("stax") || r.contains("counter") ? 3 : 0;
            w += r.contains("hate") || r.contains("scarto") ? 2 : 0;
            w += r.contains("minaccia") ? 1 : 0;
        } else if ("control".equals(group)) {
            w += r.contains("minaccia") ? 3 : 0;
            w += r.contains("protezione") || r.contains("stax-magie") || r.contains("pesca") ? 2 : 0;
        } else {
            w += r.contains("minaccia") || r.contains("rimozione") || r.contains("pesca") ? 2 : 0;
        }
        return w;
    }

    static boolean threat(final Player o, final String card) {
        return roles(o, card).contains("minaccia");
    }

    static void watch(final Player ai) {
        final Game g = ai.getGame();
        if (g.isSimulationCopy()) {
            return;
        }
        final Player o = OswaldPilot.opponent(ai);
        if (o == null) {
            return;
        }
        look(g, o);
        final Set<String> seen = seen(o);
        Set<String> told = TOLD.get(g);
        if (told == null) {
            told = new HashSet<>();
            TOLD.put(g, told);
            final String type = deckType(o);
            OswaldPilot.log(ai, "READ commander " + commanderKey(o) + ": "
                    + (type == null ? "unknown deck, looks " + group(o) : type + ", " + core(o).size() + " usual cards known"));
        }
        for (final Card c : o.getCardsIn(OPEN)) {
            if (!shown(c, o) || !told.add(listName(c))) {
                continue;
            }
            final List<String> roles = roles(o, c.getName());
            final List<String> fear = new ArrayList<>();
            final List<String> alarm = new ArrayList<>();
            for (final String p : partners(c.getName())) {
                // a combo of another deck is no threat here: the other half must be usual for this commander
                if (core(o).isEmpty() || core(o).contains(p) || commanderKey(o).contains(p)) {
                    (seen.contains(p) ? alarm : fear).add(p);
                }
            }
            if (c.isLand() && fear.isEmpty() && alarm.isEmpty()) {
                continue;
            }
            final StringBuilder sb = new StringBuilder("SEES ").append(c.getName()).append(": ")
                    .append(roles.isEmpty() ? "unknown role" : String.join(", ", roles));
            if (!core(o).isEmpty() && !core(o).contains(c.getName()) && !c.isCommander()) {
                sb.append(" (not in the usual list)");
            }
            if (!fear.isEmpty()) {
                sb.append("; combo with ").append(String.join(", ", fear));
            }
            if (!alarm.isEmpty()) {
                sb.append("; ALARM other half already seen: ").append(String.join(", ", alarm));
            }
            OswaldPilot.log(ai, sb.toString());
        }
    }
}
