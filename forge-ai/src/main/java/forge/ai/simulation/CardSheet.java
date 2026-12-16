package forge.ai.simulation;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * The card-by-card sheet of the test rounds: for every card played by the Oswald deck and by its opponents, how much
 * the chance of winning of its controller rose in the games it was played (the "gravity", in points over the average
 * of that matchup). The pilots read it as a priority: what to counter, what to remove first, what an answer is kept
 * for. The file (card-sheet.txt, one line "side|card|games|gravity") is rewritten after every round from the logs.
 */
public final class CardSheet {
    /** From this gravity on a card is worth a counterspell or the removal before anything else. */
    public static final double HEAVY = 10;
    private static final int MIN_GAMES = 20;
    private static final Map<String, Double> OSWALD = new HashMap<>();
    private static final Map<String, Double> OPPONENTS = new HashMap<>();

    static {
        try (InputStream in = CardSheet.class.getResourceAsStream("/card-sheet.txt")) {
            if (in != null) {
                final BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                for (String line = r.readLine(); line != null; line = r.readLine()) {
                    final String[] f = line.split("\\|");
                    if (f.length == 4 && !line.startsWith("#") && Integer.parseInt(f[2].trim()) >= MIN_GAMES) {
                        ("oswald".equals(f[0].trim()) ? OSWALD : OPPONENTS).put(f[1].trim(), Double.parseDouble(f[3].trim()));
                    }
                }
            }
        } catch (final Exception e) {
            // without the sheet the pilots play by their rules alone
        }
    }

    private CardSheet() {
    }

    /** The gravity of a card of the Oswald deck ({@code oswaldSide}) or of an opposing deck; 0 when unknown. */
    public static double gravity(final boolean oswaldSide, final String card) {
        final Double g = (oswaldSide ? OSWALD : OPPONENTS).get(card);
        return g == null ? 0 : g;
    }
}
