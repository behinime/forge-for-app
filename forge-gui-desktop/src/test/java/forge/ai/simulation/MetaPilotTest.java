package forge.ai.simulation;

import java.util.List;

import org.testng.AssertJUnit;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import com.google.common.collect.Lists;

import forge.ai.ComputerUtilAbility;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.phase.PhaseType;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/** The decks of the Duel Commander metagame: the archetype of the guides and the commander on curve. */
public class MetaPilotTest extends FlatMcTestBase {

    @BeforeMethod
    public void setUp() {
        setUpGame();
        put("Forest", 20, ai, ZoneType.Library);
        put("Plains", 20, opp, ZoneType.Library);
    }

    private Card commander(final String name) {
        final Card c = put(name, ai, ZoneType.Command);
        ai.addCommander(c);
        return c;
    }

    private List<SpellAbility> plays() {
        final CardCollection cards = new CardCollection();
        cards.addAll(ai.getCardsIn(ZoneType.Battlefield));
        cards.addAll(ai.getCardsIn(ZoneType.Hand));
        cards.addAll(ai.getCardsIn(ZoneType.Command));
        game.getAction().checkStaticAbilities();
        return Lists.newArrayList(ComputerUtilAbility.getSpellAbilities(cards, ai));
    }

    private String hostOf(final SpellAbility sa) {
        return sa == null ? "nothing" : sa.getHostCard().getName();
    }

    @Test
    public void tifaIsCastOnTurnTwo() {
        commander("Tifa Lockhart");
        put("Forest", 2, ai, ZoneType.Battlefield);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertEquals("Tifa Lockhart", hostOf(MetaPilot.sureCast(ai, plays())));
        AssertJUnit.assertEquals(DeckPlan.Archetype.AGGRO, MetaPilot.archetype(ai));
    }

    @Test
    public void tifaTakesThePumpBeforeTheLand() {
        final Card tifa = put("Tifa Lockhart", ai, ZoneType.Battlefield);
        ai.addCommander(tifa);
        tifa.setSickness(false);
        put("Forest", 2, ai, ZoneType.Battlefield);
        put("Forest", ai, ZoneType.Hand);
        put("Titanic Growth", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertTrue(MetaPilot.holdsLand(ai));
        AssertJUnit.assertEquals("Titanic Growth", hostOf(MetaPilot.sureCast(ai, plays())));
    }

    @Test
    public void theLandIsPlayedAtOnceWithoutAPump() {
        final Card tifa = put("Tifa Lockhart", ai, ZoneType.Battlefield);
        ai.addCommander(tifa);
        tifa.setSickness(false);
        put("Forest", 2, ai, ZoneType.Battlefield);
        put("Forest", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertFalse(MetaPilot.holdsLand(ai));
    }

    @Test
    public void throughTheBreachGoesWithAGiantInHand() {
        commander("Ureni, the Song Unending");
        put("Mountain", 5, ai, ZoneType.Battlefield);
        put("Through the Breach", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertEquals("nothing", hostOf(MetaPilot.breach(ai, plays())));
        put("Worldspine Wurm", ai, ZoneType.Hand);
        AssertJUnit.assertEquals("Through the Breach", hostOf(MetaPilot.breach(ai, plays())));
    }

    @Test
    public void boseijuStaysInHandAgainstOswald() {
        commander("Nissa, Resurgent Animist");
        final Card him = put("Oswald Fiddlebender", opp, ZoneType.Command);
        opp.addCommander(him);
        final Card boseiju = put("Boseiju, Who Endures", ai, ZoneType.Hand);
        AssertJUnit.assertTrue(MetaPilot.keepsChannelLand(ai, boseiju, true));
        AssertJUnit.assertFalse(MetaPilot.keepsChannelLand(ai, boseiju, false));
        put("Forest", 3, ai, ZoneType.Battlefield);
        AssertJUnit.assertTrue(MetaPilot.keepsChannelLand(ai, boseiju, false));
    }

    @Test
    public void boseijuDestroysTheGrindstone() {
        commander("Nissa, Resurgent Animist");
        final Card him = put("Oswald Fiddlebender", opp, ZoneType.Command);
        opp.addCommander(him);
        put("Grindstone", opp, ZoneType.Battlefield);
        put("Forest", 3, ai, ZoneType.Battlefield);
        put("Boseiju, Who Endures", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertEquals("Boseiju, Who Endures", hostOf(MetaPilot.answerCombo(ai, plays())));
    }

    @Test
    public void aComboPieceOfAnyDeckIsRemovedWhenTheRolesAreOn() {
        commander("Nissa, Resurgent Animist");
        opp.addCommander(put("Daretti, Scrap Savant", opp, ZoneType.Command));
        put("Painter's Servant", opp, ZoneType.Battlefield);
        put("Grindstone", opp, ZoneType.Battlefield);
        put("Forest", 3, ai, ZoneType.Battlefield);
        put("Boseiju, Who Endures", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertNull(MetaPilot.answerCombo(ai, plays())); // by names only the Oswald deck is known
        OppRead.TAGS = true;
        try {
            AssertJUnit.assertEquals("Boseiju, Who Endures", hostOf(MetaPilot.answerCombo(ai, plays())));
        } finally {
            OppRead.TAGS = false;
        }
    }

    @Test
    public void blastZoneDestroysTheGrindstone() {
        commander("Azusa, Lost but Seeking");
        final Card him = put("Oswald Fiddlebender", opp, ZoneType.Command);
        opp.addCommander(him);
        put("Grindstone", opp, ZoneType.Battlefield);
        put("Forest", 3, ai, ZoneType.Battlefield);
        final Card zone = put("Blast Zone", ai, ZoneType.Battlefield);
        zone.addCounterInternal(forge.game.card.CounterEnumType.CHARGE, 1, ai, false, null, null);
        at(PhaseType.MAIN1, ai);
        final SpellAbility sa = MetaPilot.blastZone(ai, plays());
        AssertJUnit.assertNotNull(sa);
        AssertJUnit.assertEquals(forge.game.ability.ApiType.DestroyAll, sa.getApi());
    }

    @Test
    public void summonersPactWaitsForItsMana() {
        commander("Azusa, Lost but Seeking");
        put("Forest", 3, ai, ZoneType.Battlefield);
        put("Summoner's Pact", ai, ZoneType.Hand);
        at(PhaseType.END_OF_TURN, opp);
        AssertJUnit.assertNull(MetaPilot.endStepDraw(ai, plays()));
    }

    @Test
    public void theApparitionComesDownForTheGrindstone() {
        commander("Cloud, Midgar Mercenary");
        final Card him = put("Oswald Fiddlebender", opp, ZoneType.Command);
        opp.addCommander(him);
        put("Grindstone", opp, ZoneType.Battlefield);
        put("Plains", 3, ai, ZoneType.Battlefield);
        put("Skyclave Apparition", ai, ZoneType.Hand);
        put("March of Otherworldly Light", ai, ZoneType.Hand);
        put("Drannith Magistrate", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        final java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < 3; i++) {
            final List<SpellAbility> plays = plays();
            final SpellAbility sa = MetaPilot.etbAnswer(ai, plays);
            if (sa == null) {
                break;
            }
            seen.add(hostOf(sa));
            ai.getGame().getAction().moveToGraveyard(sa.getHostCard(), null);
        }
        AssertJUnit.assertTrue(seen.toString(), seen.contains("Skyclave Apparition") && seen.contains("March of Otherworldly Light")
                && seen.contains("Drannith Magistrate"));
    }

    @Test
    public void emryMillsWithItsOwnGrindstone() {
        commander("Emry, Lurker of the Loch");
        put("Grindstone", ai, ZoneType.Battlefield);
        put("Painter's Servant", ai, ZoneType.Hand);
        put("Island", 5, ai, ZoneType.Battlefield);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertEquals("Painter's Servant", hostOf(MetaPilot.ownKill(ai, plays())));
        ai.getGame().getAction().moveToPlay(ai.getCardsIn(ZoneType.Hand).getFirst(), null, null);
        AssertJUnit.assertEquals("Grindstone", hostOf(MetaPilot.ownKill(ai, plays())));
    }

    @Test
    public void flashPutsTheGiantInTheGraveyardForAnimateDead() {
        commander("Terra, Magical Adept");
        put("Underground Sea", 4, ai, ZoneType.Battlefield);
        put("Flash", ai, ZoneType.Hand);
        put("Griselbrand", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertNull(MetaPilot.flash(ai, plays()));
        put("Animate Dead", ai, ZoneType.Hand);
        AssertJUnit.assertEquals("Flash", hostOf(MetaPilot.flash(ai, plays())));
    }

    @Test
    public void theHexproofInstantAnswersTheRemovalOnTifa() {
        final Card tifa = commander("Tifa Lockhart");
        ai.getGame().getAction().moveToPlay(tifa, null, null);
        put("Forest", 2, ai, ZoneType.Battlefield);
        put("Royal Treatment", ai, ZoneType.Hand);
        final Card swords = put("Swords to Plowshares", opp, ZoneType.Hand);
        at(PhaseType.MAIN1, opp);
        final SpellAbility sa = swords.getFirstSpellAbility();
        sa.setActivatingPlayer(opp);
        sa.getTargets().add(tifa);
        ai.getGame().getStack().add(sa);
        final SpellAbility answer = MetaPilot.shield(ai, plays());
        AssertJUnit.assertEquals("Royal Treatment", hostOf(answer));
    }

    @Test
    public void lierGoesOffWithHighTide() {
        commander("Lier, Disciple of the Drowned");
        put("Island", 6, ai, ZoneType.Battlefield);
        put("Island", 30, ai, ZoneType.Library);
        for (final String n : new String[] {"High Tide", "Turnabout", "Frantic Search", "Brain Freeze", "Ponder", "Preordain", "Opt"}) {
            put(n, ai, ZoneType.Hand);
        }
        at(PhaseType.MAIN1, ai);
        final boolean wins = TideSolver.wins(ai);
        AssertJUnit.assertTrue(TideSolver.lastNote, wins);
    }

    @Test
    public void okoMakesAnElkOfTheGrindstone() {
        commander("Uro, Titan of Nature's Wrath");
        final Card him = put("Oswald Fiddlebender", opp, ZoneType.Command);
        opp.addCommander(him);
        put("Grindstone", opp, ZoneType.Battlefield);
        put("Island", 3, ai, ZoneType.Battlefield);
        put("Oko, Thief of Crowns", ai, ZoneType.Battlefield);
        at(PhaseType.MAIN1, ai);
        final SpellAbility sa = MetaPilot.answerCombo(ai, plays());
        AssertJUnit.assertEquals("Oko, Thief of Crowns", hostOf(sa));
        AssertJUnit.assertEquals("Grindstone", sa.getTargets().getFirstTargetedCard().getName());
    }

    @Test
    public void theCommanderWaitsForItsMana() {
        commander("Slimefoot and Squee");
        put("Forest", 2, ai, ZoneType.Battlefield);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertEquals("nothing", hostOf(MetaPilot.sureCast(ai, plays())));
    }

    @Test
    public void aragornWaitsForAStableBoard() {
        commander("Aragorn, King of Gondor");
        put("Plateau", 2, ai, ZoneType.Battlefield);
        put("Volcanic Island", 2, ai, ZoneType.Battlefield);
        put("Savannah Lions", 3, opp, ZoneType.Battlefield);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertEquals("nothing", hostOf(MetaPilot.sureCast(ai, plays())));
        put("Mother of Runes", 2, ai, ZoneType.Battlefield);
        AssertJUnit.assertEquals("Aragorn, King of Gondor", hostOf(MetaPilot.sureCast(ai, plays())));
    }

    @Test
    public void atraxaIsLeftToTheRollouts() {
        commander("Atraxa, Grand Unifier");
        put("Tropical Island", 4, ai, ZoneType.Battlefield);
        put("Scrubland", 4, ai, ZoneType.Battlefield);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertEquals("nothing", hostOf(MetaPilot.sureCast(ai, plays())));
        AssertJUnit.assertEquals(DeckPlan.Archetype.CONTROL, MetaPilot.archetype(ai));
    }

    @Test
    public void removalGoesOnThePieceOfTheComboBeforeTheCommander() {
        commander("Zurgo Bellstriker");
        final Card oswald = put("Oswald Fiddlebender", opp, ZoneType.Battlefield);
        opp.addCommander(oswald);
        final Card servant = put("Painter's Servant", opp, ZoneType.Battlefield);
        put("Mountain", 2, ai, ZoneType.Battlefield);
        put("Lightning Bolt", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, opp);
        final SpellAbility sa = MetaPilot.sureCast(ai, plays());
        AssertJUnit.assertEquals("Lightning Bolt", hostOf(sa));
        AssertJUnit.assertTrue(sa.getTargets().contains(servant));
    }

    @Test
    public void aGrindstoneOnTheTableIsRemovedAtOnce() {
        commander("Zurgo Bellstriker");
        final Card oswald = put("Oswald Fiddlebender", opp, ZoneType.Battlefield);
        opp.addCommander(oswald);
        put("Grindstone", opp, ZoneType.Battlefield);
        put("Mountain", 2, ai, ZoneType.Battlefield);
        put("Smash to Smithereens", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, opp);
        AssertJUnit.assertEquals("Smash to Smithereens", hostOf(MetaPilot.sureCast(ai, plays())));
    }

    @Test
    public void withACounterspellInHandTheManaStaysOpen() {
        commander("Aragorn, King of Gondor");
        final Card oswald = put("Oswald Fiddlebender", opp, ZoneType.Command);
        opp.addCommander(oswald);
        put("Island", 3, ai, ZoneType.Battlefield);
        put("Counterspell", ai, ZoneType.Hand);
        final Card bear = put("Grizzly Bears", ai, ZoneType.Hand);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai, 6);
        AssertJUnit.assertTrue(MetaPilot.vetoed(ai, bear.getFirstSpellAbility()));
        put("Island", 1, ai, ZoneType.Battlefield);
        AssertJUnit.assertFalse(MetaPilot.vetoed(ai, bear.getFirstSpellAbility()));
    }

    @Test
    public void muxusComesDownOnTheRituals() {
        commander("Muxus, Goblin Grandee");
        put("Mountain", 3, ai, ZoneType.Battlefield);
        put("Seething Song", ai, ZoneType.Hand);
        put("Rite of Flame", ai, ZoneType.Hand);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN2, ai);
        game.getAction().checkStaticAbilities();
        final String first = hostOf(MetaPilot.sureCast(ai, plays()));
        AssertJUnit.assertTrue(first, "Seething Song".equals(first) || "Rite of Flame".equals(first));
    }

    @Test
    public void lightPawsWearsTheAurasInHand() {
        final Card paws = put("Light-Paws, Emperor's Voice", ai, ZoneType.Battlefield);
        ai.addCommander(paws);
        put("Plains", 2, ai, ZoneType.Battlefield);
        put("Ethereal Armor", ai, ZoneType.Hand);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN2, ai);
        game.getAction().checkStaticAbilities();
        final SpellAbility sa = MetaPilot.sureCast(ai, plays());
        AssertJUnit.assertEquals("Ethereal Armor", hostOf(sa));
        AssertJUnit.assertTrue(sa.getTargets().contains(paws));
    }

    @Test
    public void theInstantsThatDrawWaitForTheOpponentsEndStep() {
        commander("Geist of Saint Traft");
        put("Island", 2, ai, ZoneType.Battlefield);
        put("Opt", ai, ZoneType.Hand);
        game.getPhaseHandler().devModeSet(PhaseType.END_OF_TURN, opp);
        game.getAction().checkStaticAbilities();
        AssertJUnit.assertEquals("Opt", hostOf(MetaPilot.sureCast(ai, plays())));
    }

    @Test
    public void oswaldIsRemovedAsSoonAsHeIsThere() {
        commander("Uro, Titan of Nature's Wrath");
        final Card oswald = put("Oswald Fiddlebender", opp, ZoneType.Battlefield);
        opp.addCommander(oswald);
        put("Plains", 1, ai, ZoneType.Battlefield);
        put("Swords to Plowshares", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, opp);
        final SpellAbility sa = MetaPilot.sureCast(ai, plays());
        AssertJUnit.assertEquals("Swords to Plowshares", hostOf(sa));
        AssertJUnit.assertTrue(sa.getTargets().contains(oswald));
    }

    @Test
    public void cloudTakesTheBestEquipment() {
        final Card cloud = put("Cloud, Midgar Mercenary", ai, ZoneType.Battlefield);
        ai.addCommander(cloud);
        put("Plains", 3, ai, ZoneType.Battlefield);
        put("Lion Sash", ai, ZoneType.Battlefield);
        final Card jitte = put("Umezawa's Jitte", ai, ZoneType.Battlefield);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        game.getAction().checkStaticAbilities();
        final SpellAbility sa = MetaPilot.sureCast(ai, plays());
        AssertJUnit.assertEquals("Umezawa's Jitte", hostOf(sa));
        AssertJUnit.assertTrue(sa.getTargets().contains(cloud));
        AssertJUnit.assertNotNull(jitte);
    }

    @Test
    public void emrysCheapArtifactsComeDownFirst() {
        commander("Emry, Lurker of the Loch");
        put("Island", 2, ai, ZoneType.Battlefield);
        put("Mishra's Bauble", ai, ZoneType.Hand);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN2, ai);
        game.getAction().checkStaticAbilities();
        AssertJUnit.assertEquals("Mishra's Bauble", hostOf(MetaPilot.sureCast(ai, plays())));
    }

    @Test
    public void terraBringsBackTheBestCreature() {
        commander("Terra, Magical Adept");
        put("Swamp", 2, ai, ZoneType.Battlefield);
        put("Oliphaunt", ai, ZoneType.Graveyard);
        final Card archon = put("Archon of Cruelty", ai, ZoneType.Graveyard);
        put("Animate Dead", ai, ZoneType.Hand);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN2, ai);
        game.getAction().checkStaticAbilities();
        final SpellAbility sa = MetaPilot.sureCast(ai, plays());
        AssertJUnit.assertEquals("Animate Dead", hostOf(sa));
        AssertJUnit.assertTrue(sa.getTargets().contains(archon));
    }

    @Test
    public void theGoblinsAttackTogether() {
        commander("Muxus, Goblin Grandee");
        put("Goblin Piledriver", 3, ai, ZoneType.Battlefield);
        AssertJUnit.assertEquals(5, MetaPilot.aggression(ai));
    }

    @Test
    public void theLastRemovalWaitsForTheCombo() {
        commander("Uro, Titan of Nature's Wrath");
        opp.addCommander(put("Oswald Fiddlebender", opp, ZoneType.Command));
        put("Thraben Inspector", opp, ZoneType.Battlefield);
        put("Plains", 1, ai, ZoneType.Battlefield);
        final Card swords = put("Swords to Plowshares", ai, ZoneType.Hand);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN2, ai);
        game.getAction().checkStaticAbilities();
        AssertJUnit.assertTrue(MetaPilot.vetoed(ai, swords.getFirstSpellAbility()));
        put("Path to Exile", ai, ZoneType.Hand);
        AssertJUnit.assertFalse(MetaPilot.vetoed(ai, swords.getFirstSpellAbility()));
    }

    @Test
    public void burnGoesToTheFaceWhileOswaldHasNothingToSacrifice() {
        commander("Zurgo Bellstriker");
        final Card oswald = put("Oswald Fiddlebender", opp, ZoneType.Battlefield);
        opp.addCommander(oswald);
        put("Mountain", 1, ai, ZoneType.Battlefield);
        put("Lightning Bolt", ai, ZoneType.Hand);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN2, ai);
        game.getAction().checkStaticAbilities();
        final SpellAbility none = MetaPilot.answerCombo(ai, plays());
        AssertJUnit.assertNull(none);
        put("Ornithopter", opp, ZoneType.Battlefield);
        final SpellAbility sa = MetaPilot.answerCombo(ai, plays());
        AssertJUnit.assertEquals("Lightning Bolt", hostOf(sa));
        AssertJUnit.assertTrue(sa.getTargets().contains(oswald));
    }

    @Test
    public void theSheetKnowsTheHeavyCards() {
        AssertJUnit.assertTrue(CardSheet.gravity(true, "Painter's Servant") >= CardSheet.HEAVY);
        AssertJUnit.assertEquals(0.0, CardSheet.gravity(true, "No Such Card"));
    }

    @Test
    public void jaceComesDownAtOnceAgainstTheMill() {
        commander("Atraxa, Grand Unifier");
        opp.addCommander(put("Oswald Fiddlebender", opp, ZoneType.Command));
        put("Island", 4, ai, ZoneType.Battlefield);
        put("Jace, Wielder of Mysteries", ai, ZoneType.Hand);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN2, ai);
        game.getAction().checkStaticAbilities();
        AssertJUnit.assertEquals("Jace, Wielder of Mysteries", hostOf(MetaPilot.emptyLibraryWinner(ai, plays())));
    }

    private Card theirCommander(final String name) {
        final Card c = put(name, opp, ZoneType.Command);
        opp.addCommander(c);
        return c;
    }

    @Test
    public void removalIsKeptForTheWorseThreat() {
        commander("Phelia, Exuberant Shepherd");
        theirCommander("Aragorn, King of Gondor");
        put("Plains", 3, ai, ZoneType.Battlefield);
        final Card swords = put("Swords to Plowshares", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertTrue(Timing.judge(ai, swords).score < 0); // nothing on their table
        final Card small = put("Esper Sentinel", opp, ZoneType.Battlefield);
        AssertJUnit.assertTrue(Timing.judge(ai, swords).toString(), Timing.judge(ai, swords).score < 0); // Aragorn is still to come
        final Card aragorn = put("Aragorn, King of Gondor", opp, ZoneType.Battlefield);
        opp.addCommander(aragorn);
        AssertJUnit.assertTrue(Timing.judge(ai, swords).toString(), Timing.judge(ai, swords).score > 0);
        AssertJUnit.assertNotNull(small);
    }

    @Test
    public void aCounterspellNeverGoesInOurOwnTurnAndACardThatDrawsDoes() {
        commander("Aang, Swift Savior");
        theirCommander("Lier, Disciple of the Drowned");
        put("Island", 4, ai, ZoneType.Battlefield);
        at(PhaseType.MAIN1, ai);
        AssertJUnit.assertTrue(Timing.judge(ai, put("Counterspell", ai, ZoneType.Hand)).score < 0);
        final Card wall = put("Wall of Omens", ai, ZoneType.Hand);
        final Timing.Verdict v = Timing.judge(ai, wall);
        AssertJUnit.assertTrue(v.toString(), v.score > 0 && v.why.contains("draw")); // it replaces itself: no reason to keep it
    }

    @Test
    public void aThreatComesDownWhenItsProtectionIsPaidFor() {
        commander("Aang, Swift Savior");
        theirCommander("Atraxa, Grand Unifier");
        put("Island", 2, ai, ZoneType.Battlefield);
        final Card threat = put("Abhorrent Oculus", ai, ZoneType.Hand);
        put("Counterspell", ai, ZoneType.Hand);
        put("Island", 2, opp, ZoneType.Battlefield);
        put("Island", 3, opp, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        final Timing.Verdict early = Timing.judge(ai, threat);
        put("Island", 5, ai, ZoneType.Battlefield);
        final Timing.Verdict late = Timing.judge(ai, threat);
        AssertJUnit.assertTrue(early + " / " + late, late.score == 2 && late.why.contains("protected"));
        AssertJUnit.assertTrue(early.toString(), early.score <= 1);
    }

    @Test
    public void aSmallKeyCardOfTheirListDeservesTheRemovalAndABaitGoesFirst() {
        commander("Phelia, Exuberant Shepherd");
        theirCommander("Aragorn, King of Gondor");
        put("Plains", 3, ai, ZoneType.Battlefield);
        final Card swords = put("Swords to Plowshares", ai, ZoneType.Hand);
        at(PhaseType.MAIN1, ai);
        String key = null;
        for (final String name : OppRead.core(opp)) {
            if (OppRead.is(name, "creatura") && OppRead.is(name, "pesca") && !OppRead.is(name, "minaccia")) {
                key = name;
                break;
            }
        }
        if (key != null) {
            final Card small = put(key, opp, ZoneType.Battlefield);
            AssertJUnit.assertNotNull(key, Timing.keyCard(opp, small));
            AssertJUnit.assertTrue(Timing.judge(ai, swords).toString(), Timing.judge(ai, swords).score > 0);
        }
        put("Island", 2, opp, ZoneType.Battlefield);
        put("Island", 3, opp, ZoneType.Hand);
        final Card bait = put("Abhorrent Oculus", ai, ZoneType.Hand);
        put("Atraxa, Grand Unifier", ai, ZoneType.Hand);
        final Timing.Verdict v = Timing.judge(ai, bait);
        AssertJUnit.assertTrue(v.toString(), v.score == 2);
    }
}
