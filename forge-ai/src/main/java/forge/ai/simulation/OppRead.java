package forge.ai.simulation;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import forge.StaticData;
import forge.card.ColorSet;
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
    private static final Map<String, Lists> ODDS = new HashMap<>();
    private static final Map<String, double[]> TRAITS = new ConcurrentHashMap<>();
    private static final Map<Game, Set<String>> SEEN = Collections.synchronizedMap(new WeakHashMap<>());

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

    /** The usual type of the deck of this commander (aggro, control, stax+con-combo...); null when unknown. */
    public static String deckType(final Player p) {
        return TYPE.get(commanderKey(p));
    }

    /** The cards most tournament lists of this commander play. */
    public static Set<String> core(final Player p) {
        return CORE.getOrDefault(commanderKey(p), Collections.emptySet());
    }

    /** The opponent's cards already seen this game. */
    public static Set<String> seen(final Game g) {
        final Set<String> s = SEEN.get(g);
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
        return expected(commanderKey(o), seen(o.getGame()));
    }

    static Map<String, Double> expected(final String commander, final Set<String> seen) {
        final Map<String, Double> odds = new HashMap<>();
        final List<String> commanders = list(commander, " \\+ ");
        double size = 0;
        final Lists own = ODDS.get(commander);
        if (own != null) {
            own.times.forEach((c, n) -> odds.put(c, (double) n / own.read));
            size = own.cards;
        } else {
            final ColorSet colors = identity(commanders);
            final Map<Lists, Double> logs = new HashMap<>();
            double best = Double.NEGATIVE_INFINITY;
            for (final Map.Entry<String, Lists> e : ODDS.entrySet()) {
                final ColorSet other = identity(list(e.getKey(), " \\+ "));
                final int common = Integer.bitCount(colors.getColor() & other.getColor());
                final int all = Integer.bitCount(colors.getColor() | other.getColor());
                double w = 2 * Math.log(0.05 + (all == 0 ? 1 : (double) common / all));
                for (final String c : seen) {
                    w += Math.log((e.getValue().times.getOrDefault(c, 0) + 0.3) / (e.getValue().read + 1));
                }
                logs.put(e.getValue(), w);
                best = Math.max(best, w);
            }
            double sum = 0;
            for (final double w : logs.values()) {
                sum += Math.exp(w - best);
            }
            for (final Map.Entry<Lists, Double> e : logs.entrySet()) {
                final double w = Math.exp(e.getValue() - best) / sum;
                size += w * e.getKey().cards;
                e.getKey().times.forEach((c, n) -> odds.merge(c, w * n / e.getKey().read, Double::sum));
            }
            odds.keySet().removeIf(c -> !identity(Collections.singleton(c)).hasNoColorsExcept(colors));
        }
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
        final Set<String> seen = SEEN.computeIfAbsent(g, x -> new HashSet<>());
        for (final Card c : o.getCardsIn(OPEN)) {
            if (shown(c, o)) {
                seen.add(listName(c));
            }
        }
    }

    /** Writes to the log the opponent's cards that showed up since the last time, once per turn of the real game. */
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
        final Set<String> seen = seen(g);
        Set<String> told = TOLD.get(g);
        if (told == null) {
            told = new HashSet<>();
            TOLD.put(g, told);
            final String type = deckType(o);
            OswaldPilot.log(ai, "READ commander " + commanderKey(o) + ": "
                    + (type == null ? "unknown deck" : type + ", " + core(o).size() + " usual cards known"));
        }
        for (final Card c : o.getCardsIn(OPEN)) {
            if (!shown(c, o) || !told.add(listName(c))) {
                continue;
            }
            final List<String> roles = roles(c.getName());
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
