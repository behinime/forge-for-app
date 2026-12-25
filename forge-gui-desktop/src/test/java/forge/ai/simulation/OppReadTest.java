package forge.ai.simulation;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.testng.AssertJUnit;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import com.google.common.collect.Sets;

import forge.game.card.Card;
import forge.game.player.Player;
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
    public void aComboPieceIsAThreatOnlyWhereTheOtherHalfIsExpected() {
        commander("Atraxa, Grand Unifier");
        AssertJUnit.assertFalse(OppRead.roles("Tainted Pact").contains("minaccia"));
        AssertJUnit.assertTrue(OppRead.threat(opp, "Tainted Pact")); // Jace is usual in her lists
        AssertJUnit.assertEquals("istantaneo", OppRead.roles(opp, "Tainted Pact").get(0));
        AssertJUnit.assertEquals("minaccia", OppRead.roles(opp, "Tainted Pact").get(1));
    }

    @Test
    public void aComboPieceOfAnotherDeckIsNoThreat() {
        commander("Muxus, Goblin Grandee");
        AssertJUnit.assertFalse(OppRead.threat(opp, "Tainted Pact"));
    }

    @Test
    public void aKnownCommanderHasItsGroupAndAnUnknownOneIsGuessed() {
        commander("Atraxa, Grand Unifier");
        AssertJUnit.assertEquals("control", OppRead.group(opp));
        AssertJUnit.assertEquals("control", OppRead.group(OppRead.expected("Atraxa, Grand Unifier", Collections.emptySet())));
        AssertJUnit.assertEquals("aggro", OppRead.group(OppRead.expected("Muxus, Goblin Grandee", Collections.emptySet())));
    }

    @Test
    public void withTheRolesOnANewCardNeedsNoTeaching() {
        // never named in the pilot: a wall, a stax piece, a fetch land, a tutor
        AssertJUnit.assertFalse(OswaldPilot.inPlanHand(OswaldPilot.Plan.WALL, "Wall of Omens"));
        AssertJUnit.assertFalse(OswaldPilot.fetch("Scalding Tarn"));
        OppRead.TAGS = true;
        try {
            AssertJUnit.assertTrue(OswaldPilot.inPlanHand(OswaldPilot.Plan.WALL, "Fury"));
            AssertJUnit.assertTrue(OswaldPilot.inPlanHand(OswaldPilot.Plan.STAX, "Thalia, Heretic Cathar"));
            AssertJUnit.assertTrue(OswaldPilot.inPlanHand(OswaldPilot.Plan.PROTECT, "Defense Grid"));
            AssertJUnit.assertTrue(OppRead.is("Moat", "stax-attacco"));
            AssertJUnit.assertTrue(OppRead.is("Winter Moon", "stax-mana"));
            AssertJUnit.assertFalse(OswaldPilot.inPlanHand(OswaldPilot.Plan.WALL, "Winter Moon")); // a brake on mana is no wall
            AssertJUnit.assertTrue(OswaldPilot.fetch("Scalding Tarn"));
            AssertJUnit.assertTrue(OswaldPilot.finder("Demonic Tutor"));
            AssertJUnit.assertFalse(OswaldPilot.finder("Snow-Covered Plains"));
        } finally {
            OppRead.TAGS = false;
        }
    }

    @Test
    public void whatMattersDependsOnTheGroupOfTheOpponent() {
        commander("Muxus, Goblin Grandee"); // aggro
        AssertJUnit.assertTrue(OppRead.weight(opp, "Moat") > OppRead.weight(opp, "Winter Moon"));
        AssertJUnit.assertTrue(OppRead.weight(opp, "Swords to Plowshares") > OppRead.weight(opp, "Grand Abolisher"));
    }

    @Test
    public void eachPlayerIsReadOnItsOwn() {
        commander("Muxus, Goblin Grandee");
        put("Counterspell", opp, ZoneType.Graveyard);
        put("Moat", ai, ZoneType.Battlefield);
        OppRead.look(game, opp);
        OppRead.look(game, ai);
        AssertJUnit.assertTrue(OppRead.seen(opp).contains("Counterspell"));
        AssertJUnit.assertFalse(OppRead.seen(opp).contains("Moat"));
        AssertJUnit.assertTrue(OppRead.seen(ai).contains("Moat"));
    }

    @Test
    public void aCardSeenTellsWhichVersionOfTheDeckItIs() {
        final String atraxa = "Atraxa, Grand Unifier";
        final java.util.List<Set<String>> v = OppRead.versions(atraxa);
        AssertJUnit.assertTrue(v.size() >= 2);
        String tell = null; // a card that only some of the lists play
        for (final String c : v.get(0)) {
            int in = 0;
            for (final Set<String> l : v) {
                in += l.contains(c) ? 1 : 0;
            }
            if (in < v.size() && (tell == null || c.compareTo(tell) < 0)) {
                tell = c;
            }
        }
        AssertJUnit.assertNotNull(tell);
        final double before = OppRead.versionOdds(atraxa, Collections.emptySet())[0];
        final double after = OppRead.versionOdds(atraxa, Collections.singleton(tell))[0];
        AssertJUnit.assertTrue(tell + " " + before + " " + after, after > before);
        AssertJUnit.assertEquals(1d, OppRead.expected(atraxa, Collections.singleton(tell)).get(tell), 0);
    }

    @Test
    public void theAnswersLeftGoDownAsTheyAreUsedAndOpenManaSpeaks() {
        commander("Atraxa, Grand Unifier");
        put("Island", 40, opp, ZoneType.Library);
        put("Island", 5, opp, ZoneType.Hand);
        OppRead.look(game, opp);
        final double counters = OppRead.answersLeft(opp)[0];
        AssertJUnit.assertTrue("" + counters, counters > 5);
        final double tappedOut = OppRead.counterOdds(opp);
        put("Island", 3, opp, ZoneType.Battlefield);
        game.getPhaseHandler().devModeSet(forge.game.phase.PhaseType.MAIN1, ai);
        final double open = OppRead.counterOdds(opp);
        AssertJUnit.assertTrue(tappedOut + " " + open, open > 3 * tappedOut);
        AssertJUnit.assertTrue("" + open, open > 0.4 && open < 1);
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
        final double before = OppRead.expected("Grenzo, Havoc Raiser", Collections.emptySet()).getOrDefault("Goblin Chieftain", 0d);
        final Map<String, Double> after = OppRead.expected("Grenzo, Havoc Raiser", new HashSet<>(goblins));
        AssertJUnit.assertTrue(after.get("Goblin Chieftain") > before);
        AssertJUnit.assertTrue(after.get("Goblin Chieftain") > 0.8);
        AssertJUnit.assertFalse("off colour", after.containsKey("Counterspell"));
    }

    @Test
    public void theCopiesHoldAnImaginedDeckAndTheSeenCardsStay() {
        commander("Atraxa, Grand Unifier");
        put("Goblin Guide", 80, opp, ZoneType.Library);
        put("Goblin Guide", 5, opp, ZoneType.Hand);
        put("Counterspell", opp, ZoneType.Graveyard);
        put("Swords to Plowshares", opp, ZoneType.Graveyard);
        OswaldPilot.opp(ai);
        put("Swords to Plowshares", opp, ZoneType.Hand); // seen before, now hidden again
        final GameSimulator sim = GameSimulator.forRollout(game, ai, false);
        OppRead.dealImagined(sim.getSimulatedGameState(), sim.getGameCopier(), ai, new Random(1));
        final Player o = (Player) sim.getGameCopier().find(opp);
        AssertJUnit.assertEquals(6, o.getCardsIn(ZoneType.Hand).size());
        AssertJUnit.assertEquals(80, o.getCardsIn(ZoneType.Library).size());
        final Set<String> names = new HashSet<>();
        int lands = 0;
        for (final Card c : o.getCardsIn(Arrays.asList(ZoneType.Hand, ZoneType.Library))) {
            AssertJUnit.assertFalse("Goblin Guide".equals(c.getName()));
            AssertJUnit.assertFalse("already in the graveyard", "Counterspell".equals(c.getName()));
            AssertJUnit.assertTrue(c.isBasicLand() || names.add(c.getName()));
            AssertJUnit.assertSame(o, c.getOwner());
            lands += c.isLand() ? 1 : 0;
        }
        AssertJUnit.assertTrue(names.contains("Swords to Plowshares"));
        AssertJUnit.assertTrue("lands " + lands, lands >= 25 && lands <= 45);
        AssertJUnit.assertEquals("the real game is untouched", 80, opp.getCardsIn(ZoneType.Library).size());
        AssertJUnit.assertEquals("Goblin Guide", opp.getCardsIn(ZoneType.Library).get(0).getName());
    }
}
