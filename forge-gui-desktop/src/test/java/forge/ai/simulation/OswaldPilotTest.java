package forge.ai.simulation;

import java.util.List;

import org.testng.AssertJUnit;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import com.google.common.collect.Lists;

import forge.ai.ComputerUtilAbility;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.phase.PhaseType;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * Fixed game situations for the Oswald Fiddlebender pilot, each with one right play (the lines of the deck's owner):
 * the kill when it is there, protection first against counters, the chain toward the missing piece, Orim's Chant under
 * the Scepter in the opponent's upkeep, the locks only against swarm, never Grindstone without Painter's Servant.
 */
public class OswaldPilotTest extends FlatMcTestBase {

    private Card oswald;

    @BeforeMethod
    public void setUp() {
        setUpGame();
        oswald = put(OswaldPilot.OSWALD, ai, ZoneType.Battlefield);
        oswald.setSickness(false);
        ai.addCommander(oswald);
        put("Snow-Covered Plains", 4, ai, ZoneType.Battlefield);
        put("Snow-Covered Plains", 20, ai, ZoneType.Library);
    }

    private void aggroOpponent() {
        put("Goblin Guide", 25, opp, ZoneType.Library);
        put("Mountain", 15, opp, ZoneType.Library);
    }

    private void counterOpponent() {
        put("Counterspell", 10, opp, ZoneType.Library);
        put("Island", 20, opp, ZoneType.Library);
        put("Brainstorm", 10, opp, ZoneType.Library);
    }

    private List<SpellAbility> plays() {
        final CardCollection cards = new CardCollection();
        cards.addAll(ai.getCardsIn(ZoneType.Battlefield));
        cards.addAll(ai.getCardsIn(ZoneType.Hand));
        cards.addAll(ai.getCardsIn(ZoneType.Command));
        return Lists.newArrayList(ComputerUtilAbility.getSpellAbilities(cards, ai));
    }

    private String hostOf(final SpellAbility sa) {
        return sa == null ? "nothing" : sa.getHostCard().getName();
    }

    @Test
    public void theKillIsActivatedWhenServantAndGrindstoneAreInPlay() {
        aggroOpponent();
        at(PhaseType.MAIN1, ai);
        put("Painter's Servant", ai, ZoneType.Battlefield).setSickness(false);
        put("Grindstone", ai, ZoneType.Battlefield);
        final SpellAbility sa = OswaldPilot.sureCast(ai, plays());
        AssertJUnit.assertEquals("Grindstone", hostOf(sa));
        AssertJUnit.assertEquals(ApiType.Repeat, sa.getApi());
        AssertJUnit.assertTrue(sa.getTargets().contains(opp));
    }

    @Test
    public void againstCountersSilenceComesBeforeTheKill() {
        counterOpponent();
        put("Island", 2, opp, ZoneType.Battlefield); // the opponent holds mana up
        put("Snow-Covered Plains", 2, ai, ZoneType.Battlefield);
        at(PhaseType.MAIN1, ai);
        put("Painter's Servant", ai, ZoneType.Battlefield);
        put("Grindstone", ai, ZoneType.Battlefield);
        put("Silence", ai, ZoneType.Hand);
        AssertJUnit.assertEquals("Silence", hostOf(OswaldPilot.sureCast(ai, plays())));
    }

    @Test
    public void againstCountersGrandAbolisherComesBeforeTheLastPiece() {
        counterOpponent();
        put("Island", 2, opp, ZoneType.Battlefield);
        at(PhaseType.MAIN1, ai);
        put("Grindstone", ai, ZoneType.Battlefield);
        put("Painter's Servant", ai, ZoneType.Hand);
        put("Grand Abolisher", ai, ZoneType.Hand);
        AssertJUnit.assertEquals("Grand Abolisher", hostOf(OswaldPilot.sureCast(ai, plays())));
    }

    @Test
    public void oswaldFetchesGrindstoneWhenServantIsInPlay() {
        aggroOpponent();
        at(PhaseType.MAIN1, ai);
        put("Painter's Servant", ai, ZoneType.Battlefield);
        put("Shield Sphere", ai, ZoneType.Battlefield);
        final Card grind = put("Grindstone", ai, ZoneType.Library);
        put("Pithing Needle", ai, ZoneType.Library);
        final SpellAbility sa = OswaldPilot.sureCast(ai, plays());
        AssertJUnit.assertEquals(OswaldPilot.OSWALD, hostOf(sa));
        final CardCollection options = new CardCollection();
        options.add(put("Pithing Needle", ai, ZoneType.Library));
        options.add(grind);
        AssertJUnit.assertEquals(grind, OswaldPilot.pick(ai, sa, ZoneType.Battlefield, Lists.newArrayList(ZoneType.Library), options));
    }

    @Test
    public void oswaldFetchesServantWhenGrindstoneIsInPlay() {
        aggroOpponent();
        at(PhaseType.MAIN1, ai);
        put("Grindstone", ai, ZoneType.Battlefield);
        put("Expedition Map", ai, ZoneType.Battlefield);
        final Card servant = put("Painter's Servant", ai, ZoneType.Library);
        put("Isochron Scepter", ai, ZoneType.Library);
        final SpellAbility sa = OswaldPilot.sureCast(ai, plays());
        AssertJUnit.assertEquals(OswaldPilot.OSWALD, hostOf(sa));
        final CardCollection options = new CardCollection();
        options.add(put("Isochron Scepter", ai, ZoneType.Library));
        options.add(servant);
        AssertJUnit.assertEquals(servant, OswaldPilot.pick(ai, sa, ZoneType.Battlefield, Lists.newArrayList(ZoneType.Library), options));
    }

    @Test
    public void grindstoneIsNeverFoodForOswald() {
        aggroOpponent();
        at(PhaseType.MAIN1, ai);
        put("Grindstone", ai, ZoneType.Battlefield);
        put("Painter's Servant", ai, ZoneType.Library);
        AssertJUnit.assertEquals("nothing", hostOf(OswaldPilot.sureCast(ai, plays())));
        put("Grindstone", ai, ZoneType.Hand);
        AssertJUnit.assertEquals("nothing", hostOf(OswaldPilot.sureCast(ai, plays())));
    }

    @Test
    public void scrollRackCleansTheHandOnlyBeforeAShuffle() {
        aggroOpponent();
        at(PhaseType.MAIN1, ai);
        put("Snow-Covered Plains", 2, ai, ZoneType.Battlefield);
        put("Scroll Rack", ai, ZoneType.Battlefield);
        final Card spare = put("Snow-Covered Plains", ai, ZoneType.Hand);
        put("Painter's Servant", ai, ZoneType.Hand);
        oswald.setTapped(true);
        AssertJUnit.assertEquals("nothing", hostOf(OswaldPilot.sureCast(ai, plays())));
        oswald.setTapped(false);
        put("Shield Sphere", ai, ZoneType.Battlefield);
        put("Ensnaring Bridge", ai, ZoneType.Library);
        final SpellAbility sa = OswaldPilot.sureCast(ai, plays());
        AssertJUnit.assertEquals("Scroll Rack", hostOf(sa));
        AssertJUnit.assertEquals(spare, OswaldPilot.rackPick(ai, ai.getCardsIn(ZoneType.Hand)));
        AssertJUnit.assertNull(OswaldPilot.rackPick(ai, ai.getCardsIn(ZoneType.Hand)));
    }

    @Test
    public void pithingNeedleNamesTheCommanderWithAnActivatedAbility() {
        final Card krenko = put("Krenko, Mob Boss", opp, ZoneType.Command);
        opp.addCommander(krenko);
        put("Goblin Guide", 25, opp, ZoneType.Library);
        final Card needle = put("Pithing Needle", ai, ZoneType.Hand);
        AssertJUnit.assertEquals("Krenko, Mob Boss", OswaldPilot.cardName(ai, needle.getFirstSpellAbility()));
    }

    @Test
    public void pacificationArrayTapsTheOrbWhenThereIsNoBarrier() {
        aggroOpponent();
        put("Static Orb", ai, ZoneType.Battlefield);
        put("Pacification Array", ai, ZoneType.Battlefield);
        at(PhaseType.END_OF_TURN, opp);
        final SpellAbility sa = OswaldPilot.sureCast(ai, plays());
        AssertJUnit.assertEquals("Pacification Array", hostOf(sa));
        AssertJUnit.assertEquals("Static Orb", sa.getTargets().getFirstTargetedCard().getName());
    }

    @Test
    public void pacificationArrayTapsTheBiggestCreatureBeforeTheAttack() {
        aggroOpponent();
        put("Pacification Array", ai, ZoneType.Battlefield);
        put("Goblin Guide", opp, ZoneType.Battlefield);
        final Card big = put("Serra Angel", opp, ZoneType.Battlefield);
        at(PhaseType.COMBAT_BEGIN, opp);
        final SpellAbility sa = OswaldPilot.sureCast(ai, plays());
        AssertJUnit.assertEquals("Pacification Array", hostOf(sa));
        AssertJUnit.assertEquals(big, sa.getTargets().getFirstTargetedCard());
    }

    @Test
    public void commandBeaconBringsOswaldBackOnceTheTaxIsDue() {
        aggroOpponent();
        game.getAction().moveTo(ZoneType.Command, oswald, null, null);
        put("Command Beacon", ai, ZoneType.Battlefield);
        at(PhaseType.MAIN1, ai);
        game.getAction().checkStaticAbilities();
        AssertJUnit.assertEquals(OswaldPilot.OSWALD, hostOf(OswaldPilot.sureCast(ai, plays())));
        ai.incCommanderCast(oswald);
        AssertJUnit.assertEquals("Command Beacon", hostOf(OswaldPilot.sureCast(ai, plays())));
    }

    @Test
    public void cataclysmIsCastWhenItCostsTheOpponentMoreAndKeepsTheBridge() {
        aggroOpponent();
        put("Goblin Guide", 4, opp, ZoneType.Battlefield);
        put("Mountain", 5, opp, ZoneType.Battlefield);
        final Card bridge = put("Ensnaring Bridge", ai, ZoneType.Battlefield);
        final Card sphere = put("Shield Sphere", ai, ZoneType.Battlefield);
        put("Cataclysm", ai, ZoneType.Hand);
        at(PhaseType.MAIN2, ai);
        AssertJUnit.assertEquals("Cataclysm", hostOf(OswaldPilot.sureCast(ai, plays())));
        final CardCollection artifacts = new CardCollection();
        artifacts.add(sphere);
        artifacts.add(bridge);
        AssertJUnit.assertEquals(bridge, OswaldPilot.cataclysmKeep(ai, artifacts));
    }

    @Test
    public void winterMoonWaitsForAnOpponentOnNonbasicLands() {
        counterOpponent();
        put("Lightning Helix", 6, opp, ZoneType.Library); // three colours with the blue of the counterspells
        put("Winter Moon", ai, ZoneType.Hand);
        put("Island", 3, opp, ZoneType.Battlefield);
        at(PhaseType.MAIN2, ai);
        AssertJUnit.assertEquals("nothing", hostOf(OswaldPilot.sureCast(ai, plays())));
        put("Tundra", 2, opp, ZoneType.Battlefield);
        put("Volcanic Island", 2, opp, ZoneType.Battlefield);
        AssertJUnit.assertEquals("Winter Moon", hostOf(OswaldPilot.sureCast(ai, plays())));
    }

    @Test
    public void mithrilCoatGoesOnOswaldAgainstRemovalDecks() {
        put("Lightning Bolt", 12, opp, ZoneType.Library);
        put("Goblin Guide", 15, opp, ZoneType.Library);
        put("Mountain", 15, opp, ZoneType.Library);
        put("Mithril Coat", ai, ZoneType.Hand);
        at(PhaseType.MAIN2, ai);
        AssertJUnit.assertEquals("Mithril Coat", hostOf(OswaldPilot.sureCast(ai, plays())));
    }

    @Test
    public void againstAggroWithoutAnswersTheKillComesBeforeTheBridge() {
        put("Goblin Guide", 30, opp, ZoneType.Library);
        put("Mountain", 15, opp, ZoneType.Library);
        at(PhaseType.MAIN1, ai);
        put("Shield Sphere", ai, ZoneType.Battlefield);
        put("Pithing Needle", ai, ZoneType.Battlefield);
        put("Grindstone", ai, ZoneType.Library);
        put("Painter's Servant", ai, ZoneType.Library);
        put("Ensnaring Bridge", ai, ZoneType.Library);
        final SpellAbility sa = OswaldPilot.sureCast(ai, plays());
        AssertJUnit.assertEquals(OswaldPilot.OSWALD, hostOf(sa));
        final CardCollection options = new CardCollection(ai.getCardsIn(ZoneType.Library));
        final Card got = OswaldPilot.pick(ai, sa, ZoneType.Battlefield, Lists.newArrayList(ZoneType.Library), options);
        AssertJUnit.assertTrue(got.getName(), "Grindstone".equals(got.getName()) || "Painter's Servant".equals(got.getName()));
    }

    @Test
    public void oswaldNeverSacrificesPainterServant() {
        aggroOpponent();
        at(PhaseType.MAIN1, ai);
        put("Painter's Servant", ai, ZoneType.Battlefield);
        put("Ensnaring Bridge", ai, ZoneType.Library);
        put("Tangle Wire", ai, ZoneType.Library);
        AssertJUnit.assertEquals("nothing", hostOf(OswaldPilot.sureCast(ai, plays())));
    }

    @Test
    public void withOrimsChantInHandOswaldFetchesTheScepter() {
        counterOpponent();
        at(PhaseType.MAIN1, ai);
        put("Orim's Chant", ai, ZoneType.Hand);
        put("Codex Shredder", ai, ZoneType.Battlefield);
        final Card scepter = put("Isochron Scepter", ai, ZoneType.Library);
        put("Reckoner Bankbuster", ai, ZoneType.Library);
        final SpellAbility sa = OswaldPilot.sureCast(ai, plays());
        AssertJUnit.assertEquals(OswaldPilot.OSWALD, hostOf(sa));
        final CardCollection options = new CardCollection();
        options.add(put("Reckoner Bankbuster", ai, ZoneType.Library));
        options.add(scepter);
        AssertJUnit.assertEquals(scepter, OswaldPilot.pick(ai, sa, ZoneType.Battlefield, Lists.newArrayList(ZoneType.Library), options));
    }

    @Test
    public void theScepterTakesOrimsChantFirst() {
        counterOpponent();
        final Card scepter = put("Isochron Scepter", ai, ZoneType.Battlefield);
        final CardCollection hand = new CardCollection();
        hand.add(put("Swords to Plowshares", ai, ZoneType.Hand));
        hand.add(put("Silence", ai, ZoneType.Hand));
        final Card chant = put("Orim's Chant", ai, ZoneType.Hand);
        hand.add(chant);
        AssertJUnit.assertEquals(chant, OswaldPilot.pick(ai, scepter.getFirstSpellAbility(), ZoneType.Exile,
                Lists.newArrayList(ZoneType.Hand), hand));
    }

    @Test
    public void theScepterIsActivatedInTheOpponentsUpkeepOnly() {
        counterOpponent();
        final Card scepter = put("Isochron Scepter", ai, ZoneType.Battlefield);
        final Card chant = put("Orim's Chant", ai, ZoneType.Exile);
        scepter.addImprintedCard(chant);
        chant.addExiledCard(scepter);
        chant.setExiledWith(scepter);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertFalse("Isochron Scepter".equals(hostOf(OswaldPilot.sureCast(ai, plays()))));
        at(PhaseType.UPKEEP, opp);
        AssertJUnit.assertEquals("Isochron Scepter", hostOf(OswaldPilot.sureCast(ai, plays())));
    }

    @Test
    public void againstSwarmOswaldFetchesEnsnaringBridge() {
        aggroOpponent();
        put("Goblin Guide", 3, opp, ZoneType.Battlefield);
        at(PhaseType.MAIN1, ai);
        put("Reckoner Bankbuster", ai, ZoneType.Battlefield);
        final Card bridge = put("Ensnaring Bridge", ai, ZoneType.Library);
        put("Palantír of Orthanc", ai, ZoneType.Library);
        final SpellAbility sa = OswaldPilot.sureCast(ai, plays());
        AssertJUnit.assertEquals(OswaldPilot.OSWALD, hostOf(sa));
        final CardCollection options = new CardCollection();
        options.add(put("Palantír of Orthanc", ai, ZoneType.Library));
        options.add(bridge);
        AssertJUnit.assertEquals(bridge, OswaldPilot.pick(ai, sa, ZoneType.Battlefield, Lists.newArrayList(ZoneType.Library), options));
    }

    @Test
    public void winterOrbWaitsForTheHardLock() {
        counterOpponent();
        final Card orb = put("Winter Orb", ai, ZoneType.Hand);
        put("Craw Wurm", 2, opp, ZoneType.Battlefield);
        AssertJUnit.assertTrue(OswaldPilot.vetoed(ai, orb.getFirstSpellAbility()));
        put("Ensnaring Bridge", ai, ZoneType.Battlefield);
        AssertJUnit.assertTrue(OswaldPilot.vetoed(ai, orb.getFirstSpellAbility())); // Bridge alone is not the hard lock
        put("Island Sanctuary", ai, ZoneType.Battlefield);
        AssertJUnit.assertFalse(OswaldPilot.vetoed(ai, orb.getFirstSpellAbility()));
    }

    @Test
    public void staticOrbIsOnlyPlayedOneSided() {
        aggroOpponent();
        final Card orb = put("Static Orb", ai, ZoneType.Hand);
        AssertJUnit.assertTrue(OswaldPilot.vetoed(ai, orb.getFirstSpellAbility()));
        put("Relic Barrier", ai, ZoneType.Battlefield);
        AssertJUnit.assertFalse(OswaldPilot.vetoed(ai, orb.getFirstSpellAbility()));
    }

    @Test
    public void relicBarrierTapsTheOrbAtTheOpponentsEndStep() {
        aggroOpponent();
        put("Static Orb", ai, ZoneType.Battlefield);
        put("Relic Barrier", ai, ZoneType.Battlefield);
        at(PhaseType.MAIN1, opp);
        AssertJUnit.assertEquals("nothing", hostOf(OswaldPilot.sureCast(ai, plays())));
        at(PhaseType.END_OF_TURN, opp);
        final SpellAbility sa = OswaldPilot.sureCast(ai, plays());
        AssertJUnit.assertEquals("Relic Barrier", hostOf(sa));
        AssertJUnit.assertEquals("Static Orb", sa.getTargets().getFirstTargetedCard().getName());
    }

    @Test
    public void grindstoneIsNeverActivatedWithoutServant() {
        aggroOpponent();
        final Card grind = put("Grindstone", ai, ZoneType.Battlefield);
        SpellAbility act = null;
        for (final SpellAbility sa : grind.getSpellAbilities()) {
            if (sa.isAbility()) {
                act = sa;
            }
        }
        AssertJUnit.assertTrue(OswaldPilot.vetoed(ai, act));
    }

    @Test
    public void painterServantNamesTheOpponentsColour() {
        counterOpponent();
        AssertJUnit.assertEquals("blue", OswaldPilot.servantColor(ai,
                Lists.newArrayList("white", "blue", "black", "red", "green")));
    }

    @Test
    public void aOneLandHandIsMulliganedAndAGoodHandIsKept() {
        aggroOpponent();
        final CardCollection bad = new CardCollection();
        bad.add(put("Snow-Covered Plains", ai, ZoneType.Library));
        for (final String n : new String[]{"Moat", "Winter Orb", "Grand Abolisher", "Swords to Plowshares", "Mystic Forge", "Solitude"}) {
            bad.add(put(n, ai, ZoneType.Library));
        }
        AssertJUnit.assertFalse(OswaldPilot.keepHand(ai, bad, 0));
        final CardCollection good = new CardCollection();
        good.add(put("Snow-Covered Plains", ai, ZoneType.Library));
        good.add(put("Ancient Den", ai, ZoneType.Library));
        good.add(put("Urza's Saga", ai, ZoneType.Library));
        for (final String n : new String[]{"Shield Sphere", "Painter's Servant", "Swords to Plowshares", "Moat"}) {
            good.add(put(n, ai, ZoneType.Library));
        }
        AssertJUnit.assertTrue(OswaldPilot.keepHand(ai, good, 0));
    }

    @Test
    public void theScepterWithSwordsHitsABigCreatureInTheOwnMainPhase() {
        aggroOpponent();
        final Card scepter = put("Isochron Scepter", ai, ZoneType.Battlefield);
        final Card swords = put("Swords to Plowshares", ai, ZoneType.Exile);
        scepter.addImprintedCard(swords);
        swords.setExiledWith(scepter);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertFalse("Isochron Scepter".equals(hostOf(OswaldPilot.sureCast(ai, plays()))));
        put("Craw Wurm", opp, ZoneType.Battlefield);
        AssertJUnit.assertEquals("Isochron Scepter", hostOf(OswaldPilot.sureCast(ai, plays())));
    }

    @Test
    public void orimsChantIsKickedWhenTheOpponentsCreaturesHurt() {
        aggroOpponent();
        final Card chant = put("Orim's Chant", ai, ZoneType.Hand);
        final SpellAbility sa = chant.getFirstSpellAbility();
        final List<forge.game.spellability.OptionalCostValue> options = forge.game.GameActionUtil.getOptionalCostValues(sa);
        AssertJUnit.assertTrue(OswaldPilot.optionalCosts(ai, sa, options).isEmpty());
        put("Goblin Guide", 2, opp, ZoneType.Battlefield);
        AssertJUnit.assertEquals(options.size(), OswaldPilot.optionalCosts(ai, sa, options).size());
        AssertJUnit.assertFalse(options.isEmpty());
    }

    @Test
    public void withChantUnderTheScepterThePilotAttacksAllOut() {
        aggroOpponent();
        AssertJUnit.assertEquals(0, OswaldPilot.lockAggression(ai));
        final Card scepter = put("Isochron Scepter", ai, ZoneType.Battlefield);
        final Card chant = put("Orim's Chant", ai, ZoneType.Exile);
        scepter.addImprintedCard(chant);
        AssertJUnit.assertEquals(5, OswaldPilot.lockAggression(ai));
    }

    @Test
    public void againstRemovalDecksHasteForOswaldIsWorthMore() {
        put("Swords to Plowshares", 6, opp, ZoneType.Library);
        put("Lightning Bolt", 6, opp, ZoneType.Library);
        put("Island", 20, opp, ZoneType.Library);
        final OswaldPilot.Opp profile = OswaldPilot.opp(ai);
        AssertJUnit.assertTrue(profile.removalDeck());
        final Card greaves = put("Lightning Greaves", ai, ZoneType.Library);
        final Card needle = put("Pithing Needle", ai, ZoneType.Library);
        AssertJUnit.assertTrue(OswaldPilot.want(ai, greaves, profile) > OswaldPilot.want(ai, needle, profile));
        AssertJUnit.assertTrue(OswaldPilot.want(ai, greaves, profile) >= 60);
    }

    @Test
    public void motherOfRunesProtectsOswaldFromTheRemovalOnTheStack() {
        aggroOpponent();
        put("Mother of Runes", ai, ZoneType.Battlefield).setSickness(false);
        final Card bolt = put("Lightning Bolt", opp, ZoneType.Hand);
        at(PhaseType.MAIN1, opp);
        final SpellAbility sa = bolt.getFirstSpellAbility();
        sa.setActivatingPlayer(opp);
        sa.getTargets().add(oswald);
        game.getStack().add(sa);
        final SpellAbility answer = OswaldPilot.respond(ai, plays());
        AssertJUnit.assertEquals("Mother of Runes", hostOf(answer));
        AssertJUnit.assertTrue(answer.getTargets().contains(oswald));
    }

    @Test
    public void catharsShieldGoesOnOswaldAgainstBurn() {
        put("Lightning Bolt", 12, opp, ZoneType.Library);
        put("Goblin Guide", 15, opp, ZoneType.Library);
        put("Mountain", 15, opp, ZoneType.Library);
        put("Cathar's Shield", ai, ZoneType.Battlefield);
        at(PhaseType.MAIN2, ai);
        final SpellAbility sa = OswaldPilot.sureCast(ai, plays());
        AssertJUnit.assertEquals("Cathar's Shield", hostOf(sa));
        AssertJUnit.assertTrue(sa.isEquip());
    }

    @Test
    public void silenceComesBeforeOswaldAgainstCounterspells() {
        counterOpponent();
        put("Island", 2, opp, ZoneType.Battlefield);
        game.getAction().moveTo(ZoneType.Command, oswald, null, null);
        put("Silence", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        game.getAction().checkStaticAbilities();
        AssertJUnit.assertEquals("Silence", hostOf(OswaldPilot.sureCast(ai, plays())));
    }

    @Test
    public void theBridgeComesBeforeOswaldAgainstBurnAggro() {
        put("Lightning Bolt", 12, opp, ZoneType.Library);
        put("Goblin Guide", 25, opp, ZoneType.Library);
        put("Mountain", 15, opp, ZoneType.Library);
        game.getAction().moveTo(ZoneType.Command, oswald, null, null);
        put("Ensnaring Bridge", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        game.getAction().checkStaticAbilities();
        AssertJUnit.assertEquals("Ensnaring Bridge", hostOf(OswaldPilot.sureCast(ai, plays())));
    }

    @Test
    public void pithingNeedleInPlayIsNoRungOfTheLadder() {
        aggroOpponent();
        final Card needle = put("Pithing Needle", ai, ZoneType.Battlefield);
        final Card sphere = put("Shield Sphere", ai, ZoneType.Battlefield);
        final OswaldPilot.Opp o = OswaldPilot.opp(ai);
        // nothing held back: a rung of last resort, still above the plain rungs
        AssertJUnit.assertTrue(OswaldPilot.keep(ai, needle, o) > OswaldPilot.keep(ai, sphere, o));
        AssertJUnit.assertTrue(OswaldPilot.keep(ai, needle, o) < 50);
        // it holds back the commander's ability: only the kill is worth it
        opp.addCommander(put("Krenko, Mob Boss", opp, ZoneType.Command));
        AssertJUnit.assertTrue(OswaldPilot.keep(ai, needle, o) > OswaldPilot.keep(ai, sphere, o) + 50);
    }

    @Test
    public void withMotherOfRunesTheBootsGoOnBeforeTheGreaves() {
        aggroOpponent();
        put("Mother of Runes", ai, ZoneType.Battlefield);
        put("Lightning Greaves", ai, ZoneType.Battlefield);
        put("Swiftfoot Boots", ai, ZoneType.Battlefield);
        at(PhaseType.MAIN1, ai);
        final SpellAbility sa = OswaldPilot.equipBoots(ai, plays());
        AssertJUnit.assertEquals("Swiftfoot Boots", hostOf(sa));
    }

    @Test
    public void theKillWaitsForTheHitOfHopeOfGhirapur() {
        counterOpponent();
        put("Island", 2, opp, ZoneType.Battlefield);
        put("Hope of Ghirapur", ai, ZoneType.Battlefield).setSickness(false);
        put("Grindstone", ai, ZoneType.Battlefield);
        put("Painter's Servant", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertFalse("Painter's Servant".equals(hostOf(OswaldPilot.sureCast(ai, plays()))));
    }

    @Test
    public void crimsonAcolyteProtectsOswaldFromTheBolt() {
        aggroOpponent();
        put("Crimson Acolyte", ai, ZoneType.Battlefield).setSickness(false);
        final Card bolt = put("Lightning Bolt", opp, ZoneType.Hand);
        at(PhaseType.MAIN1, opp);
        final SpellAbility sa = bolt.getFirstSpellAbility();
        sa.setActivatingPlayer(opp);
        sa.getTargets().add(oswald);
        game.getStack().add(sa);
        final SpellAbility answer = OswaldPilot.respond(ai, plays());
        AssertJUnit.assertEquals("Crimson Acolyte", hostOf(answer));
        AssertJUnit.assertTrue(answer.getTargets().contains(oswald));
    }

    @Test
    public void absoluteLawComesBeforeOswaldAgainstBurn() {
        put("Lightning Bolt", 12, opp, ZoneType.Library);
        put("Goblin Guide", 25, opp, ZoneType.Library);
        put("Mountain", 15, opp, ZoneType.Library);
        game.getAction().moveTo(ZoneType.Command, oswald, null, null);
        put("Absolute Law", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        game.getAction().checkStaticAbilities();
        AssertJUnit.assertEquals("Absolute Law", hostOf(OswaldPilot.sureCast(ai, plays())));
    }

    @Test
    public void rebuffTheWickedCountersTheRemovalOnTheGrindstone() {
        put("Grindstone", ai, ZoneType.Battlefield);
        put("Rebuff the Wicked", ai, ZoneType.Hand);
        final Card shatter = put("Shatter", opp, ZoneType.Hand);
        at(PhaseType.MAIN1, opp);
        final SpellAbility sa = shatter.getFirstSpellAbility();
        sa.setActivatingPlayer(opp);
        sa.getTargets().add(ai.getCardsIn(ZoneType.Battlefield).stream().filter(c -> c.getName().equals("Grindstone")).findFirst().get());
        game.getStack().add(sa);
        AssertJUnit.assertEquals("Rebuff the Wicked", hostOf(OswaldPilot.respond(ai, plays())));
    }

    @Test
    public void galadrielsDismissalPhasesOswaldOutOfTheBolt() {
        aggroOpponent();
        put("Galadriel's Dismissal", ai, ZoneType.Hand);
        final Card bolt = put("Lightning Bolt", opp, ZoneType.Hand);
        at(PhaseType.MAIN1, opp);
        final SpellAbility sa = bolt.getFirstSpellAbility();
        sa.setActivatingPlayer(opp);
        sa.getTargets().add(oswald);
        game.getStack().add(sa);
        final SpellAbility answer = OswaldPilot.respond(ai, plays());
        AssertJUnit.assertEquals("Galadriel's Dismissal", hostOf(answer));
        AssertJUnit.assertTrue(answer.getTargets().contains(oswald));
    }

    @Test
    public void crystalBarricadeComesBeforeOswaldAgainstBurn() {
        put("Lightning Bolt", 12, opp, ZoneType.Library);
        put("Goblin Guide", 25, opp, ZoneType.Library);
        put("Mountain", 15, opp, ZoneType.Library);
        game.getAction().moveTo(ZoneType.Command, oswald, null, null);
        put("Crystal Barricade", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        game.getAction().checkStaticAbilities();
        AssertJUnit.assertEquals("Crystal Barricade", hostOf(OswaldPilot.sureCast(ai, plays())));
    }

    @Test
    public void aurioksTransfixerTapsTheOrbAtTheOpponentsEndStep() {
        put("Winter Orb", ai, ZoneType.Battlefield);
        put("Auriok Transfixer", ai, ZoneType.Battlefield).setSickness(false);
        at(PhaseType.END_OF_TURN, opp);
        final SpellAbility sa = OswaldPilot.barrierOnOrb(ai, plays());
        AssertJUnit.assertEquals("Auriok Transfixer", hostOf(sa));
    }

    @Test
    public void againstCounterspellsOswaldLooksForTheGrindstone() {
        counterOpponent();
        final OswaldPilot.Opp o = OswaldPilot.opp(ai);
        final Card grind = put("Grindstone", ai, ZoneType.Library);
        final Card barricade = put("Crystal Barricade", ai, ZoneType.Library);
        AssertJUnit.assertTrue(OswaldPilot.want(ai, grind, o) > OswaldPilot.want(ai, barricade, o));
        AssertJUnit.assertTrue(OswaldPilot.want(ai, grind, o) >= 80);
    }

    @Test
    public void underCreaturePressureTheBridgeComesBeforeTheGrindstone() {
        put("Goblin Guide", 25, opp, ZoneType.Library);
        put("Mountain", 15, opp, ZoneType.Library);
        final Card bridge = put("Ensnaring Bridge", ai, ZoneType.Library);
        final Card grindstone = put("Grindstone", ai, ZoneType.Library);
        AssertJUnit.assertTrue(OswaldPilot.want(ai, grindstone, OswaldPilot.opp(ai)) > 0);
        put("Goblin Guide", 3, opp, ZoneType.Battlefield);
        game.getAction().checkStaticAbilities();
        AssertJUnit.assertTrue(OswaldPilot.want(ai, bridge, OswaldPilot.opp(ai)) > OswaldPilot.want(ai, grindstone, OswaldPilot.opp(ai)));
    }

    @Test
    public void underTheBridgeTheHandIsEmptiedButTheKillIsKept() {
        put("Ensnaring Bridge", ai, ZoneType.Battlefield);
        put("Goblin Guide", 2, opp, ZoneType.Battlefield);
        put("Snow-Covered Plains", 4, ai, ZoneType.Battlefield);
        put("Painter's Servant", ai, ZoneType.Hand);
        put("Static Orb", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        game.getAction().checkStaticAbilities();
        AssertJUnit.assertEquals("Static Orb", hostOf(OswaldPilot.dumpUnderBridge(ai, plays())));
    }

    @Test
    public void reverenceAndTheBridgeKeepTwoCardsInHand() {
        put("Ensnaring Bridge", ai, ZoneType.Battlefield);
        put("Reverence", ai, ZoneType.Battlefield);
        put("Goblin Guide", 2, opp, ZoneType.Battlefield);
        put("Snow-Covered Plains", 4, ai, ZoneType.Battlefield);
        put("Static Orb", ai, ZoneType.Hand);
        put("Meekstone", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        game.getAction().checkStaticAbilities();
        AssertJUnit.assertNull(OswaldPilot.dumpUnderBridge(ai, plays())); // power 2 under Reverence, nothing passes
        put("Hill Giant", opp, ZoneType.Battlefield);
        put("Tangle Wire", ai, ZoneType.Hand);
        game.getAction().checkStaticAbilities();
        AssertJUnit.assertNotNull(OswaldPilot.dumpUnderBridge(ai, plays())); // three cards let the Giant through
    }

    @Test
    public void bridgeAndReverenceLockTheTableAndGrindstoneMillsAlone() {
        put("Ensnaring Bridge", ai, ZoneType.Battlefield);
        put("Goblin Guide", 2, opp, ZoneType.Battlefield);
        final Card giant = put("Hill Giant", opp, ZoneType.Battlefield);
        put("Snow-Covered Plains", 4, ai, ZoneType.Battlefield);
        put("Static Orb", ai, ZoneType.Hand);
        put("Meekstone", ai, ZoneType.Hand);
        put("Tangle Wire", ai, ZoneType.Hand);
        game.getAction().checkStaticAbilities();
        AssertJUnit.assertFalse(OswaldPilot.tableLocked(ai)); // three cards: the Giant passes, Reverence missing
        put("Reverence", ai, ZoneType.Battlefield);
        AssertJUnit.assertFalse(OswaldPilot.tableLocked(ai)); // the Giant (3) still passes with three cards in hand
        game.getAction().moveTo(ZoneType.Graveyard, ai.getCardsIn(ZoneType.Hand).get(0), null, null);
        AssertJUnit.assertTrue(OswaldPilot.tableLocked(ai));
        put("Grindstone", ai, ZoneType.Battlefield);
        at(PhaseType.END_OF_TURN, opp);
        AssertJUnit.assertTrue(OswaldPilot.grindAlone(ai));
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertFalse(OswaldPilot.grindAlone(ai));
        AssertJUnit.assertNotNull(giant);
    }

    @Test
    public void authorityOfTheConsulsComesWithMeekstone() {
        final Card authority = put("Authority of the Consuls", ai, ZoneType.Library);
        final int alone = OswaldPilot.want(ai, authority, OswaldPilot.opp(ai));
        put("Meekstone", ai, ZoneType.Battlefield);
        AssertJUnit.assertTrue(OswaldPilot.want(ai, authority, OswaldPilot.opp(ai)) >= alone);
    }

    @Test
    public void theGrindstoneWaitsWhileJaceWinsOnAnEmptyLibrary() {
        put("Painter's Servant", ai, ZoneType.Battlefield);
        final Card grindstone = put("Grindstone", ai, ZoneType.Battlefield);
        AssertJUnit.assertFalse(OswaldPilot.millHandsTheWin(ai));
        put("Jace, Wielder of Mysteries", opp, ZoneType.Battlefield);
        AssertJUnit.assertTrue(OswaldPilot.millHandsTheWin(ai));
        for (final SpellAbility sa : grindstone.getSpellAbilities()) {
            if (sa.isAbility() && !sa.isManaAbility()) {
                AssertJUnit.assertTrue(OswaldPilot.vetoed(ai, sa));
            }
        }
    }

    @Test
    public void loransEscapeSavesTheGrindstoneFromTheRemoval() {
        final Card grindstone = put("Grindstone", ai, ZoneType.Battlefield);
        final Card escape = put("Loran's Escape", ai, ZoneType.Hand);
        AssertJUnit.assertTrue(OswaldPilot.vetoed(ai, escape.getFirstSpellAbility()));
        final Card shatter = put("Shatter", opp, ZoneType.Hand);
        at(PhaseType.MAIN1, opp);
        final SpellAbility sa = shatter.getFirstSpellAbility();
        sa.setActivatingPlayer(opp);
        sa.getTargets().add(grindstone);
        game.getStack().add(sa);
        final SpellAbility answer = OswaldPilot.respond(ai, plays());
        AssertJUnit.assertEquals("Loran's Escape", hostOf(answer));
        AssertJUnit.assertTrue(answer.getTargets().contains(grindstone));
    }

    @Test
    public void winterOrbOnlyClosesTheHardLock() {
        put(OswaldPilot.OSWALD, ai, ZoneType.Battlefield);
        for (int i = 0; i < 3; i++) {
            put("Plains", ai, ZoneType.Battlefield);
        }
        put("Grizzly Bears", opp, ZoneType.Battlefield);
        AssertJUnit.assertFalse(OswaldPilot.lockTime(ai, "Winter Orb", OswaldPilot.opp(ai)));
        put("Ensnaring Bridge", ai, ZoneType.Battlefield);
        AssertJUnit.assertFalse(OswaldPilot.lockTime(ai, "Winter Orb", OswaldPilot.opp(ai)));
        put("Island Sanctuary", ai, ZoneType.Battlefield);
        AssertJUnit.assertTrue(OswaldPilot.lockTime(ai, "Winter Orb", OswaldPilot.opp(ai)));
        put("Winter Orb", ai, ZoneType.Battlefield);
        AssertJUnit.assertTrue(OswaldPilot.sanctuarySkip(ai));
    }

    @Test
    public void islandSanctuarySkipsTheDrawOnlyAgainstTheGround() {
        put("Island Sanctuary", ai, ZoneType.Battlefield);
        final Card bird = put("Birds of Paradise", opp, ZoneType.Battlefield);
        bird.setSickness(false);
        AssertJUnit.assertFalse(OswaldPilot.sanctuarySkip(ai));
        put("Grizzly Bears", opp, ZoneType.Battlefield);
        AssertJUnit.assertFalse(OswaldPilot.sanctuarySkip(ai)); // two power at twenty life: the card is worth more
        put("Hill Giant", opp, ZoneType.Battlefield);
        AssertJUnit.assertTrue(OswaldPilot.sanctuarySkip(ai));
        AssertJUnit.assertTrue(OswaldPilot.moatLike(ai));
    }

    @Test
    public void eldritchImmunitySavesTheServantFromTheBolt() {
        final Card servant = put("Painter's Servant", ai, ZoneType.Battlefield);
        put("Wastes", ai, ZoneType.Battlefield);
        put("Eldritch Immunity", ai, ZoneType.Hand);
        final Card bolt = put("Lightning Bolt", opp, ZoneType.Hand);
        at(PhaseType.MAIN1, opp);
        final SpellAbility sa = bolt.getFirstSpellAbility();
        sa.setActivatingPlayer(opp);
        sa.getTargets().add(servant);
        game.getStack().add(sa);
        final SpellAbility answer = OswaldPilot.respond(ai, plays());
        AssertJUnit.assertEquals("Eldritch Immunity", hostOf(answer));
        AssertJUnit.assertTrue(answer.getTargets().contains(servant));
    }

    @Test
    public void surgeOfSalvationSavesOswaldFromTheExile() {
        put("Surge of Salvation", ai, ZoneType.Hand);
        final Card swords = put("Swords to Plowshares", opp, ZoneType.Hand);
        at(PhaseType.MAIN1, opp);
        final SpellAbility sa = swords.getFirstSpellAbility();
        sa.setActivatingPlayer(opp);
        sa.getTargets().add(oswald);
        game.getStack().add(sa);
        AssertJUnit.assertEquals("Surge of Salvation", hostOf(OswaldPilot.respond(ai, plays())));
    }

    @Test
    public void againstAPlaneswalkerCommanderTheNeedleComesFirst() {
        opp.addCommander(put("Quintorius Kand", opp, ZoneType.Command));
        final Card needle = put("Pithing Needle", ai, ZoneType.Library);
        final Card grindstone = put("Grindstone", ai, ZoneType.Library);
        AssertJUnit.assertTrue(OswaldPilot.want(ai, needle, OswaldPilot.opp(ai)) > OswaldPilot.want(ai, grindstone, OswaldPilot.opp(ai)));
    }

    @Test
    public void winterMoonIsForGreedyManaOnly() {
        final OswaldPilot.Opp three = new OswaldPilot.Opp();
        three.colors = 3;
        AssertJUnit.assertTrue(three.greedyMana());
        final OswaldPilot.Opp mono = new OswaldPilot.Opp();
        mono.colors = 1;
        AssertJUnit.assertFalse(mono.greedyMana());
        final OswaldPilot.Opp dorks = new OswaldPilot.Opp();
        dorks.colors = 2;
        dorks.dorks = 9;
        AssertJUnit.assertFalse(dorks.greedyMana());
    }

    @Test
    public void bubbleMatrixIsTheFirstThingOswaldLooksForAgainstBurn() {
        put("Lightning Bolt", 12, opp, ZoneType.Library);
        final Card matrix = put("Bubble Matrix", ai, ZoneType.Library);
        final Card greaves = put("Lightning Greaves", ai, ZoneType.Library);
        AssertJUnit.assertTrue(OswaldPilot.want(ai, matrix, OswaldPilot.opp(ai)) > OswaldPilot.want(ai, greaves, OswaldPilot.opp(ai)));
    }

    @Test
    public void mithrilCoatWaitsForOswaldAgainstBurn() {
        put("Lightning Bolt", 10, opp, ZoneType.Library);
        final Card coat = put("Mithril Coat", ai, ZoneType.Hand);
        AssertJUnit.assertFalse(OswaldPilot.vetoed(ai, coat.getFirstSpellAbility()));
        game.getAction().moveToCommand(oswald, null);
        AssertJUnit.assertTrue(OswaldPilot.vetoed(ai, coat.getFirstSpellAbility()));
    }

    @Test
    public void walkingBallistaShootsTheJaceThatWinsOnAnEmptyLibrary() {
        final Card jace = put("Jace, Wielder of Mysteries", opp, ZoneType.Battlefield);
        final Card ballista = put("Walking Ballista", ai, ZoneType.Battlefield);
        ballista.addCounterInternal(forge.game.card.CounterEnumType.P1P1, 2, ai, false, null, null);
        game.getAction().checkStaticAbilities();
        at(PhaseType.MAIN1, ai);
        final SpellAbility shot = OswaldPilot.sureCast(ai, plays());
        AssertJUnit.assertEquals("Walking Ballista", hostOf(shot));
        AssertJUnit.assertTrue(shot.getTargets().contains(jace));
    }

    @Test
    public void withTheScepterLockTwoManaStayOpen() {
        final Card scepter = put("Isochron Scepter", ai, ZoneType.Battlefield);
        scepter.addImprintedCard(put("Silence", ai, ZoneType.Exile));
        final Card gnome = put("Tithe Taker", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        final int mana = forge.ai.ComputerUtilMana.getAvailableManaEstimate(ai, false);
        AssertJUnit.assertEquals(mana - 2 < 2, OswaldPilot.vetoed(ai, gnome.getFirstSpellAbility()));
        AssertJUnit.assertTrue(OswaldPilot.scepterLockReady(ai));
    }

    @Test
    public void skyclaveApparitionWaitsForTheJace() {
        put("Jace, Wielder of Mysteries", opp, ZoneType.Library);
        final Card apparition = put("Skyclave Apparition", ai, ZoneType.Hand);
        AssertJUnit.assertTrue(OswaldPilot.vetoed(ai, apparition.getFirstSpellAbility()));
        put("Jace, Wielder of Mysteries", opp, ZoneType.Battlefield);
        AssertJUnit.assertFalse(OswaldPilot.vetoed(ai, apparition.getFirstSpellAbility()));
    }

    @Test
    public void defenseGridWaitsWhileTheScepterLocks() {
        counterOpponent();
        final Card grid = put("Defense Grid", ai, ZoneType.Hand);
        AssertJUnit.assertFalse(OswaldPilot.vetoed(ai, grid.getFirstSpellAbility()));
        final Card scepter = put("Isochron Scepter", ai, ZoneType.Battlefield);
        scepter.addImprintedCard(put("Orim's Chant", ai, ZoneType.Exile));
        AssertJUnit.assertTrue(OswaldPilot.vetoed(ai, grid.getFirstSpellAbility()));
        put("Painter's Servant", ai, ZoneType.Hand);
        put("Grindstone", ai, ZoneType.Battlefield);
        AssertJUnit.assertFalse(OswaldPilot.gridWaits(ai));
    }

    @Test
    public void tappedLandsDoNotCountForTheScepter() {
        AssertJUnit.assertEquals(4, OswaldPilot.untappedMana(ai));
        ai.getCardsIn(ZoneType.Battlefield).stream().filter(Card::isLand).limit(3).forEach(c -> c.setTapped(true));
        AssertJUnit.assertEquals(1, OswaldPilot.untappedMana(ai));
    }

    @Test
    public void manaWebComesDownOnlyWhereItBitesOrAsAStep() {
        put("Lightning Bolt", 12, opp, ZoneType.Library);
        final Card web = put("Mana Web", ai, ZoneType.Hand);
        AssertJUnit.assertTrue(OswaldPilot.vetoed(ai, web.getFirstSpellAbility()));
        put("Bubble Matrix", ai, ZoneType.Library);
        AssertJUnit.assertFalse(OswaldPilot.vetoed(ai, web.getFirstSpellAbility()));
    }

    @Test
    public void withoutChantTheScepterTakesAShieldAgainstRemoval() {
        for (int i = 0; i < 10; i++) {
            put("Swords to Plowshares", opp, ZoneType.Library);
        }
        put("Isochron Scepter", ai, ZoneType.Hand);
        put("Surge of Salvation", ai, ZoneType.Hand);
        AssertJUnit.assertEquals("Surge of Salvation", OswaldPilot.secondImprint(ai, OswaldPilot.opp(ai)));
        AssertJUnit.assertEquals("Surge of Salvation", OswaldPilot.imprintOrder(OswaldPilot.opp(ai)).get(2));
    }

    @Test
    public void theShieldUnderTheScepterAnswersTheRemoval() {
        final Card scepter = put("Isochron Scepter", ai, ZoneType.Battlefield);
        final Card surge = put("Surge of Salvation", ai, ZoneType.Exile);
        scepter.addImprintedCard(surge);
        surge.addExiledCard(scepter);
        surge.setExiledWith(scepter);
        final Card swords = put("Swords to Plowshares", opp, ZoneType.Hand);
        at(PhaseType.MAIN1, opp);
        AssertJUnit.assertFalse("Isochron Scepter".equals(hostOf(OswaldPilot.sureCast(ai, plays()))));
        final SpellAbility sa = swords.getFirstSpellAbility();
        sa.setActivatingPlayer(opp);
        sa.getTargets().add(oswald);
        game.getStack().add(sa);
        AssertJUnit.assertEquals("Isochron Scepter", hostOf(OswaldPilot.respond(ai, plays())));
    }

    @Test
    public void againstRemovalTheScepterWithAShieldComesBeforeOswald() {
        put("Swords to Plowshares", 10, opp, ZoneType.Library);
        game.getAction().moveTo(ZoneType.Command, oswald, null, null);
        put("Isochron Scepter", ai, ZoneType.Hand);
        put("Surge of Salvation", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertEquals("Isochron Scepter", hostOf(OswaldPilot.sureCast(ai, plays())));
    }

    @Test
    public void oswaldDoesNotClimbIntoTheScepterReserve() {
        final Card scepter = put("Isochron Scepter", ai, ZoneType.Battlefield);
        scepter.addImprintedCard(put("Orim's Chant", ai, ZoneType.Exile));
        put("Ornithopter", ai, ZoneType.Battlefield);
        int tapped = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            if (c.isLand() && tapped < 2) {
                c.tap(true, null, null);
                tapped++;
            }
        }
        at(PhaseType.MAIN1, ai);
        SpellAbility climb = null;
        for (final SpellAbility sa : oswald.getSpellAbilities()) {
            if (sa.isActivatedAbility() && !sa.isManaAbility()) {
                climb = sa;
            }
        }
        AssertJUnit.assertNotNull(climb);
        climb.setActivatingPlayer(ai);
        AssertJUnit.assertTrue(OswaldPilot.scepterNeedsTheMana(ai, climb)); // 2 lands open, 1 for Oswald: 1 left < 2
        put("Painter's Servant", ai, ZoneType.Battlefield);
        AssertJUnit.assertFalse(OswaldPilot.scepterNeedsTheMana(ai, climb)); // the kill comes first
    }

    @Test
    public void againstFewHugeCreaturesTheMoatComesFirst() {
        put("Worldspine Wurm", 2, opp, ZoneType.Library);
        put("Mountain", 20, opp, ZoneType.Library);
        final Card moat = put("Moat", ai, ZoneType.Hand);
        AssertJUnit.assertTrue(OswaldPilot.opp(ai).fattyDeck());
        AssertJUnit.assertTrue(OswaldPilot.want(ai, moat, OswaldPilot.opp(ai)) >= 85);
    }

    @Test
    public void theMembraneCostsTwoLifeWhenTheManaPlaysAnotherCard() {
        int tapped = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            if (c.isLand() && tapped < 2) {
                c.tap(true, null, null);
                tapped++;
            }
        }
        final Card membrane = put("Cathedral Membrane", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertFalse(OswaldPilot.lifeForPhyrexian(ai, membrane.getFirstSpellAbility()));
        put("Grindstone", ai, ZoneType.Hand);
        AssertJUnit.assertTrue(OswaldPilot.lifeForPhyrexian(ai, membrane.getFirstSpellAbility()));
    }

    @Test
    public void swordsGoesOnAragornAsSoonAsHeIsThere() {
        final Card aragorn = put("Aragorn, King of Gondor", opp, ZoneType.Battlefield);
        opp.addCommander(aragorn);
        put("Swords to Plowshares", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        final SpellAbility sa = OswaldPilot.answerCommander(ai, plays());
        AssertJUnit.assertEquals("Swords to Plowshares", hostOf(sa));
        AssertJUnit.assertTrue(sa.getTargets().getTargetCards().contains(aragorn));
    }

    @Test
    public void theBlastWaitsForSomethingThatMatters() {
        put("Plains", ai, ZoneType.Battlefield);
        put("Plains", ai, ZoneType.Battlefield);
        final Card blast = put("Null Elemental Blast", ai, ZoneType.Hand);
        put("Kitesail Freebooter", opp, ZoneType.Battlefield);
        at(PhaseType.MAIN1, ai);
        final SpellAbility sa = blast.getSpellAbilities().get(0);
        AssertJUnit.assertTrue(OswaldPilot.vetoed(ai, sa));
        final Card aragorn = put("Aragorn, King of Gondor", opp, ZoneType.Battlefield);
        opp.addCommander(aragorn);
        AssertJUnit.assertFalse(OswaldPilot.vetoed(ai, sa));
    }

    @Test
    public void darksteelMutationGoesOnTheirCommander() {
        put("Plains", ai, ZoneType.Battlefield);
        put("Plains", ai, ZoneType.Battlefield);
        final Card atraxa = put("Atraxa, Grand Unifier", opp, ZoneType.Battlefield);
        opp.addCommander(atraxa);
        put("Darksteel Mutation", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        final SpellAbility sa = OswaldPilot.answerCommander(ai, plays());
        AssertJUnit.assertEquals("Darksteel Mutation", hostOf(sa));
        AssertJUnit.assertTrue(sa.getTargets().getTargetCards().contains(atraxa));
    }

    @Test
    public void theBlastDestroysAragornWithColourlessMana() {
        put("Wastes", ai, ZoneType.Battlefield);
        final Card aragorn = put("Aragorn, King of Gondor", opp, ZoneType.Battlefield);
        opp.addCommander(aragorn);
        put("Null Elemental Blast", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        final SpellAbility sa = OswaldPilot.answerCommander(ai, plays());
        AssertJUnit.assertEquals("Null Elemental Blast", hostOf(sa));
        AssertJUnit.assertTrue(sa.getSubAbility().getTargets().getTargetCards().contains(aragorn));
    }

    @Test
    public void theHolodeckIsCastForTheirCommander() {
        for (int i = 0; i < 3; i++) {
            put("Plains", ai, ZoneType.Battlefield);
        }
        final Card raph = put("Raph & Mikey, Troublemakers", opp, ZoneType.Battlefield);
        opp.addCommander(raph);
        put("Malfunctioning Holodeck", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertEquals("Malfunctioning Holodeck", hostOf(OswaldPilot.answerCommander(ai, plays())));
    }

    @Test
    public void withTheBlastInHandAColourlessLandIsMissing() {
        put("Plains", ai, ZoneType.Battlefield);
        put("Null Elemental Blast", ai, ZoneType.Hand);
        AssertJUnit.assertTrue(OswaldPilot.needsColourless(ai));
        put("Wastes", ai, ZoneType.Battlefield);
        AssertJUnit.assertFalse(OswaldPilot.needsColourless(ai));
    }

    @Test
    public void theBlastOnAragornGoesOnTheStack() {
        put("Wastes", ai, ZoneType.Battlefield);
        put("Plains", ai, ZoneType.Battlefield);
        final Card aragorn = put("Aragorn, King of Gondor", opp, ZoneType.Battlefield);
        opp.addCommander(aragorn);
        put("Null Elemental Blast", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        final SpellAbility sa = OswaldPilot.answerCommander(ai, plays());
        AssertJUnit.assertEquals("Null Elemental Blast", hostOf(sa));
        AssertJUnit.assertTrue(forge.ai.ComputerUtil.handlePlayingSpellAbility(ai, sa, null));
        AssertJUnit.assertFalse(ai.getGame().getStack().isEmpty());
        AssertJUnit.assertTrue(ai.getGame().getStack().peekAbility().getSubAbility().getTargets().getTargetCards().contains(aragorn));
    }

    @Test
    public void condemnWaitsForTheAttack() {
        put("Plains", ai, ZoneType.Battlefield);
        final Card aragorn = put("Aragorn, King of Gondor", opp, ZoneType.Battlefield);
        opp.addCommander(aragorn);
        put("Condemn", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertEquals("nothing", hostOf(OswaldPilot.answerCommander(ai, plays())));
    }

    @Test
    public void erodeGoesOnAragorn() {
        put("Plains", ai, ZoneType.Battlefield);
        final Card aragorn = put("Aragorn, King of Gondor", opp, ZoneType.Battlefield);
        opp.addCommander(aragorn);
        put("Erode", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertEquals("Erode", hostOf(OswaldPilot.answerCommander(ai, plays())));
    }

    @Test
    public void theFluteNamesAtraxaBeforeSheComes() {
        final Card atraxa = put("Atraxa, Grand Unifier", opp, ZoneType.Command);
        opp.addCommander(atraxa);
        final Card flute = put("Disruptor Flute", ai, ZoneType.Battlefield);
        AssertJUnit.assertEquals("Atraxa, Grand Unifier", OswaldPilot.cardName(ai, flute.getSpellAbilities().get(0)));
    }

    @Test
    public void theirWorstCreatureIsAnsweredLikeTheCommander() {
        put("Plains", ai, ZoneType.Battlefield);
        final Card raph = put("Raph & Mikey, Troublemakers", opp, ZoneType.Command);
        opp.addCommander(raph);
        put("Worldspine Wurm", opp, ZoneType.Battlefield);
        put("Swords to Plowshares", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertEquals("Swords to Plowshares", hostOf(OswaldPilot.answerCommander(ai, plays())));
    }

    @Test
    public void thePriorityCardsComeFirstAgainstTheirDeck() {
        final Card raph = put("Raph & Mikey, Troublemakers", opp, ZoneType.Command);
        opp.addCommander(raph);
        final Card bridge = put("Ensnaring Bridge", ai, ZoneType.Library);
        final OswaldPilot.Opp o = OswaldPilot.opp(ai);
        AssertJUnit.assertTrue(OswaldPilot.want(ai, bridge, o) > OswaldPilot.wantBase(ai, bridge, o));
    }

    @Test
    public void theHelmKillsUnderRestInPeace() {
        for (int i = 0; i < 3; i++) {
            put("Plains", ai, ZoneType.Battlefield);
        }
        put("Helm of Obedience", ai, ZoneType.Battlefield);
        put("Rest in Peace", ai, ZoneType.Battlefield);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertEquals("Helm of Obedience", hostOf(OswaldPilot.plannedCast(ai, plays())));
    }

    @Test
    public void restInPeaceComesDownOnlyRightBeforeTheHelm() {
        for (int i = 0; i < 2; i++) {
            put("Plains", ai, ZoneType.Battlefield);
        }
        put("Rest in Peace", ai, ZoneType.Hand);
        put("Grindstone", ai, ZoneType.Exile);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertFalse(OswaldPilot.restInPeaceTime(ai, OswaldPilot.opp(ai)));
        put("Oswald Fiddlebender", ai, ZoneType.Battlefield);
        AssertJUnit.assertFalse(OswaldPilot.restInPeaceTime(ai, OswaldPilot.opp(ai)));
        put("Tangle Wire", ai, ZoneType.Battlefield);
        AssertJUnit.assertTrue(OswaldPilot.restInPeaceTime(ai, OswaldPilot.opp(ai)));
        put("Buried Ruin", ai, ZoneType.Battlefield);
        put("Painter's Servant", ai, ZoneType.Graveyard);
        AssertJUnit.assertFalse(OswaldPilot.restInPeaceTime(ai, OswaldPilot.opp(ai)));
    }

    @Test
    public void withRestInPeaceDownTheHelmComesBeforeTheGrindstone() {
        put("Rest in Peace", ai, ZoneType.Battlefield);
        final Card helm = put("Helm of Obedience", ai, ZoneType.Library);
        final Card grind = put("Grindstone", ai, ZoneType.Library);
        AssertJUnit.assertTrue(OswaldPilot.want(ai, helm, OswaldPilot.opp(ai)) > OswaldPilot.want(ai, grind, OswaldPilot.opp(ai)));
    }

    @Test
    public void theTokenMakersComeDownAtOnce() {
        for (int i = 0; i < 2; i++) {
            put("Plains", ai, ZoneType.Battlefield);
        }
        put("Prized Statue", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertEquals("Prized Statue", hostOf(OswaldPilot.plannedCast(ai, plays())));
    }

    @Test
    public void theTutorTakesTheServantWhenTheGrindstoneIsThere() {
        put("Grindstone", ai, ZoneType.Battlefield);
        final Card servant = put("Painter's Servant", ai, ZoneType.Library);
        put("Ensnaring Bridge", ai, ZoneType.Library);
        final Card tutor = put("Enlightened Tutor", ai, ZoneType.Hand);
        final Card picked = OswaldPilot.pick(ai, tutor.getFirstSpellAbility(), ZoneType.Library,
                java.util.Arrays.asList(ZoneType.Library), ai.getCardsIn(ZoneType.Library));
        AssertJUnit.assertEquals(servant, picked);
    }

    @Test
    public void theGreavesMoveToTheServant() {
        put("Plains", ai, ZoneType.Battlefield);
        put("Painter's Servant", ai, ZoneType.Battlefield);
        put("Lightning Greaves", ai, ZoneType.Battlefield);
        put("Grindstone", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        final SpellAbility sa = OswaldPilot.guardServant(ai, plays());
        AssertJUnit.assertEquals("Lightning Greaves", hostOf(sa));
        AssertJUnit.assertEquals("Painter's Servant", sa.getTargets().getFirstTargetedCard().getName());
    }

    @Test
    public void theGreavesLeaveOswaldOnlyWithTheKillNear() {
        put("Plains", ai, ZoneType.Battlefield);
        put("Painter's Servant", ai, ZoneType.Battlefield);
        final Card greaves = put("Lightning Greaves", ai, ZoneType.Battlefield);
        greaves.attachToEntity(oswald, null);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertEquals("nothing", hostOf(OswaldPilot.guardServant(ai, plays())));
        put("Grindstone", ai, ZoneType.Hand);
        AssertJUnit.assertEquals("Lightning Greaves", hostOf(OswaldPilot.guardServant(ai, plays())));
    }

    @Test
    public void underTheBridgeWithTheGoblinsComingNothingIsKept() {
        put("Plains", 4, ai, ZoneType.Battlefield);
        put("Ensnaring Bridge", ai, ZoneType.Battlefield);
        final Card helm = put("Helm of Obedience", ai, ZoneType.Hand);
        put("Snow-Covered Plains", 2, ai, ZoneType.Hand);
        OswaldPilot.BRIDGE_EMERGENCY = true;
        AssertJUnit.assertFalse(OswaldPilot.bridgeEmergency(ai));
        put("Goblin Piker", 4, opp, ZoneType.Battlefield);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertTrue(OswaldPilot.bridgeEmergency(ai));
        AssertJUnit.assertFalse(OswaldPilot.keptUnderBridge(ai, helm));
        AssertJUnit.assertEquals("Helm of Obedience", hostOf(OswaldPilot.dumpUnderBridge(ai, plays())));
        OswaldPilot.BRIDGE_EMERGENCY = false;
    }

    @Test
    public void buriedRuinBringsTheGrindstoneBack() {
        for (int i = 0; i < 3; i++) {
            put("Plains", ai, ZoneType.Battlefield);
        }
        put("Buried Ruin", ai, ZoneType.Battlefield);
        put("Grindstone", ai, ZoneType.Graveyard);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertEquals("Buried Ruin", hostOf(OswaldPilot.plannedCast(ai, plays())));
    }

    @Test
    public void abstergoBringsTheServantBack() {
        for (int i = 0; i < 3; i++) {
            put("Plains", ai, ZoneType.Battlefield);
        }
        put("Abstergo Entertainment", ai, ZoneType.Battlefield);
        put("Painter's Servant", ai, ZoneType.Graveyard);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertEquals("Abstergo Entertainment", hostOf(OswaldPilot.recover(ai, plays())));
    }
    @Test
    public void anExilerHoldingTheirCardIsNoFoodAndAnOldWireIs() {
        final Card hole = put("Portable Hole", ai, ZoneType.Battlefield);
        final Card guide = put("Goblin Guide", opp, ZoneType.Battlefield);
        final OswaldPilot.Opp o = OswaldPilot.opp(ai);
        final int free = OswaldPilot.keep(ai, hole, o);
        game.getAction().exile(guide, null, null).setExiledWith(hole);
        AssertJUnit.assertEquals(Integer.MAX_VALUE, OswaldPilot.keep(ai, hole, o));
        AssertJUnit.assertTrue(free < Integer.MAX_VALUE);
        put("Grindstone", ai, ZoneType.Battlefield);
        AssertJUnit.assertTrue(OswaldPilot.keep(ai, hole, o) < Integer.MAX_VALUE); // the step is the Servant: the kill
        final Card wire = put("Tangle Wire", ai, ZoneType.Battlefield);
        AssertJUnit.assertEquals(4, OswaldPilot.keep(ai, wire, o));
    }

}
