package forge.ai.simulation;

import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.testng.AssertJUnit;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import com.google.common.collect.Sets;

import forge.game.card.Card;
import forge.game.zone.ZoneType;

/** The opponent is read from its commander and from the cards it has shown, never from its library or hand. */
public class OppReadTest extends FlatMcTestBase {

    @BeforeMethod
    public void setUp() {
        setUpGame();
        final Card oswald = put(OswaldPilot.OSWALD, ai, ZoneType.Battlefield);
        ai.addCommander(oswald);
        OppRead.ON = true;
    }

    @AfterMethod
    public void tearDown() {
        OppRead.ON = false;
    }

    private void commander(final String name) {
        opp.addCommander(put(name, opp, ZoneType.Command));
    }

    @Test
    public void theUsualDeckOfTheCommanderIsExpectedWithoutLookingAtTheLibrary() {
        commander("Atraxa, Grand Unifier");
        put("Goblin Guide", 40, opp, ZoneType.Library); // what is really there must not matter
        final OswaldPilot.Opp o = OswaldPilot.opp(ai);
        AssertJUnit.assertTrue(o.toString(), o.controlDeck());
        AssertJUnit.assertFalse(o.toString(), o.swarmOrAggro());
        AssertJUnit.assertTrue(o.toString(), o.moonDeck());
    }

    @Test
    public void aSeenCardIsCertainAndTheReadingFollows() {
        commander("Muxus, Goblin Grandee");
        final OswaldPilot.Opp before = OswaldPilot.opp(ai);
        AssertJUnit.assertTrue(before.toString(), before.fromLibrary);
        put("Counterspell", opp, ZoneType.Graveyard);
        final OswaldPilot.Opp after = OswaldPilot.opp(ai);
        AssertJUnit.assertEquals(before.counters + 1, after.counters);
        AssertJUnit.assertEquals(1d, OppRead.expected(opp).get("Counterspell"), 0);
    }

    @Test
    public void anUnknownCommanderIsReadFromItsColoursAndTheCardsSeen() {
        final Set<String> goblins = Sets.newHashSet("Goblin Matron", "Goblin Lackey", "Skirk Prospector", "Goblin Warchief");
        final double before = OppRead.expected("Krenko, Mob Boss", Collections.emptySet()).getOrDefault("Goblin Chieftain", 0d);
        final Map<String, Double> after = OppRead.expected("Krenko, Mob Boss", new HashSet<>(goblins));
        AssertJUnit.assertTrue(after.get("Goblin Chieftain") > before);
        AssertJUnit.assertTrue(after.get("Goblin Chieftain") > 0.8);
        AssertJUnit.assertFalse("off colour", after.containsKey("Counterspell"));
    }
}
