package forge.ai.simulation;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import forge.ai.ComputerUtilMana;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.AbilitySub;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * What the decks of the Duel Commander metagame are about, by commander: the archetype the lists really play (99
 * singleton cards with a dozen counterspells read as control to the counters of {@link DeckPlan#classify}, even when
 * the deck is Aragorn's tempo or Light-Paws's Voltron) and when the commander is cast.
 * <p>
 * The sources are the published guides of the format and the tournament lists themselves:
 * <ul>
 * <li>decks built around a cheap commander cast it on curve (Phelia, Cloud, Light-Paws, Tifa on turn two, Slimefoot and
 * Squee on turn two or three after a mana creature, the Goblin and Dwarf commanders, Terra, Grist, Glarb);</li>
 * <li>Aragorn, King of Gondor is resolved on a stable board, with the early turns spent clearing it, and then the
 * monarch is defended;</li>
 * <li>the control and big mana commanders (Atraxa, Uro, Tasigur, Phlage, Raph and Mikey, Lier) are left to the
 * rollouts: their turn depends on the game.</li>
 * </ul>
 * Everything else (which spell, which target, attacks and blocks) stays with the rollouts and the deck plan.
 */
public final class MetaPilot {
    private MetaPilot() {
    }

    /** When the commander is cast. */
    public enum Cast {
        /** As soon as it can be paid, while the tax is at most {2}. */
        ON_CURVE,
        /** When the AI is not clearly behind on the board, or has a fifth land (Aragorn's monarch must be kept). */
        STABLE_BOARD,
        /** The rollouts decide. */
        FREE
    }

    /** One deck of the metagame. */
    public static final class Deck {
        public final DeckPlan.Archetype archetype;
        public final Cast cast;

        Deck(final DeckPlan.Archetype archetype, final Cast cast) {
            this.archetype = archetype;
            this.cast = cast;
        }
    }

    private static final Map<String, Deck> DECKS = new HashMap<>();

    private static void deck(final String commander, final DeckPlan.Archetype archetype, final Cast cast) {
        DECKS.put(commander, new Deck(archetype, cast));
    }

    private static final java.util.Set<String> LATE_DECKS = new java.util.HashSet<>();

    static {
        final DeckPlan.Archetype aggro = DeckPlan.Archetype.AGGRO;
        final DeckPlan.Archetype mid = DeckPlan.Archetype.MIDRANGE;
        final DeckPlan.Archetype control = DeckPlan.Archetype.CONTROL;
        // null keeps what the deck's own reading says (combo, ramp, lands)
        deck("Aragorn, King of Gondor", mid, Cast.STABLE_BOARD);
        deck("Phelia, Exuberant Shepherd", aggro, Cast.ON_CURVE);
        deck("Slimefoot and Squee", mid, Cast.ON_CURVE);
        deck("Deadpool, Trading Card", mid, Cast.ON_CURVE);
        deck("Terra, Magical Adept", null, Cast.ON_CURVE);
        deck("Brigid, Clachan's Heart", aggro, Cast.ON_CURVE);
        deck("Cloud, Midgar Mercenary", aggro, Cast.ON_CURVE);
        deck("Atraxa, Grand Unifier", control, Cast.FREE);
        deck("Quintorius, History Chaser", mid, Cast.ON_CURVE);
        deck("Tifa Lockhart", aggro, Cast.ON_CURVE);
        deck("Light-Paws, Emperor's Voice", aggro, Cast.ON_CURVE);
        deck("Satya, Aetherflux Genius", aggro, Cast.ON_CURVE);
        deck("Yoshimaru, Ever Faithful", aggro, Cast.ON_CURVE);
        deck("Kraum, Ludevic's Opus", aggro, Cast.FREE);
        deck("Aerid Konstrari", mid, Cast.ON_CURVE);
        deck("Glarb, Calamity's Augur", null, Cast.ON_CURVE);
        deck("Tasigur, the Golden Fang", control, Cast.FREE);
        deck("Raph & Mikey, Troublemakers", null, Cast.FREE);
        deck("Emry, Lurker of the Loch", null, Cast.ON_CURVE);
        deck("Nissa, Resurgent Animist", null, Cast.ON_CURVE);
        deck("Azusa, Lost but Seeking", null, Cast.ON_CURVE);
        deck("Grist, the Hunger Tide", null, Cast.ON_CURVE);
        deck("Uro, Titan of Nature's Wrath", control, Cast.FREE);
        deck("Zurgo Bellstriker", aggro, Cast.FREE);
        deck("Aminatou, the Fateshifter", null, Cast.ON_CURVE);
        deck("Aang, Swift Savior", mid, Cast.FREE);
        deck("Phlage, Titan of Fire's Fury", mid, Cast.FREE);
        deck("Asmoranomardicadaistinaculdacar", mid, Cast.FREE);
        deck("Magda, Brazen Outlaw", aggro, Cast.ON_CURVE);
        deck("Muxus, Goblin Grandee", aggro, Cast.ON_CURVE); // turbo Muxus: all in on the attack
        deck("Krenko, Mob Boss", aggro, Cast.ON_CURVE);
        deck("The Great Goblin", aggro, Cast.ON_CURVE);
        deck("Geist of Saint Traft", aggro, Cast.ON_CURVE);
        deck("Lier, Disciple of the Drowned", null, Cast.FREE);
        deck("Toph, Greatest Earthbender", aggro, Cast.ON_CURVE);
        // the four decks added to the pool later had no entry: none of the main-phase rules ran for them (Through
        // the Breach sat in Ureni's hand for 20 turns after its rule was written)
        for (final String late : new String[] {"Ureni, the Song Unending", "Tannuk, Memorial Ensign", "Ellie, Brick Master",
                "Ellie, Vengeful Hunter", "Malcolm, Alluring Scoundrel"}) {
            deck(late, null, Cast.FREE);
            LATE_DECKS.add(late);
        }
    }

    /** Off: the AI plays every deck with the plain profile, as if the pilots were not there (the app's lower levels). */
    public static volatile boolean enabled = true;

    /** A commander whose deck one of the pilots was trained on. */
    public static boolean knows(final String commander) {
        return DECKS.containsKey(commander) || OswaldPilot.OSWALD.equals(commander);
    }

    /** The metagame deck of the player, by its commander (the first one that is known), or null. */
    public static Deck of(final Player player) {
        if (player == null || !enabled) {
            return null;
        }
        for (final Card c : player.getCommanders()) {
            final Deck d = DECKS.get(c.getName());
            if (d != null && !(V1 && LATE_DECKS.contains(c.getName()))) {
                return d;
            }
        }
        return null;
    }

    /** The archetype the guides give the deck, or null when the deck's own reading stands. */
    public static DeckPlan.Archetype archetype(final Player player) {
        final Deck d = of(player);
        return d == null ? null : d.archetype;
    }

    /**
     * The commander, when its deck casts it now: in the AI's own main phase with an empty stack, from the command zone,
     * while the tax is at most {2} (after that the game has changed and the rollouts decide).
     */
    /** The pieces of the Painter's Servant kill and of the Scepter lock, in the order an opponent should remove them. */
    private static final List<String> COMBO_PIECES = java.util.Arrays.asList("Painter's Servant", "Isochron Scepter",
            "Oswald Fiddlebender", "Grindstone"); // Oswald himself as soon as he is there: his search is what no counterspell stops

    /** True when the ability takes {@code target} off the battlefield for good: destruction, exile, bounce, enough damage. */
    static final String OKO = "Oko, Thief of Crowns";
    static final String TREACHERY = "Treachery";

    static boolean removes(final SpellAbility sa, final Card target) {
        final forge.game.ability.ApiType api = sa.getApi();
        if (!V1 && sa.getHostCard() != null) {
            // Oko's +1 makes the piece a 3/3 Elk without abilities; Treachery takes Oswald or the Servant for itself
            if (OKO.equals(sa.getHostCard().getName()) && api == forge.game.ability.ApiType.Animate
                    && sa.getHostCard().isInZone(ZoneType.Battlefield)) {
                return !target.getType().hasCreatureType("Elk"); // not the same piece twice
            }
            if (TREACHERY.equals(sa.getHostCard().getName()) && sa.isSpell() && sa.getHostCard().isInZone(ZoneType.Hand)) {
                return target.isCreature();
            }
        }
        if (api == forge.game.ability.ApiType.Destroy) {
            return !target.hasKeyword(forge.game.keyword.Keyword.INDESTRUCTIBLE);
        }
        if (api == forge.game.ability.ApiType.ChangeZone) {
            return "Battlefield".equals(sa.getParamOrDefault("Origin", "")) && !"Battlefield".equals(sa.getParamOrDefault("Destination", ""));
        }
        if (api == forge.game.ability.ApiType.DealDamage && target.isCreature() && sa.hasParam("NumDmg")) {
            try {
                return forge.game.ability.AbilityUtils.calculateAmount(sa.getHostCard(), sa.getParam("NumDmg"), sa)
                        >= target.getNetToughness() - target.getDamage() && !target.hasKeyword(forge.game.keyword.Keyword.INDESTRUCTIBLE);
            } catch (final RuntimeException e) {
                return false;
            }
        }
        return false;
    }

    /** Burn that can also go to the face: every point spent elsewhere is a point the opponent keeps. */
    static boolean burnForTheFace(final SpellAbility sa) {
        if (sa.getApi() != forge.game.ability.ApiType.DealDamage) {
            return false;
        }
        final String tgts = sa.getParamOrDefault("ValidTgts", "");
        return tgts.contains("Any") || tgts.contains("Player") || tgts.contains("Opponent");
    }

    /** Oswald with another artifact to sacrifice: his search is a turn away (or ready now). */
    static boolean oswaldCanSearch(final Player oswald, final Card him) {
        for (final Card c : oswald.getCardsIn(ZoneType.Battlefield)) {
            if (c.isArtifact() && !c.equals(him)) {
                return true;
            }
        }
        return false;
    }

    /** Spells with a second target of their own (Withdraw, Arc Trail): one target is not enough to cast them. */
    static boolean needsMoreTargets(final SpellAbility sa) {
        if (sa.getMinTargets() > 1) {
            return true;
        }
        for (SpellAbility sub = sa.getSubAbility(); sub != null; sub = sub.getSubAbility()) {
            if (sub.usesTargeting() && sub.getMinTargets() > 0) {
                return true;
            }
        }
        if (!V1 && CHANNEL_ANSWERS.contains(sa.getHostCard().getName()) && sa.getHostCard().isInZone(ZoneType.Hand)) {
            return false; // Boseiju and Otawara channelled from the hand are the answers no counterspell stops
        }
        return sa.isAbility() && !sa.getHostCard().isInZone(ZoneType.Battlefield); // other abilities from the hand
    }

    /**
     * Against the Painter's Servant deck: a piece of the kill on the battlefield is removed at once, at any moment the
     * AI has priority (also in answer to the Grindstone), before the removal goes anywhere else. The Servant first,
     * then a Scepter with a card under it, then the Grindstone when the Servant is already there.
     */
    static SpellAbility answerCombo(final Player ai, final List<SpellAbility> all) {
        for (final Player o : ai.getOpponents()) {
            if (!OswaldPilot.active(o)) {
                final SpellAbility general = OppRead.TAGS ? answerAnyCombo(ai, o, all) : null;
                if (general != null) {
                    return general;
                }
                continue;
            }
            final SpellAbility counter = counterCombo(ai, o, all);
            if (counter != null) {
                return counter;
            }
            final boolean servantHere = OswaldPilot.mine(o, "Painter's Servant") != null;
            for (final String piece : COMBO_PIECES) {
                final Card target = OswaldPilot.mine(o, piece);
                if (target == null || "Isochron Scepter".equals(piece) && target.getImprintedCards().isEmpty()) {
                    continue;
                }
                for (final SpellAbility sa : all) {
                    if (sa == null || sa.getHostCard() == null || !sa.usesTargeting() || sa.getSubAbility() != null && sa.getApi() == forge.game.ability.ApiType.Charm
                            || !removes(sa, target) || needsMoreTargets(sa)) {
                        continue;
                    }
                    if ("Oswald Fiddlebender".equals(piece) && burnForTheFace(sa) && !oswaldCanSearch(o, target)) {
                        continue; // burn stops the kill too, but an Oswald with nothing to sacrifice is no kill yet
                    }
                    // a play that fails is not tried for ever
                    if (TURBO_TRIES.merge(ai.getGame().getId() + ":" + ai.getGame().getPhaseHandler().getTurn() + ":"
                            + ai.getGame().getPhaseHandler().getPhase() + ":a" + sa.getHostCard().getId(), 1, Integer::sum) > 2) {
                        continue;
                    }
                    sa.resetTargets();
                    if (sa.canTarget(target) && sa.getTargets().add(target) && OswaldPilot.playable(ai, sa)) {
                        if (System.getProperty("oswald.log") != null) {
                            System.out.println("[Meta] T" + ai.getGame().getPhaseHandler().getTurn() + " " + sa.getHostCard().getName() + " removes the combo piece " + piece);
                        }
                        return sa;
                    }
                    sa.resetTargets();
                }
            }
        }
        return null;
    }

    /**
     * The same answer against any deck, from the catalogue instead of from names: a permanent of the opponent that
     * closes a known combo is removed when its other half is the commander, has been seen or is usual in that deck.
     * The piece whose other half is already on the table goes first. (-Doswald.tags=true)
     */
    static SpellAbility answerAnyCombo(final Player ai, final Player o, final List<SpellAbility> all) {
        final List<Card> pieces = new java.util.ArrayList<>();
        for (final Card c : o.getCardsIn(ZoneType.Battlefield)) {
            if (c.isToken() || OppRead.partners(c.getName()).isEmpty()) {
                continue;
            }
            boolean together = false;
            for (final String other : OppRead.partners(c.getName())) {
                together |= OswaldPilot.mine(o, other) != null;
            }
            if (together) {
                pieces.add(0, c);
            } else if (!OppRead.expectedPartners(o, c.getName()).isEmpty()) {
                pieces.add(c);
            }
        }
        for (final Card target : pieces) {
            for (final SpellAbility sa : all) {
                if (sa == null || sa.getHostCard() == null || !sa.usesTargeting()
                        || sa.getSubAbility() != null && sa.getApi() == forge.game.ability.ApiType.Charm
                        || !removes(sa, target) || needsMoreTargets(sa)) {
                    continue;
                }
                if (TURBO_TRIES.merge(ai.getGame().getId() + ":" + ai.getGame().getPhaseHandler().getTurn() + ":"
                        + ai.getGame().getPhaseHandler().getPhase() + ":g" + sa.getHostCard().getId(), 1, Integer::sum) > 2) {
                    continue;
                }
                sa.resetTargets();
                if (sa.canTarget(target) && sa.getTargets().add(target) && OswaldPilot.playable(ai, sa)) {
                    if (System.getProperty("oswald.log") != null && !ai.getGame().isSimulationCopy()) {
                        System.out.println("[Meta] T" + ai.getGame().getPhaseHandler().getTurn() + " " + sa.getHostCard().getName()
                                + " removes the combo piece " + target.getName() + " (read from the catalogue)");
                    }
                    return sa;
                }
                sa.resetTargets();
            }
        }
        return null;
    }

    private static boolean instantRemoval(final SpellAbility sa) {
        final Card h = sa.getHostCard();
        if (!sa.isSpell() || !h.isInZone(ZoneType.Hand) || !(h.isInstant() || h.hasKeyword(forge.game.keyword.Keyword.FLASH))
                || !sa.usesTargeting() || needsMoreTargets(sa)) {
            return false;
        }
        final forge.game.ability.ApiType api = sa.getApi();
        return api == forge.game.ability.ApiType.Destroy || api == forge.game.ability.ApiType.ChangeZone
                && "Battlefield".equals(sa.getParamOrDefault("Origin", "")) && !"Battlefield".equals(sa.getParamOrDefault("Destination", ""));
    }

    /**
     * Against the Oswald deck the last instant removal in hand is not spent on a Thraben Inspector: with no piece of
     * the kill on the table it waits for Oswald, the Servant or the Grindstone. A second one in hand is free to go.
     */
    static boolean heldForTheCombo(final Player ai, final SpellAbility sa) {
        if (!instantRemoval(sa)) {
            return false;
        }
        Player oswald = null;
        for (final Player o : ai.getOpponents()) {
            oswald = OswaldPilot.active(o) ? o : oswald;
        }
        if (oswald == null) {
            return false;
        }
        for (final String piece : COMBO_PIECES) {
            final Card c = OswaldPilot.mine(oswald, piece);
            if (c != null && !("Isochron Scepter".equals(piece) && c.getImprintedCards().isEmpty())) {
                return false; // something to answer is there: answerCombo aims the removal
            }
        }
        int power = 0;
        for (final Card c : oswald.getCreaturesInPlay()) {
            power += c.getNetPower();
        }
        if (power >= ai.getLife() / 2) {
            return false; // the creatures themselves have become the problem
        }
        int removal = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            final SpellAbility first = c.getFirstSpellAbility();
            removal += first != null && instantRemoval(first) ? 1 : 0;
        }
        return removal <= 1;
    }

    /** What a counterspell is kept for against the Oswald deck: the commander, the pieces of the kill and of the lock. */
    private static final List<String> COUNTER_THESE = java.util.Arrays.asList("Oswald Fiddlebender", "Painter's Servant",
            "Grindstone", "Isochron Scepter", "Ensnaring Bridge");

    /** A counterspell on the commander or on a piece of the combo of the Oswald deck, when one is on the stack. */
    static SpellAbility counterCombo(final Player ai, final Player oswald, final List<SpellAbility> all) {
        final forge.game.spellability.SpellAbilityStackInstance top = ai.getGame().getStack().peek();
        if (top == null || top.getActivatingPlayer() != oswald || top.getSourceCard() == null) {
            return null;
        }
        final String source = top.getSourceCard().getName();
        // Stifle and the like: Oswald's search (the sacrificed artifact is lost) and the Grindstone of the kill
        final boolean ability = !top.isSpell() && top.getSpellAbility() != null && top.getSpellAbility().isActivatedAbility()
                && ("Oswald Fiddlebender".equals(source)
                        || "Grindstone".equals(source) && OswaldPilot.mine(oswald, "Painter's Servant") != null);
        if (!ability && (!top.isSpell() || !COUNTER_THESE.contains(source) && CardSheet.gravity(true, source) < CardSheet.HEAVY)) {
            return null;
        }
        final SpellAbility topSa = top.getSpellAbility();
        for (final SpellAbility sa : all) {
            if (sa == null || sa.getHostCard() == null || sa.getApi() != forge.game.ability.ApiType.Counter || !sa.usesTargeting()) {
                continue;
            }
            if (TURBO_TRIES.merge(ai.getGame().getId() + ":" + ai.getGame().getPhaseHandler().getTurn() + ":c"
                    + sa.getHostCard().getId() + ":" + top.getId(), 1, Integer::sum) > 2) {
                continue;
            }
            sa.resetTargets();
            if (sa.canTargetSpellAbility(topSa) && sa.getTargets().add(topSa) && OswaldPilot.playable(ai, sa)) {
                if (System.getProperty("oswald.log") != null && !ai.getGame().isSimulationCopy()) {
                    System.out.println("[Meta] T" + ai.getGame().getPhaseHandler().getTurn() + " " + sa.getHostCard().getName()
                            + " counters " + top.getSourceCard().getName());
                }
                return sa;
            }
            sa.resetTargets();
        }
        return null;
    }

    /** The mana of the cheapest counterspell in hand (at most three mana), or 0 without one. */
    static int counterMana(final Player ai) {
        int best = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            final SpellAbility first = c.getFirstSpellAbility();
            if (first != null && first.getApi() == forge.game.ability.ApiType.Counter && c.getCMC() >= 1 && c.getCMC() <= 3
                    && (best == 0 || c.getCMC() < best)) {
                best = c.getCMC();
            }
        }
        return best;
    }

    /**
     * Against the Oswald deck a player with a counterspell in hand plays slowly: from the turn Oswald can come down, a
     * spell at sorcery speed that would leave less mana than the counterspell costs waits.
     */
    static boolean keepsCounterMana(final Player ai, final SpellAbility sa) {
        if (!V1 && LoopRunner.tideActive(ai)) {
            return false; // the turn of High Tide spends everything
        }
        final Card h = sa.getHostCard();
        if (!V1 && (OKO.equals(h.getName()) || TREACHERY.equals(h.getName()) || "Gitaxian Probe".equals(h.getName()))) {
            return false; // Oko answers a combo piece every turn, Treachery untaps its own lands, the Probe is free
        }
        if (!sa.isSpell() || h.isLand() || (h.isInstant() || h.hasKeyword(forge.game.keyword.Keyword.FLASH)) && !drawsAtInstantSpeed(sa)
                || sa.getApi() == forge.game.ability.ApiType.Counter) {
            return false;
        }
        final Game game = ai.getGame();
        // the instants that draw wait for the opponent's end step from the start: the mana stays up for the counterspell
        if (game.getPhaseHandler().getTurn() < (drawsAtInstantSpeed(sa) ? 3 : 5) || !game.getPhaseHandler().isPlayerTurn(ai)) {
            return false;
        }
        boolean oswald = false;
        for (final Player o : ai.getOpponents()) {
            oswald |= OswaldPilot.active(o);
        }
        // the commander is the plan of the deck, and a deck that wins with its own engine does not sit on its mana:
        // Uro held his commander 637 times in 100 games, Emry 131 times
        if (!V1 && ai.getCommanders().contains(h) || proactive(ai)) {
            return false;
        }
        final int counter = oswald ? counterMana(ai) : 0;
        return counter > 0 && ComputerUtilMana.getAvailableManaEstimate(ai) - h.getCMC() < counter;
    }

    /** An instant that only draws or digs for its controller: Brainstorm, Opt, Consider, Impulse, Thought Scour. */
    static boolean drawsAtInstantSpeed(final SpellAbility sa) {
        final Card h = sa == null ? null : sa.getHostCard();
        if (h == null || !sa.isSpell() || !h.isInstant() || sa.usesTargeting()) {
            return false;
        }
        final forge.game.ability.ApiType api = sa.getApi();
        return api == forge.game.ability.ApiType.Draw || api == forge.game.ability.ApiType.Dig
                || api == forge.game.ability.ApiType.Scry
                || api == forge.game.ability.ApiType.ChangeZone && "Library".equals(sa.getParam("Origin"))
                        && "Hand".equals(sa.getParam("Destination"));
    }

    /** The opponent's end step: the mana kept up and not needed goes into the instants that draw. */
    static SpellAbility endStepDraw(final Player ai, final List<SpellAbility> all) {
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (ph.isPlayerTurn(ai) || !ph.is(PhaseType.END_OF_TURN) || !ai.getGame().getStack().isEmpty() || of(ai) == null) {
            return null;
        }
        for (final SpellAbility sa : all) {
            if (!drawsAtInstantSpeed(sa) || !sa.getHostCard().isInZone(ZoneType.Hand)) {
                continue;
            }
            sa.setActivatingPlayer(ai);
            if (forge.ai.ComputerUtil.pactCost(sa) != null && (V1 || forge.ai.ComputerUtil.cannotPayPact(ai, sa)
                    || ai.getLandsInPlay().size() < 5)) {
                continue; // Summoner's Pact with three lands lost the game at the next upkeep, 4 times in 25; the
                // mana of Tinder Wall, Lotus Bloom or a depleted land is not there at the upkeep: five real lands
            }
            if (ComputerUtilMana.canPayManaCost(sa, ai, 0, false) && sa.canPlay()) {
                log(ai, sa.getHostCard().getName() + " at the opponent's end step");
                return sa;
            }
        }
        return null;
    }

    private static final List<String> PROACTIVE = java.util.Arrays.asList("Emry, Lurker of the Loch", "Cloud, Midgar Mercenary",
            "Terra, Magical Adept", "Slimefoot and Squee", "Tifa Lockhart", "Nissa, Resurgent Animist", "Azusa, Lost but Seeking",
            "Grist, the Hunger Tide", "Ureni, the Song Unending");

    /** {@code -Dmeta.v1}: the metagame pilots as they were in the rounds up to m73, to compare lists on equal terms. */
    static final boolean V1 = System.getProperty("meta.v1") != null;

    /** A deck that wins by building its own table: it taps out for it. */
    static boolean proactive(final Player ai) {
        if (V1) {
            return false;
        }
        for (final Card c : ai.getCommanders()) {
            if (PROACTIVE.contains(c.getName())) {
                return true;
            }
        }
        return false;
    }

    /**
     * The second main phase of a deck that is not a control deck: the mana left goes into the most expensive permanent
     * the hand can cast. In the games read the search left creatures in hand for many turns with the lands untapped
     * (one turn in four without a spell).
     */
    static SpellAbility develop(final Player ai, final List<SpellAbility> all) {
        final Deck deck = of(ai);
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (V1 || deck == null || deck.archetype == DeckPlan.Archetype.CONTROL || !ph.is(PhaseType.MAIN2) || !ph.isPlayerTurn(ai)
                || lierDeck(ai)) {
            return null;
        }
        SpellAbility best = null;
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isSpell() || !h.isInZone(ZoneType.Hand) || !h.isPermanent() || h.isLand() || h.isAura()
                    || sa.usesTargeting() || NAMERS.contains(h.getName()) || sa.costHasManaX()
                    || best != null && h.getCMC() <= best.getHostCard().getCMC()) {
                continue;
            }
            sa.setActivatingPlayer(ai);
            if (!ComputerUtilMana.canPayManaCost(sa, ai, 0, false) || !sa.canPlay() || vetoed(ai, sa)) {
                continue;
            }
            best = sa;
        }
        if (best == null || !once(ai, "develop" + best.getHostCard().getId())) {
            return null;
        }
        log(ai, best.getHostCard().getName() + " comes down: the mana of the turn is not left unused");
        return best;
    }

    private static final List<String> NAMERS = java.util.Arrays.asList("Pithing Needle", "Disruptor Flute", "Sorcerous Spyglass");

    /** The card a Needle or a Flute of a metagame deck names: the piece the opponent's plan activates. */
    public static String cardName(final Player ai, final SpellAbility sa) {
        if (V1 || ai == null || sa == null || sa.getHostCard() == null || !enabled || OswaldPilot.active(ai)
                || !NAMERS.contains(sa.getHostCard().getName())) {
            return null;
        }
        final java.util.Set<String> taken = new java.util.HashSet<>();
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            if (!c.equals(sa.getHostCard()) && c.getNamedCard() != null) {
                taken.add(c.getNamedCard());
            }
        }
        for (final Player o : ai.getOpponents()) {
            if (OswaldPilot.active(o)) {
                for (final String n : new String[] {OswaldPilot.GRINDSTONE, OswaldPilot.OSWALD, "Isochron Scepter"}) {
                    if (!taken.contains(n)) {
                        log(ai, sa.getHostCard().getName() + " names " + n);
                        return n;
                    }
                }
            }
            for (final Card c : o.getCommanders()) {
                boolean activated = false;
                for (final SpellAbility a : c.getSpellAbilities()) {
                    activated |= a.isActivatedAbility() && !a.isManaAbility();
                }
                if (activated && !taken.contains(c.getName())) {
                    log(ai, sa.getHostCard().getName() + " names " + c.getName());
                    return c.getName();
                }
            }
        }
        return null;
    }

    /** A Needle or a Flute in hand comes down as soon as it has something to name. */
    static SpellAbility namer(final Player ai, final List<SpellAbility> all) {
        boolean target = false;
        if (V1) {
            return null;
        }
        for (final Player o : ai.getOpponents()) {
            target |= OswaldPilot.active(o);
            for (final Card c : o.getCommanders()) {
                for (final SpellAbility a : c.getSpellAbilities()) {
                    target |= a.isActivatedAbility() && !a.isManaAbility();
                }
            }
        }
        if (!target) {
            return null;
        }
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isSpell() || !h.isInZone(ZoneType.Hand) || !NAMERS.contains(h.getName())) {
                continue;
            }
            sa.setActivatingPlayer(ai);
            if (ComputerUtilMana.canPayManaCost(sa, ai, 0, false) && sa.canPlay()) {
                log(ai, h.getName() + " comes down to shut their engine");
                return sa;
            }
        }
        return null;
    }

    /**
     * After the blocks of its own attack: a pump spell goes on the biggest attacker that was not blocked. The default AI
     * left Embiggen and Berserk in Tifa's hand for 350 turns and cast them 3 times.
     */
    static SpellAbility pumpUnblocked(final Player ai, final List<SpellAbility> all) {
        final Game game = ai.getGame();
        final PhaseHandler ph = game.getPhaseHandler();
        final forge.game.combat.Combat combat = game.getCombat();
        if (V1 || !ph.isPlayerTurn(ai) || !ph.is(PhaseType.COMBAT_DECLARE_BLOCKERS) || combat == null || !game.getStack().isEmpty()) {
            return null;
        }
        Card best = null;
        for (final Card a : combat.getAttackers()) {
            if (a.getController() == ai && !combat.isBlocked(a) && (best == null || a.getNetPower() > best.getNetPower())) {
                best = a;
            }
        }
        if (best == null) {
            return null;
        }
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isSpell() || !h.isInZone(ZoneType.Hand) || !h.isInstant() || !sa.usesTargeting()
                    || sa.getApi() != forge.game.ability.ApiType.Pump || !sa.hasParam("NumAtt")
                    || sa.getParam("NumAtt").startsWith("-")) {
                continue;
            }
            sa.setActivatingPlayer(ai);
            sa.resetTargets();
            if (sa.canTarget(best) && sa.getTargets().add(best) && ComputerUtilMana.canPayManaCost(sa, ai, 0, false) && sa.canPlay()) {
                log(ai, h.getName() + " on " + best.getName() + ": not blocked");
                return sa;
            }
            sa.resetTargets();
        }
        return null;
    }

    private static final List<String> CHANNEL_ANSWERS = java.util.Arrays.asList("Boseiju, Who Endures", "Otawara, Soaring City");

    /**
     * Against Oswald, Boseiju and Otawara are answers that no counterspell stops (destroy the Grindstone, bounce the
     * Servant): they stay in hand for their channel ability once three lands are in play or another land can be played.
     * The default AI played them as lands: 2 channels in 950 games.
     */
    public static boolean keepsChannelLand(final Player ai, final Card land, final boolean otherLandToPlay) {
        if (V1 || !enabled || ai == null || land == null || !CHANNEL_ANSWERS.contains(land.getName()) || OswaldPilot.active(ai)) {
            return false;
        }
        boolean oswald = false;
        for (final Player o : ai.getOpponents()) {
            oswald |= OswaldPilot.active(o);
        }
        if (!oswald) {
            return false;
        }
        int lands = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            lands += c.isLand() ? 1 : 0;
        }
        return otherLandToPlay || lands >= 3;
    }

    /**
     * Against Oswald, Oko comes down as soon as he can be paid for: every turn he turns a piece of the combo (the
     * Grindstone, the Servant, the Scepter, Oswald himself) into a 3/3 Elk without abilities. The Probe is a free card.
     */
    static SpellAbility okoNow(final Player ai, final List<SpellAbility> all) {
        if (V1) {
            return null;
        }
        boolean oswald = false;
        for (final Player o : ai.getOpponents()) {
            oswald |= OswaldPilot.active(o);
        }
        if (!oswald) {
            return null;
        }
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isSpell() || !h.isInZone(ZoneType.Hand)) {
                continue;
            }
            if (OKO.equals(h.getName()) && inPlay(ai, OKO) == null) {
                sa.setActivatingPlayer(ai);
                if (ComputerUtilMana.canPayManaCost(sa, ai, 0, false) && sa.canPlay() && once(ai, OKO)) {
                    log(ai, "Oko comes down: an Elk a turn out of the pieces of the combo");
                    return sa;
                }
            }
            if ("Gitaxian Probe".equals(h.getName()) && sa.usesTargeting()) {
                sa.setActivatingPlayer(ai);
                sa.resetTargets();
                final Player opp = ai.getOpponents().get(0);
                if (sa.canTarget(opp) && sa.getTargets().add(opp) && ComputerUtilMana.canPayManaCost(sa, ai, 0, false)
                        && sa.canPlay() && ComputerUtilMana.getAvailableManaEstimate(ai) - 1 >= counterMana(ai)
                        && once(ai, "probe")) {
                    return sa;
                }
                sa.resetTargets();
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------ answers the decks own
    private static final List<String> SAC_HATE = java.util.Arrays.asList("Insidious Fungus", "Cankerbloom");
    private static final List<String> HATE_TO_FIND = java.util.Arrays.asList("Boseiju, Who Endures", "Otawara, Soaring City",
            "Blast Zone", "Haywire Mite", "Insidious Fungus", "Cankerbloom", "Disruptor Flute", "Pithing Needle");
    private static final Map<Game, java.lang.ref.WeakReference<Card>> SAC_HATE_ON = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static Player oswaldOpponent(final Player ai) {
        for (final Player o : ai.getOpponents()) {
            if (OswaldPilot.active(o)) {
                return o;
            }
        }
        return null;
    }

    /** The artifact of the combo to destroy first: the Grindstone, the Servant, a loaded Scepter, the Bridge. */
    private static Card comboArtifact(final Player oswald) {
        for (final String n : new String[] {"Grindstone", "Painter's Servant", "Isochron Scepter", "Helm of Obedience", "Ensnaring Bridge"}) {
            final Card c = OswaldPilot.mine(oswald, n);
            if (c != null && !("Isochron Scepter".equals(n) && c.getImprintedCards().isEmpty())) {
                return c;
            }
        }
        return null;
    }

    /** An instant that makes a creature untouchable for the turn: hexproof, shroud, protection, "can't be the target". */
    private static boolean givesHexproof(final SpellAbility spell) {
        for (SpellAbility sa = spell; sa != null; sa = sa.getSubAbility()) {
            final String kw = sa.getParamOrDefault("KW", "");
            if (sa.getApi() == forge.game.ability.ApiType.Pump && (kw.contains("Hexproof") || kw.contains("Shroud")
                    || kw.contains("Protection from each color"))) {
                return true;
            }
            if (sa.getApi() == forge.game.ability.ApiType.Effect && sa.getParamOrDefault("StaticAbilities", "").contains("CantTarget")) {
                return true;
            }
        }
        return false;
    }

    /**
     * A removal spell, an exiling trigger or a hostile Aura of the opponent aimed at the commander: the hexproof instant
     * in hand answers it. Tifa was exiled or destroyed 40 times in 50 games with Royal Treatment, Hapatra's Mark and
     * Tamiyo's Safekeeping in hand for 35-46 turns each (cast once or twice).
     */
    static SpellAbility shield(final Player ai, final List<SpellAbility> all) {
        if (V1 || OswaldPilot.active(ai) || ai.getGame().getStack().isEmpty()) {
            return null;
        }
        final SpellAbility top = ai.getGame().getStack().peekAbility();
        if (top == null || top.getActivatingPlayer() == null || !top.getActivatingPlayer().isOpponentOf(ai) || !top.usesTargeting()) {
            return null;
        }
        final forge.game.ability.ApiType api = top.getApi();
        if (api != forge.game.ability.ApiType.Destroy && api != forge.game.ability.ApiType.ChangeZone && api != forge.game.ability.ApiType.Attach
                && api != forge.game.ability.ApiType.DealDamage && api != forge.game.ability.ApiType.GainControl
                && api != forge.game.ability.ApiType.Animate && api != forge.game.ability.ApiType.Sacrifice) {
            return null;
        }
        Card mine = null;
        for (final Card t : top.getTargets().getTargetCards()) {
            if (t.getController() == ai && t.isCreature() && t.isInPlay() && ai.getCommanders().contains(t)) {
                mine = t;
            }
        }
        if (mine == null) {
            return null;
        }
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isSpell() || !h.isInZone(ZoneType.Hand) || !h.isInstant() || !sa.usesTargeting() || !givesHexproof(sa)) {
                continue;
            }
            sa.setActivatingPlayer(ai);
            sa.resetTargets();
            if (sa.costHasManaX()) {
                sa.setXManaCostPaid(0);
            }
            if (sa.canTarget(mine) && sa.getTargets().add(mine) && OswaldPilot.playable(ai, sa)
                    && TURBO_TRIES.merge(ai.getGame().getId() + ":" + ai.getGame().getPhaseHandler().getTurn() + ":s" + h.getId() + ":" + top.getId(),
                            1, Integer::sum) <= 1) {
                log(ai, h.getName() + " protects " + mine.getName() + " from " + top.getHostCard().getName());
                return sa;
            }
            sa.resetTargets();
        }
        return null;
    }

    /**
     * Tifa against Oswald (some fifteen removal spells and exiling artifacts): with her in play and a hexproof instant
     * in hand, a permanent that would leave less mana than the instant costs waits. Of 45 removals aimed at her in 50
     * games 8 were answered: the others found her controller tapped out.
     */
    static boolean keepsShieldMana(final Player ai, final SpellAbility sa) {
        final Card h = sa.getHostCard();
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (V1 || !commands(ai, TIFA) || inPlay(ai, TIFA) == null || oswaldOpponent(ai) == null || !sa.isSpell()
                || !h.isInZone(ZoneType.Hand) || h.isInstant() || h.isLand() || !ph.isPlayerTurn(ai)) {
            return false;
        }
        int shield = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            final SpellAbility first = c.getFirstSpellAbility();
            if (c.isInstant() && first != null && first.usesTargeting() && givesHexproof(first) && c.getCMC() <= 2
                    && (shield == 0 || c.getCMC() < shield)) {
                shield = Math.max(1, c.getCMC());
            }
        }
        return shield > 0 && ComputerUtilMana.getAvailableManaEstimate(ai) - h.getCMC() < shield;
    }

    /** A meta deck that owns both the Grindstone and Painter's Servant (Emry): the same kill Oswald has. */
    static boolean ownsKill(final Player ai) {
        boolean grind = false;
        boolean servant = false;
        for (final Card c : ai.getCardsIn(java.util.Arrays.asList(ZoneType.Library, ZoneType.Hand, ZoneType.Battlefield, ZoneType.Graveyard))) {
            grind |= OswaldPilot.GRINDSTONE.equals(c.getName());
            servant |= OswaldPilot.SERVANT.equals(c.getName());
        }
        return grind && servant;
    }

    /**
     * Emry's deck has the Grindstone and Painter's Servant too and the default AI never put them together (the
     * Grindstone was activated 18 times in 25 games for two cards each): with both on the table the Grindstone mills
     * the opponent out; in the own main phase the piece in hand comes down first.
     */
    static SpellAbility ownKill(final Player ai, final List<SpellAbility> all) {
        if (V1 || !ownsKill(ai)) {
            return null;
        }
        final Card grind = inPlay(ai, OswaldPilot.GRINDSTONE);
        final Card servant = inPlay(ai, OswaldPilot.SERVANT);
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        final String key = ai.getGame().getId() + ":" + ph.getTurn() + ":" + ph.getPhase() + ":k";
        if (grind != null && servant != null && !grind.isTapped()) {
            for (final SpellAbility sa : all) {
                if (sa != null && sa.getHostCard() == grind && sa.isAbility() && !sa.isManaAbility() && OswaldPilot.targetOpponent(ai, sa)
                        && OswaldPilot.playable(ai, sa) && TURBO_TRIES.merge(key + grind.getId(), 1, Integer::sum) <= 2) {
                    log(ai, "KILL: its own Grindstone with Painter's Servant");
                    return sa;
                }
            }
        }
        if (!ph.isPlayerTurn(ai) || !(ph.is(PhaseType.MAIN1) || ph.is(PhaseType.MAIN2)) || !ai.getGame().getStack().isEmpty()) {
            return null;
        }
        for (final String piece : grind == null ? new String[] {OswaldPilot.GRINDSTONE, OswaldPilot.SERVANT}
                : new String[] {OswaldPilot.SERVANT}) {
            if (inPlay(ai, piece) != null) {
                continue;
            }
            for (final SpellAbility sa : all) {
                final Card h = sa == null ? null : sa.getHostCard();
                if (h != null && sa.isSpell() && piece.equals(h.getName()) && h.isInZone(ZoneType.Hand) && OswaldPilot.playable(ai, sa)
                        && TURBO_TRIES.merge(key + h.getId(), 1, Integer::sum) <= 2) {
                    log(ai, piece + " comes down: a piece of its own kill");
                    return sa;
                }
            }
        }
        return null;
    }

    /** A tutor of a deck with its own Grindstone kill finds the piece it does not have yet. */
    private static Card killPick(final Player ai, final SpellAbility sa, final Iterable<Card> options) {
        final String dest = sa.getParamOrDefault("Destination", "");
        if (V1 || !("Hand".equals(dest) || "Battlefield".equals(dest)) || !ownsKill(ai)) {
            return null;
        }
        final boolean grind = inPlay(ai, OswaldPilot.GRINDSTONE) != null || holds(ai, OswaldPilot.GRINDSTONE);
        final boolean servant = inPlay(ai, OswaldPilot.SERVANT) != null || holds(ai, OswaldPilot.SERVANT);
        for (final String piece : new String[] {grind ? null : OswaldPilot.GRINDSTONE, servant ? null : OswaldPilot.SERVANT}) {
            for (final Card c : options) {
                if (piece != null && piece.equals(c.getName()) && c.getOwner() == ai) {
                    log(ai, sa.getHostCard().getName() + " finds " + piece + " for its own kill");
                    return c;
                }
            }
        }
        return null;
    }

    private static final Map<Game, java.lang.ref.WeakReference<Card>> ETB_ON = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** The "when this enters, exile or destroy target ..." ability of a permanent, or null. */
    static SpellAbility etbRemoval(final Card c, final Player ai) {
        for (final forge.game.trigger.Trigger t : c.getTriggers()) {
            if (t.getMode() != forge.game.trigger.TriggerType.ChangesZone || !"Battlefield".equals(t.getParamOrDefault("Destination", ""))
                    || !"Card.Self".equals(t.getParamOrDefault("ValidCard", ""))) {
                continue;
            }
            final SpellAbility sa = t.ensureAbility();
            if (sa == null || !sa.usesTargeting()) {
                continue;
            }
            final forge.game.ability.ApiType api = sa.getApi();
            if (api == forge.game.ability.ApiType.Destroy || api == forge.game.ability.ApiType.ChangeZone
                    && "Battlefield".equals(sa.getParamOrDefault("Origin", "")) && !"Battlefield".equals(sa.getParamOrDefault("Destination", ""))) {
                sa.setActivatingPlayer(ai);
                return sa;
            }
        }
        return null;
    }

    /** The pieces of Oswald's plan on the table, the most urgent first. */
    private static List<Card> piecesOnTable(final Player oswald) {
        final List<Card> out = new java.util.ArrayList<>();
        for (final String n : new String[] {"Grindstone", "Painter's Servant", "Isochron Scepter", "Helm of Obedience", "Ensnaring Bridge",
                "Oswald Fiddlebender"}) {
            final Card c = OswaldPilot.mine(oswald, n);
            if (c != null && !("Isochron Scepter".equals(n) && c.getImprintedCards().isEmpty())) {
                out.add(c);
            }
        }
        return out;
    }

    /**
     * Against Oswald, in the own main phase: the permanents that exile or destroy something as they enter (Skyclave
     * Apparition, Witch Enchanter, Portable Hole, Seam Rip, Static Prison...) are cast for a piece of his plan, and the
     * trigger takes that piece (hook in AiController.doTrigger); March of Otherworldly Light pays X for the piece;
     * Cathar Commando comes down to be sacrificed; Drannith Magistrate comes down while Oswald is in the command zone.
     * In 22 games Cloud held the Apparition for 40 turns and cast it 4 times, the Enchanter 19 turns and never.
     */
    static SpellAbility etbAnswer(final Player ai, final List<SpellAbility> all) {
        final Player oswald = V1 ? null : oswaldOpponent(ai);
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (oswald == null || !ai.getGame().getStack().isEmpty()) {
            return null;
        }
        final boolean myMain = ph.isPlayerTurn(ai) && (ph.is(PhaseType.MAIN1) || ph.is(PhaseType.MAIN2));
        final List<Card> pieces = piecesOnTable(oswald);
        final String key = ai.getGame().getId() + ":" + ph.getTurn() + ":" + ph.getPhase() + ":e";
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isSpell() || !h.isInZone(ZoneType.Hand)) {
                continue;
            }
            if ("March of Otherworldly Light".equals(h.getName())) {
                for (final Card piece : pieces) {
                    sa.resetTargets();
                    sa.setXManaCostPaid(piece.getCMC());
                    sa.setActivatingPlayer(ai);
                    if (sa.canTarget(piece) && sa.getTargets().add(piece) && OswaldPilot.playable(ai, sa)
                            && TURBO_TRIES.merge(key + h.getId(), 1, Integer::sum) <= 2) {
                        log(ai, "March of Otherworldly Light exiles " + piece.getName());
                        return sa;
                    }
                    sa.resetTargets();
                }
                continue;
            }
            if (!myMain || !h.isPermanent() || h.isLand()) {
                continue;
            }
            if ("Drannith Magistrate".equals(h.getName()) && oswald.getCardsIn(ZoneType.Command).stream().anyMatch(c -> oswald.getCommanders().contains(c))
                    && OswaldPilot.playable(ai, sa) && TURBO_TRIES.merge(key + h.getId(), 1, Integer::sum) <= 2) {
                log(ai, "Drannith Magistrate comes down: Oswald cannot be cast from the command zone");
                return sa;
            }
            if ("Cathar Commando".equals(h.getName()) && comboArtifact(oswald) != null && OswaldPilot.playable(ai, sa)
                    && TURBO_TRIES.merge(key + h.getId(), 1, Integer::sum) <= 2) {
                log(ai, "Cathar Commando comes down to destroy " + comboArtifact(oswald).getName());
                return sa;
            }
            final SpellAbility etb = pieces.isEmpty() ? null : etbRemoval(h, ai);
            if (etb == null) {
                continue;
            }
            for (final Card piece : pieces) {
                if (etb.canTarget(piece) && OswaldPilot.playable(ai, sa) && TURBO_TRIES.merge(key + h.getId(), 1, Integer::sum) <= 2) {
                    ETB_ON.put(ai.getGame(), new java.lang.ref.WeakReference<>(piece));
                    log(ai, h.getName() + " comes down for " + piece.getName());
                    return sa;
                }
            }
        }
        return null;
    }

    /** The enter trigger of a permanent cast by {@link #etbAnswer}: it takes the piece it was cast for. */
    public static Card etbTarget(final Player ai, final SpellAbility sa) {
        if (V1 || !enabled || ai == null || sa == null || !sa.isTrigger() || oswaldOpponent(ai) == null) {
            return null;
        }
        final java.lang.ref.WeakReference<Card> etbRef = ETB_ON.get(ai.getGame());
        final Card piece = etbRef == null ? null : etbRef.get();
        if (piece != null && piece.isInPlay() && sa.canTarget(piece)) {
            return piece;
        }
        for (final Card c : piecesOnTable(oswaldOpponent(ai))) {
            if (sa.canTarget(c)) {
                return c;
            }
        }
        return null;
    }

    /**
     * Blast Zone (the card is AI:RemoveDeck:All, the default AI never touched it) against Oswald: with as many counters as
     * the mana value of a combo artifact on the table it is sacrificed; with one counter and no Grindstone to hit, a second
     * counter goes on for the Servant (or the Scepter) in its own second main phase.
     */
    static SpellAbility blastZone(final Player ai, final List<SpellAbility> all) {
        final Player oswald = V1 ? null : oswaldOpponent(ai);
        final Card zone = oswald == null ? null : OswaldPilot.mine(ai, "Blast Zone");
        if (zone == null || zone.isTapped()) {
            return null;
        }
        final int n = zone.getCounters(forge.game.card.CounterEnumType.CHARGE);
        Card hit = null;
        boolean two = false;
        for (final String name : new String[] {"Grindstone", "Painter's Servant", "Isochron Scepter", "Helm of Obedience", "Ensnaring Bridge"}) {
            final Card c = OswaldPilot.mine(oswald, name);
            if (c == null || "Isochron Scepter".equals(name) && c.getImprintedCards().isEmpty()) {
                continue;
            }
            if (c.getCMC() == n && hit == null) {
                hit = c;
            }
            two |= c.getCMC() == 2;
        }
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        for (final SpellAbility sa : all) {
            if (sa == null || sa.getHostCard() != zone || !sa.isAbility()) {
                continue;
            }
            if (hit != null && sa.getApi() == forge.game.ability.ApiType.DestroyAll) {
                if (OswaldPilot.playable(ai, sa) && TURBO_TRIES.merge(ai.getGame().getId() + ":" + ph.getTurn() + ":" + ph.getPhase()
                        + ":z" + zone.getId(), 1, Integer::sum) <= 2) {
                    log(ai, "Blast Zone is sacrificed to destroy " + hit.getName());
                    return sa;
                }
            } else if (hit == null && n == 1 && two && sa.getApi() == forge.game.ability.ApiType.PutCounter
                    && ph.isPlayerTurn(ai) && ph.is(PhaseType.MAIN2) && ai.getGame().getStack().isEmpty()) {
                sa.setXManaCostPaid(1);
                if (OswaldPilot.playable(ai, sa) && TURBO_TRIES.merge(ai.getGame().getId() + ":" + ph.getTurn() + ":zc" + zone.getId(),
                        1, Integer::sum) <= 1) {
                    log(ai, "Blast Zone takes a second counter for the two-mana piece");
                    return sa;
                }
            }
        }
        return null;
    }

    /**
     * Insidious Fungus and Cankerbloom are sacrificed to destroy a piece of the combo. The default AI attacked with them
     * for one damage and never used the ability (0 times in 50 games).
     */
    static SpellAbility sacHate(final Player ai, final List<SpellAbility> all) {
        final Player oswald = V1 ? null : oswaldOpponent(ai);
        final Card target = oswald == null ? null : comboArtifact(oswald);
        if (target == null) {
            return null;
        }
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isAbility() || sa.getApi() != forge.game.ability.ApiType.Charm || !SAC_HATE.contains(h.getName())
                    || !h.isInZone(ZoneType.Battlefield)) {
                continue;
            }
            sa.setActivatingPlayer(ai);
            if (OswaldPilot.playable(ai, sa) && TURBO_TRIES.merge(ai.getGame().getId() + ":" + ai.getGame().getPhaseHandler().getTurn()
                    + ":h" + h.getId(), 1, Integer::sum) <= 2) {
                SAC_HATE_ON.put(ai.getGame(), new java.lang.ref.WeakReference<>(target));
                log(ai, h.getName() + " is sacrificed to destroy " + target.getName());
                return sa;
            }
        }
        return null;
    }

    /** The mode of the charm: destroy target artifact. */
    public static List<forge.game.spellability.AbilitySub> hateModes(final Player ai, final SpellAbility sa,
                                                                     final List<forge.game.spellability.AbilitySub> possible) {
        if (V1 || sa == null || sa.getHostCard() == null || possible == null || !SAC_HATE.contains(sa.getHostCard().getName())) {
            return null;
        }
        final java.lang.ref.WeakReference<Card> sacRef = SAC_HATE_ON.get(ai.getGame());
        final Card target = sacRef == null ? null : sacRef.get();
        if (target == null || !target.isInPlay()) {
            return null;
        }
        for (final forge.game.spellability.AbilitySub mode : possible) {
            if (mode.getApi() == forge.game.ability.ApiType.Destroy && mode.getParamOrDefault("ValidTgts", "").contains("Artifact")) {
                return new java.util.ArrayList<>(java.util.Collections.singletonList(mode));
            }
        }
        return null;
    }

    /** The target of the mode chosen above. */
    public static boolean hateTargets(final Player ai, final SpellAbility sa) {
        if (V1 || sa == null || sa.getHostCard() == null || !SAC_HATE.contains(sa.getHostCard().getName())) {
            return false;
        }
        final java.lang.ref.WeakReference<Card> sacRef = SAC_HATE_ON.get(ai.getGame());
        final Card target = sacRef == null ? null : sacRef.get();
        final SpellAbility d = sa.getSubAbility();
        if (target == null || !target.isInPlay() || d == null || d.getApi() != forge.game.ability.ApiType.Destroy) {
            return false;
        }
        d.resetTargets();
        return d.canTarget(target) && d.getTargets().add(target);
    }

    /**
     * A tutor against Oswald with an artifact of the combo on the table: the answer the deck owns comes
     * first (Boseiju or Otawara to the hand, the creatures that destroy an artifact, the Flute), unless one is in hand.
     */
    private static Card hatePick(final Player ai, final SpellAbility sa, final Iterable<Card> options) {
        final Player oswald = V1 ? null : oswaldOpponent(ai);
        if (oswald != null && inPlay(ai, OswaldPilot.AGENT) == null && !holds(ai, OswaldPilot.AGENT)) {
            // Opposition Agent turns every search of Oswald into a card for us: the first thing a tutor finds
            for (final Card c : options) {
                if (OswaldPilot.AGENT.equals(c.getName()) && c.getOwner() == ai) {
                    log(ai, sa.getHostCard().getName() + " finds Opposition Agent: Oswald's searches become ours");
                    return c;
                }
            }
        }
        if (oswald == null || comboArtifact(oswald) == null) {
            return null; // only with a piece to destroy on the table: before that the tutor finds the deck's own plan
        }
        for (final Card c : ai.getCardsIn(ZoneType.Hand, ZoneType.Battlefield)) {
            if (HATE_TO_FIND.contains(c.getName()) && !(c.isLand() && c.isInZone(ZoneType.Battlefield))) {
                return null;
            }
        }
        final boolean toHand = "Hand".equals(sa.getParamOrDefault("Destination", ""));
        for (final String name : HATE_TO_FIND) {
            for (final Card c : options) {
                if (name.equals(c.getName()) && c.getOwner() == ai && (!c.isLand() || toHand || "Blast Zone".equals(name))) {
                    log(ai, sa.getHostCard().getName() + " finds the answer " + name);
                    return c;
                }
            }
        }
        return null;
    }

    /**
     * Opposition Agent has flash: it comes down in answer to Oswald's search, at the end of his turn when he is ready to
     * search, or in the own second main phase.
     */
    static SpellAbility agentNow(final Player ai, final List<SpellAbility> all) {
        final Player oswald = V1 ? null : oswaldOpponent(ai);
        if (oswald == null || !holds(ai, OswaldPilot.AGENT)) {
            return null;
        }
        final Game game = ai.getGame();
        final PhaseHandler ph = game.getPhaseHandler();
        final Card him = OswaldPilot.mine(oswald, "Oswald Fiddlebender");
        boolean now = false;
        if (!game.getStack().isEmpty()) {
            final SpellAbility top = game.getStack().peekAbility();
            now = top != null && top.getActivatingPlayer() == oswald && top.getApi() == forge.game.ability.ApiType.ChangeZone
                    && "Library".equals(top.getParamOrDefault("Origin", ""));
        } else {
            now = him != null && (ph.isPlayerTurn(oswald) && ph.is(PhaseType.END_OF_TURN) || ph.isPlayerTurn(ai) && ph.is(PhaseType.MAIN2));
        }
        if (!now) {
            return null;
        }
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h != null && sa.isSpell() && OswaldPilot.AGENT.equals(h.getName()) && h.isInZone(ZoneType.Hand)) {
                sa.setActivatingPlayer(ai);
                if (OswaldPilot.playable(ai, sa) && once(ai, "agent" + ph.getPhase())) {
                    log(ai, "Opposition Agent comes down: Oswald's search is ours");
                    return sa;
                }
            }
        }
        return null;
    }

    static final String URO = "Uro, Titan of Nature's Wrath";

    /**
     * Uro sacrificed after his first cast stays in the graveyard: from there he escapes for four mana and five cards
     * and stays as a 6/6 that draws on every attack. Sent back to the command zone he was cast four times a game with
     * the tax, each time for one card, and never once stayed on the table.
     */
    public static boolean staysInGraveyard(final Player ai, final Card c) {
        return !V1 && enabled && ai != null && c != null && URO.equals(c.getName()) && c.isInZone(ZoneType.Graveyard)
                && !OswaldPilot.active(ai);
    }

    /** The escape as soon as the graveyard and the mana pay for it. */
    static SpellAbility uroEscape(final Player ai, final List<SpellAbility> all) {
        if (V1) {
            return null;
        }
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isSpell() || !sa.isEscape() || !URO.equals(h.getName()) || !h.isInZone(ZoneType.Graveyard)) {
                continue;
            }
            sa.setActivatingPlayer(ai);
            if (OswaldPilot.playable(ai, sa) && once(ai, "uro")) {
                log(ai, "Uro escapes from the graveyard: a 6/6 that stays");
                return sa;
            }
        }
        return null;
    }

    static final String BREACH = "Through the Breach";

    private static Card fattyInHand(final Player ai, final Iterable<Card> options) {
        Card best = null;
        for (final Card c : options) {
            if (c.isCreature() && c.getOwner() == ai && c.getCMC() >= 6 && c.getNetPower() >= 5
                    && (best == null || c.getNetPower() > best.getNetPower())) {
                best = c;
            }
        }
        return best;
    }

    /**
     * Through the Breach with a giant in hand: cast before the attack, the giant hits at once (Worldspine Wurm is 15 of
     * the 20 life). The default AI never casts it.
     */
    static SpellAbility breach(final Player ai, final List<SpellAbility> all) {
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (V1 || !ph.is(PhaseType.MAIN1) || fattyInHand(ai, ai.getCardsIn(ZoneType.Hand)) == null) {
            return null;
        }
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isSpell() || !BREACH.equals(h.getName()) || !h.isInZone(ZoneType.Hand)) {
                continue;
            }
            sa.setActivatingPlayer(ai);
            if (ComputerUtilMana.canPayManaCost(sa, ai, 0, false) && sa.canPlay() && once(ai, BREACH)) {
                log(ai, "Through the Breach: a giant attacks this turn");
                return sa;
            }
        }
        return null;
    }

    private static final List<String> FLASH_VALUE = java.util.Arrays.asList("Atraxa, Grand Unifier", "Ashen Rider",
            "Archon of Cruelty", "Worldspine Wurm", "Woodfall Primus", "Vaultborn Tyrant", "Agent of Treachery",
            "Etali, Primal Conqueror", "Angel of Indemnity", "Astral Dragon");

    private static Card flashCreature(final Player ai, final Iterable<Card> options) {
        for (final String name : FLASH_VALUE) {
            for (final Card c : options) {
                if (name.equals(c.getName()) && c.getOwner() == ai) {
                    return c;
                }
            }
        }
        for (final String name : FATTIES) {
            for (final Card c : options) {
                if (name.equals(c.getName()) && c.getOwner() == ai) {
                    return c;
                }
            }
        }
        return fattyInHand(ai, options);
    }

    /**
     * Flash (AI:RemoveDeck:All, held 29 turns and never cast by Terra) with a giant in hand: the giant enters, its
     * trigger resolves, and it goes to the graveyard for Animate Dead. Cast in the first main phase when a reanimation
     * spell in hand can follow with the mana left, or when the giant's enter trigger alone is worth the card.
     */
    static SpellAbility flash(final Player ai, final List<SpellAbility> all) {
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (V1 || !ph.isPlayerTurn(ai) || !ph.is(PhaseType.MAIN1) || !ai.getGame().getStack().isEmpty() || !holds(ai, "Flash")) {
            return null;
        }
        final Card giant = flashCreature(ai, ai.getCardsIn(ZoneType.Hand));
        if (giant == null) {
            return null;
        }
        final int mana = ComputerUtilMana.getAvailableManaEstimate(ai);
        boolean follow = FLASH_VALUE.contains(giant.getName());
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            follow |= REANIMATION.contains(c.getName()) && mana >= 2 + c.getCMC();
        }
        if (!follow) {
            return null;
        }
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isSpell() || !"Flash".equals(h.getName()) || !h.isInZone(ZoneType.Hand)) {
                continue;
            }
            sa.setActivatingPlayer(ai);
            if (ComputerUtilMana.canPayManaCost(sa, ai, 0, false) && sa.canPlay() && once(ai, "Flash")) {
                log(ai, "Flash puts " + giant.getName() + " in play: its trigger now, the graveyard next");
                return sa;
            }
        }
        return null;
    }

    static final String TIFA = "Tifa Lockhart";

    /** Tifa in play, able to attack this turn, with a land drop still to make: the turn of the doubled punch. */
    private static Card tifaReady(final Player ai) {
        final Game game = ai.getGame();
        final PhaseHandler ph = game.getPhaseHandler();
        if (V1 || !enabled || !ph.isPlayerTurn(ai) || !ph.is(PhaseType.MAIN1) || !game.getStack().isEmpty()
                || ai.getLandsPlayedThisTurn() >= ai.getMaxLandPlays() || !hasLandInHand(ai)) {
            return null;
        }
        final Card tifa = inPlay(ai, TIFA);
        if (tifa == null || tifa.isTapped() || tifa.isSick() || !forge.game.combat.CombatUtil.canAttack(tifa)) {
            return null;
        }
        return tifa;
    }

    /**
     * Tifa's power doubles when a land enters, so the pump spells go on her first and the land comes after them. The
     * default AI played the land first and kept Embiggen and Berserk in hand.
     */
    static SpellAbility tifaPump(final Player ai, final Iterable<SpellAbility> all) {
        final Card tifa = tifaReady(ai);
        if (tifa == null) {
            return null;
        }
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isSpell() || !h.isInZone(ZoneType.Hand) || !sa.usesTargeting()
                    || sa.getApi() != forge.game.ability.ApiType.Pump || !sa.hasParam("NumAtt")
                    || sa.getParam("NumAtt").startsWith("-") || h.isAura()) {
                continue;
            }
            sa.setActivatingPlayer(ai);
            sa.resetTargets();
            if (sa.canTarget(tifa) && sa.getTargets().add(tifa) && ComputerUtilMana.canPayManaCost(sa, ai, 0, false) && sa.canPlay()) {
                return sa;
            }
            sa.resetTargets();
        }
        return null;
    }

    /** The land waits in the first main phase while a pump spell can still go on Tifa. */
    public static boolean holdsLand(final Player ai) {
        if (ai == null || OswaldPilot.active(ai) || tifaReady(ai) == null) {
            return false;
        }
        final java.util.ArrayList<SpellAbility> spells = new java.util.ArrayList<>();
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            for (final SpellAbility sa : c.getSpellAbilities()) {
                spells.add(sa);
            }
        }
        final SpellAbility pump = tifaPump(ai, spells);
        if (pump != null) {
            pump.resetTargets();
            return true;
        }
        return false;
    }

    public static SpellAbility sureCast(final Player ai, final List<SpellAbility> all) {
        if (ai == null || all == null || all.isEmpty() || OswaldPilot.active(ai)) {
            return null;
        }
        think(ai);
        final SpellAbility answer = answerCombo(ai, all);
        if (answer != null) {
            return answer;
        }
        final SpellAbility shield = shield(ai, all);
        if (shield != null) {
            return shield;
        }
        final SpellAbility kill = ownKill(ai, all);
        if (kill != null) {
            return kill;
        }
        final SpellAbility sacHate = sacHate(ai, all);
        if (sacHate != null) {
            return sacHate;
        }
        final SpellAbility zone = blastZone(ai, all);
        if (zone != null) {
            return zone;
        }
        final SpellAbility etb = etbAnswer(ai, all);
        if (etb != null) {
            return etb;
        }
        final SpellAbility agent = agentNow(ai, all);
        if (agent != null) {
            return agent;
        }
        final SpellAbility guide = guideFirst(ai, all);
        if (guide != null) {
            return guide;
        }
        if (of(ai) != null) {
            final SpellAbility pump = pumpUnblocked(ai, all);
            if (pump != null) {
                return pump;
            }
        }
        final SpellAbility draw = endStepDraw(ai, all);
        if (draw != null) {
            return draw;
        }
        final Deck deck = of(ai);
        final Game game = ai.getGame();
        final PhaseHandler ph = game.getPhaseHandler();
        if (deck == null || !game.getStack().isEmpty() || !ph.isPlayerTurn(ai) || !(ph.is(PhaseType.MAIN1) || ph.is(PhaseType.MAIN2))) {
            return null;
        }
        final SpellAbility turbo = turbo(ai, all);
        if (turbo != null) {
            return turbo;
        }
        final SpellAbility jeska = jeskaFirst(ai, all);
        if (jeska != null) {
            return jeska;
        }
        final SpellAbility rock = manaTowardsMuxus(ai, all);
        if (rock != null) {
            return rock;
        }
        final SpellAbility uro = uroEscape(ai, all);
        if (uro != null) {
            return uro;
        }
        final SpellAbility oko = okoNow(ai, all);
        if (oko != null) {
            return oko;
        }
        final SpellAbility breach = breach(ai, all);
        if (breach != null) {
            return breach;
        }
        final SpellAbility flash = flash(ai, all);
        if (flash != null) {
            return flash;
        }
        final SpellAbility punch = tifaPump(ai, all);
        if (punch != null) {
            log(ai, punch.getHostCard().getName() + " on Tifa before the land: the land doubles it");
            return punch;
        }
        final SpellAbility namer = namer(ai, all);
        if (namer != null) {
            return namer;
        }
        final SpellAbility jace = emptyLibraryWinner(ai, all);
        if (jace != null) {
            return jace;
        }
        final SpellAbility aura = lightPawsAura(ai, all);
        if (aura != null) {
            return aura;
        }
        for (final SpellAbility plan : new SpellAbility[] {cheapArtifact(ai, all), equipCloud(ai, all), reanimate(ai, all)}) {
            if (plan != null) {
                return plan;
            }
        }
        final SpellAbility tutor = lierTutor(ai, all);
        if (tutor != null) {
            return tutor;
        }
        final SpellAbility develop = develop(ai, all);
        if (develop != null) {
            return develop;
        }
        if (deck.cast == Cast.FREE) {
            return null;
        }
        if (deck.cast == Cast.STABLE_BOARD) {
            final int mine = ai.getCreaturesInPlay().size();
            int theirs = 0;
            for (final Player o : ai.getOpponents()) {
                theirs += o.getCreaturesInPlay().size();
            }
            int lands = 0;
            for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
                lands += c.isLand() ? 1 : 0;
            }
            // behind on the board and without the fifth land (the commander and one cheap answer): clear the board first
            if (theirs > mine + 1 && lands < 5) {
                return null;
            }
        }
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h != null && DEADPOOL.equals(h.getName()) && opposingCreatures(ai).isEmpty()) {
                continue; // without a creature to hand his text box to, Deadpool costs his own controller 3 life a turn
            }
            if (h == null || !sa.isSpell() || !ai.getCommanders().contains(h) || !h.isInZone(ZoneType.Command)
                    || !DECKS.containsKey(h.getName()) || DECKS.get(h.getName()).cast == Cast.FREE) {
                continue;
            }
            if (ai.getCommanderCast(h) > 1 || sa.isDash()) {
                continue;
            }
            // a land drop first: the commander is not a reason to skip it
            if (ph.is(PhaseType.MAIN1) && ai.getLandsPlayedThisTurn() == 0 && hasLandInHand(ai)) {
                return null;
            }
            sa.setActivatingPlayer(ai);
            if (ComputerUtilMana.canPayManaCost(sa, ai, 0, false) && sa.canPlay()) {
                if (System.getProperty("oswald.log") != null && !game.isSimulationCopy()) {
                    System.out.println("[Meta] T" + ph.getTurn() + " " + ai.getName() + " casts the commander " + h.getName() + " on curve");
                }
                return sa;
            }
        }
        return null;
    }

    public static final String DEADPOOL = "Deadpool, Trading Card";

    /**
     * Against Oswald the mill of Grindstone is the danger: Jace, Wielder of Mysteries or Laboratory Maniac on the table
     * turn it into a win, in the hand they do nothing (the library is gone before they can be cast). They come down as
     * soon as the mana is there.
     */
    static SpellAbility emptyLibraryWinner(final Player ai, final List<SpellAbility> all) {
        boolean oswald = false;
        for (final Player o : ai.getOpponents()) {
            oswald |= OswaldPilot.active(o);
        }
        if (!oswald) {
            return null;
        }
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isSpell() || !h.isInZone(ZoneType.Hand) || !OswaldPilot.EMPTY_LIBRARY_WINS.contains(h.getName())) {
                continue;
            }
            if (ai.getGame().getPhaseHandler().is(PhaseType.MAIN1) && ai.getLandsPlayedThisTurn() == 0 && hasLandInHand(ai)) {
                return null;
            }
            sa.setActivatingPlayer(ai);
            if (ComputerUtilMana.canPayManaCost(sa, ai, 0, false) && sa.canPlay()) {
                if (System.getProperty("oswald.log") != null && !ai.getGame().isSimulationCopy()) {
                    System.out.println("[Meta] T" + ai.getGame().getPhaseHandler().getTurn() + " " + ai.getName() + " casts "
                            + h.getName() + " against the mill");
                }
                return sa;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------ rituals for the commander
    /** Rituals: what they cost and what they add. Irencrag Feat last: after it only one more spell can be cast. */
    static final String JESKA = "Jeska's Will";
    static final String MUXUS = "Muxus, Goblin Grandee";
    private static final List<String> RITUALS = java.util.Arrays.asList("Seething Song", "Geosurge", "Rite of Flame",
            "Pyretic Ritual", "Desperate Ritual", "Infernal Plunge", "Brightstone Ritual", "Battle Hymn", JESKA, "Irencrag Feat");

    private static final Map<String, int[]> RITUAL_MANA = new HashMap<>();
    static {
        RITUAL_MANA.put("Seething Song", new int[] {3, 5});
        RITUAL_MANA.put("Geosurge", new int[] {4, 7});
        RITUAL_MANA.put("Rite of Flame", new int[] {1, 2});
        RITUAL_MANA.put("Pyretic Ritual", new int[] {2, 3});
        RITUAL_MANA.put("Desperate Ritual", new int[] {2, 3});
        RITUAL_MANA.put("Infernal Plunge", new int[] {1, 3});
        RITUAL_MANA.put("Irencrag Feat", new int[] {4, 7});
    }

    private static final Map<String, Integer> TURBO_TRIES = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<String, Integer>() {
        @Override
        protected boolean removeEldestEntry(final Map.Entry<String, Integer> e) {
            return size() > 200;
        }
    });

    private static int ritualAdds(final Player ai, final String name) {
        if ("Brightstone Ritual".equals(name)) {
            int goblins = 0;
            for (final Card c : ai.getGame().getCardsIn(ZoneType.Battlefield)) {
                goblins += c.getType().hasCreatureType("Goblin") ? 1 : 0;
            }
            return goblins;
        }
        if ("Battle Hymn".equals(name)) {
            return ai.getCreaturesInPlay().size();
        }
        if (JESKA.equals(name)) {
            // as an accelerant: one red mana for each card in the opponent's hand
            int most = 0;
            for (final Player o : ai.getOpponents()) {
                most = Math.max(most, o.getCardsIn(ZoneType.Hand).size());
            }
            return most;
        }
        return RITUAL_MANA.get(name)[1];
    }

    private static int ritualCosts(final String name) {
        return "Brightstone Ritual".equals(name) ? 1 : "Battle Hymn".equals(name) ? 2 : JESKA.equals(name) ? 3 : RITUAL_MANA.get(name)[0];
    }

    // --------------------------------------------------------------------- Muxus: everything goes towards the commander
    // Lessons from Simone's games against the app (2026-12-26), approved by him for Muxus: the mana piece comes down
    // before the small Goblins, the rituals wait for the turn they reach the commander, Jeska's Will is an accelerant
    // (both modes only with Muxus on the table), and a hand without red mana is never kept.

    private static boolean muxusDeck(final Player ai) {
        if (ai == null || !enabled) {
            return false;
        }
        for (final Card c : ai.getCommanders()) {
            if (MUXUS.equals(c.getName())) {
                return true;
            }
        }
        return false;
    }

    /** Muxus still to come: in the command zone and not yet taxed out of reach. */
    private static Card muxusToCome(final Player ai) {
        for (final Card c : ai.getCommanders()) {
            if (MUXUS.equals(c.getName()) && c.isInZone(ZoneType.Command) && ai.getCommanderCast(c) < 2) {
                return c;
            }
        }
        return null;
    }

    /** The mana of the lands, of the pool and of every ritual in hand together: does it pay for the commander now? */
    private static boolean reachesCommander(final Player ai, final Card commander) {
        final int need = commander.getCMC() + 2 * ai.getCommanderCast(commander);
        int have = ComputerUtilMana.getAvailableManaEstimate(ai, false) + ai.getManaPool().totalMana();
        if (have >= need) {
            return true;
        }
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            if (!RITUALS.contains(c.getName()) || ("Infernal Plunge".equals(c.getName()) && ai.getCreaturesInPlay().isEmpty())) {
                continue;
            }
            have += ritualAdds(ai, c.getName()) - ritualCosts(c.getName());
        }
        return have >= need;
    }

    /** A ritual of the Muxus deck waits in hand until the turn it carries the commander onto the table. */
    private static boolean ritualWaits(final Player ai, final SpellAbility sa) {
        final Card h = sa.getHostCard();
        if (!sa.isSpell() || !RITUALS.contains(h.getName()) || !h.isInZone(ZoneType.Hand) || !muxusDeck(ai)) {
            return false;
        }
        final Card muxus = muxusToCome(ai);
        if (muxus == null) {
            // Jeska's Will with Muxus on the table takes both modes; cast last it would exile cards nobody can pay for
            return false;
        }
        return ai.getManaPool().totalMana() == 0 && !reachesCommander(ai, muxus);
    }

    /**
     * Mana first: while Muxus is still to come, a cheap permanent that makes mana or lowers costs comes down before
     * the small Goblins, because it brings the commander forward by more than one turn.
     */
    private static SpellAbility manaTowardsMuxus(final Player ai, final List<SpellAbility> all) {
        if (!muxusDeck(ai) || muxusToCome(ai) == null) {
            return null;
        }
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (ph.is(PhaseType.MAIN1) && ai.getLandsPlayedThisTurn() == 0 && hasLandInHand(ai)) {
            return null; // the land first
        }
        SpellAbility best = null;
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isSpell() || !h.isInZone(ZoneType.Hand) || !h.isPermanent() || h.isLand() || h.getCMC() > 3
                    || !OppRead.roles(h.getName()).contains("mana")) {
                continue;
            }
            sa.setActivatingPlayer(ai);
            if (ComputerUtilMana.canPayManaCost(sa, ai, 0, false) && sa.canPlay()
                    && (best == null || h.getCMC() < best.getHostCard().getCMC())) {
                best = sa;
            }
        }
        if (best != null && TURBO_TRIES.merge(ai.getGame().getId() + ":" + ph.getTurn() + ":rock:" + best.getHostCard().getId(), 1, Integer::sum) > 1) {
            return null;
        }
        if (best != null) {
            log(ai, best.getHostCard().getName() + " first: the mana piece brings Muxus forward");
        }
        return best;
    }

    /** With Muxus on the table Jeska's Will goes first, while the mana is still untapped to play what it exiles. */
    private static SpellAbility jeskaFirst(final Player ai, final List<SpellAbility> all) {
        if (!muxusDeck(ai) || !controlsCommander(ai)) {
            return null;
        }
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isSpell() || !JESKA.equals(h.getName()) || !h.isInZone(ZoneType.Hand)) {
                continue;
            }
            sa.setActivatingPlayer(ai);
            if (ComputerUtilMana.canPayManaCost(sa, ai, 0, false) && sa.canPlay()) {
                // once a turn: a cast the engine refuses must not be asked for again and again
                if (TURBO_TRIES.merge(ai.getGame().getId() + ":" + ai.getGame().getPhaseHandler().getTurn() + ":jeska", 1, Integer::sum) > 1) {
                    return null;
                }
                log(ai, "Jeska's Will first, with Muxus on the table: both modes while the mana is still free");
                return sa;
            }
        }
        return null;
    }

    private static boolean controlsCommander(final Player ai) {
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            if (c.isCommander()) {
                return true;
            }
        }
        return false;
    }

    /** Jeska's Will in the Muxus deck: the mana mode alone as an accelerant, both modes with the commander down. */
    public static List<AbilitySub> jeskaModes(final Player ai, final SpellAbility sa, final List<AbilitySub> possible) {
        final Card h = sa == null ? null : sa.getHostCard();
        if (h == null || possible == null || !JESKA.equals(h.getName()) || !muxusDeck(ai)) {
            return null;
        }
        AbilitySub mana = null;
        for (final AbilitySub sub : possible) {
            if (sub.getApi() == forge.game.ability.ApiType.Mana) {
                mana = sub;
            }
        }
        if (mana == null) {
            return null;
        }
        // the mana mode targets an opponent: the one with the fullest hand
        Player full = null;
        for (final Player o : ai.getOpponents()) {
            if (full == null || o.getCardsIn(ZoneType.Hand).size() > full.getCardsIn(ZoneType.Hand).size()) {
                full = o;
            }
        }
        if (full != null && mana.usesTargeting() && mana.canTarget(full)) {
            mana.resetTargets();
            mana.getTargets().add(full);
        }
        if (controlsCommander(ai) && possible.size() > 1) {
            return new java.util.ArrayList<>(possible);
        }
        return new java.util.ArrayList<>(java.util.Collections.singletonList(mana));
    }

    public static final String ARAGORN = "Aragorn, King of Gondor";
    public static final String ATRAXA = "Atraxa, Grand Unifier";
    public static final String GEIST = "Geist of Saint Traft";
    private static final String PHELIA = "Phelia, Exuberant Shepherd";

    private static boolean guided(final Player ai, final String commander) {
        return enabled && ai != null && !OswaldPilot.active(ai) && commands(ai, commander);
    }

    /**
     * Mulligans from the online guides Simone approved (26 Dec). Aragorn: four lands are better than two, a hand of
     * two lands goes back; three lands are kept "at the limit", only when they make at least two of his colours with
     * blue among them (Simone). Atraxa: against a combo deck a hand without early interaction goes back.
     */
    private static String guideMulligan(final Player ai, final forge.game.card.CardCollectionView hand, final int size) {
        if (commands(ai, ARAGORN)) {
            int lands = 0;
            final java.util.Set<String> colours = new java.util.HashSet<>();
            for (final Card c : hand) {
                if (!c.isLand()) {
                    continue;
                }
                lands++;
                for (final SpellAbility m : c.getManaAbilities()) {
                    for (final String col : new String[] {"W", "U", "R"}) {
                        if (m.canProduce(col) || m.canProduce("Any")) {
                            colours.add(col);
                        }
                    }
                }
            }
            if (lands <= 2) {
                return "Aragorn wants four lands by turn four: two are too few";
            }
            if (lands == 3 && (colours.size() < 2 || !colours.contains("U"))) {
                return "three lands, but not the colours";
            }
            if (lands >= size - 1) {
                return "almost only lands";
            }
        }
        if (commands(ai, ATRAXA) && size >= 7) {
            final Player o = OswaldPilot.opponent(ai);
            if (o != null && !o.getCommanders().isEmpty() && OppRead.group(o).startsWith("combo")) {
                for (final Card c : hand) {
                    final List<String> r = OppRead.roles(c.getName());
                    if (c.getCMC() <= 2 && (r.contains("counter") || r.contains("rimozione") || r.contains("scarto"))) {
                        return null;
                    }
                }
                return "against a combo deck, no interaction for the first turns";
            }
        }
        return null;
    }

    /** What the guides say waits (Aragorn on an empty table, Phelia in the first turns). */
    private static String guideWaits(final Player ai, final SpellAbility sa) {
        final Card h = sa.getHostCard();
        if (!enabled || !sa.isSpell() || !commands(ai, ARAGORN)) {
            return null;
        }
        final int turn = ai.getGame().getPhaseHandler().getTurn();
        int lands = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            lands += c.isLand() ? 1 : 0;
        }
        if (ARAGORN.equals(h.getName()) && h.isInZone(ZoneType.Command) && lands <= 4) {
            final Player o = OswaldPilot.opponent(ai);
            final boolean shielded = inPlay(ai, "Lightning Greaves") != null;
            boolean theirs = false;
            if (o != null) {
                for (final Card c : o.getCreaturesInPlay()) {
                    theirs |= c.getNetPower() >= 2;
                }
            }
            if (!shielded && ai.getCreaturesInPlay().isEmpty() && theirs) {
                return "Aragorn comes down on a table already built, not alone in front of their creatures";
            }
        }
        if (PHELIA.equals(h.getName()) && turn <= 4 && h.isInZone(ZoneType.Hand)) {
            final Player o = OswaldPilot.opponent(ai);
            if (o != null && !o.getCommanders().isEmpty() && OppRead.answersLeft(o)[1] >= 4
                    && ai.getCreaturesInPlay().isEmpty()) {
                return "Phelia is not shown early to their removal";
            }
        }
        return null;
    }

    /**
     * Atraxa: the sweeper first and Atraxa after it. Geist: with Geist ready to attack, the removal goes on a blocker
     * before the fight.
     */
    private static SpellAbility guideFirst(final Player ai, final List<SpellAbility> all) {
        final Player o = OswaldPilot.opponent(ai);
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (o == null || !enabled || !ph.isPlayerTurn(ai)) {
            return null;
        }
        if (commands(ai, ATRAXA) && ph.getPhase().isMain() && ai.getGame().getStack().isEmpty()
                && o.getCreaturesInPlay().size() >= 2 && ai.getCreaturesInPlay().isEmpty()) {
            for (final SpellAbility sa : all) {
                final Card h = sa == null ? null : sa.getHostCard();
                if (h != null && sa.isSpell() && h.isInZone(ZoneType.Hand) && !h.isCreature()
                        && OppRead.roles(h.getName()).contains("rimozione-di-massa")
                        && once(ai, "sweep " + h.getName()) && ComputerUtilMana.canPayManaCost(sa, ai, 0, false)) {
                    log(ai, "sweeps the table first (" + h.getName() + "), Atraxa comes after");
                    return sa;
                }
            }
        }
        final Card geist = commands(ai, GEIST) ? inPlay(ai, GEIST) : null;
        if (geist != null && ph.getPhase() == forge.game.phase.PhaseType.MAIN1 && ai.getGame().getStack().isEmpty()
                && geist.isUntapped() && !geist.isSick()) {
            int blockers = 0;
            for (final Card c : o.getCreaturesInPlay()) {
                blockers += c.isUntapped() ? 1 : 0;
            }
            if (blockers >= 1 && blockers <= 2) {
                for (final SpellAbility sa : all) {
                    final Card h = sa == null ? null : sa.getHostCard();
                    if (h != null && sa.isSpell() && h.isInZone(ZoneType.Hand) && sa.usesTargeting()
                            && OppRead.roles(h.getName()).contains("rimozione") && once(ai, "blocker " + h.getName())
                            && ComputerUtilMana.canPayManaCost(sa, ai, 0, false)) {
                        log(ai, "clears a blocker in front of Geist with " + h.getName());
                        return sa;
                    }
                }
            }
        }
        return null;
    }

    /**
     * The opening hand of the Muxus deck: never one without red mana, never one land alone, never a hand of lands.
     * Asked after the usual rule has said "keep"; a hand of five or fewer is kept as it is.
     */
    public static boolean mulligansHand(final Player ai, final forge.game.card.CardCollectionView hand, final int cardsToReturn) {
        if (enabled && ai != null && hand != null && hand.size() - cardsToReturn > 5 && !OswaldPilot.active(ai)) {
            final String guide = guideMulligan(ai, hand, hand.size() - cardsToReturn);
            if (guide != null) {
                if (System.getProperty("oswald.log") != null) {
                    System.out.println("[Meta] T0 " + ai.getName() + " mulligans (" + guide + "): " + hand);
                }
                return true;
            }
        }
        if (!muxusDeck(ai) || hand == null || hand.size() - cardsToReturn <= 5) {
            return false;
        }
        int lands = 0;
        int red = 0;
        int fast = 0;
        for (final Card c : hand) {
            if (c.isLand()) {
                lands++;
                boolean makesRed = false;
                for (final SpellAbility m : c.getManaAbilities()) {
                    makesRed |= m.canProduce("R") || m.canProduce("Any");
                }
                red += makesRed || c.getType().hasSubtype("Mountain") ? 1 : 0;
            } else if (RITUALS.contains(c.getName()) || (c.getCMC() <= 2 && OppRead.roles(c.getName()).contains("mana"))) {
                fast++;
            }
        }
        final int size = hand.size() - cardsToReturn;
        final String why = red == 0 ? "no red mana" : lands < 2 && fast == 0 ? "one land and nothing to speed up"
                : lands < 2 && size >= 7 ? "one land in seven cards" : lands >= size - 1 ? "almost only lands" : null;
        if (why != null && System.getProperty("oswald.log") != null) {
            System.out.println("[Meta] T0 " + ai.getName() + " mulligans (" + why + "): " + hand);
        }
        return why != null;
    }

    /**
     * The fast decks (Muxus, Krenko) cast the commander as early as the rituals in hand allow: when the lands and the
     * rituals together pay for it this turn, the rituals go first and the commander follows on the floating mana.
     */
    static SpellAbility turbo(final Player ai, final List<SpellAbility> all) {
        SpellAbility commander = null;
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h != null && sa.isSpell() && !sa.isDash() && ai.getCommanders().contains(h) && h.isInZone(ZoneType.Command)
                    && h.isCreature() && h.getCMC() >= 4) {
                commander = sa;
                break;
            }
        }
        if (commander == null) {
            return null;
        }
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (ph.is(PhaseType.MAIN1) && ai.getLandsPlayedThisTurn() == 0 && hasLandInHand(ai) && ai.getManaPool().totalMana() == 0) {
            return null; // the land first
        }
        commander.setActivatingPlayer(ai);
        final boolean floating = ai.getManaPool().totalMana() > 0;
        final int need = commander.getHostCard().getCMC() + 2 * ai.getCommanderCast(commander.getHostCard());
        int have = ComputerUtilMana.getAvailableManaEstimate(ai, false) + ai.getManaPool().totalMana();
        if (have >= need && ComputerUtilMana.canPayManaCost(commander, ai, 0, false) && commander.canPlay()) {
            if (floating) {
                // once or twice a turn: a cast that fails (mana of the wrong kind) must not be tried for ever
                final String key = ai.getGame().getId() + ":" + ph.getTurn();
                final int tries = TURBO_TRIES.merge(key, 1, Integer::sum);
                if (tries > 2) {
                    return null;
                }
                log(ai, "casts the commander " + commander.getHostCard().getName() + " on the mana of the rituals");
                return commander;
            }
            return null; // payable from the lands alone: the usual rules decide
        }
        final List<SpellAbility> chain = new java.util.ArrayList<>();
        for (final String name : RITUALS) {
            for (final SpellAbility sa : all) {
                final Card h = sa == null ? null : sa.getHostCard();
                if (h == null || !sa.isSpell() || !name.equals(h.getName()) || !h.isInZone(ZoneType.Hand) || chain.contains(sa)) {
                    continue;
                }
                if ("Infernal Plunge".equals(name) && ai.getCreaturesInPlay().isEmpty()) {
                    continue;
                }
                final int cost = ritualCosts(name);
                final int adds = ritualAdds(ai, name);
                if (cost <= have && adds > cost) {
                    have += adds - cost;
                    chain.add(sa);
                }
                break;
            }
        }
        if (chain.isEmpty() || have < need) {
            return null;
        }
        if (!V1 && !floating) {
            // the rituals make red mana: the other colours of the commander must come from what the rituals leave
            int first = Integer.MAX_VALUE;
            for (final SpellAbility r : chain) {
                first = Math.min(first, ritualCosts(r.getHostCard().getName()));
            }
            final int spare = ComputerUtilMana.getAvailableManaEstimate(ai, false) - first; // the later rituals go on red mana
            final forge.card.ColorSet colors = commander.getHostCard().getColor();
            final int others = colors.countColors() - (colors.hasRed() ? 1 : 0);
            if (others > 0 && spare < others) {
                return null;
            }
        }
        for (final SpellAbility sa : chain) {
            sa.setActivatingPlayer(ai);
            if (ComputerUtilMana.canPayManaCost(sa, ai, 0, false) && sa.canPlay()) {
                if (TURBO_TRIES.merge(ai.getGame().getId() + ":" + ph.getTurn() + ":" + sa.getHostCard().getId(), 1, Integer::sum) > 2) {
                    continue;
                }
                log(ai, sa.getHostCard().getName() + " towards the commander " + commander.getHostCard().getName());
                return sa;
            }
        }
        return null;
    }

    private static void log(final Player ai, final String what) {
        if (System.getProperty("oswald.log") != null && !ai.getGame().isSimulationCopy()) {
            System.out.println("[Meta] T" + ai.getGame().getPhaseHandler().getTurn() + " " + ai.getName() + " " + what);
        }
    }

    // ------------------------------------------------------------------------------------ Lier (High Tide)
    public static final String LIER = "Lier, Disciple of the Drowned";
    private static final List<String> TIDE_PIECES = java.util.Arrays.asList("High Tide", "Brain Freeze", "Turnabout");
    private static final List<String> TIDE_TUTORS = java.util.Arrays.asList("Merchant Scroll", "Solve the Equation",
            "Spellseeker", "Personal Tutor", "Intuition");

    private static boolean lierDeck(final Player ai) {
        for (final Card c : ai.getCommanders()) {
            if (LIER.equals(c.getName())) {
                return true;
            }
        }
        return false;
    }

    private static boolean holds(final Player ai, final String name) {
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            if (name.equals(c.getName())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Lier's deck has one copy of each piece of its kill (High Tide, Turnabout, Brain Freeze): the tutors go for the
     * piece the hand lacks as soon as the mana for a counterspell stays up.
     */
    static SpellAbility lierTutor(final Player ai, final List<SpellAbility> all) {
        if (!lierDeck(ai) || ai.getGame().getPhaseHandler().getTurn() < 3) {
            return null;
        }
        boolean missing = false;
        for (final String piece : TIDE_PIECES) {
            missing |= !holds(ai, piece);
        }
        if (!missing) {
            return null;
        }
        final int spare = ComputerUtilMana.getAvailableManaEstimate(ai, false) - counterMana(ai);
        for (final String name : TIDE_TUTORS) {
            for (final SpellAbility sa : all) {
                final Card h = sa == null ? null : sa.getHostCard();
                if (h == null || !sa.isSpell() || !name.equals(h.getName()) || !h.isInZone(ZoneType.Hand) || h.getCMC() > spare) {
                    continue;
                }
                sa.setActivatingPlayer(ai);
                if (ComputerUtilMana.canPayManaCost(sa, ai, 0, false) && sa.canPlay()
                        && TURBO_TRIES.merge(ai.getGame().getId() + ":" + ai.getGame().getPhaseHandler().getTurn() + ":t" + h.getId(), 1, Integer::sum) <= 1) {
                    log(ai, name + " looks for the missing piece of the High Tide kill");
                    return sa;
                }
            }
        }
        return null;
    }

    /** With Lier on the table no spell can be countered, his own included: he waits for the turn of the kill or for seven lands. */
    private static boolean lierWaits(final Player ai) {
        int lands = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            lands += c.isLand() ? 1 : 0;
        }
        if (lands >= 7) {
            return false;
        }
        boolean tide = false;
        boolean freeze = false;
        for (final Card c : ai.getCardsIn(ZoneType.Hand, ZoneType.Graveyard)) {
            tide |= "High Tide".equals(c.getName());
            freeze |= "Brain Freeze".equals(c.getName());
        }
        return !(tide && freeze && lands >= 5);
    }

    // ------------------------------------------------------------------------------------ Light-Paws

    // ------------------------------------------------------------------------------------ the plan after the commander
    private static boolean commands(final Player ai, final String name) {
        for (final Card c : ai.getCommanders()) {
            if (name.equals(c.getName())) {
                return true;
            }
        }
        return false;
    }

    private static Card inPlay(final Player ai, final String name) {
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            if (name.equals(c.getName())) {
                return c;
            }
        }
        return null;
    }

    private static boolean once(final Player ai, final String what) {
        final String key = ai.getGame().getId() + ":" + ai.getGame().getPhaseHandler().getTurn() + ":" + what;
        return TURBO_TRIES.merge(key, 1, Integer::sum) <= 1;
    }

    public static final String CLOUD = "Cloud, Midgar Mercenary";
    public static final String EMRY = "Emry, Lurker of the Loch";
    public static final String TERRA = "Terra, Magical Adept";
    /** Cloud doubles the triggers of what he carries: the Jitte (four counters a hit) and the Swords come first. */
    private static final List<String> EQUIP_ORDER = java.util.Arrays.asList("Umezawa's Jitte", "Sword of Fire and Ice",
            "Sword of Feast and Famine", "Skullclamp", "Lion Sash", "Lavaspur Boots");
    /** What the reanimation spells of Terra's deck are for, the best first. */
    private static final List<String> FATTIES = java.util.Arrays.asList("Griselbrand", "Archon of Cruelty",
            "Atraxa, Grand Unifier", "Iona, Shield of Emeria", "Ashen Rider", "Angel of Indemnity", "Chaos Defiler",
            "Acererak the Archlich", "Troll of Khazad-d\u00fbm", "Colossal Skyturtle");
    private static final List<String> REANIMATION = java.util.Arrays.asList("Animate Dead", "Dance of the Dead", "Necromancy",
            "Recurring Nightmare");
    private static final List<String> TERRA_ORDER = java.util.Arrays.asList("Sneak Attack", "Survival of the Fittest",
            "Recurring Nightmare", "Animate Dead", "Necromancy", "Dance of the Dead", "Fable of the Mirror-Breaker", "Aluren");

    private static Card fattyInGraveyard(final Player ai) {
        for (final String name : FATTIES) {
            for (final Card c : ai.getCardsIn(ZoneType.Graveyard)) {
                if (name.equals(c.getName())) {
                    return c;
                }
            }
        }
        return null;
    }

    /** The card a search of the meta decks goes for (Cloud's Equipment, Terra's enchantment), or null. */
    private static Card planPick(final Player ai, final SpellAbility sa, final Iterable<Card> options) {
        final String host = sa.getHostCard().getName();
        final Card hate = hatePick(ai, sa, options);
        if (hate != null) {
            return hate;
        }
        final Card piece = killPick(ai, sa, options);
        if (piece != null) {
            return piece;
        }
        if (!V1 && "Flash".equals(host)) {
            return flashCreature(ai, options);
        }
        if (!V1 && BREACH.equals(host)) {
            final Card fatty = fattyInHand(ai, options);
            if (fatty != null) {
                log(ai, host + " puts " + fatty.getName() + " in play");
            }
            return fatty;
        }
        List<String> order = null;
        if (commands(ai, CLOUD) && (CLOUD.equals(host) || "Stoneforge Mystic".equals(host))) {
            order = EQUIP_ORDER;
        } else if (TERRA.equals(host)) {
            order = fattyInGraveyard(ai) != null ? REANIMATION : TERRA_ORDER;
        }
        if (order == null) {
            return null;
        }
        for (int pass = 0; pass < 2; pass++) {
            for (final String name : pass == 0 ? order : TERRA_ORDER) {
                for (final Card c : options) {
                    if (name.equals(c.getName()) && (pass == 0 || TERRA.equals(host))) {
                        log(ai, host + " finds " + name);
                        return c;
                    }
                }
            }
        }
        return null;
    }

    /** Cloud on the table: the Equipment goes on him before the attack (the best first), once a turn each. */
    static SpellAbility equipCloud(final Player ai, final List<SpellAbility> all) {
        final Card cloud = commands(ai, CLOUD) ? inPlay(ai, CLOUD) : null;
        if (cloud == null || !ai.getGame().getPhaseHandler().is(PhaseType.MAIN1)) {
            return null;
        }
        SpellAbility best = null;
        int bestRank = Integer.MAX_VALUE;
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isEquip() || !h.isInPlay() || cloud.equals(h.getEquipping())) {
                continue;
            }
            // one piece that someone else carries stays there when Cloud already has a better one
            final int rank = EQUIP_ORDER.contains(h.getName()) ? EQUIP_ORDER.indexOf(h.getName()) : EQUIP_ORDER.size();
            sa.setActivatingPlayer(ai);
            sa.resetTargets();
            if (!sa.canTarget(cloud) || !sa.getTargets().add(cloud)) {
                sa.resetTargets();
                continue;
            }
            if (rank < bestRank && ComputerUtilMana.canPayManaCost(sa, ai, 0, false) && sa.canPlay()) {
                best = sa;
                bestRank = rank;
            }
        }
        if (best == null || !once(ai, "equip" + best.getHostCard().getId())) {
            return null;
        }
        log(ai, best.getHostCard().getName() + " on Cloud");
        return best;
    }

    /** Emry's deck: the artifacts that cost nothing or one come down first (Emry gets cheaper, the engines start). */
    private static final List<String> NOT_A_ROCK = java.util.Arrays.asList("Engineered Explosives", "Pithing Needle",
            "Disruptor Flute", "Tormod's Crypt", "Soul-Guide Lantern", "Grindstone", "Aether Spellbomb", "Chalice of the Void");

    static SpellAbility cheapArtifact(final Player ai, final List<SpellAbility> all) {
        if (!commands(ai, EMRY)) {
            return null;
        }
        SpellAbility best = null;
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isSpell() || !h.isInZone(ZoneType.Hand) || !h.isArtifact() || h.isCreature() || h.getCMC() > 1
                    || NOT_A_ROCK.contains(h.getName()) || sa.usesTargeting() || h.getType().hasSubtype("Equipment")) {
                continue;
            }
            sa.setActivatingPlayer(ai);
            if (ComputerUtilMana.canPayManaCost(sa, ai, 0, false) && sa.canPlay()
                    && (best == null || h.getCMC() < best.getHostCard().getCMC())) {
                best = sa;
            }
        }
        if (best == null || !once(ai, "rock" + best.getHostCard().getId())) {
            return null;
        }
        log(ai, best.getHostCard().getName() + " comes down first");
        return best;
    }

    /** Terra's deck: a reanimation spell brings back the best creature of the graveyard, not the first it sees. */
    static SpellAbility reanimate(final Player ai, final List<SpellAbility> all) {
        if (!commands(ai, TERRA)) {
            return null;
        }
        final Card fatty = fattyInGraveyard(ai);
        if (fatty == null) {
            return null;
        }
        for (final String name : REANIMATION) {
            for (final SpellAbility sa : all) {
                final Card h = sa == null ? null : sa.getHostCard();
                if (h == null || !name.equals(h.getName()) || !sa.usesTargeting()
                        || !(sa.isSpell() && h.isInZone(ZoneType.Hand) || sa.isActivatedAbility() && h.isInPlay())) {
                    continue;
                }
                sa.setActivatingPlayer(ai);
                sa.resetTargets();
                if (!sa.canTarget(fatty) || !sa.getTargets().add(fatty)) {
                    sa.resetTargets();
                    continue;
                }
                if (ComputerUtilMana.canPayManaCost(sa, ai, 0, false) && sa.canPlay() && once(ai, "reanimate" + h.getId())) {
                    log(ai, name + " brings back " + fatty.getName());
                    return sa;
                }
                sa.resetTargets();
            }
        }
        return null;
    }

    /** A reanimation spell of Terra's deck with nothing worth it in the graveyard waits. */
    private static boolean reanimationWaits(final Player ai, final SpellAbility sa) {
        final Card h = sa.getHostCard();
        return commands(ai, TERRA) && sa.isSpell() && h.isInZone(ZoneType.Hand) && REANIMATION.contains(h.getName())
                && !"Recurring Nightmare".equals(h.getName()) && fattyInGraveyard(ai) == null;
    }

    private static final List<String> GOBLIN_COMMANDERS = java.util.Arrays.asList("Muxus, Goblin Grandee", "Krenko, Mob Boss",
            "The Great Goblin");

    /**
     * The Goblin decks win by going wide: with three creatures or more and at least two more than the opponent can
     * block with, everything attacks (Muxus grows with every Goblin at his side).
     */
    public static int aggression(final Player ai) {
        if (ai == null || OswaldPilot.active(ai) || ai.getCommanders().isEmpty()) {
            return 0;
        }
        if (guided(ai, ARAGORN) || guided(ai, GEIST)) {
            // the guides: against control attack early; against aggressive decks Geist defends first
            final Player o = OswaldPilot.opponent(ai);
            final String g = o == null || o.getCommanders().isEmpty() ? "" : OppRead.group(o);
            if (g.startsWith("control")) {
                return 3;
            }
            if (g.startsWith("aggro") && commands(ai, GEIST) && ai.getLife() <= 14) {
                return -3;
            }
            return 0;
        }
        if (!GOBLIN_COMMANDERS.contains(ai.getCommanders().get(0).getName())) {
            return 0;
        }
        final int mine = ai.getCreaturesInPlay().size();
        int blockers = 0;
        for (final Player o : ai.getOpponents()) {
            for (final Card c : o.getCreaturesInPlay()) {
                blockers += c.isUntapped() ? 1 : 0;
            }
        }
        return mine >= 3 && mine >= blockers + 2 ? 5 : 0;
    }


    public static final String LIGHT_PAWS = "Light-Paws, Emperor's Voice";
    /** Auras for the opponent's creatures or for lands: not for Light-Paws. */
    private static final List<String> NOT_FOR_HER = java.util.Arrays.asList("On Thin Ice", "Ossification", "Curse of Silence",
            "Dog Umbra", "Swift Reconfiguration", "Daybreak Coronet");
    /** What her search brings, best first: evasion and size, then the shields. */
    private static final List<String> AURA_ORDER = java.util.Arrays.asList("All That Glitters", "Ethereal Armor", "Spirit Mantle",
            "Brilliant Wings", "Hyena Umbra", "Gryff's Boon", "Sentinel's Eyes", "Mask of Law and Grace", "Idolized", "Spirit Link",
            "Cartouche of Solidarity", "Sentinel's Mark", "Triclopean Sight", "Feather of Flight", "Flickering Ward",
            "Benevolent Blessing", "Gift of Granite", "Solid Footing", "Zealot's Conviction", "Military Discipline");

    /** Light-Paws on the table: every Aura in hand goes on her (the dearest first: its search reaches further). */
    static SpellAbility lightPawsAura(final Player ai, final List<SpellAbility> all) {
        Card paws = null;
        for (final Card c : ai.getCreaturesInPlay()) {
            if (LIGHT_PAWS.equals(c.getName())) {
                paws = c;
            }
        }
        if (paws == null) {
            return null;
        }
        SpellAbility best = null;
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isSpell() || !h.isInZone(ZoneType.Hand) || !h.getType().hasSubtype("Aura")
                    || NOT_FOR_HER.contains(h.getName()) && !("Daybreak Coronet".equals(h.getName()) && paws.isEnchanted())) {
                continue;
            }
            sa.setActivatingPlayer(ai);
            sa.resetTargets();
            if (!sa.canTarget(paws) || !sa.getTargets().add(paws)) {
                sa.resetTargets();
                continue;
            }
            if (ComputerUtilMana.canPayManaCost(sa, ai, 0, false) && sa.canPlay()
                    && (best == null || h.getCMC() > best.getHostCard().getCMC())) {
                best = sa;
            }
        }
        if (best != null) {
            log(ai, best.getHostCard().getName() + " on Light-Paws");
        }
        return best;
    }

    /** The Aura Light-Paws searches for, or null to leave the choice to the rest of the AI. */
    public static Card lightPawsPick(final Player ai, final SpellAbility sa, final Iterable<Card> options) {
        if (sa == null || sa.getHostCard() == null || options == null || ai == null || OswaldPilot.active(ai)) {
            return null;
        }
        if (!LIGHT_PAWS.equals(sa.getHostCard().getName())) {
            return planPick(ai, sa, options);
        }
        for (final String name : AURA_ORDER) {
            for (final Card c : options) {
                if (name.equals(c.getName())) {
                    log(ai, "Light-Paws finds " + name);
                    return c;
                }
            }
        }
        return null;
    }

    private static forge.game.card.CardCollection opposingCreatures(final Player ai) {
        final forge.game.card.CardCollection all = new forge.game.card.CardCollection();
        for (final Player o : ai.getOpponents()) {
            all.addAll(o.getCreaturesInPlay());
        }
        return all;
    }

    /**
     * Deadpool, Trading Card: the text box goes to an opposing creature, which then costs its controller 3 life at each
     * upkeep, and Deadpool takes that creature's text. The opposing commander first (the deck across is built on its
     * text), then the best opposing creature. Null when the card is another one, or nothing opposing can be chosen.
     */
    public static Card deadpoolExchange(final Player ai, final SpellAbility sa, final Iterable<Card> options) {
        if (ai == null || sa == null || sa.getHostCard() == null || !DEADPOOL.equals(sa.getHostCard().getName())
                || options == null) {
            return null;
        }
        final forge.game.card.CardCollection theirs = new forge.game.card.CardCollection();
        for (final Card c : options) {
            // a creature with a replacement effect of its own is left alone: the rules engine can loop on the exchanged text
            if (c.getController() != null && c.getController().isOpponentOf(ai) && c.getReplacementEffects().isEmpty()) {
                if (c.isCommander()) {
                    return c;
                }
                theirs.add(c);
            }
        }
        return theirs.isEmpty() ? null : forge.ai.ComputerUtilCard.getBestCreatureAI(theirs);
    }

    public static boolean deadpoolHasTarget(final Player ai) {
        return ai != null && !opposingCreatures(ai).isEmpty() && !deadpoolRecast(ai);
    }

    /** Deadpool has been cast before in this game: his text may already be on another creature. */
    private static boolean deadpoolRecast(final Player ai) {
        for (final Card c : ai.getCommanders()) {
            if (DEADPOOL.equals(c.getName()) && ai.getCommanderCast(c) > 1) {
                return true;
            }
        }
        return false;
    }

    /**
     * Deadpool is cast once from the command zone. Cast again after an exchange, his exchanged text box sends the rules
     * engine into an endless loop of replacement effects, so the second cast is not offered.
     */
    private static final Map<Game, java.util.Set<String>> SAID = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static boolean said(final Player ai, final String key) {
        final Game g = ai.getGame();
        return System.getProperty("oswald.log") == null || g.isSimulationCopy()
                || !SAID.computeIfAbsent(g, k -> java.util.Collections.synchronizedSet(new java.util.HashSet<>()))
                        .add(g.getPhaseHandler().getTurn() + "|" + key);
    }

    /** A play held back, written to the log once a turn with its reason. */
    private static boolean hold(final Player ai, final Card h, final String why) {
        if (!said(ai, "hold|" + h.getName())) {
            System.out.println("[Meta] T" + ai.getGame().getPhaseHandler().getTurn() + " HOLD " + h.getName() + ": " + why);
        }
        return true;
    }

    /** The state of the game as this deck sees it at the start of its turn: hand, commander, answers, what Oswald threatens. */
    static void think(final Player ai) {
        final Game g = ai.getGame();
        final PhaseHandler ph = g.getPhaseHandler();
        if (!ph.isPlayerTurn(ai) || !ph.is(PhaseType.MAIN1) || !g.getStack().isEmpty() || said(ai, "think")) {
            return;
        }
        Player oswald = null;
        for (final Player o : ai.getOpponents()) {
            oswald = OswaldPilot.active(o) ? o : oswald;
        }
        final StringBuilder sb = new StringBuilder("THINK hand=[");
        int removal = 0, counters = 0, lands = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            sb.append(c.getName()).append("; ");
            lands += c.isLand() ? 1 : 0;
            for (final SpellAbility sa : c.getSpellAbilities()) {
                if (sa.getApi() == forge.game.ability.ApiType.Counter) {
                    counters++;
                    break;
                }
                if (instantRemoval(sa) || sa.getApi() == forge.game.ability.ApiType.DealDamage && (c.isInstant() || c.isSorcery())) {
                    removal++;
                    break;
                }
            }
        }
        sb.append("] removal=").append(removal).append(" counters=").append(counters).append(" landInHand=").append(lands > 0);
        final StringBuilder cmd = new StringBuilder();
        for (final Card c : ai.getCommanders()) {
            cmd.append(c.getName()).append(c.isInPlay() ? " in play" : " not in play (cast " + ai.getCommanderCast(c) + " times)").append("; ");
        }
        sb.append(" commander=[").append(cmd).append("]");
        final Deck d = of(ai);
        sb.append(" role=").append(d == null ? "?" : d.archetype).append(" life=").append(ai.getLife());
        if (oswald != null) {
            final StringBuilder danger = new StringBuilder();
            for (final String n : new String[] {"Oswald Fiddlebender", "Painter's Servant", "Grindstone", "Isochron Scepter",
                    "Ensnaring Bridge", "Moat", "Bubble Matrix", "Tangle Wire", "Winter Moon", "Mana Web"}) {
                if (OswaldPilot.mine(oswald, n) != null) {
                    danger.append(n).append("; ");
                }
            }
            sb.append(" theirs=[").append(danger).append("] theirLife=").append(oswald.getLife());
        }
        int power = 0;
        for (final Card c : ai.getCreaturesInPlay()) {
            power += Math.max(0, c.getNetPower());
        }
        sb.append(" myPower=").append(power);
        System.out.println("[Meta] T" + ph.getTurn() + " " + sb);
    }

    public static boolean vetoed(final Player ai, final SpellAbility sa) {
        final Card h = sa == null ? null : sa.getHostCard();
        if (h == null || ai == null || OswaldPilot.active(ai)) {
            return false;
        }
        if (keepsCounterMana(ai, sa)) {
            return hold(ai, h, "the mana stays open for a counterspell");
        }
        // tried and dropped: Tifa 9/50 with the hold against 13/50 without, 12 answers in 53 removals
        if (System.getProperty("meta.shieldmana") != null && keepsShieldMana(ai, sa)) {
            return hold(ai, h, "the mana of the hexproof instant stays open for the commander");
        }
        final String guide = guideWaits(ai, sa);
        if (guide != null) {
            return hold(ai, h, guide);
        }
        if (ritualWaits(ai, sa)) {
            return hold(ai, h, "the ritual waits for the turn it reaches the commander");
        }
        if (reanimationWaits(ai, sa)) {
            return hold(ai, h, "the reanimation waits for a creature worth it in the graveyard");
        }
        if (heldForTheCombo(ai, sa)) {
            return hold(ai, h, "the last removal waits for Oswald, the Servant or the Grindstone");
        }
        if (sa.isSpell() && LIER.equals(h.getName()) && h.isInZone(ZoneType.Command) && lierWaits(ai)
                && (V1 || !LoopRunner.tideActive(ai))) {
            return hold(ai, h, "the commander waits for the turn of the combo");
        }
        if (sa.isSpell() && "Brain Freeze".equals(h.getName()) && lierDeck(ai) && ai.getSpellsCastThisTurn() < 4) {
            return hold(ai, h, "the one finisher of the deck is not spent for three cards");
        }
        return sa.isSpell() && DEADPOOL.equals(h.getName()) && h.isInZone(ZoneType.Command)
                && ai.getCommanderCast(h) >= 1;
    }

    private static boolean hasLandInHand(final Player ai) {
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            if (c.isLand()) {
                return true;
            }
        }
        return false;
    }
}
