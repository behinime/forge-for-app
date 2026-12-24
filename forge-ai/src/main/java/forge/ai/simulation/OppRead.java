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

import forge.game.Game;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.zone.ZoneType;

/**
 * Reading the opponent without knowing its list: the role of every card (card-roles.txt), the other halves of the known
 * combos it belongs to, and what a commander's deck usually is and holds (commander-core.txt). The files are written by
 * tools/catalogo.py, tipo_mazzo.py and liste_tipiche.py. For now the reading is only written to the log: every card of
 * the opponent is noted the first time it shows on the table, in a graveyard or in exile.
 */
public final class OppRead {
    private static final Map<String, List<String>> ROLES = new HashMap<>();
    private static final Map<String, List<String>> PARTNERS = new HashMap<>();
    private static final Map<String, String> TYPE = new HashMap<>();
    private static final Map<String, Set<String>> CORE = new HashMap<>();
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

    private static final List<ZoneType> OPEN = Arrays.asList(ZoneType.Battlefield, ZoneType.Graveyard, ZoneType.Exile);

    /** Notes the opponent's cards that showed up since the last look; called once per decision of the real game. */
    static void watch(final Player ai) {
        final Game g = ai.getGame();
        if (g.isSimulationCopy()) {
            return;
        }
        final Player o = OswaldPilot.opponent(ai);
        if (o == null) {
            return;
        }
        Set<String> seen = SEEN.get(g);
        if (seen == null) {
            seen = new HashSet<>();
            SEEN.put(g, seen);
            final String type = deckType(o);
            OswaldPilot.log(ai, "READ commander " + commanderKey(o) + ": "
                    + (type == null ? "unknown deck" : type + ", " + core(o).size() + " usual cards known"));
        }
        for (final Card c : o.getCardsIn(OPEN)) {
            if (c.isToken() || c.isBasicLand() || c.getOwner() != o || !seen.add(c.getName())) {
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
