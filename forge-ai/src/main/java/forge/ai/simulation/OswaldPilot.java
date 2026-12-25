package forge.ai.simulation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import forge.ai.ComputerUtilCard;
import forge.ai.ComputerUtilCost;
import forge.game.Game;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CounterEnumType;
import forge.game.card.CardCollection;
import forge.game.card.CardCollectionView;
import forge.game.cost.CostSacrifice;
import forge.game.keyword.Keyword;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * A pilot for the Duel Commander stax deck led by Oswald Fiddlebender, written from the lines of the deck's owner.
 * <ul>
 *   <li>The plan, in order: the Painter's Servant + Grindstone kill, then stax and beatdown, then stax and drain.</li>
 *   <li>Oswald is cast as soon as possible and climbs the artifact chain toward what the game needs: the missing half
 *       of the kill, the Isochron Scepter for Orim's Chant, a lock against swarm and aggro, a hate piece against the
 *       opponent's plan. Pieces of the kill, an imprinted Scepter, the locks that protect and the protection that is
 *       needed are never sacrificed.</li>
 *   <li>Painter's Servant names the opponent's main colour; Grindstone is never activated without it.</li>
 *   <li>Against counterspells and hate the kill waits for protection when protection is at hand (Grand Abolisher,
 *       Silence, Orim's Chant).</li>
 *   <li>The Scepter takes Orim's Chant first and is activated in the opponent's upkeep.</li>
 *   <li>Symmetric locks (Winter Orb, Static Orb, Tangle Wire, Trinisphere) only against swarm and aggro that is not
 *       burn.</li>
 * </ul>
 * The pilot is active only for a player whose commander is Oswald Fiddlebender. Set the system property
 * {@code oswald.log} to print its decisions.
 */
public final class OswaldPilot {
    private OswaldPilot() {
    }

    public static final String OSWALD = "Oswald Fiddlebender";
    static final String SERVANT = "Painter's Servant";
    static final String GRINDSTONE = "Grindstone";
    static final String SCEPTER = "Isochron Scepter";
    static final String CHANT = "Orim's Chant";
    static final String SILENCE = "Silence";
    static final String ABOLISHER = "Grand Abolisher";

    /** What goes under the Scepter, best first. */
    static final List<String> IMPRINT_ORDER = Arrays.asList(CHANT, SILENCE, "Swords to Plowshares", "Path to Exile",
            "Erode", "Mana Tithe");
    static final Set<String> SYMMETRIC_LOCKS = new HashSet<>(Arrays.asList("Winter Orb", "Static Orb", "Tangle Wire",
            "Trinisphere", "Winter Moon"));
    static final String SANCTUARY = "Island Sanctuary";
    static final String REVERENCE = "Reverence";
    static final Set<String> COMBAT_LOCKS = new HashSet<>(Arrays.asList("Ensnaring Bridge", "Moat", SANCTUARY, REVERENCE));
    static final Set<String> PROTECTION = new HashSet<>(Arrays.asList("Giver of Runes", ABOLISHER, "Lavaspur Boots",
            "Ranger-Captain of Eos", "Defense Grid", "Mother of Runes", "Benevolent Bodyguard", "Lightning Greaves",
            "Swiftfoot Boots", "Voice of Victory"));
    static final Set<String> CHEAP_FODDER = new HashSet<>(Arrays.asList("Clue", "Servo", "Tormod's Crypt", "Shield Sphere",
            "Phyrexian Walker", "Codex Shredder", "Ichor Wellspring", "Servo Schematic", "Arcum's Astrolabe", "Ornithopter",
            "Nesting Bot", "Clown Car", "Phyrexian Mite", "Food", "Treasure", "Borg", "Prized Statue", "Gleaming Barrier",
            "Assembly Specialist"));
    /** Auras that leave the creature on the table without its abilities: on a commander it never goes back to the command zone */
    static final List<String> COMMANDER_AURAS = Arrays.asList("Darksteel Mutation", "Swift Reconfiguration");
    /** Commanders that hurt us without attacking (triggers, tap abilities): Swift Reconfiguration does not stop them. */
    static final Set<String> NOT_BY_ATTACK = new HashSet<>(Arrays.asList("The Great Goblin", "Krenko, Mob Boss"));

    /** Per opponent (by commander): our cards that helped most in rounds m63, m66, m70, and their cards that weighed most in our losses. */
    static final Map<String, List<List<String>>> PRIORITY = new java.util.HashMap<>();
    static {
        PRIORITY.put("Aang, Swift Savior", Arrays.asList(Arrays.asList("Ornithopter"), Arrays.asList("Ocelot Pride", "Vendilion Clique", "Palace Jailer", "Stern Scolding", "Cat Token", "Brazen Borrower")));
        PRIORITY.put("Aerid Konstrari", Arrays.asList(Arrays.asList("Pithing Needle", "Nesting Bot", "Ghost Vacuum", "Assembly Specialist"), Arrays.asList("Lightning Bolt", "Haywire Mite", "Surrak, Elusive Hunter", "Detective's Phoenix")));
        PRIORITY.put("Aminatou, the Fateshifter", Arrays.asList(Arrays.asList("Grand Abolisher", "Giver of Runes", "Tezzeret, Cruel Captain"), Arrays.asList("Witch Enchanter", "Abhorrent Oculus", "Wan Shi Tong, Librarian", "Enlightened Tutor", "True-Name Nemesis")));
        PRIORITY.put("Aragorn, King of Gondor", Arrays.asList(Arrays.asList("Swift Reconfiguration", "Darksteel Mutation", "Erode", "Swords to Plowshares", "Mithril Coat", "Defense Grid", "Pithing Needle", "Grand Abolisher"), Arrays.asList("Hexing Squelcher", "Counterspell", "Teferi, Time Raveler", "Detective's Phoenix", "Cat Warrior Token")));
        PRIORITY.put("Asmoranomardicadaistinaculdacar", Arrays.asList(Arrays.asList("On Thin Ice", "Shield Sphere", "Prized Statue", "Ensnaring Bridge"), Arrays.asList("Kroxa, Titan of Death's Hunger", "Spider-Punk", "Detective's Phoenix", "Carnage Interpreter", "Moonshadow", "Screaming Nemesis")));
        PRIORITY.put("Atraxa, Grand Unifier", Arrays.asList(Arrays.asList("Winter Moon", "Null Elemental Blast", "Disruptor Flute", "Swift Reconfiguration", "Darksteel Mutation", "Voice of Victory", "Silence"), Arrays.asList("Jace, Wielder of Mysteries", "Tainted Pact", "Demonic Tutor", "Soldier Token", "Pilot Token")));
        PRIORITY.put("Azusa, Lost but Seeking", Arrays.asList(Arrays.asList("Thraben Inspector", "Shield Sphere", "Ethersworn Canonist", "Novice Inspector"), Arrays.asList("World Breaker", "Burgeoning", "Anticausal Vestige", "Emeritus of Abundance", "Moloid")));
        PRIORITY.put("Brigid, Clachan's Heart", Arrays.asList(Arrays.asList("Walking Ballista", "Nesting Bot", "Phyrexian Walker", "Shield Sphere"), Arrays.asList("Llanowar Elves", "Avacyn's Pilgrim", "Swords to Plowshares", "Elvish Mystic", "Brigid, Doun's Mind", "Kithkin Token", "Keen-Eyed Curator")));
        PRIORITY.put("Cloud, Midgar Mercenary", Arrays.asList(Arrays.asList("Ranger-Captain of Eos", "Assembly Specialist", "Thraben Inspector", "Tezzeret, Cruel Captain"), Arrays.asList("Sword of Fire and Ice", "Voice of Victory", "Benevolent Bodyguard", "Puresteel Paladin", "Cat Token")));
        PRIORITY.put("Deadpool, Trading Card", Arrays.asList(Arrays.asList("Gleaming Barrier", "Meekstone", "Mithril Coat", "Pithing Needle"), Arrays.asList("Ghostfire Slice", "Synth Eradicator", "Kellogg, Dangerous Mind")));
        PRIORITY.put("Ellie, Brick Master", Arrays.asList(Arrays.asList("Tangle Wire", "Phyrexian Walker", "Gleaming Barrier", "Novice Inspector"), Arrays.asList("Claim", "Stadium Headliner", "Snarling Gorehound", "Sephiroth, Fabled SOLDIER", "Emperor of Bones")));
        PRIORITY.put("Ellie, Vengeful Hunter", Arrays.asList(Arrays.asList("Tangle Wire", "Phyrexian Walker", "Gleaming Barrier", "Novice Inspector"), Arrays.asList("Claim", "Stadium Headliner", "Snarling Gorehound", "Sephiroth, Fabled SOLDIER", "Emperor of Bones")));
        PRIORITY.put("Emry, Lurker of the Loch", Arrays.asList(Arrays.asList("Nesting Bot", "Silence", "Swift Reconfiguration", "Hope of Ghirapur"), Arrays.asList("Grindstone", "Aether Spellbomb", "Chromatic Star", "Welding Jar", "Kappa Cannoneer", "Construct Token")));
        PRIORITY.put("Geist of Saint Traft", Arrays.asList(Arrays.asList("Reverence", "Ensnaring Bridge", "Esper Sentinel", "Assembly Specialist", "Ornithopter", "Pithing Needle"), Arrays.asList("Mental Misstep", "Static Prison", "Wash Away", "Angel Token", "Wan Shi Tong, Librarian")));
        PRIORITY.put("Glarb, Calamity's Augur", Arrays.asList(Arrays.asList("Mother of Runes", "Hardlight Containment", "Ranger-Captain of Eos", "Giver of Runes"), Arrays.asList("Brainsurge", "Jace, Wielder of Mysteries", "Fire Nation Occupation", "Doctor Doom, Unrivaled", "Soldier Token")));
        PRIORITY.put("The Great Goblin", Arrays.asList(Arrays.asList("Crystal Barricade", "Darksteel Mutation", "Swords to Plowshares", "Shield Sphere", "Esper Sentinel", "Tezzeret, Cruel Captain"), Arrays.asList("Molten Collapse", "Broadside Bombardiers", "Boggart Cursecrafter", "Goblin Token", "Goblin Guide")));
        PRIORITY.put("Grist, the Hunger Tide", Arrays.asList(Arrays.asList("Silence", "On Thin Ice", "Hardlight Containment", "Ghost Vacuum"), Arrays.asList("Barrowgoyf", "Animate Dead", "Hogaak, Arisen Necropolis", "Enroot", "Insect Token", "Carnivorous Cultivator")));
        PRIORITY.put("Kraum, Ludevic's Opus", Arrays.asList(Arrays.asList("Prized Statue", "Moat", SANCTUARY, REVERENCE, "Mithril Coat", "Thraben Inspector"), Arrays.asList("Thopter Token", "Detective's Phoenix")));
        PRIORITY.put("Yoshimaru, Ever Faithful", Arrays.asList(Arrays.asList("Prized Statue", "Moat", SANCTUARY, REVERENCE, "Mithril Coat", "Thraben Inspector"), Arrays.asList("Thopter Token", "Detective's Phoenix")));
        PRIORITY.put("Krenko, Mob Boss", Arrays.asList(Arrays.asList("Tezzeret, Cruel Captain", "Tangle Wire", "Novice Inspector", "Swords to Plowshares"), Arrays.asList("Battle Squadron", "Goblin King", "Mizzium Mortars", "Legion Warboss", "Goblin Token")));
        PRIORITY.put("Lier, Disciple of the Drowned", Arrays.asList(Arrays.asList(), Arrays.asList()));
        PRIORITY.put("Light-Paws, Emperor's Voice", Arrays.asList(Arrays.asList("Ornithopter", "Cathedral Membrane", "Swift Reconfiguration", "Swords to Plowshares"), Arrays.asList("Sheltered by Ghosts", "Military Discipline", "Idolized", "Selfless Savior", "Warrior Token")));
        PRIORITY.put("Magda, Brazen Outlaw", Arrays.asList(Arrays.asList("Moat", SANCTUARY, REVERENCE, "Phyrexian Walker", "Pithing Needle", "Assembly Specialist"), Arrays.asList("Dwarven Grunt", "Knuckles the Echidna", "Dwarf Token")));
        PRIORITY.put("Malcolm, Alluring Scoundrel", Arrays.asList(Arrays.asList("Hope of Ghirapur", "Mana Web", "Market Gnome"), Arrays.asList("The Wondrous Wasp", "Chandra, Chill of Compliance", "Vedalken Shackles", "Unable to Scream", "Wan Shi Tong, Librarian")));
        PRIORITY.put("Muxus, Goblin Grandee", Arrays.asList(Arrays.asList("Arcum's Astrolabe", "Shield Sphere", "Nesting Bot", "Giver of Runes"), Arrays.asList("Howlsquad Heavy", "Goblin King", "Lightning Bolt", "Goblin Token", "Changeling Berserker")));
        PRIORITY.put("Nissa, Resurgent Animist", Arrays.asList(Arrays.asList("Mother of Runes", "Swift Reconfiguration", "Pithing Needle", "Expedition Map"), Arrays.asList("Nature's Rhythm", "Spatial Contortion", "Lumra, Bellow of the Woods", "Springheart Nantuko", "Primeval Titan", "Insect Token")));
        PRIORITY.put("Phelia, Exuberant Shepherd", Arrays.asList(Arrays.asList("Phyrexian Walker", "Swift Reconfiguration", "Mother of Runes", "Novice Inspector"), Arrays.asList("On Thin Ice", "Glimmer Lens", "Benevolent Bodyguard", "Solitude", "Rebel Token", "Summon: Yojimbo")));
        PRIORITY.put("Phlage, Titan of Fire's Fury", Arrays.asList(Arrays.asList("Thraben Inspector", "Tangle Wire", "Tezzeret, Cruel Captain", "Novice Inspector"), Arrays.asList("Hexing Squelcher", "Cat Warrior Token", "Cat Token", "Dragon's Rage Channeler")));
        PRIORITY.put("Quintorius, History Chaser", Arrays.asList(Arrays.asList("Rest in Peace", "Ghost Vacuum", "Pithing Needle", "Walking Ballista", "Market Gnome", "Silence"), Arrays.asList("Swords to Plowshares", "On Thin Ice", "On Wings of Gold", "Hexing Squelcher", "Spirit Token", "Human Knight Token", "Timeless Dragon")));
        PRIORITY.put("Raph & Mikey, Troublemakers", Arrays.asList(Arrays.asList("Swift Reconfiguration", "Darksteel Mutation", "Swords to Plowshares", "Erode", "Ensnaring Bridge", "Dusk Rose Reliquary", "Bubble Matrix", "Pithing Needle"), Arrays.asList("Worldspine Wurm", "Galactus, Devourer of Worlds")));
        PRIORITY.put("Satya, Aetherflux Genius", Arrays.asList(Arrays.asList("Voice of Victory", "Swift Reconfiguration", "Assembly Specialist", "Arcum's Astrolabe"), Arrays.asList("Forth Eorlingas!", "Lightning Runner", "Ajani, Nacatl Pariah", "Cat Warrior Token", "Hexing Squelcher")));
        PRIORITY.put("Slimefoot and Squee", Arrays.asList(Arrays.asList("Meekstone", "Tangle Wire", "Phyrexian Walker", "Market Gnome"), Arrays.asList("Utopia Sprawl", "Saproling Token", "Barrowgoyf")));
        PRIORITY.put("Tannuk, Memorial Ensign", Arrays.asList(Arrays.asList("Esper Sentinel", "Thraben Inspector", "Assembly Specialist", "Gleaming Barrier"), Arrays.asList("Spitfire Lagac", "Entish Restoration", "Crop Rotation", "Chandra, Torch of Defiance", "Dryad Arbor", "Insect Token")));
        PRIORITY.put("Tasigur, the Golden Fang", Arrays.asList(Arrays.asList("Mana Web", "Ensnaring Bridge"), Arrays.asList("Jace, Wielder of Mysteries", "Archmage's Charm", "Counterspell", "Soldier Token", "Cactus Preserve")));
        PRIORITY.put("Terra, Magical Adept", Arrays.asList(Arrays.asList("Tangle Wire", "Defense Grid", "Novice Inspector", "Assembly Specialist"), Arrays.asList("Acererak the Archlich", "Aluren", "Atraxa, Grand Unifier", "Angel of Indemnity")));
        PRIORITY.put("Tifa Lockhart", Arrays.asList(Arrays.asList("Market Gnome", "Dusk Rose Reliquary", "Nesting Bot", "Esper Sentinel"), Arrays.asList("Elvish Reclaimer", "Ranger's Guile", "Frenzied Baloth", "Skyclave Pick-Axe", "Inkmoth Nexus")));
        PRIORITY.put("Toph, Greatest Earthbender", Arrays.asList(Arrays.asList("Swords to Plowshares", "Ensnaring Bridge", "Gleaming Barrier", "Meekstone"), Arrays.asList("Wrenn and Six", "Mountain", "Scythecat Cub")));
        PRIORITY.put("Ureni, the Song Unending", Arrays.asList(Arrays.asList("Ensnaring Bridge", "Silence", "Prized Statue", "Cathedral Membrane"), Arrays.asList("Minsc & Boo, Timeless Heroes", "Seething Song", "Utopia Sprawl", "Boo", "Woodfall Primus")));
        PRIORITY.put("Uro, Titan of Nature's Wrath", Arrays.asList(Arrays.asList("Novice Inspector", "Nesting Bot", "Ornithopter", "Mana Web"), Arrays.asList("Preordain", "Into the Flood Maw", "Intuition", "Lose Focus", "Giver of Runes", "Food Token", "Insect Token")));
        PRIORITY.put("Zurgo Bellstriker", Arrays.asList(Arrays.asList("Market Gnome", "Crystal Barricade", "Voice of Victory", "Thraben Inspector"), Arrays.asList("Monk Token", "Thopter Token")));
    }

    /** Our cards that this opponent fears most (index 0) and its cards that beat us most (index 1). */
    /**
     * Rules learned from the thoughts (tools/impara_pensieri.py over 1150 games) and approved by Simone on 2026-12-25.
     * Per commander faced: the cards to play first and the cards to leave alone. Document: "Regole imparate e approvate".
     */
    static final Map<String, List<String>> LEARNED_FIRST = new java.util.HashMap<>();
    static final Map<String, List<String>> LEARNED_AVOID = new java.util.HashMap<>();
    static {
        LEARNED_FIRST.put("The Great Goblin", Arrays.asList("Giver of Runes", "Loran's Escape", "Ensnaring Bridge", "Painter's Servant"));
        LEARNED_AVOID.put("The Great Goblin", Arrays.asList("Mithril Coat"));
        for (final String k : Arrays.asList("Kraum, Ludevic's Opus", "Yoshimaru, Ever Faithful")) {
            LEARNED_FIRST.put(k, Arrays.asList("Painter's Servant", "Tangle Wire"));
            LEARNED_AVOID.put(k, Arrays.asList("Glass Casket"));
        }
        LEARNED_FIRST.put("Geist of Saint Traft", Arrays.asList("Pithing Needle"));
        LEARNED_AVOID.put("Geist of Saint Traft", Arrays.asList("Hope of Ghirapur"));
        LEARNED_FIRST.put("Quintorius, History Chaser", Arrays.asList("Portable Hole", OSWALD));
        LEARNED_FIRST.put("Phlage, Titan of Fire's Fury", Arrays.asList("Tangle Wire"));
        LEARNED_FIRST.put("Malcolm, Alluring Scoundrel", Arrays.asList("Tangle Wire"));
        LEARNED_AVOID.put("Azusa, Lost but Seeking", Arrays.asList("Meekstone"));
        LEARNED_AVOID.put("Krenko, Mob Boss", Arrays.asList("Meekstone"));
    }

    static boolean learnedRule(final Player ai, final Map<String, List<String>> rules, final String card) {
        if (OppRead.BLIND) {
            return false;
        }
        for (final Card c : opponent(ai).getCommanders()) {
            if (rules.getOrDefault(c.getName(), Collections.emptyList()).contains(card)) {
                return true;
            }
        }
        return false;
    }

    static List<String> priority(final Player ai, final int which) {
        if (OppRead.BLIND) {
            return Collections.emptyList();
        }
        for (final Card c : opponent(ai).getCommanders()) {
            final List<List<String>> p = PRIORITY.get(c.getName());
            if (p != null) {
                return p.get(which);
            }
        }
        return Collections.emptyList();
    }

    /** A creature of theirs that, by the games played, beats us like a commander does. */
    static boolean isThreat(final Player ai, final Card c) {
        if (AGENT.equals(c.getName()) && c.isCreature()) {
            return true; // while it is there every search of ours is theirs
        }
        return c.isCreature() && !c.isToken() && c.getNetPower() >= 3 && priority(ai, 1).contains(c.getName());
    }

    static final String AGENT = "Opposition Agent";

    /** Opposition Agent on their side: what we search for is exiled and they may play it. No search until it is gone. */
    static boolean agentWatches(final Player ai) {
        for (final Card c : opponent(ai).getCardsIn(ZoneType.Battlefield)) {
            if (AGENT.equals(c.getName())) {
                return true;
            }
        }
        return false;
    }

    private static final boolean LOG = System.getProperty("oswald.log") != null;

    static void log(final Player ai, final String what) {
        if (ai.getGame().isSimulationCopy()) {
            return; // a rollout of the Monte Carlo search, not the real game
        }
        if (LOG) {
            final Game g = ai.getGame();
            System.out.println("[Oswald] T" + g.getPhaseHandler().getTurn() + " " + what);
        }
        VetoLog.note(ai, "oswald | " + what);
    }

    // ------------------------------------------------------------------------------------ who is playing

    public static boolean active(final Player ai) {
        if (ai == null || !MetaPilot.enabled) {
            return false;
        }
        for (final Card c : ai.getCommanders()) {
            if (OSWALD.equals(c.getName()) || ZIRDA.equals(c.getName())) {
                return true; // Zirda: the red-white build of the same deck, with Oswald among the 99
            }
        }
        return false;
    }

    /** What the opponent's list is about, read once per game from all of its cards (the metagame lists are known). */
    static final class Opp {
        int counters, burn, creatures, cheapCreatures, artifactHate, graveyard, removal, colors, dorks;
        /** Creatures come out of the library (Muxus, Goblin Grandee): Grafdigger's Cage stops them. */
        boolean fromLibrary;
        String mainColor;
        /** Opponent's cards seen when this was read; -1 when it comes from the whole list. */
        int known;

        int fatties;
        /** Creature profile of the deck: power 2 or less (Reverence), 3 or more (Meekstone), flying, haste (Authority). */
        int small, big, flyers, haste;
        /** Nonbasic lands in their deck: with three colours or more on them Winter Moon is the first search. */
        int nonbasics;

        /** Most of their creatures have power 2 or less: Reverence alone holds most of the deck. */
        boolean smallDeck() {
            return creatures >= 8 && small * 3 >= creatures * 2;
        }

        /** Most of their creatures have power 3 or more: Meekstone and the Bridge, Reverence only with the Bridge. */
        boolean bigDeck() {
            return creatures >= 6 && big * 2 >= creatures;
        }

        /** Few creatures, but huge ones put in early with rituals or cheats (Raph & Mikey, Azusa): Moat and Bridge first. */
        boolean fattyDeck() {
            return fatties >= 2 && creatures <= 12;
        }

        boolean counterDeck() {
            return counters >= 3;
        }

        boolean burnDeck() {
            return burn >= 4;
        }

        /** Tasigur, Aragorn, Phelia: Oswald rarely survives a turn without haste or a guard. */
        boolean removalDeck() {
            return removal >= 9;
        }

        boolean swarmOrAggro() {
            return creatures >= 20 || cheapCreatures >= 14;
        }

        /** Plan A: an aggro deck with few answers, so the kill comes first and unprotected. */
        boolean comboFirst() {
            return swarmOrAggro() && !removalDeck() && !burnDeck() && !counterDeck();
        }

        boolean hate() {
            return counterDeck() || artifactHate >= 2;
        }

        /** Hard control (Atraxa, Uro): many counters, few creatures. Pressure without spells and the Scepter beat it. */
        boolean controlDeck() {
            return counterDeck() && creatures <= 14;
        }

        boolean graveyardDeck() {
            return graveyard >= 1;
        }

        /**
         * Winter Moon hurts: three colours or more on nonbasic lands (Atraxa, Tasigur), or two colours without creatures
         * that make mana. Mono-coloured decks and decks full of mana creatures (Grist, Magda, Azusa) shrug it off.
         */
        boolean greedyMana() {
            return colors >= 3 && dorks < 8 || colors == 2 && dorks < 4;
        }

        /** Simone: against a deck of many colours on many nonbasic lands Oswald looks for Winter Moon at once. */
        boolean moonDeck() {
            return colors >= 3 && nonbasics >= 15 && dorks < 8;
        }

        @Override
        public String toString() {
            return "counters=" + counters + " burn=" + burn + " creatures=" + creatures + " cheap=" + cheapCreatures
                    + " artifactHate=" + artifactHate + " graveyard=" + graveyard + " removal=" + removal + " color=" + mainColor + " colors=" + colors + " dorks=" + dorks
                    + (swarmOrAggro() ? " SWARM/AGGRO" : "") + (burnDeck() ? " BURN" : "") + (counterDeck() ? " COUNTERS" : "")
                    + (removalDeck() ? " REMOVAL" : "");
        }
    }

    /** Keyed by the game (players compare by id, which repeats from one game to the next). */
    private static final Map<Game, Opp> OPP = Collections.synchronizedMap(new WeakHashMap<>());

    static Player opponent(final Player ai) {
        return ai.getStrongestOpponent();
    }

    static Opp opp(final Player ai) {
        final Game g = ai.getGame();
        final Player o = opponent(ai);
        final boolean read = OppRead.ON && !o.getCommanders().isEmpty();
        if (read) {
            OppRead.look(g, o);
        }
        // the whole list never changes; a reading does with every new card the opponent shows
        final int known = read ? OppRead.seen(o).size() : -1;
        Opp p = OPP.get(g);
        if (p != null && p.known == known) {
            return p;
        }
        final Tally t = new Tally();
        if (read) {
            for (final Map.Entry<String, Double> e : OppRead.expected(o).entrySet()) {
                final double[] traits = OppRead.traits(e.getKey(), g);
                if (traits != null) {
                    t.add(traits, e.getValue());
                }
            }
        } else {
            for (final Card c : o.getAllCards()) {
                t.add(Tally.traits(c), 1);
            }
        }
        final Opp before = p;
        p = t.opp();
        p.known = known;
        OPP.put(g, p);
        if (before == null || !before.toString().equals(p.toString())) {
            String more = "";
            if (read) {
                final double[] left = OppRead.answersLeft(o);
                more = String.format(java.util.Locale.ROOT, " | answers left: %.1f counters, %.1f removal; counter in hand now %.0f%%",
                        left[0], left[1], 100 * OppRead.counterOdds(o));
            }
            log(ai, "opponent " + o.getName() + (read ? " (read, " + known + " cards seen): " : ": ") + p + more);
        }
        return p;
    }

    /** Adds up what a deck holds, each card with the probability that it is there (1 for a card that is known). */
    static final class Tally {
        private static final int COLORS = 0, COUNTERS = 5, BURN = 6, CREATURES = 7, CHEAP = 8, ARTIFACT_HATE = 9, GRAVEYARD = 10,
                REMOVAL = 11, DORKS = 12, FATTIES = 13, SMALL = 14, BIG = 15, FLYERS = 16, HASTE = 17, NONBASICS = 18,
                FROM_LIBRARY = 19, SIZE = 20;
        private final double[] sum = new double[SIZE];

        /** What one card counts for: 1 for each group it belongs to. */
        static double[] traits(final Card c) {
            final double[] t = new double[SIZE];
            if (c.isLand() && !c.isToken() && !c.isBasicLand()) {
                t[NONBASICS] = 1;
            }
            if (c.isToken() || c.isLand()) {
                return t;
            }
            for (int i = 0; i < 5; i++) {
                t[COLORS + i] = c.getColor().hasAnyColor(forge.card.MagicColor.WUBRG[i]) ? 1 : 0;
            }
            if (c.isCreature()) {
                t[CREATURES] = 1;
                t[DORKS] = c.getManaAbilities().isEmpty() ? 0 : 1;
                t[FATTIES] = c.getBasePower() >= 7 ? 1 : 0; // Galactus, the Eldrazi: few creatures, each one kills in three hits
                t[c.getBasePower() <= 2 ? SMALL : BIG] = 1;
                t[FLYERS] = c.hasKeyword(Keyword.FLYING) ? 1 : 0;
                t[HASTE] = c.hasKeyword(Keyword.HASTE) ? 1 : 0;
                t[CHEAP] = c.getCMC() <= 2 ? 1 : 0;
            }
            t[FROM_LIBRARY] = "Muxus, Goblin Grandee".equals(c.getName()) ? 1 : 0;
            t[GRAVEYARD] = c.hasKeyword(Keyword.ESCAPE) ? 1 : 0;
            boolean counter = false, damage = false, artifact = false, kills = false;
            for (final SpellAbility sa : c.getSpellAbilities()) {
                for (SpellAbility s = sa; s != null; s = s.getSubAbility()) {
                    if (s.getApi() == ApiType.Counter) {
                        counter = true;
                    } else if (s.getApi() == ApiType.DealDamage && (c.isInstant() || c.isSorcery())) {
                        damage = true;
                        kills = true;
                    } else if ((s.getApi() == ApiType.Destroy || s.getApi() == ApiType.ChangeZone)
                            && (c.isInstant() || c.isSorcery()) && s.usesTargeting()
                            && (s.getParamOrDefault("ValidTgts", "").contains("Creature")
                                    || s.getParamOrDefault("ValidTgts", "").contains("Permanent"))) {
                        kills = true;
                    } else if ((s.getApi() == ApiType.DestroyAll || s.getApi() == ApiType.DamageAll
                            || s.getApi() == ApiType.Sacrifice) && (c.isInstant() || c.isSorcery())) {
                        kills = true;
                    } else if ((s.getApi() == ApiType.Destroy || s.getApi() == ApiType.ChangeZone || s.getApi() == ApiType.Sacrifice)
                            && s.getParamOrDefault("ValidTgts", "").contains("Artifact")) {
                        artifact = true;
                    }
                }
            }
            t[COUNTERS] = counter ? 1 : 0;
            t[BURN] = damage ? 1 : 0;
            t[ARTIFACT_HATE] = artifact ? 1 : 0;
            t[REMOVAL] = kills ? 1 : 0;
            return t;
        }

        void add(final double[] traits, final double w) {
            for (int i = 0; i < SIZE; i++) {
                sum[i] += traits[i] * w;
            }
        }

        private int count(final int trait) {
            return (int) Math.round(sum[trait]);
        }

        Opp opp() {
            final Opp p = new Opp();
            p.counters = count(COUNTERS);
            p.burn = count(BURN);
            p.creatures = count(CREATURES);
            p.cheapCreatures = count(CHEAP);
            p.artifactHate = count(ARTIFACT_HATE);
            p.graveyard = count(GRAVEYARD);
            p.removal = count(REMOVAL);
            p.dorks = count(DORKS);
            p.fatties = count(FATTIES);
            p.small = count(SMALL);
            p.big = count(BIG);
            p.flyers = count(FLYERS);
            p.haste = count(HASTE);
            p.nonbasics = count(NONBASICS);
            p.fromLibrary = sum[FROM_LIBRARY] >= 0.5;
            int main = 0;
            for (int i = 0; i < 5; i++) {
                p.colors += count(COLORS + i) >= 5 ? 1 : 0;
                main = sum[COLORS + i] > sum[COLORS + main] ? i : main;
            }
            p.mainColor = forge.card.MagicColor.toLongString(forge.card.MagicColor.WUBRG[main]);
            return p;
        }
    }

    // ------------------------------------------------------------------------------------ helpers

    static Card named(final CardCollectionView cards, final String name) {
        for (final Card c : cards) {
            if (name.equals(c.getName())) {
                return c;
            }
        }
        return null;
    }

    static Card mine(final Player ai, final String name) {
        return named(ai.getCardsIn(ZoneType.Battlefield), name);
    }

    static Card inHand(final Player ai, final String name) {
        return named(ai.getCardsIn(ZoneType.Hand), name);
    }

    static boolean have(final Player ai, final String name) {
        return mine(ai, name) != null || inHand(ai, name) != null;
    }

    static boolean playable(final Player ai, final SpellAbility sa) {
        sa.setActivatingPlayer(ai);
        try {
            return sa.canPlay() && ComputerUtilCost.canPayCost(sa, ai, false);
        } catch (final RuntimeException e) {
            return false;
        }
    }

    static boolean opponentCantCast(final Player ai) {
        for (final Card c : ai.getGame().getCardsIn(ZoneType.Command)) {
            final String n = c.getName();
            if ((n.startsWith(SILENCE) || n.startsWith(CHANT)) && ai.equals(c.getController())) {
                return true; // the effect of Silence or Orim's Chant this turn
            }
        }
        final Card flail = mine(ai, FLAIL);
        if (flail != null && flail.getEquipping() != null && ai.getGame().getPhaseHandler().isPlayerTurn(ai)) {
            return true; // Conqueror's Flail on a creature: no spells of the opponent in the pilot's turn
        }
        return false;
    }

    /** The kill (or the cast of its last piece) is safe from counters and instant removal right now. */
    static boolean protectedNow(final Player ai) {
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (opponentCantCast(ai)) {
            return true;
        }
        if (ph.isPlayerTurn(ai) && (mine(ai, ABOLISHER) != null || mine(ai, "Voice of Victory") != null)) {
            return true;
        }
        if (mine(ai, "Defense Grid") != null) {
            // with the Grid every answer costs three more: three untapped lands or fewer answer nothing
            int open = 0;
            for (final Card c : opponent(ai).getCardsIn(ZoneType.Battlefield)) {
                open += c.isLand() && !c.isTapped() ? 1 : 0;
            }
            if (ph.isPlayerTurn(ai) && open <= 3) {
                return true;
            }
        }
        // no untapped land and no free spell on the other side
        for (final Card c : opponent(ai).getCardsIn(ZoneType.Battlefield)) {
            if (c.isLand() && !c.isTapped()) {
                return false;
            }
        }
        return true;
    }

    static SpellAbility abilityOf(final List<SpellAbility> all, final Card host, final ApiType api) {
        for (final SpellAbility sa : all) {
            if (sa != null && host.equals(sa.getHostCard()) && (api == null || sa.getApi() == api)) {
                return sa;
            }
        }
        return null;
    }

    static SpellAbility spellOf(final List<SpellAbility> all, final String name) {
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h != null && sa.isSpell() && name.equals(h.getName()) && h.isInZone(ZoneType.Hand)) {
                return sa;
            }
        }
        return null;
    }

    static boolean targetOpponent(final Player ai, final SpellAbility sa) {
        if (!sa.usesTargeting()) {
            return true;
        }
        sa.resetTargets();
        final Player o = opponent(ai);
        return sa.canTarget(o) && sa.getTargets().add(o);
    }

    // ------------------------------------------------------------------------------------ what to play

    /**
     * The play the pilot insists on, or null to leave the choice to the rest of the AI.
     */
    public static SpellAbility sureCast(final Player ai, final List<SpellAbility> all) {
        final SpellAbility sa = plannedCast(ai, all);
        return sa != null && scepterNeedsTheMana(ai, sa) ? null : sa;
    }

    /** With Orim's Chant or Silence under the Scepter, nothing in the own turn takes the last two mana (but the kill). */
    static boolean scepterNeedsTheMana(final Player ai, final SpellAbility sa) {
        final Card h = sa.getHostCard();
        final boolean forOswald = h != null && OSWALD.equals(h.getName()) && sa.isSpell() && shieldUnderScepter(ai)
                && shieldDeck(opp(ai));
        if (h == null || !(scepterLockReady(ai) || scepterGuards(ai) || forOswald)
                || !ai.getGame().getPhaseHandler().isPlayerTurn(ai) || sa.isManaAbility()
                || sa.getPayCosts() == null || sa.getPayCosts().getTotalMana() == null) {
            return false;
        }
        final String n = h.getName();
        if (GRINDSTONE.equals(n) || SERVANT.equals(n) || SCEPTER.equals(n) || CHANT.equals(n) || SILENCE.equals(n)
                || ABOLISHER.equals(n) || OSWALD.equals(n) && !forOswald && (sa.isSpell() || comboTurn(ai))) {
            return false; // Oswald climbs past the reserve only when he goes for the missing piece of the kill
        }
        final int cost = sa.getPayCosts().getTotalMana().getCMC();
        return cost > 0 && untappedMana(ai) - cost < scepterCost(ai);
    }

    /** Mana still untapped (the estimate of the rest of the AI also counts the lands that are tapped already). */
    static int untappedMana(final Player ai) {
        int n = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            if (c.isTapped() || c.getManaAbilities().isEmpty() || c.isCreature() && c.isSick()) {
                continue;
            }
            boolean free = false; // a filter (Arcum's Astrolabe) makes no mana of its own
            for (final SpellAbility ma : c.getManaAbilities()) {
                free |= ma.getPayCosts() == null || !ma.getPayCosts().hasManaCost();
            }
            n += free ? 1 : 0;
        }
        return n;
    }

    /** One half of the kill is on the table and Oswald can go for the other: this turn the combo comes first. */
    static boolean comboTurn(final Player ai) {
        return mine(ai, SERVANT) != null || mine(ai, GRINDSTONE) != null;
    }

    /**
     * Mana Web comes down where it bites: against decks that hold mana up for counterspells, and against decks full
     * of instant removal. Against the others it stays in the hand, unless Oswald needs a three-mana artifact as the
     * step to a four-mana one he wants (Bubble Matrix) and has no other.
     */
    static boolean webTime(final Player ai, final Opp opp) {
        if (opp.counterDeck() || opp.controlDeck()) {
            return true;
        }
        if (mine(ai, OSWALD) == null) {
            return false;
        }
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            if (c.isArtifact() && !c.isLand() && c.getCMC() == 3 && keep(ai, c, opp) < 50) {
                return false; // another step is there already
            }
        }
        for (final Card c : ai.getCardsIn(ZoneType.Library)) {
            if (c.isArtifact() && c.getCMC() == 4 && want(ai, c, opp) >= 60) {
                return true;
            }
        }
        return false;
    }

    /** Two mana for the Scepter; five under the own Defense Grid, which taxes the copy cast in the opponent's turn. */
    static int scepterCost(final Player ai) {
        return mine(ai, "Defense Grid") != null ? 5 : 2;
    }

    /**
     * Defense Grid protects the turn of the kill and taxes everything the pilot does in the opponent's turn (the
     * Scepter, the instants that save a piece). With the Scepter lock on the table or coming it stays in the hand,
     * or feeds Oswald, until both halves of the kill are there.
     */
    static boolean gridWaits(final Player ai) {
        final boolean lock = scepterLockReady(ai) || have(ai, SCEPTER) && (inHand(ai, CHANT) != null || inHand(ai, SILENCE) != null);
        return lock && !(have(ai, SERVANT) && have(ai, GRINDSTONE));
    }

    static SpellAbility plannedCast(final Player ai, final List<SpellAbility> all) {
        if (!active(ai) || all == null || all.isEmpty()) {
            return null;
        }
        final Game g0 = ai.getGame();
        final String forced = OswaldBranch.takeForcedPlay(g0, ai);
        if (forced != null) {
            final SpellAbility s = spellOf(all, forced); // a copy of the study: the cast under test
            if (s != null && playable(ai, s)) {
                OswaldBranch.used(g0);
                return s;
            }
        }
        SpellAbility pick = plannedCastPilot(ai, all);
        final PhaseHandler ph0 = g0.getPhaseHandler();
        final SpellAbility instead = waitVsCreatures(ai, all, pick);
        if (instead != null) {
            log(ai, "WAIT " + pick.getHostCard().getName() + " against a creature deck: first " + instead.getHostCard().getName());
            pick.setActivatingPlayer(ai);
            pick = instead;
        }
        if (pick != null && pick.isSpell() && pick.getHostCard() != null && pick.getHostCard().isInZone(ZoneType.Hand)
                && !pick.getHostCard().isLand() && g0.getStack().isEmpty() && ph0.isPlayerTurn(ai) && ph0.is(PhaseType.MAIN1)
                && OswaldBranch.activePlay(g0)) {
            final Opp opp = opp(ai);
            final List<Card> others = new ArrayList<>();
            final Set<String> seen = new HashSet<>();
            seen.add(pick.getHostCard().getName());
            for (final SpellAbility s : all) {
                final Card h = s == null ? null : s.getHostCard();
                if (h != null && s.isSpell() && h.isInZone(ZoneType.Hand) && !h.isLand() && seen.add(h.getName()) && playable(ai, s)) {
                    others.add(h);
                }
            }
            others.sort((a, b) -> Integer.compare(want(ai, b, opp), want(ai, a, opp)));
            final List<String> first = new ArrayList<>();
            first.add(pick.getHostCard().getName());
            for (int i = 0; i < others.size() && first.size() < OswaldBranch.MAX_CHOICES; i++) {
                first.add(others.get(i).getName());
            }
            final String decisive = OswaldBranch.decisive(ai, first);
            if (decisive != null && !decisive.isEmpty() && !others.isEmpty()) {
                log(ai, "THINK decisive cast: " + decisive);
            }
            if (!others.isEmpty() && decisive != null) {
                others.sort((a, b) -> Integer.compare(want(ai, b, opp), want(ai, a, opp)));
                final List<String> choices = new ArrayList<>();
                choices.add(pick.getHostCard().getName());
                for (int i = 0; i < others.size() && choices.size() < OswaldBranch.MAX_CHOICES; i++) {
                    choices.add(others.get(i).getName());
                }
                final String first0 = pick.getHostCard().getName();
                if (OswaldBranch.DECISIVE && (SERVANT.equals(first0) || GRINDSTONE.equals(first0) || HELM.equals(first0)
                        || OSWALD.equals(first0))) {
                    // Simone: an aggressive or combo play is weighed against playing it protected: the protection
                    // first is always one of the choices tried against the hands the opponent may hold
                    for (final Card h : others) {
                        if (OppRead.roles(h.getName()).contains("protezione")) {
                            if (!choices.contains(h.getName())) {
                                if (choices.size() >= OswaldBranch.MAX_CHOICES) {
                                    choices.remove(choices.size() - 1);
                                }
                                choices.add(h.getName());
                            }
                            log(ai, "THINK protected play: " + h.getName() + " before " + first0 + "? counter odds "
                                    + Math.round(100 * OppRead.counterOdds(opponent(ai))) + "%");
                            break;
                        }
                    }
                }
                // approved 2026-12-25: with a useful play in the hand Oswald never waits (waiting lost 6 to 13 points
                // against every deck); -Doswald.thinkWait=true tries it again
                if (OswaldBranch.WAIT_OPTION && Boolean.getBoolean("oswald.thinkWait")) {
                    choices.add(OswaldBranch.WAIT);
                }
                final String better = OswaldBranch.decide(OswaldBranch.study(ai, choices, pick.getHostCard().getName(), "pilot", true),
                        pick.getHostCard().getName());
                pick.setActivatingPlayer(ai);
                if (OswaldBranch.WAIT.equals(better)) {
                    log(ai, "THINK the copies prefer waiting to casting " + pick.getHostCard().getName());
                    OswaldBranch.waitThisTurn(g0, ai);
                    return pick; // held back by the wrapper in AiController for the rest of the turn
                }
                if (!better.equals(pick.getHostCard().getName())) {
                    final SpellAbility alt = spellOf(all, better);
                    if (alt != null && playable(ai, alt)) {
                        log(ai, "THINK the copies prefer casting " + better + " to " + pick.getHostCard().getName());
                        return alt;
                    }
                    pick.setActivatingPlayer(ai);
                }
            }
        }
        return pick;
    }

    /** Simone (2026-12-23, both studies agree): against creature decks these wait while another useful play exists. */
    static final Set<String> WAIT_VS_CREATURES = new HashSet<>(Arrays.asList("Enlightened Tutor", "Ranger-Captain of Eos",
            "Tezzeret, Cruel Captain"));

    static SpellAbility waitVsCreatures(final Player ai, final List<SpellAbility> all, final SpellAbility pick) {
        final Card ph = pick == null ? null : pick.getHostCard();
        if (ph == null || !pick.isSpell() || !WAIT_VS_CREATURES.contains(ph.getName()) || !ph.isInZone(ZoneType.Hand)) {
            return null;
        }
        final Game g = ai.getGame();
        if (!g.getStack().isEmpty() || !g.getPhaseHandler().isPlayerTurn(ai)) {
            return null;
        }
        final Opp opp = opp(ai);
        if (!(opp.swarmOrAggro() || opp.creatures >= 15) || killStep(ai) || creaturePressure(ai, opp)) {
            return null;
        }
        SpellAbility best = null;
        int bw = 19;
        for (final SpellAbility s : all) {
            final Card h = s == null ? null : s.getHostCard();
            if (h == null || !s.isSpell() || !h.isInZone(ZoneType.Hand) || h.isLand() || WAIT_VS_CREATURES.contains(h.getName())
                    || !playable(ai, s) || reason(ai, h, s, opp) == null) {
                continue;
            }
            final int w = want(ai, h, opp);
            if (w > bw) {
                bw = w;
                best = s;
            }
        }
        return best;
    }

    static SpellAbility plannedCastPilot(final Player ai, final List<SpellAbility> all) {
        final Game game = ai.getGame();
        if (!game.getStack().isEmpty()) {
            return respond(ai, all);
        }
        final PhaseHandler ph = game.getPhaseHandler();
        final boolean myMain = ph.isPlayerTurn(ai) && (ph.is(PhaseType.MAIN1) || ph.is(PhaseType.MAIN2));
        final Opp opp = opp(ai);
        if (myMain && ph.is(PhaseType.MAIN1)) {
            status(ai);
        }

        SpellAbility sa = kill(ai, all, opp, myMain);
        if (sa != null) {
            return sa;
        }
        sa = helm(ai, all, opp, myMain);
        if (sa != null) {
            return sa;
        }
        sa = myMain ? recover(ai, all) : null;
        if (sa != null) {
            return sa;
        }
        sa = shootJace(ai, all);
        if (sa != null) {
            return sa;
        }
        sa = answerCommander(ai, all);
        if (sa != null) {
            return sa;
        }
        sa = lastChant(ai, all);
        if (sa != null) {
            return sa;
        }
        sa = myMain ? shedDeadpool(ai, all) : null;
        if (sa != null) {
            return sa;
        }
        sa = myMain ? apparitionOnJace(ai, all) : null;
        if (sa != null) {
            return sa;
        }
        sa = scepterActivation(ai, all, opp);
        if (sa != null) {
            return sa;
        }
        sa = barrierOnOrb(ai, all);
        if (sa != null) {
            return sa;
        }
        sa = combatDefense(ai, all);
        if (sa != null) {
            return sa;
        }
        sa = stoneforge(ai, all, ph);
        if (sa != null) {
            return sa;
        }
        if (!myMain) {
            return null;
        }
        sa = hopeStep(ai, all, opp);
        if (sa != null) {
            return sa;
        }
        final boolean afterHope = hopeWillConnect(ai, opp); // the kill and Oswald wait for the second main phase
        sa = afterHope ? null : assemble(ai, all, opp);
        if (sa != null) {
            return sa;
        }
        sa = afterHope ? null : castOswald(ai, all, opp);
        if (sa != null) {
            return sa;
        }
        sa = castZirda(ai, all);
        if (sa != null) {
            return sa;
        }
        sa = armageddon(ai, all);
        if (sa != null) {
            return sa;
        }
        sa = equipBoots(ai, all);
        if (sa != null) {
            return sa;
        }
        sa = rackStep(ai, all, opp);
        if (sa != null) {
            return sa;
        }
        sa = oswaldStep(ai, all, opp);
        if (sa != null) {
            return sa;
        }
        sa = feedOswald(ai, all, opp);
        if (sa != null) {
            return sa;
        }
        sa = castScepter(ai, all);
        if (sa != null) {
            return sa;
        }
        sa = dumpUnderBridge(ai, all);
        if (sa != null) {
            return sa;
        }
        sa = castCataclysm(ai, all);
        if (sa != null) {
            return sa;
        }
        sa = coatNow(ai, all, opp);
        if (sa != null) {
            return sa;
        }
        sa = castWave(ai, all);
        if (sa != null) {
            return sa;
        }
        sa = castLock(ai, all, opp);
        if (sa != null) {
            return sa;
        }
        return myMain ? setup(ai, all) : null;
    }

    /** The cheap cards that leave a token or a body behind: each is a step for Oswald, and two when the token stays. */
    static final List<String> SETUP = Arrays.asList("Esper Sentinel", "Arcum's Astrolabe", "Ichor Wellspring", "Prized Statue",
            "Gleaming Barrier", "Assembly Specialist", "Thraben Inspector", "Novice Inspector", "Nesting Bot", "Market Gnome");

    /**
     * Nothing of the plan to cast this turn and mana left: the token makers come down at once, so that the steps are
     * on the table when Oswald needs them. Left to the default AI, the two-mana ones waited two turns or more in four
     * games out of ten and never came down in one game out of five.
     */
    static SpellAbility setup(final Player ai, final List<SpellAbility> all) {
        if (!ai.getGame().getStack().isEmpty()) {
            return null;
        }
        for (final String name : SETUP) {
            final SpellAbility sa = spellOf(all, name);
            if (sa != null && !vetoed(ai, sa) && playable(ai, sa)) {
                log(ai, "sets up: " + name + " comes down now, a step for Oswald later");
                return sa;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------ the symmetric locks
    static int count(final CardCollectionView cards, final java.util.function.Predicate<Card> p) {
        int n = 0;
        for (final Card c : cards) {
            n += p.test(c) ? 1 : 0;
        }
        return n;
    }

    /** The pilot is not losing the race on the table: a combat lock is in play, or its creatures are not outnumbered. */
    static boolean boardHeld(final Player ai) {
        return mine(ai, "Ensnaring Bridge") != null || moatLike(ai) || tableLocked(ai)
                || opponent(ai).getCreaturesInPlay().size() <= ai.getCreaturesInPlay().size();
    }

    /**
     * Whether a symmetric lock helps now. A lock freezes the game as it stands, so it goes down when the pilot is the
     * one who is ahead or who needs less:
     * <ul>
     * <li><b>Winter Orb</b>: Oswald is in play (his chain costs one mana a turn, the opponent's deck needs all of its
     * lands) and the table is held; with Relic Barrier it is one sided;</li>
     * <li><b>Static Orb</b>: only one sided, with Relic Barrier in play or under Orim's Chant or Silence on the
     * Scepter;</li>
     * <li><b>Tangle Wire</b>: the pilot has more permanents than the opponent (it taps its spare artifacts and the
     * Wire itself), early, or when the table is held;</li>
     * <li><b>Trinisphere</b>: in the first turns against anyone, later against counterspells and swarms.</li>
     * </ul>
     */
    static boolean lockTime(final Player ai, final String name, final Opp opp) {
        final Player o = opponent(ai);
        final CardCollectionView mineBf = ai.getCardsIn(ZoneType.Battlefield);
        final CardCollectionView theirsBf = o.getCardsIn(ZoneType.Battlefield);
        final boolean barrier = mine(ai, "Relic Barrier") != null || mine(ai, TRANSFIXER) != null;
        final Card scepter = mine(ai, SCEPTER);
        final boolean scepterLock = scepter != null && !scepter.getImprintedCards().isEmpty()
                && (CHANT.equals(scepter.getImprintedCards().get(0).getName())
                        || SILENCE.equals(scepter.getImprintedCards().get(0).getName()));
        if (("Winter Orb".equals(name) || "Static Orb".equals(name)) && !barrier && have(ai, SERVANT) && have(ai, GRINDSTONE)) {
            return false; // both halves of the kill are at hand: the mana goes to Grindstone, not under an Orb
        }
        if (vsDeadpool(ai) && ("Winter Orb".equals(name) || "Static Orb".equals(name) || "Tangle Wire".equals(name))) {
            return false; // his cheap removal and creatures do not care: the locks only slow the kill down
        }
        switch (name) {
            case "Winter Orb":
                // Simone's rule: the Orb hurts us too, it is only the last piece of the hard lock
                // (Island Sanctuary and Ensnaring Bridge already on the table)
                return mine(ai, SANCTUARY) != null && mine(ai, "Ensnaring Bridge") != null;
            case "Static Orb":
                return (barrier || scepterLock) && boardHeld(ai);
            case "Winter Moon": {
                if (commanderIs(ai, "Atraxa, Grand Unifier") || opp.moonDeck()) {
                    return true; // Simone: against Atraxa the Moon goes down at once, her four colours stand on nonbasics
                }
                // one nonbasic land a turn: for decks of three or more colours, when the pilot stands on basics
                final int theirs = count(theirsBf, c -> c.isLand() && !c.isBasicLand());
                final int theirBasics = count(theirsBf, Card::isBasicLand);
                final int ownBasics = count(mineBf, Card::isBasicLand);
                return opp.greedyMana() && theirs >= 2 && theirs > theirBasics && ownBasics >= 2;
            }
            case "Tangle Wire":
                return mineBf.size() > theirsBf.size() && (boardHeld(ai) || count(mineBf, Card::isLand) <= 4);
            case "Trinisphere":
                return count(mineBf, Card::isLand) <= 4 || opp.counterDeck() || opp.swarmOrAggro() && !opp.burnDeck();
            default:
                return true;
        }
    }

    /** A lock from the hand when it is its time, after everything else the turn had to do (so it taps the pilot last). */
    static SpellAbility castLock(final Player ai, final List<SpellAbility> all, final Opp opp) {
        for (final String n : Arrays.asList("Winter Moon", "Winter Orb", "Static Orb", "Tangle Wire", "Trinisphere")) {
            if (inHand(ai, n) == null || mine(ai, n) != null || !lockTime(ai, n, opp)) {
                continue;
            }
            final SpellAbility s = spellOf(all, n);
            if (s != null && playable(ai, s)) {
                log(ai, "lock: casts " + n);
                return s;
            }
        }
        return null;
    }

    /** Relic Barrier taps the pilot's own Orb at the opponent's end step: the pilot untaps everything, the opponent did not. */
    static SpellAbility barrierOnOrb(final Player ai, final List<SpellAbility> all) {
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (ph.isPlayerTurn(ai) || !ph.is(PhaseType.END_OF_TURN)) {
            return null;
        }
        for (final String n : Arrays.asList("Static Orb", "Winter Orb")) {
            final Card orb = mine(ai, n);
            if (orb == null || orb.isTapped()) {
                continue;
            }
            for (final String t : Arrays.asList("Relic Barrier", TRANSFIXER, "Pacification Array", "Blinkmoth Well")) {
                final Card tapper = mine(ai, t);
                if (tapper == null || tapper.isTapped()) {
                    continue;
                }
                for (final SpellAbility sa : all) {
                    if (sa != null && tapper.equals(sa.getHostCard()) && sa.isAbility() && sa.getApi() == ApiType.Tap) {
                        sa.resetTargets();
                        if (sa.canTarget(orb) && sa.getTargets().add(orb) && playable(ai, sa)) {
                            log(ai, t + " taps " + n + " at the opponent's end step");
                            return sa;
                        }
                        sa.resetTargets();
                    }
                }
            }
        }
        return null;
    }

    /**
     * The opponent's combat: Pacification Array taps the biggest creature before attackers are declared (when no Orb of
     * the pilot waits for it), Parallax Wave exiles the biggest attacker, Eiganjo is channelled on an attacker it kills.
     */
    static SpellAbility combatDefense(final Player ai, final List<SpellAbility> all) {
        final Game game = ai.getGame();
        final PhaseHandler ph = game.getPhaseHandler();
        if (ph.isPlayerTurn(ai)) {
            return null;
        }
        if (ph.is(PhaseType.COMBAT_BEGIN)) {
            final Card array = mine(ai, "Pacification Array");
            final boolean orbWaits = mine(ai, "Relic Barrier") == null
                    && (mine(ai, "Static Orb") != null || mine(ai, "Winter Orb") != null);
            if (array == null || array.isTapped() || orbWaits || mine(ai, "Ensnaring Bridge") != null || moatLike(ai)) {
                return null;
            }
            Card big = null;
            for (final Card c : opponent(ai).getCreaturesInPlay()) {
                if (!c.isTapped() && c.getNetPower() >= 3 && (big == null || c.getNetPower() > big.getNetPower())) {
                    big = c;
                }
            }
            final SpellAbility sa = big == null ? null : abilityOf(all, array, ApiType.Tap);
            if (sa != null) {
                sa.resetTargets();
                if (sa.canTarget(big) && sa.getTargets().add(big) && playable(ai, sa)) {
                    log(ai, "Pacification Array taps " + big.getName() + " before the attack");
                    return sa;
                }
                sa.resetTargets();
            }
            return null;
        }
        if (!ph.is(PhaseType.COMBAT_DECLARE_ATTACKERS) || game.getCombat() == null) {
            return null;
        }
        Card big = null;
        for (final Card c : game.getCombat().getAttackers()) {
            if (big == null || c.getNetPower() > big.getNetPower()) {
                big = c;
            }
        }
        if (big == null || big.getNetPower() < 2) {
            return null;
        }
        final Card wave = mine(ai, "Parallax Wave");
        SpellAbility sa = wave == null ? null : abilityOf(all, wave, ApiType.ChangeZone);
        if (sa != null) {
            sa.resetTargets();
            if (sa.canTarget(big) && sa.getTargets().add(big) && playable(ai, sa)) {
                log(ai, "Parallax Wave exiles the attacker " + big.getName());
                return sa;
            }
            sa.resetTargets();
        }
        final Card eiganjo = inHand(ai, "Eiganjo, Seat of the Empire");
        sa = eiganjo == null || big.getNetPower() < 3 || big.getNetToughness() - big.getDamage() > 4
                || count(ai.getCardsIn(ZoneType.Battlefield), Card::isLand) < 4 ? null : abilityOf(all, eiganjo, ApiType.DealDamage);
        if (sa != null) {
            sa.resetTargets();
            if (sa.canTarget(big) && sa.getTargets().add(big) && playable(ai, sa)) {
                log(ai, "Eiganjo is channelled on the attacker " + big.getName());
                return sa;
            }
            sa.resetTargets();
        }
        return null;
    }

    /** Parallax Wave comes down when the opponent has two or more creatures to hold back. */
    static SpellAbility castWave(final Player ai, final List<SpellAbility> all) {
        if (opponent(ai).getCreaturesInPlay().size() < 2 || mine(ai, "Parallax Wave") != null) {
            return null;
        }
        final SpellAbility s = spellOf(all, "Parallax Wave");
        if (s != null && playable(ai, s)) {
            log(ai, "casts Parallax Wave against " + opponent(ai).getCreaturesInPlay().size() + " creatures");
            return s;
        }
        return null;
    }

    /**
     * Ensnaring Bridge against a board of small creatures: the hand is emptied (cheapest permanents first) so that
     * their power is above the number of cards in it. Orim's Chant and Silence stay for the Scepter and the kill.
     */
    /**
     * Under the Bridge every card in hand lets one more creature through, so the hand goes down to what may still be
     * needed: the pieces of the kill and of the Scepter lock (they wait for their own moment), the instants that
     * save Oswald or the Servant while one of them is on the table. The rest (Orbs, Tangle Wire, Palantír, equipment,
     * creatures) is played at once, whatever its usual timing.
     */
    /**
     * Under our own Bridge with a hand that still lets their creatures through, and those creatures kill in three
     * turns or less: nothing is worth keeping. Against Muxus 8 of 31 lost games ended with the Bridge on the table and
     * 3 to 7 cards in hand (Scepter, Helm, Mana Web, the Servant, kept "for later").
     */
    static boolean BRIDGE_EMERGENCY = System.getProperty("oswald.bridgeEmergency") != null;

    static boolean bridgeEmergency(final Player ai) {
        // tried and switched off: against Muxus, Krenko and The Great Goblin 86/150 with it, 93/150 without
        if (!BRIDGE_EMERGENCY || mine(ai, "Ensnaring Bridge") == null) {
            return false;
        }
        final int hand = ai.getCardsIn(ZoneType.Hand).size();
        int through = 0;
        for (final Card c : opponent(ai).getCreaturesInPlay()) {
            if (c.getNetPower() > 0 && c.getNetPower() <= hand) {
                through += c.getNetPower();
            }
        }
        return through > 0 && through * 3 >= ai.getLife();
    }

    static boolean keptUnderBridge(final Player ai, final Card h) {
        final String n = h.getName();
        if (bridgeEmergency(ai)) {
            return SAVERS.contains(n) || CHANT.equals(n) || SILENCE.equals(n);
        }
        if (SERVANT.equals(n) || GRINDSTONE.equals(n) || SCEPTER.equals(n) || CHANT.equals(n) || SILENCE.equals(n)) {
            return true;
        }
        final boolean toSave = mine(ai, OSWALD) != null || mine(ai, SERVANT) != null;
        return toSave && ("Galadriel's Dismissal".equals(n) || "Rebuff the Wicked".equals(n) || "Reverent Mantra".equals(n)
                || "Brave the Elements".equals(n)) || SAVERS.contains(n) || coatWaits(ai, n);
    }

    /** Against burn and removal Mithril Coat is Oswald's armour: without him on the table it stays in the hand. */
    static boolean coatWaits(final Player ai, final String n) {
        return "Mithril Coat".equals(n) && mine(ai, OSWALD) == null && (opp(ai).burnDeck() || opp(ai).removalDeck());
    }

    /** One white mana, at instant speed: the permanent (Surge of Salvation: all of them) becomes hexproof and the removal finds nothing. */
    static final List<String> SAVERS = Arrays.asList("Loran's Escape", "Blacksmith's Skill", "Surge of Salvation", "Eldritch Immunity");

    /**
     * Loran's Escape, Blacksmith's Skill or Surge of Salvation in answer to the spell or ability on top of the stack that
     * aims at {@code target}: hexproof makes it find nothing, whatever it does (damage, destruction, exile, bounce).
     */
    static SpellAbility saver(final Player ai, final List<SpellAbility> all, final SpellAbility top, final Card target) {
        final SpellAbility viaScepter = scepterSave(ai, all, top, target);
        if (viaScepter != null) {
            return viaScepter; // the copy is free and the cards in hand stay there for the next removal
        }
        for (final String n : SAVERS) {
            if (inHand(ai, n) == null) {
                continue;
            }
            if ("Eldritch Immunity".equals(n) && (!target.isCreature() || top.getHostCard() == null
                    || top.getHostCard().getColor().isColorless())) {
                continue; // protection from each colour: only a creature, and only from a coloured source
            }
            final SpellAbility sa = spellOf(all, n);
            if (sa == null) {
                continue;
            }
            if (sa.usesTargeting()) {
                sa.resetTargets();
                if (!sa.canTarget(target) || !sa.getTargets().add(target)) {
                    sa.resetTargets();
                    continue;
                }
            }
            if (playable(ai, sa)) {
                log(ai, n + " saves " + target.getName() + " from " + top.getHostCard().getName());
                return sa;
            }
            if (sa.usesTargeting()) {
                sa.resetTargets();
            }
        }
        return null;
    }

    static SpellAbility dumpUnderBridge(final Player ai, final List<SpellAbility> all) {
        if (mine(ai, "Ensnaring Bridge") == null) {
            return null;
        }
        final int hand = ai.getCardsIn(ZoneType.Hand).size();
        boolean threat = false;
        final boolean reverence = mine(ai, REVERENCE) != null;
        for (final Card c : opponent(ai).getCreaturesInPlay()) {
            // Reverence holds power 2 or less: with it the hand only has to go down to two cards
            threat |= c.getNetPower() > 0 && c.getNetPower() <= hand && !(reverence && c.getNetPower() <= 2);
        }
        if (!threat) {
            return null;
        }
        SpellAbility best = null;
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isSpell() || !h.isInZone(ZoneType.Hand) || keptUnderBridge(ai, h)) {
                continue;
            }
            if (h.isPermanent() && sa.usesTargeting()) {
                continue; // Auras (On Thin Ice) choose their target with their own rules
            }
            if (TRIED.merge(ai.getGame().getId() + ":" + ai.getGame().getPhaseHandler().getTurn() + ":" + h.getId(), 1, Integer::sum) > 2) {
                continue; // a play that fails is not tried for ever
            }
            if (!h.isPermanent()) {
                // the removal in hand is a card too many under the Bridge: it goes on the biggest creature that can
                // still attack, at once; the other instants stay with their own rules
                if (!sa.usesTargeting() || sa.getApi() != forge.game.ability.ApiType.ChangeZone
                        && sa.getApi() != forge.game.ability.ApiType.Destroy) {
                    continue;
                }
                Card victim = null;
                for (final Card c : opponent(ai).getCreaturesInPlay()) {
                    if (sa.canTarget(c) && (victim == null || c.getNetPower() > victim.getNetPower())) {
                        victim = c;
                    }
                }
                sa.resetTargets();
                if (victim == null || !sa.getTargets().add(victim)) {
                    sa.resetTargets();
                    continue;
                }
            }
            if ((best == null || h.getCMC() < best.getHostCard().getCMC()) && playable(ai, sa)) {
                best = sa;
            }
        }
        if (best != null) {
            log(ai, "empties the hand under Ensnaring Bridge: " + best.getHostCard().getName());
        } else if (ai.getGame().getPhaseHandler().is(PhaseType.MAIN2) && ai.getGame().getPhaseHandler().isPlayerTurn(ai)
                && ai.getGame().getStack().isEmpty() && STUCK.put(ai.getGame(), ai.getGame().getPhaseHandler().getTurn()) == null
                || best == null && STUCK.get(ai.getGame()) != null && STUCK.get(ai.getGame()) < ai.getGame().getPhaseHandler().getTurn()
                        && ai.getGame().getPhaseHandler().is(PhaseType.MAIN2) && ai.getGame().getPhaseHandler().isPlayerTurn(ai)
                        && STUCK.put(ai.getGame(), ai.getGame().getPhaseHandler().getTurn()) != null) {
            final StringBuilder sb = new StringBuilder();
            for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
                sb.append(c.getName()).append("; ");
            }
            log(ai, "stuck under Ensnaring Bridge with: " + sb);
        }
        return best;
    }

    private static final Map<String, Integer> TRIED = Collections.synchronizedMap(new java.util.LinkedHashMap<String, Integer>() {
        @Override
        protected boolean removeEldestEntry(final Map.Entry<String, Integer> eldest) {
            return size() > 4000;
        }
    });
    private static final Map<Game, Integer> STUCK = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Game, Integer> STATUS_TURN = Collections.synchronizedMap(new WeakHashMap<>());

    /** One line per own turn for the report card: where the pieces are. */
    static void status(final Player ai) {
        final int turn = ai.getGame().getPhaseHandler().getTurn();
        final Integer last = STATUS_TURN.put(ai.getGame(), turn);
        if (last != null && last == turn) {
            return;
        }
        final Card osw = mine(ai, OSWALD);
        final String o = osw == null ? "absent" : osw.isTapped() ? "tapped" : osw.isSick() ? "sick" : "ready";
        int fodder = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            fodder += c.isArtifact() ? 1 : 0;
        }
        OppRead.watch(ai);
        final Card sc = mine(ai, SCEPTER);
        log(ai, "STATUS oswald=" + o + " artifacts=" + fodder + " servant=" + where(ai, SERVANT) + " grindstone="
                + where(ai, GRINDSTONE) + " scepter=" + (sc == null ? where(ai, SCEPTER)
                : sc.getImprintedCards().isEmpty() ? "bf-empty" : "bf-" + sc.getImprintedCards().get(0).getName())
                + " lands=" + ai.getCardsIn(ZoneType.Battlefield).stream().filter(Card::isLand).count()
                + " hand=" + ai.getCardsIn(ZoneType.Hand).size());
        think(ai);
    }

    /** The plan for the turn, in words: what the pilot wants most, whether the step to it is there, what threatens it. */
    static void think(final Player ai) {
        if (!LOG) {
            return;
        }
        final Opp opp = opp(ai);
        Card goal = null;
        int best = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Library)) {
            if (c.isArtifact() && !c.isLand()) {
                final int w = want(ai, c, opp);
                if (w > best) {
                    best = w;
                    goal = c;
                }
            }
        }
        final StringBuilder sb = new StringBuilder("THINK hand=[");
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            sb.append(c.getName()).append("; ");
        }
        sb.append("]");
        if (goal != null) {
            String step = null;
            for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
                if (c.isArtifact() && c.getCMC() == goal.getCMC() - 1 && keep(ai, c, opp) < best) {
                    step = c.getName();
                }
            }
            String inHand = null;
            for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
                if (c.isArtifact() && c.getCMC() == goal.getCMC() - 1) {
                    inHand = c.getName();
                }
            }
            sb.append(" need=").append(goal.getName()).append(" (").append(goal.getCMC()).append(", want ").append(best).append(")")
                    .append(" step=").append(step != null ? step : inHand != null ? "in hand: " + inHand : "missing");
        }
        int power = 0;
        for (final Card c : opponent(ai).getCreaturesInPlay()) {
            power += Math.max(0, c.getNetPower());
        }
        sb.append(" threat=").append(power).append(" life=").append(ai.getLife()).append(" plan=").append(plan(opp))
                .append(" untapped=").append(untappedMana(ai)).append(" landInHand=")
                .append(count(ai.getCardsIn(ZoneType.Hand), Card::isLand) > 0);
        log(ai, sb.toString());
    }

    static String where(final Player ai, final String name) {
        return mine(ai, name) != null ? "bf" : inHand(ai, name) != null ? "hand" : "-";
    }

    /** Cards that turn an empty library into a win: milling their controller is the one thing not to do. */
    static final Set<String> EMPTY_LIBRARY_WINS = new HashSet<>(Arrays.asList("Jace, Wielder of Mysteries",
            "Laboratory Maniac"));

    /**
     * Learned from the card sheet (Jace, Wielder of Mysteries: the heaviest card against the deck, six kills in one
     * round turned into losses): with one of these on the opponent's side the Grindstone waits until it is gone.
     */
    static boolean millHandsTheWin(final Player ai) {
        for (final Card c : opponent(ai).getCardsIn(ZoneType.Battlefield)) {
            if (EMPTY_LIBRARY_WINS.contains(c.getName())) {
                return true;
            }
        }
        return false;
    }

    /** Painter's Servant and Grindstone on the battlefield: mill the opponent out, with protection when it is at hand. */
    /** Walking Ballista takes its counters off to shoot the Jace (or the Laboratory Maniac) that turns the mill into a loss. */
    /**
     * A commander that hits for four or more (Aragorn, who also makes us unable to block as the monarch) is answered as
     * soon as it is on the table: Swords to Plowshares or Path to Exile from the hand, in the own main phase or when it
     * attacks. Not when Moat or the Bridge already hold it off.
     */
    static SpellAbility answerCommander(final Player ai, final List<SpellAbility> all) {
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        final boolean myMain = ph.isPlayerTurn(ai) && ph.is(PhaseType.MAIN1);
        final boolean theyAttack = !ph.isPlayerTurn(ai) && ph.is(PhaseType.COMBAT_DECLARE_ATTACKERS)
                && ai.getGame().getCombat() != null;
        // before their attack: Raph & Mikey and Aragorn do their worst when they attack (a fatty from the library,
        // no blockers), so the instants go on them at the beginning of combat, before the trigger
        final boolean beforeAttack = !ph.isPlayerTurn(ai) && ph.is(PhaseType.COMBAT_BEGIN);
        if (!myMain && !theyAttack && !beforeAttack) {
            return null;
        }
        for (final Card c : opponent(ai).getCreaturesInPlay()) {
            if (!c.isCommander() && !isThreat(ai, c) || theyAttack && !ai.getGame().getCombat().isAttacking(c)
                    || beforeAttack && (c.isTapped() || c.getNetPower() < 4)) {
                continue;
            }
            final SpellAbility blast = c.getColor().isMulticolor() && !neutralised(c) ? blastOn(ai, all, c) : null;
            if (blast != null) {
                log(ai, "Null Elemental Blast destroys " + c.getName() + ": their multicoloured commander");
                return blast;
            }
            if (neutralised(c)) {
                continue; // already a 0/1 insect or a vehicle: nothing more to spend on it
            }
            for (final String n : COMMANDER_AURAS) {
                if ("Swift Reconfiguration".equals(n) && NOT_BY_ATTACK.contains(c.getName())) {
                    continue; // as a Vehicle it keeps its triggers and its tap ability: only Mutation spends it
                }
                final SpellAbility sa = inHand(ai, n) == null ? null : spellOf(all, n);
                if (sa == null || !sa.usesTargeting()) {
                    continue;
                }
                sa.resetTargets();
                if (sa.canTarget(c) && sa.getTargets().add(c) && playable(ai, sa)) {
                    log(ai, n + " on " + c.getName() + ": the commander stays on the table with no abilities");
                    return sa;
                }
                sa.resetTargets();
            }
            if (c.getNetPower() < 4) {
                continue;
            }
            if (theyAttack && !ai.getGame().getCombat().isAttacking(c)) {
                continue;
            }
            final Card bridge = mine(ai, "Ensnaring Bridge");
            if (moatLike(ai) && !c.hasKeyword(Keyword.FLYING)
                    || bridge != null && c.getNetPower() > ai.getCardsIn(ZoneType.Hand).size()) {
                continue; // held off already: the removal waits for something worse
            }
            for (final String n : Arrays.asList("Swords to Plowshares", "Path to Exile", "Erode", "Dispatch", "Condemn")) {
                if ("Dispatch".equals(n) && artifactsOf(ai) < 3) {
                    continue; // without metalcraft it only taps
                }
                if ("Condemn".equals(n) && !theyAttack) {
                    continue; // only an attacking creature
                }
                final SpellAbility sa = inHand(ai, n) == null ? null : spellOf(all, n);
                if (sa == null) {
                    continue;
                }
                sa.resetTargets();
                if (sa.canTarget(c) && sa.getTargets().add(c) && playable(ai, sa)) {
                    log(ai, n + " on " + c.getName() + ": the commander hits for " + c.getNetPower());
                    return sa;
                }
                sa.resetTargets();
            }
            if (!myMain) {
                continue;
            }
            // sorcery speed: the exile artifacts and Hardlight Containment take the commander on entry
            for (final String n : Arrays.asList("Malfunctioning Holodeck", "Perilous Snare")) {
                final SpellAbility sa = inHand(ai, n) == null ? null : spellOf(all, n);
                if (sa != null && playable(ai, sa)) {
                    EXILE_ON.put(ai.getGame(), c);
                    log(ai, n + " for " + c.getName() + ": the commander hits for " + c.getNetPower());
                    return sa;
                }
            }
            final SpellAbility hard = inHand(ai, "Hardlight Containment") == null ? null : spellOf(all, "Hardlight Containment");
            if (hard != null && hard.usesTargeting()) {
                Card host = null;
                for (final Card a : ai.getCardsIn(ZoneType.Battlefield)) {
                    if (a.isArtifact() && !a.isLand() && (host == null || a.getCMC() > host.getCMC())) {
                        host = a; // the ward goes on the piece that matters most
                    }
                }
                hard.resetTargets();
                if (host != null && hard.canTarget(host) && hard.getTargets().add(host) && playable(ai, hard)) {
                    EXILE_ON.put(ai.getGame(), c);
                    log(ai, "Hardlight Containment on " + host.getName() + " to exile " + c.getName());
                    return hard;
                }
                hard.resetTargets();
            }
        }
        return null;
    }

    /** Null Elemental Blast in hand and no land of ours makes colourless mana. */
    static boolean needsColourless(final Player ai) {
        if (inHand(ai, "Null Elemental Blast") == null) {
            return false;
        }
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            if (c.isLand() && c.getManaAbilities().stream().anyMatch(m -> m.getManaPart() != null
                    && m.getManaPart().getOrigProduced().contains("C"))) {
                return false;
            }
        }
        return true;
    }

    /** The commander that an exile-on-entry card of ours was cast for: its trigger takes that one. */
    static final Map<Game, Card> EXILE_ON = Collections.synchronizedMap(new WeakHashMap<>());

    /** One of our auras already holds this commander. */
    static boolean neutralised(final Card c) {
        for (final Card a : c.getEnchantedBy()) {
            if (COMMANDER_AURAS.contains(a.getName())) {
                return true;
            }
        }
        return false;
    }

    /** The target of a mode of Null Elemental Blast cast by the pilot: chosen again while it goes on the stack. */
    static final Map<Game, java.lang.ref.WeakReference<Card>> BLAST_ON = Collections.synchronizedMap(new WeakHashMap<>());

    private static Card blastOn(final Game game) {
        final java.lang.ref.WeakReference<Card> ref = BLAST_ON.get(game);
        return ref == null ? null : ref.get(); // held weakly: the card points back to its game
    }

    /** The trigger of Holodeck, Perilous Snare or Hardlight Containment: the commander it was cast for, if it is still there. */
    public static Card exileTarget(final Player ai, final SpellAbility sa) {
        if (!active(ai) || sa.getHostCard() == null) {
            return null;
        }
        final String n = sa.getHostCard().getName();
        if ("Null Elemental Blast".equals(n) && sa.getApi() == ApiType.Destroy) {
            final Card c = blastOn(ai.getGame());
            return c != null && c.isInPlay() && sa.canTarget(c) ? c : null;
        }
        if (!"Malfunctioning Holodeck".equals(n) && !"Perilous Snare".equals(n) && !"Hardlight Containment".equals(n)) {
            return null;
        }
        final Card c = EXILE_ON.remove(ai.getGame());
        return c != null && c.isInPlay() && sa.canTarget(c) ? c : null;
    }

    /** Null Elemental Blast in its destroy mode on one multicoloured permanent, or null. It needs colourless mana. */
    static SpellAbility blastOn(final Player ai, final List<SpellAbility> all, final Card c) {
        return blastMode(ai, all, ApiType.Destroy, null, c);
    }

    /** Null Elemental Blast in one mode: Counter on a spell, or Destroy on a permanent. */
    static SpellAbility blastMode(final Player ai, final List<SpellAbility> all, final ApiType mode,
                                  final SpellAbility spell, final Card c) {
        final forge.game.GameObject tgt = mode == ApiType.Counter ? spell : c;
        final SpellAbility sa = inHand(ai, "Null Elemental Blast") == null ? null : spellOf(all, "Null Elemental Blast");
        if (sa == null || sa.getApi() != ApiType.Charm) {
            return null;
        }
        // a cast that failed to go on the stack is not tried again and again in the same turn
        final String key = ai.getGame().getPhaseHandler().getTurn() + "|blast";
        final Set<String> tried = HELD.computeIfAbsent(ai.getGame(), k -> Collections.synchronizedSet(new HashSet<>()));
        if (!tried.add(key + "|1") && !tried.add(key + "|2")) {
            return null;
        }
        for (final forge.game.spellability.AbilitySub sub : forge.game.ability.effects.CharmEffect.makePossibleOptions(sa)) {
            if (sub.getApi() != mode) {
                continue;
            }
            // the target goes on the chosen mode itself: casting chains the modes again from copies of it
            sub.setActivatingPlayer(ai);
            sub.resetTargets();
            if (!sub.canTarget(tgt) || !sub.getTargets().add(tgt)) {
                continue;
            }
            final List<forge.game.spellability.AbilitySub> chosen = new ArrayList<>(Collections.singletonList(sub));
            sa.setChosenList(chosen);
            sa.setSubAbility(null);
            forge.game.ability.effects.CharmEffect.chainAbilities(sa, chosen);
            final SpellAbility d = sa.getSubAbility();
            if (d == null) {
                return null;
            }
            d.resetTargets();
            if (d.canTarget(tgt) && d.getTargets().add(tgt) && playable(ai, sa)) {
                if (c != null) {
                    BLAST_ON.put(ai.getGame(), new java.lang.ref.WeakReference<>(c));
                }
                return sa;
            }
            d.resetTargets();
        }
        return null;
    }

    /** Null Elemental Blast going on the stack: the destroy mode and the commander the pilot chose for it. */
    public static boolean blastTargets(final Player ai, final SpellAbility sa) {
        if (!active(ai) || sa.getHostCard() == null || !"Null Elemental Blast".equals(sa.getHostCard().getName())) {
            return false;
        }
        final Card c = blastOn(ai.getGame());
        final SpellAbility d = sa.getSubAbility();
        if (c == null || !c.isInPlay() || d == null || d.getApi() != ApiType.Destroy) {
            return false;
        }
        d.resetTargets();
        return d.canTarget(c) && d.getTargets().add(c);
    }

    /** The modes of a charm the pilot has already chosen (Null Elemental Blast on a commander). */
    public static List<forge.game.spellability.AbilitySub> pilotModes(final Player ai, final SpellAbility sa) {
        if (!active(ai) || sa.getHostCard() == null || !"Null Elemental Blast".equals(sa.getHostCard().getName())) {
            return null;
        }
        return sa.getChosenList() == null || sa.getChosenList().isEmpty() ? null : sa.getChosenList();
    }

    /**
     * Null Elemental Blast is the answer to their multicoloured commander (Aragorn, Atraxa, Kraum): the counter on the
     * commander or a spell that aims at our pieces, the destruction on the commander or a permanent worth four mana.
     * Never on a token or a small creature.
     */
    /** Null Elemental Blast is checked before its targets are chosen: it is cast only when a multicoloured target
     *  that matters is there (their commander, a big or four-mana permanent, a planeswalker, or a spell of that kind
     *  or aimed at our pieces); the default AI otherwise spends it on tokens */
    static boolean blastWorthIt(final Player ai, final SpellAbility sa) {
        final Game game = ai.getGame();
        if (!game.getStack().isEmpty()) {
            final SpellAbility top = game.getStack().peekAbility();
            final Card c = top == null ? null : top.getHostCard();
            if (c != null && top.isSpell() && top.getActivatingPlayer() != ai && c.getColor().isMulticolor()
                    && (c.isCommander() || c.getCMC() >= 4 || targetsMine(ai, top))) {
                return true;
            }
        }
        for (final Card t : opponent(ai).getCardsIn(ZoneType.Battlefield)) {
            if (!t.isLand() && t.getColor().isMulticolor()
                    && (t.isCommander() || !t.isToken() && (t.getCMC() >= 4 || t.isPlaneswalker() || t.getNetPower() >= 4))) {
                return true;
            }
        }
        return false;
    }

    private static boolean targetsMine(final Player ai, final SpellAbility top) {
        for (SpellAbility s = top; s != null; s = s.getSubAbility()) {
            if (s.usesTargeting() && s.getTargets().getTargetCards().stream().anyMatch(x -> x.getController() == ai)) {
                return true;
            }
        }
        return false;
    }

    static SpellAbility shootJace(final Player ai, final List<SpellAbility> all) {
        final Card ballista = mine(ai, "Walking Ballista");
        if (ballista == null || !millHandsTheWin(ai)) {
            return null;
        }
        final SpellAbility shot = abilityOf(all, ballista, ApiType.DealDamage);
        if (shot == null) {
            return null;
        }
        for (final Card c : opponent(ai).getCardsIn(ZoneType.Battlefield)) {
            if (!EMPTY_LIBRARY_WINS.contains(c.getName())) {
                continue;
            }
            shot.resetTargets();
            if (shot.canTarget(c) && shot.getTargets().add(c) && playable(ai, shot)) {
                log(ai, "Walking Ballista shoots " + c.getName());
                return shot;
            }
            shot.resetTargets();
        }
        return null;
    }

    /** The Scepter holds Orim's Chant or Silence and is ready: two mana stay open for the opponent's upkeep. */
    static boolean scepterLockReady(final Player ai) {
        final Card scepter = mine(ai, SCEPTER);
        if (scepter == null || scepter.getImprintedCards().isEmpty()) {
            return false;
        }
        final String imprint = scepter.getImprintedCards().get(0).getName();
        return CHANT.equals(imprint) || SILENCE.equals(imprint);
    }

    /**
     * Orim's Chant from the hand, kicked, in the opponent's upkeep when the attack that follows would be the last one:
     * a turn bought is worth more than a Scepter that may never come.
     */
    static SpellAbility lastChant(final Player ai, final List<SpellAbility> all) {
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (ph.isPlayerTurn(ai) || !ph.is(PhaseType.UPKEEP) || inHand(ai, CHANT) == null || scepterLockReady(ai)
                || mine(ai, "Ensnaring Bridge") != null || moatLike(ai)) {
            return null;
        }
        int power = 0;
        for (final Card c : opponent(ai).getCreaturesInPlay()) {
            power += Math.max(0, c.getNetPower());
        }
        if (power < ai.getLife() || untappedMana(ai) < 2) {
            return null;
        }
        final SpellAbility sa = spellOf(all, CHANT);
        if (sa != null && targetOpponent(ai, sa) && playable(ai, sa)) {
            log(ai, "Orim's Chant from the hand: the attack would be the last one");
            return sa;
        }
        return null;
    }

    /**
     * Deadpool's text box sits on one of the pilot's creatures (three life at each upkeep): its own ability, three
     * mana and sacrifice it, takes the text away. Oswald comes back from the command zone with his own text.
     */
    static SpellAbility shedDeadpool(final Player ai, final List<SpellAbility> all) {
        if (!vsDeadpool(ai)) {
            return null;
        }
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isAbility() || sa.getApi() != ApiType.Draw || !h.isCreature() || !h.isInPlay()
                    || h.getController() != ai || !"Player.Other".equals(sa.getParam("Defined"))
                    || sa.getPayCosts() == null || !sa.getPayCosts().hasSpecificCostType(forge.game.cost.CostSacrifice.class)) {
                continue;
            }
            if (playable(ai, sa)) {
                log(ai, "sacrifices " + h.getName() + " to get rid of Deadpool's text");
                return sa;
            }
        }
        return null;
    }

    /** Skyclave Apparition is kept for the Jace that wins on an empty library, and comes down as soon as he is there. */
    static SpellAbility apparitionOnJace(final Player ai, final List<SpellAbility> all) {
        if (!millHandsTheWin(ai) || inHand(ai, "Skyclave Apparition") == null) {
            return null;
        }
        final SpellAbility sa = spellOf(all, "Skyclave Apparition");
        if (sa != null && playable(ai, sa)) {
            log(ai, "Skyclave Apparition for the Jace");
            return sa;
        }
        return null;
    }

    /** The opponent's deck holds a Jace, Wielder of Mysteries or a Laboratory Maniac that has not shown up yet. */
    static boolean jaceToCome(final Player ai) {
        if (OppRead.ON && !opponent(ai).getCommanders().isEmpty()) {
            final Map<String, Double> deck = OppRead.expected(opponent(ai));
            for (final String n : EMPTY_LIBRARY_WINS) {
                if (!OppRead.seen(opponent(ai)).contains(n) && deck.getOrDefault(n, 0d) >= 0.4) {
                    return true;
                }
            }
            return false;
        }
        for (final Card c : opponent(ai).getCardsIn(Arrays.asList(ZoneType.Library, ZoneType.Hand))) {
            if (EMPTY_LIBRARY_WINS.contains(c.getName())) {
                return true;
            }
        }
        return false;
    }

    static SpellAbility kill(final Player ai, final List<SpellAbility> all, final Opp opp, final boolean myMain) {
        if (millHandsTheWin(ai)) {
            return null;
        }
        final Card servant = mine(ai, SERVANT);
        final Card grind = mine(ai, GRINDSTONE);
        if (servant == null && grind != null && !grind.isTapped() && grindAlone(ai)) {
            final SpellAbility slow = abilityOf(all, grind, ApiType.Repeat);
            if (slow != null && targetOpponent(ai, slow) && playable(ai, slow)) {
                log(ai, "under the lock: Grindstone without the Servant at their end step");
                return slow;
            }
        }
        if (servant == null || grind == null || grind.isTapped()) {
            return null;
        }
        if (!protectedNow(ai) && myMain) {
            final SpellAbility guard = protection(ai, all, 3);
            if (guard != null) {
                log(ai, "protects the kill with " + guard.getHostCard().getName());
                return guard;
            }
        }
        final SpellAbility act = abilityOf(all, grind, ApiType.Repeat);
        final Card captain = mine(ai, "Ranger-Captain of Eos");
        if (act != null && myMain && !protectedNow(ai) && captain != null
                && count(opponent(ai).getCardsIn(ZoneType.Battlefield), c -> c.isLand() && !c.isTapped()) > 0) {
            final SpellAbility quiet = abilityOf(all, captain, ApiType.Effect);
            if (quiet != null && playable(ai, quiet)) {
                log(ai, "protects the kill with Ranger-Captain of Eos");
                return quiet;
            }
        }
        if (act != null && targetOpponent(ai, act) && playable(ai, act)) {
            log(ai, "KILL: Grindstone with Painter's Servant (" + servant.getChosenColor() + ")");
            return act;
        }
        return null;
    }

    static final String HELM = "Helm of Obedience";
    static final String RIP = "Rest in Peace";

    /**
     * The second kill, with neither the Servant nor the Grindstone: under Rest in Peace no card reaches the graveyard, so
     * the Helm of Obedience with X = 1 never stops and exiles the whole library.
     */
    /** The first combo went wrong: the Grindstone or the Servant is in the graveyard or in exile. */
    static boolean firstComboBroken(final Player ai) {
        for (final Card c : ai.getCardsIn(ZoneType.Graveyard, ZoneType.Exile)) {
            if (c.getOwner() == ai && (GRINDSTONE.equals(c.getName()) || SERVANT.equals(c.getName()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Rest in Peace is the first half of the second combo and comes down only right before it (Simone): with the Helm
     * near, or with Oswald in play and a three-mana artifact he can turn into the Helm. Never while a land can still
     * bring a piece of the first combo back from the graveyard.
     */
    static boolean restInPeaceTime(final Player ai, final Opp opp) {
        if (have(ai, HELM) || opp.graveyardDeck()) {
            return true;
        }
        if (mine(ai, "Buried Ruin") != null || mine(ai, "Abstergo Entertainment") != null) {
            for (final Card c : ai.getCardsIn(ZoneType.Graveyard)) {
                if (RECOVER.contains(c.getName())) {
                    return false; // the land brings the piece back first: Rest in Peace would exile it
                }
            }
        }
        // only right before the second combo: Oswald in play with a three-mana artifact to turn into the Helm
        if (mine(ai, OSWALD) == null) {
            return false;
        }
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            if (c.isArtifact() && c.getCMC() == 3 && !GRINDSTONE.equals(c.getName()) && !SERVANT.equals(c.getName())) {
                return true;
            }
        }
        return false;
    }

    static SpellAbility helm(final Player ai, final List<SpellAbility> all, final Opp opp, final boolean myMain) {
        if (millHandsTheWin(ai)) {
            return null;
        }
        final Card helm = mine(ai, HELM);
        final Card rip = mine(ai, RIP);
        if (helm != null && rip != null && !helm.isTapped()) {
            final SpellAbility act = abilityOf(all, helm, ApiType.Repeat);
            if (act != null && targetOpponent(ai, act)) {
                act.setXManaCostPaid(1);
                if (playable(ai, act)) {
                    log(ai, "KILL: Helm of Obedience with Rest in Peace");
                    return act;
                }
            }
        }
        if (!myMain) {
            return null;
        }
        final boolean helmNear = helm != null || inHand(ai, HELM) != null;
        final boolean early = !helmNear && !opp.graveyardDeck() && restInPeaceTime(ai, opp);
        if (rip == null && inHand(ai, RIP) != null && (helmNear || opp.graveyardDeck() || early)) {
            final SpellAbility sa = spellOf(all, RIP);
            if (sa != null && playable(ai, sa)) {
                log(ai, helmNear ? "Rest in Peace comes down: half of the Helm kill"
                        : early ? "Rest in Peace comes down a turn early: the Helm closes next" : "Rest in Peace against their graveyard");
                return sa;
            }
        }
        if (helm == null && inHand(ai, HELM) != null && (rip != null || inHand(ai, RIP) != null)) {
            final SpellAbility sa = spellOf(all, HELM);
            if (sa != null && playable(ai, sa)) {
                log(ai, "casts combo piece Helm of Obedience");
                return sa;
            }
        }
        return null;
    }

    /** What is worth a land to take back from the graveyard, most wanted first. */
    static final List<String> RECOVER = Arrays.asList(GRINDSTONE, SERVANT, HELM, "Isochron Scepter", "Ensnaring Bridge");

    /**
     * Buried Ruin and Abstergo Entertainment bring a lost piece back from the graveyard to the hand: the way back to
     * the kill when a removal or a counterspell took half of it.
     */
    static SpellAbility recover(final Player ai, final List<SpellAbility> all) {
        Card lost = null;
        for (final String n : RECOVER) {
            if (have(ai, n) || HELM.equals(n) && mine(ai, RIP) == null && inHand(ai, RIP) == null) {
                continue;
            }
            for (final Card c : ai.getCardsIn(ZoneType.Graveyard)) {
                if (n.equals(c.getName())) {
                    lost = c;
                }
            }
            if (lost != null) {
                break;
            }
        }
        if (lost == null) {
            return null;
        }
        for (final String land : Arrays.asList("Buried Ruin", "Abstergo Entertainment")) {
            final Card l = mine(ai, land);
            if (l == null || l.isTapped()) {
                continue;
            }
            for (final SpellAbility sa : all) {
                if (sa == null || sa.getHostCard() != l || sa.getApi() != ApiType.ChangeZone || !sa.usesTargeting()) {
                    continue;
                }
                sa.setActivatingPlayer(ai);
                sa.resetTargets();
                if (sa.canTarget(lost) && sa.getTargets().add(lost) && playable(ai, sa)) {
                    log(ai, land + " brings " + lost.getName() + " back from the graveyard");
                    return sa;
                }
                sa.resetTargets();
            }
        }
        return null;
    }

    /** Silence or Orim's Chant before the kill, leaving {@code spare} mana for it. */
    static SpellAbility protection(final Player ai, final List<SpellAbility> all, final int spare) {
        for (final String n : Arrays.asList(SILENCE, CHANT)) {
            final SpellAbility s = spellOf(all, n);
            if (s != null && targetOpponent(ai, s) && playable(ai, s)
                    && forge.ai.ComputerUtilMana.getAvailableManaEstimate(ai, false) >= s.getPayCosts().getTotalMana().getCMC() + spare) {
                return s;
            }
        }
        return null;
    }

    /** The missing half of the kill from the hand, with protection against counters when it is at hand. */
    static SpellAbility assemble(final Player ai, final List<SpellAbility> all, final Opp opp) {
        final boolean servantHere = mine(ai, SERVANT) != null;
        final boolean grindHere = mine(ai, GRINDSTONE) != null;
        String cast = null;
        if (!servantHere && inHand(ai, SERVANT) != null && (grindHere || inHand(ai, GRINDSTONE) != null)) {
            cast = SERVANT;
        } else if (!grindHere && inHand(ai, GRINDSTONE) != null && (servantHere || inHand(ai, SERVANT) != null)) {
            cast = GRINDSTONE;
        }
        if (cast == null) {
            return null;
        }
        final SpellAbility s = spellOf(all, cast);
        if (s == null || !playable(ai, s)) {
            return null;
        }
        if ((opp.hate() || opp.removalDeck() || opp.burnDeck()) && !protectedNow(ai)) {
            final SpellAbility abolisher = spellOf(all, ABOLISHER);
            if (abolisher != null && playable(ai, abolisher)) {
                log(ai, "Grand Abolisher before " + cast);
                return abolisher;
            }
            final SpellAbility guard = protection(ai, all, s.getPayCosts().getTotalMana().getCMC());
            if (guard != null) {
                log(ai, "protects " + cast + " with " + guard.getHostCard().getName());
                return guard;
            }
            final SpellAbility grid = defenseGridFirst(ai, all, opp);
            if (grid != null) {
                return grid;
            }
        }
        log(ai, "casts combo piece " + cast);
        return s;
    }

    /** Oswald from the command zone: as soon as possible, after Giver of Runes against burn when both fit. */
    static SpellAbility castOswald(final Player ai, final List<SpellAbility> all, final Opp opp) {
        if (mine(ai, OSWALD) != null) {
            return null;
        }
        SpellAbility osw = null;
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h != null && sa.isSpell() && OSWALD.equals(h.getName())) {
                osw = sa;
                break;
            }
        }
        // Command Beacon: once the commander tax is two or more, Oswald comes back through the hand at his printed cost
        final Card beacon = mine(ai, "Command Beacon");
        if (osw != null && beacon != null && !beacon.isTapped() && osw.getHostCard().isInZone(ZoneType.Command)
                && ai.getCommanderCast(osw.getHostCard()) >= 1
                && forge.ai.ComputerUtilMana.getAvailableManaEstimate(ai, false) >= 3) {
            final SpellAbility back = abilityOf(all, beacon, ApiType.ChangeZone);
            if (back != null && playable(ai, back)) {
                log(ai, "Command Beacon brings Oswald back to the hand");
                return back;
            }
        }
        if (osw == null || !playable(ai, osw)) {
            return null;
        }
        final SpellAbility shielded = scepterBeforeOswald(ai, all, opp);
        if (shielded != null) {
            return shielded;
        }
        if (walkerCommander(ai) != null && mine(ai, "Pithing Needle") == null && mine(ai, "Disruptor Flute") == null) {
            for (final String stop : Arrays.asList("Pithing Needle", "Disruptor Flute")) {
                final SpellAbility w = spellOf(all, stop);
                if (w != null && inHand(ai, stop) != null && playable(ai, w)) {
                    log(ai, stop + " before Oswald against " + walkerCommander(ai).getName());
                    return w;
                }
            }
        }
        if ((opp.burnDeck() || opp.removalDeck()) && !have(ai, "Mithril Coat")) {
            // the armour: Stoneforge Mystic or Cloud look for Mithril Coat before Oswald shows up
            for (final String smith : Arrays.asList("Stoneforge Mystic", "Cloud, Midgar Mercenary")) {
                final SpellAbility w = spellOf(all, smith);
                if (w != null && inHand(ai, smith) != null && playable(ai, w)) {
                    log(ai, smith + " before Oswald: the Coat first");
                    return w;
                }
            }
        }
        if ((opp.burnDeck() || opp.hate() || opp.removalDeck()) && mine(ai, "Giver of Runes") == null && mine(ai, ABOLISHER) == null
                && mine(ai, "Mother of Runes") == null) {
            for (final String guard : Arrays.asList("Giver of Runes", "Mother of Runes",
                    opp.burnDeck() ? "Burrenton Forge-Tender" : "Giver of Runes", ABOLISHER, "Voice of Victory")) {
                final SpellAbility g = spellOf(all, guard);
                if (g != null && playable(ai, g)) {
                    log(ai, guard + " before Oswald");
                    return g;
                }
            }
        }
        // against counterspells: Winter Orb before Oswald (their mana for counterspells dries up)
        if (opp.counterDeck() && mine(ai, "Winter Orb") == null && inHand(ai, "Winter Orb") != null
                && lockTime(ai, "Winter Orb", opp)) {
            final SpellAbility orb = spellOf(all, "Winter Orb");
            if (orb != null && playable(ai, orb)) {
                log(ai, "Winter Orb before Oswald against counterspells");
                return orb;
            }
        }
        // against counterspells: Silence or Orim's Chant first when the mana pays both, else one more land for it
        if (opp.counterDeck() && !protectedNow(ai)) {
            final SpellAbility guard = protection(ai, all, osw.getPayCosts().getTotalMana().getCMC());
            if (guard != null) {
                log(ai, guard.getHostCard().getName() + " before Oswald against counterspells");
                return guard;
            }
            if (waitForSilence(ai)) {
                return null;
            }
        }
        // against burn: Absolute Law (no creature can be burnt any more), then Crimson Acolyte, before Oswald
        if (opp.burnDeck() && !opp.counterDeck() && mine(ai, BARRICADE) == null && mine(ai, ASYLUM) == null
                && mine(ai, "Bubble Matrix") == null) {
            for (final String shield : Arrays.asList("Bubble Matrix", BARRICADE, ASYLUM, "Absolute Law", "Crimson Acolyte")) {
                final SpellAbility w = spellOf(all, shield);
                if (w != null && !("Absolute Law".equals(shield) && servantNamesRed(ai)) && mine(ai, shield) == null && inHand(ai, shield) != null && playable(ai, w)) {
                    log(ai, shield + " before Oswald against burn");
                    return w;
                }
            }
        }
        // against burn with many creatures Oswald dies at once: the Bridge or the Meekstone from the hand come first
        if (opp.swarmOrAggro() && (opp.burnDeck() || opponent(ai).getCreaturesInPlay().size() >= 2) || opp.fattyDeck()) {
            for (final String wall : Arrays.asList("Authority of the Consuls", "Ensnaring Bridge", "Moat", SANCTUARY, REVERENCE, "Meekstone")) {
                if (("Moat".equals(wall) || SANCTUARY.equals(wall)) && mine(ai, "Ensnaring Bridge") != null) {
                    continue; // one wall is enough before Oswald
                }
                final SpellAbility w = spellOf(all, wall);
                if (w != null && mine(ai, wall) == null && inHand(ai, wall) != null && playable(ai, w)) {
                    log(ai, wall + " before Oswald against the creatures");
                    return w;
                }
            }
        }
        final SpellAbility flailSa = flailFirst(ai, all, opp);
        if (flailSa != null) {
            return flailSa;
        }
        final SpellAbility grid = defenseGridFirst(ai, all, opp);
        if (grid != null) {
            return grid;
        }
        if (opp.removalDeck() || opp.burnDeck()) {
            // haste first: with the Boots or the Greaves waiting, Oswald works the turn he lands and is hard to kill
            for (final String shoes : Arrays.asList("Lightning Greaves", "Swiftfoot Boots", "Lavaspur Boots")) {
                final SpellAbility g = spellOf(all, shoes);
                if (g != null && inHand(ai, shoes) != null && playable(ai, g)) {
                    log(ai, shoes + " before Oswald");
                    return g;
                }
            }
            final int lands = (int) ai.getCardsIn(ZoneType.Battlefield).stream().filter(Card::isLand).count();
            if (mine(ai, "Lightning Greaves") == null
                    && (mine(ai, "Lavaspur Boots") != null || mine(ai, "Swiftfoot Boots") != null) && lands < 6
                    && forge.ai.ComputerUtilMana.getAvailableManaEstimate(ai, false)
                            < osw.getPayCosts().getTotalMana().getCMC() + 1) {
                return null; // one more mana and the Boots go on at once
            }
            final int mana = forge.ai.ComputerUtilMana.getAvailableManaEstimate(ai, false);
            if (inHand(ai, "Mithril Coat") != null && !shod(ai) && mine(ai, "Giver of Runes") == null
                    && mine(ai, "Mother of Runes") == null && mana == osw.getPayCosts().getTotalMana().getCMC() + 2) {
                return null; // one more mana and the Coat answers the first removal
            }
            final Card mystic = mine(ai, "Stoneforge Mystic");
            if (inHand(ai, "Mithril Coat") != null && mystic != null && !shod(ai) && lands < 6
                    && mana == osw.getPayCosts().getTotalMana().getCMC() + 1) {
                return null; // one more mana and Stoneforge Mystic drops the Coat on him in answer to the first removal
            }
        }
        if (softCounterRisk(ai, opp, osw)) {
            return null; // Force Spike, Mana Tithe, Daze: one more land first
        }
        log(ai, "casts Oswald");
        return osw;
    }

    /** Lavaspur Boots on Oswald: ward against removal and haste to climb the chain at once. */
    /** Greaves, Swiftfoot Boots or Lavaspur Boots are already in play. */
    static boolean shod(final Player ai) {
        return mine(ai, "Lightning Greaves") != null || mine(ai, "Swiftfoot Boots") != null || mine(ai, "Lavaspur Boots") != null;
    }

    /**
     * With Painter's Servant on the table he is the piece their removal wants (Simone): Lightning Greaves move onto him
     * for nothing, and without the Greaves the Mithril Coat is equipped on him for three when no kill is possible this
     * turn (he is not legendary, so the Coat does not attach by itself).
     */
    /** The Grindstone on the table or in hand: with the Servant in play the kill is a turn away. */
    static boolean killNear(final Player ai) {
        return mine(ai, GRINDSTONE) != null || inHand(ai, GRINDSTONE) != null;
    }

    static SpellAbility guardServant(final Player ai, final List<SpellAbility> all) {
        final SpellAbility move = guardServantMove(ai, all);
        if (move != null && TRIED.merge(ai.getGame().getId() + ":" + ai.getGame().getPhaseHandler().getTurn() + ":guard"
                + move.getHostCard().getId(), 1, Integer::sum) > 2) {
            return null;
        }
        return move;
    }

    private static SpellAbility guardServantMove(final Player ai, final List<SpellAbility> all) {
        final Card servant = mine(ai, SERVANT);
        // a Servant that is no creature any more (Swift Reconfiguration) cannot wear anything: the Greaves were
        // activated 5674 times in one game against Phelia; one try a turn in any case
        if (servant == null || !servant.isCreature()) {
            return null;
        }
        final Card greaves = mine(ai, "Lightning Greaves");
        final Card oswaldNow = mine(ai, OSWALD);
        // Simone: the Greaves leave Oswald only to protect the Servant with the kill a turn away (the Grindstone on
        // the table or in hand); Greaves that Oswald does not wear go on the Servant freely
        if (greaves != null && (killNear(ai) || oswaldNow == null)) {
            if (servant.equals(greaves.getEquipping())) {
                return null;
            }
            final SpellAbility move = equip(ai, all, greaves, servant);
            if (move != null) {
                log(ai, "Lightning Greaves move to Painter's Servant: the piece their removal wants");
                return move;
            }
        }
        final Card coat = mine(ai, "Mithril Coat");
        final Card grind = mine(ai, GRINDSTONE);
        if (coat != null && !servant.equals(coat.getEquipping()) && (grind == null || grind.isTapped())
                && (opp(ai).removalDeck() || opp(ai).burnDeck())) {
            final SpellAbility wear = equip(ai, all, coat, servant);
            if (wear != null) {
                log(ai, "Mithril Coat is equipped on Painter's Servant: indestructible until the kill");
                return wear;
            }
        }
        return null;
    }

    static SpellAbility equipBoots(final Player ai, final List<SpellAbility> all) {
        final Card oswald = mine(ai, OSWALD);
        if (mine(ai, SERVANT) != null) {
            final SpellAbility guard = guardServant(ai, all);
            if (guard != null) {
                return guard;
            }
        }
        // the shroud of the Greaves also stops Mother of Runes, Giver of Runes, Skrelv and the other equipment:
        // with one of them around the Boots go first
        final boolean targetsWanted = mine(ai, "Mother of Runes") != null || mine(ai, "Giver of Runes") != null
                || mine(ai, "Skrelv, Defector Mite") != null || inHand(ai, "Mithril Coat") != null;
        final Card other = mine(ai, "Swiftfoot Boots") != null ? mine(ai, "Swiftfoot Boots") : mine(ai, "Lavaspur Boots");
        final Card servantNow = mine(ai, SERVANT);
        // the Greaves that went to the Servant stay there while the kill is near; otherwise they are Oswald's
        final Card greaves = servantNow != null && killNear(ai) ? null : mine(ai, "Lightning Greaves");
        final Card boots;
        if (oswald != null && (other != null && oswald.equals(other.getEquipping())
                || greaves != null && oswald.equals(greaves.getEquipping()))) {
            boots = null; // shod already: no moving around
        } else {
            boots = targetsWanted && other != null ? other : greaves != null ? greaves : other;
        }
        final SpellAbility shoes = equip(ai, all, boots, oswald);
        if (shoes != null) {
            return shoes;
        }
        // Mithril Coat left behind by an Oswald who died or came back: it goes on the new one
        final Card coat = mine(ai, "Mithril Coat");
        if (coat != null && oswald != null && !oswald.equals(coat.getEquipping())
                && (servantNow == null || !servantNow.equals(coat.getEquipping()))
                && (opp(ai).burnDeck() || opp(ai).removalDeck())) {
            final SpellAbility wear = equip(ai, all, coat, oswald);
            if (wear != null) {
                return wear;
            }
        }
        // Cathar's Shield: Oswald as a 2/5 lives through the burn; against the other decks it stays food for him
        final Opp opp = opp(ai);
        return opp.burnDeck() || opp.removalDeck() ? equip(ai, all, mine(ai, SHIELD), oswald) : null;
    }

    static final String SHIELD = "Cathar's Shield";
    static final String FLAIL = "Conqueror's Flail";
    static final String BARRICADE = "Crystal Barricade";
    static final String ASYLUM = "Mark of Asylum";
    static final String TRANSFIXER = "Auriok Transfixer";
    /** What Rebuff the Wicked defends beyond Oswald and the Servant. */
    static final Set<String> REBUFF_FOR = new HashSet<>(Arrays.asList(OSWALD, SERVANT, GRINDSTONE, SCEPTER, "Ensnaring Bridge",
            "Winter Orb", "Static Orb", BARRICADE, FLAIL, "Grand Abolisher", "Torpor Orb"));

    /**
     * Conqueror's Flail against decks with counterspells or instant answers: cast with a creature on the table, then
     * equipped (to the sturdiest creature that is not Oswald, so that the Greaves stay free for him).
     */
    static SpellAbility flailFirst(final Player ai, final List<SpellAbility> all, final Opp opp) {
        if (!opp.counterDeck() && !answersDeck(opp)) {
            return null;
        }
        final Card flail = mine(ai, FLAIL);
        if (flail == null) {
            final SpellAbility cast = ai.getCreaturesInPlay().isEmpty() ? null : spellOf(all, FLAIL);
            if (cast != null && playable(ai, cast)) {
                log(ai, "Conqueror's Flail before the key spells");
                return cast;
            }
            return null;
        }
        if (flail.getEquipping() != null) {
            return null;
        }
        Card best = null;
        for (final Card c : ai.getCreaturesInPlay()) {
            if (c.hasKeyword(forge.game.keyword.Keyword.SHROUD)) {
                continue;
            }
            final int v = (OSWALD.equals(c.getName()) || SERVANT.equals(c.getName()) ? 0 : 100) + c.getNetToughness();
            if (best == null || v > (OSWALD.equals(best.getName()) || SERVANT.equals(best.getName()) ? 0 : 100) + best.getNetToughness()) {
                best = c;
            }
        }
        return equip(ai, all, flail, best);
    }

    /** Silence, Orim's Chant or Grand Abolisher are in hand and one or two more lands pay them together with Oswald. */
    static boolean waitForSilence(final Player ai) {
        final long lands = ai.getCardsIn(ZoneType.Battlefield).stream().filter(Card::isLand).count();
        return lands < 5 && (inHand(ai, SILENCE) != null || inHand(ai, CHANT) != null || inHand(ai, ABOLISHER) != null);
    }

    /** Stoneforge Mystic puts the equipment in her controller's hand onto the battlefield at the opponent's end step. */
    static SpellAbility stoneforge(final Player ai, final List<SpellAbility> all, final PhaseHandler ph) {
        final Card mystic = mine(ai, "Stoneforge Mystic");
        if (mystic == null || mystic.isTapped() || mystic.isSick() || ph.isPlayerTurn(ai) || !ph.is(PhaseType.END_OF_TURN)) {
            return null;
        }
        boolean equipment = false;
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            equipment |= c.isEquipment();
        }
        final SpellAbility put = equipment ? abilityOf(all, mystic, ApiType.ChangeZone) : null;
        if (put != null && playable(ai, put)) {
            log(ai, "Stoneforge Mystic puts an equipment onto the battlefield");
            return put;
        }
        return null;
    }

    /** What a seven-card hand needs against the fastest decks: a wall, the way to find it, or cheap removal. */
    static final Set<String> EARLY_DEFENSE = new HashSet<>(Arrays.asList("Ensnaring Bridge", "Meekstone", "Enlightened Tutor",
            "Urza's Saga", "Portable Hole", "Swords to Plowshares", "Path to Exile", "On Thin Ice", "Solitude",
            "Burrenton Forge-Tender", "Shield Sphere", "Pacification Array", "Absolute Law", "Crimson Acolyte", "Dusk Rose Reliquary", "Authority of the Consuls", "Crystal Barricade", "Mark of Asylum"));

    static final String HOPE = "Hope of Ghirapur";

    static boolean answersDeck(final Opp opp) {
        return opp.hate() || opp.removalDeck() || opp.burnDeck();
    }

    /** Hope of Ghirapur is about to hit: untapped, able to attack, no flyer or reach creature to stop it. */
    static boolean hopeWillConnect(final Player ai, final Opp opp) {
        final Card hope = mine(ai, HOPE);
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (hope == null || hope.isTapped() || hope.isSick() || !answersDeck(opp) || !ph.isPlayerTurn(ai) || !ph.is(PhaseType.MAIN1)) {
            return false;
        }
        for (final Card c : opponent(ai).getCreaturesInPlay()) {
            if (!c.isTapped() && (c.hasKeyword(forge.game.keyword.Keyword.FLYING) || c.hasKeyword(forge.game.keyword.Keyword.REACH))) {
                return false;
            }
        }
        return true;
    }

    /**
     * After Hope of Ghirapur has hit, in the second main phase: sacrificed when the opponent's deck has answers and
     * Oswald or a piece of the kill is about to come down or to be defended through the opponent's turn.
     */
    static SpellAbility hopeStep(final Player ai, final List<SpellAbility> all, final Opp opp) {
        final Card hope = mine(ai, HOPE);
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (hope == null || !answersDeck(opp) || !ph.isPlayerTurn(ai) || !ph.is(PhaseType.MAIN2)) {
            return null;
        }
        final boolean worth = mine(ai, OSWALD) != null || mine(ai, SERVANT) != null || inHand(ai, SERVANT) != null
                || inHand(ai, GRINDSTONE) != null || spellOf(all, OSWALD) != null;
        final SpellAbility sa = worth ? abilityOf(all, hope, ApiType.Effect) : null;
        if (sa == null) {
            return null;
        }
        sa.resetTargets();
        final Player o = opponent(ai);
        if (sa.canTarget(o) && sa.getTargets().add(o) && playable(ai, sa)) {
            log(ai, "Hope of Ghirapur: no noncreature spells for the opponent until the next turn");
            return sa;
        }
        sa.resetTargets();
        return null;
    }

    /**
     * The four plans of the deck, one per kind of opposing deck:
     * WALL against burn with many creatures (Bridge, Meekstone and removal first, Oswald only with the Boots);
     * COMBO against creature decks without answers (the kill as fast as it comes);
     * PROTECT against counterspells (Silence, Abolisher, Hope of Ghirapur, then the kill; Winter Orb on their mana);
     * STAX against control and removal-heavy midrange (locks and the Scepter, the kill behind them).
     */
    enum Plan { WALL, COMBO, PROTECT, STAX }

    static Plan plan(final Opp opp) {
        if (opp.counterDeck()) {
            return Plan.PROTECT; // also when the deck burns (Aragorn): the counterspells decide how the kill is cast
        }
        if (opp.burnDeck() && opp.swarmOrAggro()) {
            return Plan.WALL;
        }
        if (opp.comboFirst()) {
            return Plan.COMBO;
        }
        return opp.counterDeck() ? Plan.PROTECT : Plan.STAX;
    }

    static final Set<String> COMBO_HAND = new HashSet<>(Arrays.asList(SERVANT, GRINDSTONE, "Enlightened Tutor", "Urza's Saga",
            "Ornithopter", "Phyrexian Walker", "Shield Sphere", "Nesting Bot", "Arcum's Astrolabe", "Portable Hole",
            "Hope of Ghirapur", "Thraben Inspector", "Novice Inspector", "Servo Schematic", "Stoneforge Mystic", "Prized Statue",
            "Assembly Specialist", "Gleaming Barrier"));
    static final Set<String> PROTECT_HAND = new HashSet<>(Arrays.asList(ABOLISHER, SILENCE, CHANT, "Hope of Ghirapur", SCEPTER,
            "Winter Orb", "Esper Sentinel", "Giver of Runes", "Mother of Runes", "Enlightened Tutor", "Tangle Wire",
            "Benevolent Bodyguard", "Skrelv, Defector Mite", "Voice of Victory", "Conqueror's Flail", "Rebuff the Wicked", "Mana Web"));
    static final Set<String> STAX_HAND = new HashSet<>(Arrays.asList("Winter Orb", "Static Orb", "Tangle Wire", SCEPTER, CHANT,
            SILENCE, "Esper Sentinel", "Palantír of Orthanc", "Scroll Rack", "Tezzeret, Cruel Captain", "Urza's Saga",
            "Nettlecyst", "Stoneforge Mystic", "Enlightened Tutor", "Torpor Orb", "Winter Moon", "Ensnaring Bridge",
            "Mother of Runes", "Giver of Runes", "Lightning Greaves", "Swiftfoot Boots", "Lavaspur Boots", "Mithril Coat",
            SERVANT, GRINDSTONE));

    /** The cards one of which a seven-card hand must hold for the plan against this opponent. */
    static Set<String> planHand(final Plan plan) {
        switch (plan) {
            case WALL: return EARLY_DEFENSE;
            case COMBO: return COMBO_HAND;
            case PROTECT: return PROTECT_HAND;
            default: return STAX_HAND;
        }
    }

    /**
     * True when the card is one a hand is kept for under this plan: the names taught for the Oswald list, and with
     * -Doswald.tags=true also any card whose roles in the catalogue fit the plan (so a new card needs no teaching).
     */
    static boolean inPlanHand(final Plan plan, final String card) {
        if (planHand(plan).contains(card)) {
            return true;
        }
        if (!OppRead.TAGS) {
            return false;
        }
        final List<String> r = OppRead.roles(card);
        final boolean finds = r.contains("tutore") && !r.contains("terra");
        switch (plan) {
            // the sub-types of stax say which brake fits the plan: a brake on attacks is a wall, one on spells a shield
            case WALL: return finds || r.contains("blocco") || r.contains("stax-attacco") || r.contains("rimozione")
                    || r.contains("rimozione-di-massa");
            case COMBO: return finds || r.contains("minaccia") && !OppRead.partners(card).isEmpty();
            case PROTECT: return finds || r.contains("protezione") || r.contains("stax-magie");
            default: return finds || r.contains("stax") || r.contains("protezione")
                    || r.contains("minaccia") && !OppRead.partners(card).isEmpty();
        }
    }

    /** A land that searches for a land (names of the Oswald list; by roles with -Doswald.tags=true). */
    static boolean fetch(final String card) {
        return FETCHES.contains(card) || OppRead.TAGS && OppRead.is(card, "terra") && OppRead.is(card, "tutore");
    }

    /** A card that finds or draws cards. */
    static boolean finder(final String card) {
        return FINDERS.contains(card) || OppRead.TAGS && !OppRead.is(card, "terra")
                && (OppRead.is(card, "tutore") || OppRead.is(card, "pesca"));
    }

    static boolean servantNamesRed(final Player ai) {
        final Card servant = mine(ai, SERVANT);
        return servant != null && servant.hasChosenColor("red");
    }

    /** Deadpool, Trading Card: cheap removal and creatures the locks do not stop. The kill from the hand is the plan. */
    static boolean vsDeadpool(final Player ai) {
        for (final Card c : opponent(ai).getCommanders()) {
            if (MetaPilot.DEADPOOL.equals(c.getName())) {
                return true;
            }
        }
        return false;
    }

    static final String ZIRDA = "Zirda, the Dawnwaker";
    static final List<String> ARMAGEDDONS = Arrays.asList("Armageddon", "Ravages of War");

    /** Zirda from the command zone as soon as the mana is there (the first two casts; later the rest of the AI decides). */
    static SpellAbility castZirda(final Player ai, final List<SpellAbility> all) {
        if (mine(ai, ZIRDA) != null) {
            return null;
        }
        for (final SpellAbility s : all) {
            final Card h = s == null ? null : s.getHostCard();
            if (h != null && s.isSpell() && ZIRDA.equals(h.getName()) && h.isInZone(ZoneType.Command)
                    && ai.getCommanderCast(h) <= 1 && playable(ai, s)) {
                log(ai, "casts Zirda");
                return s;
            }
        }
        return null;
    }

    /** Mana that survives an Armageddon: permanents that are no land and make mana. */
    static int manaWithoutLands(final Player ai) {
        int n = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            n += !c.isLand() && !c.getManaAbilities().isEmpty() ? 1 : 0;
        }
        return n;
    }

    /** Armageddon when the table is ours afterwards: mana without lands, or the board in hand (Bridge, more power). */
    static boolean armageddonTime(final Player ai) {
        final Player o = opponent(ai);
        int oppLands = 0;
        for (final Card c : o.getCardsIn(ZoneType.Battlefield)) {
            oppLands += c.isLand() ? 1 : 0;
        }
        if (oppLands < 3) {
            return false;
        }
        int mine = 0;
        int theirs = 0;
        for (final Card c : ai.getCreaturesInPlay()) {
            mine += c.getNetPower();
        }
        for (final Card c : o.getCreaturesInPlay()) {
            theirs += c.getNetPower();
        }
        final boolean held = mine(ai, "Ensnaring Bridge") != null || mine > theirs && mine >= 3;
        return manaWithoutLands(ai) >= 2 && manaWithoutLands(ai) > manaWithoutLands(o) && theirs <= mine + 2 || held;
    }

    static SpellAbility armageddon(final Player ai, final List<SpellAbility> all) {
        for (final String n : ARMAGEDDONS) {
            final SpellAbility s = spellOf(all, n);
            if (s != null && armageddonTime(ai) && playable(ai, s)) {
                log(ai, "casts " + n + " with " + manaWithoutLands(ai) + " mana that stays");
                return s;
            }
        }
        return null;
    }

    static SpellAbility equip(final Player ai, final List<SpellAbility> all, final Card boots, final Card oswald) {
        if (oswald == null || boots == null || oswald.equals(boots.getEquipping())) {
            return null;
        }
        for (final SpellAbility sa : all) {
            if (sa != null && boots.equals(sa.getHostCard()) && sa.isEquip()) {
                sa.resetTargets();
                if (sa.canTarget(oswald) && sa.getTargets().add(oswald) && playable(ai, sa)) {
                    log(ai, "equips " + boots.getName() + " to " + oswald.getName());
                    return sa;
                }
                sa.resetTargets();
            }
        }
        return null;
    }

    /** Against counterspells: Defense Grid before the key spells, when it is not in play yet. */
    static SpellAbility defenseGridFirst(final Player ai, final List<SpellAbility> all, final Opp opp) {
        if (!opp.counterDeck() || mine(ai, "Defense Grid") != null || mine(ai, ABOLISHER) != null || gridWaits(ai)) {
            return null;
        }
        final SpellAbility grid = spellOf(all, "Defense Grid");
        if (grid != null && playable(ai, grid)) {
            log(ai, "Defense Grid before the key spells");
            return grid;
        }
        return null;
    }

    /**
     * Against a tempo deck with soft counters (Force Spike, Mana Tithe, Daze, Mana Leak) a key spell waits for one spare
     * mana while the opponent holds mana up, in the first turns only: later the soft counters are dead cards.
     */
    static boolean softCounterRisk(final Player ai, final Opp opp, final SpellAbility sa) {
        if (!opp.counterDeck() || mine(ai, ABOLISHER) != null || mine(ai, "Defense Grid") != null || opponentCantCast(ai)) {
            return false;
        }
        final long lands = ai.getCardsIn(ZoneType.Battlefield).stream().filter(Card::isLand).count();
        if (lands >= 6) {
            return false;
        }
        boolean open = false;
        for (final Card c : opponent(ai).getCardsIn(ZoneType.Battlefield)) {
            open |= c.isLand() && !c.isTapped();
        }
        return open && forge.ai.ComputerUtilMana.getAvailableManaEstimate(ai, false)
                < sa.getPayCosts().getTotalMana().getCMC() + 1;
    }

    /** The opponent's commander is on the table and hits for four or more. */
    /** Moat, or Island Sanctuary (it holds the ground on the turns its draw is skipped). */
    static boolean commanderIs(final Player ai, final String name) {
        for (final Card c : opponent(ai).getCommanders()) {
            if (name.equals(c.getName())) {
                return true;
            }
        }
        return false;
    }

    static boolean moatLike(final Player ai) {
        return mine(ai, "Moat") != null || mine(ai, SANCTUARY) != null;
    }

    /**
     * One of the opponent's creatures cannot hurt us in combat any more: Moat or Sanctuary on the ground, Reverence
     * at power 2 or less, the Bridge above the cards in our hand, Meekstone on a tapped creature of power 3 or more
     * (entered tapped under Authority of the Consuls, or tapped by Tangle Wire or by its own attack).
     */
    static boolean heldOff(final Player ai, final Card c) {
        final int p = c.getNetPower();
        if (p <= 0) {
            return true;
        }
        if (moatLike(ai) && !c.hasKeyword(Keyword.FLYING)) {
            return true;
        }
        if (mine(ai, REVERENCE) != null && p <= 2) {
            return true;
        }
        if (mine(ai, "Ensnaring Bridge") != null && p > ai.getCardsIn(ZoneType.Hand).size()) {
            return true;
        }
        return mine(ai, "Meekstone") != null && p >= 3 && c.isTapped();
    }

    /**
     * Grindstone without the Servant: only when the table is locked, at the opponent's end step, with three lands to
     * spare beyond the two the Scepter copy needs in their upkeep.
     */
    static boolean grindAlone(final Player ai) {
        final forge.game.phase.PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (!tableLocked(ai) || ph.isPlayerTurn(ai) || !ph.is(PhaseType.END_OF_TURN)) {
            return false;
        }
        final Card scepter = mine(ai, SCEPTER);
        final int reserve = scepter != null && !scepter.getImprintedCards().isEmpty() ? 2 : 0;
        int untapped = 0;
        for (final Card l : ai.getCardsIn(ZoneType.Battlefield)) {
            untapped += l.isLand() && !l.isTapped() ? 1 : 0;
        }
        return untapped >= 3 + reserve;
    }

    /** Every creature of theirs is held off by our locks (at least one lock on the table): the table is ours. */
    static boolean tableLocked(final Player ai) {
        if (mine(ai, "Ensnaring Bridge") == null && mine(ai, REVERENCE) == null && !moatLike(ai)
                && mine(ai, "Meekstone") == null) {
            return false;
        }
        for (final Card c : opponent(ai).getCreaturesInPlay()) {
            if (!heldOff(ai, c)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Island Sanctuary: the draw is skipped when a creature on the ground could hit us, or against a creature deck
     * (haste); otherwise the card is worth more than the wall.
     */
    public static boolean sanctuarySkip(final Player ai) {
        // the draw is a card for the combo: it is given up only when the ground attack really hurts
        final Card bridge = mine(ai, "Ensnaring Bridge");
        if (bridge != null && mine(ai, "Winter Orb") != null) {
            log(ai, "Island Sanctuary: skips the draw, hard lock with Winter Orb and the Bridge (the hand stays small)");
            return true;
        }
        final int hand = ai.getCardsIn(ZoneType.Hand).size();
        int ground = 0;
        Card biggest = null;
        for (final Card c : opponent(ai).getCreaturesInPlay()) {
            if (c.getNetPower() <= 0 || c.hasKeyword(Keyword.FLYING) || c.hasKeyword("Landwalk:Island")) {
                continue;
            }
            if (bridge != null && c.getNetPower() > hand) {
                continue; // the Bridge holds it already
            }
            ground += c.getNetPower();
            if (biggest == null || c.getNetPower() > biggest.getNetPower()) {
                biggest = c;
            }
        }
        final int life = ai.getLife();
        if (ground >= 3 || ground > 0 && life <= 3 * ground) {
            log(ai, "Island Sanctuary: skips the draw, " + ground + " power on the ground (" + biggest.getName() + ")");
            return true;
        }
        if (ground == 0 && opp(ai).swarmOrAggro() && life <= 8) {
            log(ai, "Island Sanctuary: skips the draw against the hasty creatures, life " + life);
            return true;
        }
        return false;
    }

    static boolean hitterInPlay(final Player ai) {
        for (final Card c : opponent(ai).getCreaturesInPlay()) {
            if (c.isCommander() && c.getNetPower() >= 4 && !c.hasKeyword(Keyword.FLYING)) {
                return true;
            }
        }
        return false;
    }

    static boolean commanderInPlay(final Player ai) {
        for (final Card c : opponent(ai).getCardsIn(ZoneType.Battlefield)) {
            if (c.isCommander()) {
                return true;
            }
        }
        return false;
    }

    /** A nonland permanent of theirs worth an exile: four mana or more, a planeswalker, or a creature hitting for three. */
    static boolean threatOnTable(final Player ai) {
        for (final Card c : opponent(ai).getCardsIn(ZoneType.Battlefield)) {
            if (!c.isLand() && !c.isToken() && (c.getCMC() >= 4 || c.isPlaneswalker() || c.isCreature() && c.getNetPower() >= 3)) {
                return true;
            }
        }
        return false;
    }

    static int artifactsOf(final Player ai) {
        int n = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            n += c.isArtifact() ? 1 : 0;
        }
        return n;
    }

    /** The opponent's commander hits hard (Atraxa, Aragorn): Ensnaring Bridge and the removal are kept for it. */
    /** Our cards that can take a resolved Atraxa off the table (Casket, Hole and Skyclave cannot reach mana value 7). */
    static final Set<String> ATRAXA_ANSWERS = new HashSet<>(Arrays.asList("Swords to Plowshares", "Path to Exile", "Erode",
            "Hardlight Containment", "Perilous Snare", "On Thin Ice", "Swift Reconfiguration", "Darksteel Mutation", "Dispatch"));

    static boolean atraxaToCome(final Player ai) {
        for (final Card c : opponent(ai).getCommanders()) {
            if ("Atraxa, Grand Unifier".equals(c.getName()) && !c.isInZone(ZoneType.Battlefield)) {
                return true;
            }
        }
        return false;
    }

    static int atraxaAnswersInHand(final Player ai) {
        return count(ai.getCardsIn(ZoneType.Hand), c -> ATRAXA_ANSWERS.contains(c.getName()));
    }

    static boolean bigCommander(final Player ai) {
        for (final Card c : opponent(ai).getCommanders()) {
            if (c.getNetPower() >= 4 || c.getBasePower() >= 4) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------------------------ the artifact chain

    /**
     * Who is on the other side decides: against a deck that wins with creatures, once they are on the table and hit
     * for real (a third of the life total a turn, or life at ten or less), the Bridge comes before the kill. Against
     * control or burn to the face it does nothing and the kill stays first.
     */
    static boolean creaturePressure(final Player ai, final Opp opp) {
        int power = 0;
        int bodies = 0;
        for (final Card c : opponent(ai).getCreaturesInPlay()) {
            power += Math.max(0, c.getNetPower());
            bodies++;
        }
        if (bodies == 0 || have(ai, SERVANT) && have(ai, GRINDSTONE)) {
            return false;
        }
        final boolean creatureDeck = opp.swarmOrAggro() || bigCommander(ai) || opp.fattyDeck();
        return power * 3 >= ai.getLife() || creatureDeck && (bodies >= 2 || ai.getLife() <= 10 && power >= 2);
    }

    /** How much the deck wants this artifact on the battlefield now. */
    static int want(final Player ai, final Card c, final Opp opp) {
        final int base = wantBase(ai, c, opp);
        // the priorities by deck: what helped most against this opponent comes first
        int w = base > 0 && (priority(ai, 0).contains(c.getName()) || learnedRule(ai, LEARNED_FIRST, c.getName()))
                ? Math.min(99, base + 25) : base;
        if (w > 0 && "Tangle Wire".equals(c.getName())) {
            w = Math.min(99, w + 15); // approved 2026-12-25: the Wire goes down early (+6 points over the other casts)
        }
        if (w > 0 && learnedRule(ai, LEARNED_AVOID, c.getName()) && !killStep(ai)) {
            w = Math.max(1, w / 3); // approved 2026-12-25: against this deck the card lost clearly more than the others
        }
        return w > 0 ? Math.max(1, Math.min(99, w + learned(ai, c.getName()))) : w;
    }

    /**
     * Self-learning (tools/impara.py over the saved rounds): per opponent commander, how much more often we won when
     * this card was cast (smoothed, halved: the rounds are a correlation, not a proof), plus the pairs of our cards that
     * won together more than either alone, when the partner is already on our table. File: -Doswald.learned=path.
     */
    static final Map<String, Map<String, Integer>> LEARNED = loadLearned();
    static final double LEARN_SCALE = Double.parseDouble(System.getProperty("oswald.learnScale", "0.5"));

    static Map<String, Map<String, Integer>> loadLearned() {
        final Map<String, Map<String, Integer>> m = new java.util.HashMap<>();
        final String path = System.getProperty("oswald.learned");
        if (path == null) {
            return m;
        }
        try {
            for (final String line : java.nio.file.Files.readAllLines(java.nio.file.Paths.get(path))) {
                final String[] f = line.split("\t");
                if (f.length == 3) {
                    m.computeIfAbsent(f[0], k -> new java.util.HashMap<>()).put(f[1], Integer.parseInt(f[2].trim()));
                }
            }
        } catch (final Exception e) {
            System.out.println("[Oswald] learned file not read: " + e);
        }
        return m;
    }

    static int learned(final Player ai, final String card) {
        if (LEARNED.isEmpty()) {
            return 0;
        }
        int bonus = 0;
        for (final Card cmd : opponent(ai).getCommanders()) {
            final Map<String, Integer> m = LEARNED.get(cmd.getName());
            if (m == null) {
                continue;
            }
            bonus += m.getOrDefault(card, 0);
            for (final Map.Entry<String, Integer> e : m.entrySet()) {
                final int plus = e.getKey().indexOf('+');
                if (plus < 0) {
                    continue;
                }
                final String a = e.getKey().substring(0, plus), b = e.getKey().substring(plus + 1);
                if (card.equals(a) && mine(ai, b) != null || card.equals(b) && mine(ai, a) != null) {
                    bonus += e.getValue(); // the synergy: its partner is already on our table
                }
            }
            break;
        }
        return (int) Math.round(bonus * LEARN_SCALE);
    }

    /** Rest in Peace already on the table and no Helm yet: the second combo is one card away and comes first. */
    static boolean secondComboFirst(final Player ai) {
        return mine(ai, RIP) != null && !have(ai, HELM) && !millHandsTheWin(ai)
                && !(mine(ai, SERVANT) != null && mine(ai, GRINDSTONE) != null);
    }

    static int wantBase(final Player ai, final Card c, final Opp opp) {
        final String n = c.getName();
        final boolean servant = have(ai, SERVANT);
        final boolean grind = have(ai, GRINDSTONE);
        final int oppCreatures = opponent(ai).getCreaturesInPlay().size();
        if (c.isCreature() && mine(ai, "Grafdigger's Cage") != null) {
            return 0; // its own Cage keeps creature cards in the library: Oswald would sacrifice for nothing
        }
        switch (n) {
            case GRINDSTONE:
                // against counterspells Oswald's search is the way around them: the Grindstone comes from the library
                // the lost games are the games without a kill attempt: the Grindstone comes before every utility,
                // whatever the plan (only the Bridge against a swarm and the Barricade against real burn come first)
                return grind ? 0 : secondComboFirst(ai) ? 60 : servant ? 100 : 80;
            case SERVANT:
                return servant ? 0 : holdServant(ai, opp, 1) ? 0 : secondComboFirst(ai) ? 40 : grind ? 100 : opp.comboFirst() || vsDeadpool(ai) ? 80 : 45;
            case HELM:
                // with Rest in Peace on the table the Helm is the kill itself; without it, a four-mana do-nothing
                return have(ai, n) || millHandsTheWin(ai) ? 0 : mine(ai, RIP) != null ? 100 : inHand(ai, RIP) != null ? (firstComboBroken(ai) ? 95 : 75) : 12;
            case RIP:
                return have(ai, n) ? 0 : mine(ai, HELM) != null || inHand(ai, HELM) != null ? 96 : opp.graveyardDeck() ? 55 : 10;
            case "Nettlecyst":
                return mine(ai, n) != null ? 0 : opp.controlDeck() || mine(ai, "Winter Orb") != null || mine(ai, "Static Orb") != null ? 65 : 45;
            case "Meekstone": {
                if (mine(ai, n) != null) {
                    return 0;
                }
                int big = 0;
                for (final Card oc : opponent(ai).getCreaturesInPlay()) {
                    big += oc.getNetPower() >= 3 ? 1 : 0;
                }
                if (opp.bigDeck() && big == 0 && oppCreatures == 0) {
                    return 35; // their creatures are big: it waits on the table for them
                }
                if (opp.creatures >= 15 && (have(ai, "Authority of the Consuls") || mine(ai, "Tangle Wire") != null
                        || mine(ai, REVERENCE) != null)) {
                    return Math.max(big >= 2 ? 70 : 50, 60); // what enters or is tapped big never untaps again
                }
                if (opp.creatures >= 15 || opp.swarmOrAggro()) {
                    return big >= 2 ? 75 : 60; // phase 1: +10 against creature decks, Simone: it comes first there
                }
                return big >= 2 ? 70 : big == 1 ? 50 : 15;
            }
            case "Authority of the Consuls":
                // their creatures enter tapped: no haste, and with Meekstone the big ones never untap
                return have(ai, n) ? 0 : opp.creatures >= 15 && have(ai, "Meekstone") && opp.big >= 5 ? 70
                        : opp.haste >= 3 || opp.swarmOrAggro() ? 45 : opp.creatures >= 15 ? 30 : 10;
            case SCEPTER:
                if (mine(ai, SCEPTER) != null) {
                    return 0;
                }
                final boolean creatureDeck = opp.swarmOrAggro() || opp.creatures >= 15;
                if (inHand(ai, CHANT) != null || inHand(ai, SILENCE) != null) {
                    if (tableLocked(ai)) {
                        return 95; // no attacks and, with the Chant every upkeep, no spells to break the walls
                    }
                    if (creatureDeck && !opp.controlDeck() && !opp.counterDeck()) {
                        // Simone: against aggro the Chant on the Scepter (never kicked) stops no attack: removal first
                        return SCEPTER_REMOVAL.stream().anyMatch(r -> inHand(ai, r) != null) ? 60 : 35;
                    }
                    return opp.controlDeck() ? 90 : 70; // the lock is what beats hard control
                }
                // a shield or a removal every turn: good, not urgent; a two that draws or makes tokens often does more
                return secondImprint(ai, opp) != null ? 35 : 0;
            case "Lavaspur Boots":
                return shod(ai) ? 10
                        : opp.removalDeck() ? 65 : mine(ai, OSWALD) != null && (opp.burnDeck() || opp.artifactHate > 0) ? 50 : 15;
            case "Winter Moon":
                if (mine(ai, n) == null && commanderIs(ai, "Atraxa, Grand Unifier") && !killStep(ai) && atraxaToCome(ai)) {
                    // Simone (2026-12-24): pushed against Atraxa at any land count; in 175 games Moon before her won 10 of 11
                    return 96;
                }
                if (mine(ai, n) == null && opp.moonDeck() && !killStep(ai)
                        && count(opponent(ai).getCardsIn(ZoneType.Battlefield), Card::isLand) <= 4) {
                    return 90; // first search for Oswald and the tutors, before their mana is up (not over a kill piece)
                }
                return mine(ai, n) == null && lockTime(ai, n, opp) ? 60 : 0;
            case SHIELD:
                return mine(ai, n) == null && mine(ai, OSWALD) != null && opp.burnDeck() ? 60 : 20;
            case "Mithril Coat":
                return have(ai, n) ? 0 : mine(ai, OSWALD) != null && (opp.removalDeck() || opp.burnDeck()) ? 84 : 30;
            case "Pithing Needle":
                return mine(ai, n) == null && walkerCommander(ai) != null ? 88
                        : mine(ai, n) == null && needleCommander(ai) != null ? 55 : 12; // without a target it waits (phase 1: -6)
            case "Torpor Orb": {
                // the opponent's creatures do their work when they enter (Atraxa, Solitude, Fury, Snapcaster Mage, the monarch of Aragorn)
                if (mine(ai, n) != null) {
                    return 0;
                }
                for (final Card cmd : opponent(ai).getCommanders()) {
                    if ("Atraxa, Grand Unifier".equals(cmd.getName()) || "Aragorn, King of Gondor".equals(cmd.getName())) {
                        return 65;
                    }
                }
                return opp.creatures >= 20 ? 45 : 30;
            }
            case "Ensnaring Bridge":
                if (!have(ai, n) && mine(ai, REVERENCE) != null && !opponent(ai).getCreaturesInPlay().isEmpty()) {
                    return 92; // Reverence holds power 2 or less, the Bridge the rest: together nothing attacks
                }
                if (opp.burnDeck() && opp.swarmOrAggro() && !have(ai, n)) {
                    return 95; // the only plan that does not need Oswald alive
                }
                if (!have(ai, n) && creaturePressure(ai, opp)) {
                    return 97; // survive first: the kill comes afterwards, behind the Bridge
                }
                // Simone (2026-12-23, both studies: +3/+4): fetched earlier
                return mine(ai, n) != null ? 0 : opp.swarmOrAggro() || oppCreatures >= 2 || opp.fattyDeck() ? 80 : bigCommander(ai) ? 70 : 45;
            case "Tangle Wire":
                return mine(ai, n) == null && lockTime(ai, n, opp) ? 60 : 0;
            case "Winter Orb":
                return mine(ai, n) == null && lockTime(ai, n, opp) ? (opp.controlDeck() || mine(ai, "Relic Barrier") != null ? 65 : 50) : 0;
            case "Static Orb":
                return mine(ai, n) == null && lockTime(ai, n, opp) ? 55 : 0;
            case "Trinisphere":
                return mine(ai, n) != null || !lockTime(ai, n, opp) ? 0 : opp.controlDeck() || opp.swarmOrAggro() ? 50 : 35;
            case "Grafdigger's Cage":
                return opp.fromLibrary ? 70 : opp.graveyardDeck() ? 55 : 5;
            case "Soulless Jailer":
                return opp.graveyardDeck() ? 55 : 5;
            case REVERENCE:
                // power 2 or less: the swarms on its own, everything together with the Bridge and a hand of two
                if (mine(ai, n) != null) {
                    return 0;
                }
                if (have(ai, "Ensnaring Bridge") || mine(ai, "Meekstone") != null) {
                    return 85; // the other half of the creature lock
                }
                for (final Card cmd : opponent(ai).getCommanders()) {
                    if (cmd.isCreature() && cmd.getBasePower() <= 2 && !opp.bigDeck()) {
                        return 85; // their commander itself cannot attack (Geist: no attack, no Angel)
                    }
                }
                if (opp.bigDeck()) {
                    return oppCreatures >= 2 ? 25 : 10; // their creatures walk past it: only as a half of the lock
                }
                return opp.smallDeck() || opp.swarmOrAggro() ? 85 : oppCreatures >= 2 ? 50 : 15;
            case "Moat":
            case SANCTUARY:
                return opp.swarmOrAggro() || opp.fattyDeck() || hitterInPlay(ai) ? 85 : oppCreatures >= 2 ? 50 : 15;
            case "Blind Obedience":
                return opp.swarmOrAggro() ? 35 : 15;
            case "Parallax Wave":
                return oppCreatures >= 2 ? 40 : 15;
            case "Portable Hole":
            case "Glass Casket":
                return oppCreatures > 0 ? 45 : 10;
            case "Lightning Greaves":
            case "Swiftfoot Boots":
                // Simone: when there is something to protect from removal; against a deck without removal it is not needed
                return shod(ai) ? 10 : (opp.removalDeck() || opp.burnDeck()) && (mine(ai, OSWALD) != null || mine(ai, SERVANT) != null) ? 65
                        : opp.removalDeck() || opp.burnDeck() ? 35 : 10;
            case "Tormod's Crypt":
                return opp.graveyardDeck() ? 35 : 5;
            case "Defense Grid":
                return gridWaits(ai) ? 0 : opp.counterDeck() && (servant || grind) ? 60 : opp.counterDeck() ? 40 : 5;
            case "Ethersworn Canonist":
                return opp.counterDeck() ? 35 : 25;
            case "Palantír of Orthanc":
                return 35;
            case "Mystic Forge":
                return 40;
            case "Reckoner Bankbuster":
                return 30;
            case "Crucible of Worlds":
                return named(ai.getCardsIn(ZoneType.Graveyard), "Dust Bowl") != null
                        || named(ai.getCardsIn(ZoneType.Graveyard), "Ghost Quarter") != null
                        || have(ai, "Dust Bowl") || have(ai, "Ghost Quarter") ? 35 : 15;
            case "Malfunctioning Holodeck":
            case "Perilous Snare":
                // exile on entry: the commander first, then the worst permanent they have
                if (commanderIs(ai, "Atraxa, Grand Unifier") && commanderInPlay(ai) && !atraxaToCome(ai) && mine(ai, n) == null
                        && !killStep(ai)) {
                    // Simone (2026-12-24): Oswald fetches the removal for Atraxa; a fetch after her 47-62% won, none 9-28%
                    return 98;
                }
                return commanderInPlay(ai) && mine(ai, n) == null ? 88 : threatOnTable(ai) ? 55 : 10;
            case "Prized Statue":
                return 30; // a step at two that leaves a Treasure, a step at zero
            case "Dusk Rose Reliquary":
                // put in by Oswald it skips its sacrifice: the answer to a commander of any cost (Aragorn)
                return hitterInPlay(ai) && mine(ai, n) == null ? 90 : oppCreatures > 0 ? 40 : 5;
            case "Expedition Map": {
                // Simone: when a piece for Oswald to sacrifice is missing, or a land is needed
                final boolean fodder = ai.getCardsIn(ZoneType.Battlefield).stream().anyMatch(x -> x.isArtifact() && !x.equals(c) && keep(ai, x, opp) < 20);
                final boolean landShort = ai.getCardsIn(ZoneType.Hand).stream().noneMatch(Card::isLand)
                        && count(ai.getCardsIn(ZoneType.Battlefield), Card::isLand) < 4;
                return mine(ai, OSWALD) != null && !fodder || landShort ? 40 : 5;
            }
            case "Disruptor Flute":
                return !have(ai, n) && mine(ai, "Pithing Needle") == null && walkerCommander(ai) != null ? 86
                        : mine(ai, n) == null && bigCastCommander(ai) != null ? 84
                        // Simone (2026-12-23, both studies, +8/+3 against non-creature decks): fetched earlier there
                        : !have(ai, n) && !(opp.swarmOrAggro() || opp.creatures >= 15) ? 45 : 20;
            case "Walking Ballista":
                return !have(ai, n) && millHandsTheWin(ai) ? 90 : opp.swarmOrAggro() ? 35 : 20; // it shoots Jace down
            case "Pacification Array":
                return mine(ai, n) == null && mine(ai, "Relic Barrier") == null
                        && (mine(ai, "Winter Orb") != null || mine(ai, "Static Orb") != null) ? 65 : 20;
            case "Relic Barrier":
                // with an Orb in play it taps the Orb at the opponent's end step: only the pilot untaps everything
                return mine(ai, n) == null && (mine(ai, "Winter Orb") != null || mine(ai, "Static Orb") != null) ? 70 : 15;
            case "Bubble Matrix":
                // no damage to creatures: burn and fights no longer take Oswald, the Servant or the blockers
                return have(ai, n) ? 0 : opp.burn >= 8 ? 92 : opp.burnDeck() ? 80 : opp.swarmOrAggro() ? 45 : 15;
            case BARRICADE:
                if (!have(ai, n) && commanderIs(ai, "The Great Goblin")) {
                    // we get hexproof: his trigger (2 damage at a target opponent) and the Bombardiers find nobody,
                    // and Fury, Bowmasters, Pyrokinesis no longer kill our creatures
                    return 90;
                }
                return have(ai, n) ? 0 : vsDeadpool(ai) ? 20 : plan(opp) == Plan.WALL && opp.burn >= 10 ? 85 : opp.burnDeck() ? 30 : 20;
            case FLAIL:
                return have(ai, n) ? 0 : opp.counterDeck() ? 75 : answersDeck(opp) ? 45 : 10;
            case ASYLUM:
                return have(ai, n) || have(ai, BARRICADE) ? 0 : opp.burnDeck() ? 75 : 5;
            case "Mana Web":
                // one sided: whoever holds mana up for counterspells or instant removal has to spend it all at once
                // Simone (2026-12-23, both studies: -9/-7 as a fetch): only when it is needed, the turn before the kill
                return have(ai, n) ? 0 : opp.counterDeck() && (have(ai, SERVANT) || have(ai, GRINDSTONE) || have(ai, HELM)) ? 75 : 5;
            case "Skullclamp":
                return have(ai, n) ? 0 : 35;
            case "Ghost Vacuum":
                return have(ai, n) ? 0 : opp.graveyardDeck() ? 40 : 10;
            case "Hope of Ghirapur":
                // phase 1 (-5 as a fetch): it is for the turn of the kill, not a step for its own sake
                return have(ai, n) ? 0 : (have(ai, SERVANT) || have(ai, GRINDSTONE)) && answersDeck(opp) ? (plan(opp) == Plan.PROTECT ? 70 : 45)
                        : answersDeck(opp) ? 25 : 10;
            default:
                return c.isCreature() ? 15 : 10;
        }
    }

    /** What the deck loses by sacrificing it; {@link Integer#MAX_VALUE} when it must never be sacrificed. */
    static int keep(final Player ai, final Card c, final Opp opp) {
        final String n = c.getName();
        if (c.isLand() && c.isArtifact()) {
            return ai.getCardsIn(ZoneType.Battlefield).stream().filter(Card::isLand).count() <= 4 ? 30 : 6;
        }
        if ("Bubble Matrix".equals(n) && c.isInZone(ZoneType.Battlefield) && (opp.burnDeck() || opp.swarmOrAggro())) {
            return Integer.MAX_VALUE; // it is what keeps Oswald alive
        }
        if (c.isToken()) {
            return 0;
        }
        if (SERVANT.equals(n) || GRINDSTONE.equals(n) || SCEPTER.equals(n)) {
            return Integer.MAX_VALUE; // the halves of the kill and the Scepter are never food for Oswald
        }
        if (c.isInZone(ZoneType.Battlefield) && holdsOpponentCard(ai, c) && !killStep(ai)) {
            // Portable Hole, Glass Casket, Perilous Snare and the like: sacrificing one gives the exiled threat back,
            // so it is food for Oswald only when the step it buys is the last half of the kill
            return Integer.MAX_VALUE;
        }
        if ("Tangle Wire".equals(n) && c.isInZone(ZoneType.Battlefield) && c.getCounters(CounterEnumType.FADE) <= 1) {
            return 4; // a Wire about to die is the best 3 for Oswald (it becomes the Helm or another 4)
        }
        if ("Torpor Orb".equals(n)) {
            for (final Card cmd : opponent(ai).getCommanders()) {
                if ("Atraxa, Grand Unifier".equals(cmd.getName()) || "Aragorn, King of Gondor".equals(cmd.getName())) {
                    return Integer.MAX_VALUE;
                }
            }
            return 30;
        }
        if (RACK.equals(n)) {
            return 25;
        }
        if (BARRICADE.equals(n) && opp.burnDeck() || FLAIL.equals(n) && (opp.counterDeck() || answersDeck(opp))) {
            return Integer.MAX_VALUE; // the wall against burn and the silence in the pilot's turn are no food for Oswald
        }
        if ("Skullclamp".equals(n)) {
            return 30;
        }
        if ("Mana Web".equals(n)) {
            return Integer.MAX_VALUE; // it only weighs on the opponent: never food for Oswald
        }
        if ("Ghost Vacuum".equals(n) && opp.graveyardDeck()) {
            return 60;
        }
        if (HOPE.equals(n) && answersDeck(opp)) {
            return 70;
        }
        // utilities are rungs of the ladder only when Oswald has nothing else (25 is above every plain rung) and
        // giving them up frees no bigger threat of the opponent; while they hold something back only the kill
        // (a goal worth 100) is worth them
        if (("Pithing Needle".equals(n) || "Disruptor Flute".equals(n)) && c.isInZone(ZoneType.Battlefield)) {
            boolean holdsBack = false;
            for (final Card cmd : opponent(ai).getCommanders()) {
                holdsBack |= hasActivated(cmd);
            }
            return holdsBack ? 80 : 25;
        }
        if ("Meekstone".equals(n)) {
            boolean big = false;
            for (final Card oc : opponent(ai).getCreaturesInPlay()) {
                big |= oc.getNetPower() >= 3;
            }
            for (final Card cmd : opponent(ai).getCommanders()) {
                big |= cmd.getNetPower() >= 3;
            }
            return big ? 80 : 25;
        }
        if ("Pacification Array".equals(n)) {
            return have(ai, "Winter Orb") || have(ai, "Static Orb") ? Integer.MAX_VALUE
                    : opponent(ai).getCreaturesInPlay().isEmpty() ? 25 : 80;
        }
        if ("Relic Barrier".equals(n) && (have(ai, "Winter Orb") || have(ai, "Static Orb"))) {
            return Integer.MAX_VALUE;
        }
        if (COMBAT_LOCKS.contains(n) || SYMMETRIC_LOCKS.contains(n)) {
            return opp.swarmOrAggro() || !opponent(ai).getCreaturesInPlay().isEmpty() ? Integer.MAX_VALUE : 30;
        }
        if (("Lavaspur Boots".equals(n) || "Lightning Greaves".equals(n) || "Swiftfoot Boots".equals(n) || "Mithril Coat".equals(n)
                || SHIELD.equals(n) && opp.burnDeck())
                && mine(ai, OSWALD) != null
                || "Defense Grid".equals(n) && opp.counterDeck() && !gridWaits(ai)) {
            return Integer.MAX_VALUE;
        }
        if (("Dusk Rose Reliquary".equals(n) || "Skyclave Apparition".equals(n)) && holdsExiled(ai, c)) {
            return Integer.MAX_VALUE; // what it holds in exile would come back
        }
        if ("Tormod's Crypt".equals(n)) {
            return 3;
        }
        if (CHEAP_FODDER.contains(n)) {
            return 4;
        }
        return want(ai, c, opp) / 2 + 5;
    }

    /** It holds in exile a card of the opponent that comes back when it leaves the battlefield. */
    static boolean holdsOpponentCard(final Player ai, final Card c) {
        final Player o = opponent(ai);
        for (final Card e : c.getExiledCards()) {
            // only a card still in exile: a commander sent back to the command zone leaves the exiler empty
            if (o.equals(e.getOwner()) && e.getGame().getCardState(e).isInZone(ZoneType.Exile)) {
                return true;
            }
        }
        for (final Card e : ai.getGame().getCardsIn(ZoneType.Exile)) {
            if (c.equals(e.getExiledWith()) && o.equals(e.getOwner())) {
                return true;
            }
        }
        return false;
    }

    /** The next step of Oswald closes a kill: Grindstone down and the Servant missing, or Rest in Peace down and no Helm. */
    static boolean killStep(final Player ai) {
        return mine(ai, GRINDSTONE) != null && mine(ai, SERVANT) == null && !have(ai, SERVANT)
                || mine(ai, SERVANT) != null && mine(ai, GRINDSTONE) == null && !have(ai, GRINDSTONE)
                || mine(ai, "Rest in Peace") != null && mine(ai, "Helm of Obedience") == null;
    }

    static boolean holdsExiled(final Player ai, final Card c) {
        if (!c.getExiledCards().isEmpty()) {
            return true;
        }
        for (final Card e : ai.getGame().getCardsIn(ZoneType.Exile)) {
            if (c.equals(e.getExiledWith())) {
                return true;
            }
        }
        return false;
    }

    /** The planned target of the current activation of Oswald, read back when the search resolves. */
    private static final Map<Card, String> GOAL = Collections.synchronizedMap(new WeakHashMap<>());

    static SpellAbility oswaldStep(final Player ai, final List<SpellAbility> all, final Opp opp) {
        final Card oswald = mine(ai, OSWALD);
        if (oswald == null || oswald.isTapped() || oswald.isSick() || agentWatches(ai)) {
            return null;
        }
        SpellAbility act = null;
        for (final SpellAbility sa : all) {
            if (sa != null && oswald.equals(sa.getHostCard()) && sa.getApi() == ApiType.ChangeZone && sa.getPayCosts() != null
                    && sa.getPayCosts().hasSpecificCostType(CostSacrifice.class)) {
                act = sa;
            }
        }
        if (act == null) {
            return null;
        }
        oswald.removeSVar("AIPreferenceOverride");
        final CardCollectionView board = ai.getCardsIn(ZoneType.Battlefield);
        final CardCollectionView library = ai.getCardsIn(ZoneType.Library);
        Card bestFodder = null;
        Card bestGoal = null;
        int bestScore = 14; // a step must be worth at least 15
        final Map<String, Object[]> perGoal = new LinkedHashMap<>(); // the best fodder for each artifact that can be fetched
        for (final Card f : board) {
            if (!f.isArtifact()) {
                continue;
            }
            final int k = keep(ai, f, opp);
            if (k == Integer.MAX_VALUE) {
                continue;
            }
            for (final Card g : library) {
                if (!g.isArtifact() || g.getCMC() != f.getCMC() + 1) {
                    continue;
                }
                int score = want(ai, g, opp) - k;
                // approved 2026-12-25: Oswald does not fetch the Coat or the Scepter without a precise reason (the
                // deck's priorities name the Coat, the imprint for the Scepter is in the hand)
                if ("Mithril Coat".equals(g.getName()) && !priority(ai, 0).contains("Mithril Coat")
                        || SCEPTER.equals(g.getName()) && inHand(ai, CHANT) == null && inHand(ai, SILENCE) == null) {
                    score /= 2;
                }
                // a step toward the missing half of the kill
                score += stepBonus(ai, g, library, opp);
                final Object[] prev = perGoal.get(g.getName());
                if (score > 14 && (prev == null || score > (Integer) prev[0])) {
                    perGoal.put(g.getName(), new Object[] {score, f, g});
                }
                if (score > bestScore) {
                    bestScore = score;
                    bestFodder = f;
                    bestGoal = g;
                }
            }
        }
        final String forced = OswaldBranch.takeForced(ai.getGame());
        if (forced != null && perGoal.containsKey(forced)) {
            final Object[] x = perGoal.get(forced); // a copy of the study: the choice under test
            OswaldBranch.used(ai.getGame());
            bestScore = (Integer) x[0];
            bestFodder = (Card) x[1];
            bestGoal = (Card) x[2];
        } else if (bestGoal != null && perGoal.size() >= 2 && OswaldBranch.active(ai.getGame())
                && OswaldBranch.decisive(ai, new ArrayList<>(perGoal.keySet())) != null) {
            final List<Map.Entry<String, Object[]>> ranked = new ArrayList<>(perGoal.entrySet());
            ranked.sort((a, b) -> Integer.compare((Integer) b.getValue()[0], (Integer) a.getValue()[0]));
            final List<String> choices = new ArrayList<>();
            for (int i = 0; i < ranked.size() && i < OswaldBranch.MAX_CHOICES; i++) {
                choices.add(ranked.get(i).getKey());
            }
            final String pick = OswaldBranch.decide(
                    OswaldBranch.study(ai, choices, bestGoal.getName(), "score " + bestScore + " for " + bestFodder.getName()),
                    bestGoal.getName());
            if (!pick.equals(bestGoal.getName()) && perGoal.containsKey(pick)) {
                final Object[] x = perGoal.get(pick); // phase 2: the copies found a better artifact to fetch
                log(ai, "THINK the copies prefer " + pick + " to " + bestGoal.getName());
                bestScore = (Integer) x[0];
                bestFodder = (Card) x[1];
                bestGoal = (Card) x[2];
            }
        }
        if (bestGoal == null) {
            if (ai.getGame().getPhaseHandler().is(PhaseType.MAIN2)) {
                log(ai, "Oswald idle: no step worth it");
            }
            return null;
        }
        final StringBuilder valid = new StringBuilder("Artifact.cmcEQ").append(bestFodder.getCMC());
        for (final Card c : board) {
            if (c.isArtifact() && c.getCMC() == bestFodder.getCMC() && !c.equals(bestFodder)
                    && keep(ai, c, opp) > keep(ai, bestFodder, opp)) {
                valid.append("+!named").append(c.getName());
            }
        }
        oswald.setSVar("AIPreferenceOverride", valid.toString());
        if (!playable(ai, act)) {
            oswald.removeSVar("AIPreferenceOverride");
            return null;
        }
        GOAL.put(oswald, bestGoal.getName());
        log(ai, "Oswald: sacrifices " + bestFodder.getName() + " for " + bestGoal.getName() + " (score " + bestScore + ")");
        return act;
    }

    /**
     * Oswald ready and nothing worth sacrificing: a cheap artifact from the hand first, when the library holds something
     * worth fetching one step above it and the mana leaves {W} for the activation.
     */
    static SpellAbility feedOswald(final Player ai, final List<SpellAbility> all, final Opp opp) {
        final Card oswald = mine(ai, OSWALD);
        if (oswald == null || oswald.isTapped() || oswald.isSick()) {
            return null;
        }
        final CardCollectionView library = ai.getCardsIn(ZoneType.Library);
        final int mana = forge.ai.ComputerUtilMana.getAvailableManaEstimate(ai, false);
        SpellAbility best = null;
        int bestScore = 14;
        for (final SpellAbility sa : all) {
            final Card h = sa == null ? null : sa.getHostCard();
            if (h == null || !sa.isSpell() || !h.isArtifact() || h.isLand() || !h.isInZone(ZoneType.Hand) || h.getCMC() > 2
                    || h.getCMC() + 1 > mana || vetoed(ai, sa)) {
                continue;
            }
            int goal = 0;
            for (final Card g : library) {
                if (g.isArtifact() && g.getCMC() == h.getCMC() + 1) {
                    goal = Math.max(goal, want(ai, g, opp));
                }
            }
            final int score = goal - keep(ai, h, opp) + want(ai, h, opp) / 4;
            if (score > bestScore && playable(ai, sa)) {
                bestScore = score;
                best = sa;
            }
        }
        if (best != null) {
            log(ai, "feeds Oswald with " + best.getHostCard().getName());
        }
        return best;
    }

    // ------------------------------------------------------------------------------------ Pithing Needle, Disruptor Flute
    static boolean hasActivated(final Card c) {
        if (c.isPlaneswalker()) {
            return true;
        }
        for (final SpellAbility sa : c.getSpellAbilities()) {
            if (sa.isActivatedAbility() && !sa.isManaAbility()) {
                return true;
            }
        }
        return false;
    }

    /** The opponent's commander when Pithing Needle switches it off: it has an activated ability that is not a mana ability. */
    static Card needleCommander(final Player ai) {
        for (final Card cmd : opponent(ai).getCommanders()) {
            if (hasActivated(cmd) && mine(ai, "Pithing Needle") == null) {
                return cmd;
            }
        }
        return null;
    }

    /** Their commander costs six or more and is not on the table (Atraxa): the Flute names it, three more mana each cast. */
    static Card bigCastCommander(final Player ai) {
        for (final Card c : opponent(ai).getCommanders()) {
            if (c.getCMC() >= 6 && !c.isInPlay()) {
                return c;
            }
        }
        return null;
    }

    /** The opponent's commander is a planeswalker (Quintorius Kand): Pithing Needle or Disruptor Flute switch the whole deck off. */
    static Card walkerCommander(final Player ai) {
        for (final Card cmd : opponent(ai).getCommanders()) {
            if (cmd.getType().isPlaneswalker()) {
                return cmd;
            }
        }
        return null;
    }

    /**
     * The name for Pithing Needle and Disruptor Flute, or null to leave it to the rest of the AI: the opponent's commander
     * when it has an activated ability, then the strongest permanent in play that has one; the Flute otherwise taxes the commander.
     */
    public static String cardName(final Player ai, final SpellAbility sa) {
        if (!active(ai) || sa == null || sa.getHostCard() == null) {
            return null;
        }
        final String host = sa.getHostCard().getName();
        final boolean flute = "Disruptor Flute".equals(host);
        if (!flute && !"Pithing Needle".equals(host)) {
            return null;
        }
        final Player opp = opponent(ai);
        final Set<String> taken = new HashSet<>();
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            if (!c.equals(sa.getHostCard()) && c.getNamedCard() != null) {
                taken.add(c.getNamedCard());
            }
        }
        String best = null;
        int bestScore = 0;
        if (flute) {
            final Card big = bigCastCommander(ai);
            if (big != null && !taken.contains(big.getName())) {
                log(ai, host + " names " + big.getName() + ": three more mana before it can come back");
                return big.getName(); // Atraxa: the Flute keeps her and her ten cards away
            }
        }
        for (final Card cmd : opp.getCommanders()) {
            if (hasActivated(cmd) && !taken.contains(cmd.getName())) {
                best = cmd.getName();
                bestScore = 1000;
            }
        }
        for (final Card c : opp.getCardsIn(ZoneType.Battlefield)) {
            if (c.isToken() || taken.contains(c.getName()) || !hasActivated(c)) {
                continue;
            }
            final int score = (c.isPlaneswalker() ? 200 : c.isLand() ? 20 : 50) + 10 * c.getCMC() + (c.isCreature() ? c.getNetPower() : 0);
            if (score > bestScore) {
                bestScore = score;
                best = c.getName();
            }
        }
        if (best == null && flute) {
            for (final Card cmd : opp.getCommanders()) {
                if (!taken.contains(cmd.getName())) {
                    best = cmd.getName(); // three more mana every time it is cast
                }
            }
        }
        if (best != null) {
            log(ai, host + " names " + best);
        }
        return best;
    }

    /**
     * Plan B, the protected kill: against decks with removal Painter's Servant is the piece that dies, so it comes last,
     * in the turn the Grindstone is already in play and three mana are left to activate it at once.
     */
    static boolean holdServant(final Player ai, final Opp opp, final int cost) {
        if (!(opp.removalDeck() || opp.burnDeck() || opp.counterDeck()) || mine(ai, SERVANT) != null || protectedNow(ai)) {
            return false;
        }
        if (count(opponent(ai).getCardsIn(ZoneType.Battlefield), c -> c.isLand() && !c.isTapped()) <= 1) {
            return false; // Simone: the opponent is tapped out, the Servant comes down now
        }
        if (guardReady(ai)) {
            return false; // the kill takes two turns: the half that comes down first has its guard ready
        }
        if (OppRead.ON && OppRead.TAGS && !opponent(ai).getCommanders().isEmpty()) {
            // a player counts the answers already used: with next to none left in the typical list, the Servant goes
            final double[] left = OppRead.answersLeft(opponent(ai));
            if (left[0] + left[1] < 1.5) {
                return false;
            }
        }
        final Card grind = mine(ai, GRINDSTONE);
        final int mana = forge.ai.ComputerUtilMana.getAvailableManaEstimate(ai, false);
        if (count(ai.getCardsIn(ZoneType.Battlefield), Card::isLand) >= 8) {
            return false; // late in the game it only gets worse
        }
        return !(grind != null && !grind.isTapped() && mana >= cost + 3);
    }

    /** A guard for the Servant is ready: Mother or Giver of Runes able to tap, Skrelv, or Galadriel's Dismissal or the Bodyguard at hand. */
    static boolean guardReady(final Player ai) {
        for (final String g : Arrays.asList("Mother of Runes", "Giver of Runes")) {
            final Card c = mine(ai, g);
            if (c != null && !c.isTapped() && !c.isSick()) {
                return true;
            }
        }
        return mine(ai, "Benevolent Bodyguard") != null
                || (inHand(ai, "Galadriel's Dismissal") != null || SAVERS.stream().anyMatch(n -> inHand(ai, n) != null))
                        && count(ai.getCardsIn(ZoneType.Battlefield), Card::isLand) >= 4;
    }

    // ------------------------------------------------------------------------------------ answers to removal
    /** Mithril Coat enters: its trigger attaches it to Oswald when he is there. */
    public static void coatOnOswald(final Player ai, final SpellAbility sa) {
        final Card oswald = mine(ai, OSWALD);
        if (oswald == null || !sa.canTarget(oswald)) {
            return;
        }
        sa.resetTargets();
        sa.getTargets().add(oswald);
    }

    /** Mithril Coat in the own turn against decks full of removal, when the mana is left over: Oswald stays indestructible. */
    static SpellAbility coatNow(final Player ai, final List<SpellAbility> all, final Opp opp) {
        if (mine(ai, OSWALD) == null || mine(ai, "Mithril Coat") != null || !(opp.removalDeck() || opp.burnDeck())) {
            return null;
        }
        final SpellAbility s = spellOf(all, "Mithril Coat");
        if (s != null && playable(ai, s)) {
            log(ai, "Mithril Coat on Oswald");
            return s;
        }
        return null;
    }

    /**
     * An opponent's spell or ability aims at Oswald or Painter's Servant: Burrenton Forge-Tender against a red source,
     * Mithril Coat against damage and destruction, Reverent Mantra against the rest.
     */
    static SpellAbility respond(final Player ai, final List<SpellAbility> all) {
        final SpellAbility top0 = ai.getGame().getStack().peekAbility();
        if (top0 != null && top0.isSpell() && top0.getActivatingPlayer() != null && top0.getActivatingPlayer().isOpponentOf(ai)
                && top0.getHostCard() != null && top0.getHostCard().getColor().isMulticolor()
                && (top0.getHostCard().isCommander() || top0.getHostCard().getCMC() >= 4 || targetsMine(ai, top0))) {
            final SpellAbility counter = blastMode(ai, all, ApiType.Counter, top0, null);
            if (counter != null) {
                log(ai, "Null Elemental Blast counters " + top0.getHostCard().getName());
                return counter;
            }
        }
        final SpellAbility top = ai.getGame().getStack().peekAbility();
        if (top == null || top.getActivatingPlayer() == null || !top.getActivatingPlayer().isOpponentOf(ai)
                || top.getHostCard() == null || !top.usesTargeting()) {
            return null;
        }
        boolean aimed = false;
        boolean oswald = false;
        for (final Card t : top.getTargets().getTargetCards()) {
            aimed |= t.getController() == ai && (OSWALD.equals(t.getName()) || SERVANT.equals(t.getName()));
            oswald |= t.getController() == ai && OSWALD.equals(t.getName());
        }
        if (!aimed) {
            for (final Card t : top.getTargets().getTargetCards()) {
                if (t.getController() == ai && REBUFF_FOR.contains(t.getName())) {
                    final SpellAbility save = saver(ai, all, top, t);
                    return save != null ? save : rebuff(ai, all, top);
                }
            }
            return null;
        }
        final boolean leaves = top.getApi() == ApiType.ChangeZone || top.getApi() == ApiType.ChangeZoneAll;
        final Card acolyte = mine(ai, "Crimson Acolyte");
        if (acolyte != null && top.getHostCard().getColor().hasRed()) {
            final SpellAbility sa = abilityOf(all, acolyte, ApiType.Protection);
            if (sa != null) {
                for (final Card t : top.getTargets().getTargetCards()) {
                    if (t.getController() != ai || !(OSWALD.equals(t.getName()) || SERVANT.equals(t.getName()))) {
                        continue;
                    }
                    sa.resetTargets();
                    if (sa.canTarget(t) && sa.getTargets().add(t) && playable(ai, sa)) {
                        log(ai, "Crimson Acolyte protects " + t.getName() + " from " + top.getHostCard().getName());
                        return sa;
                    }
                    sa.resetTargets();
                }
            }
        }
        final Card tender = mine(ai, "Burrenton Forge-Tender");
        if (tender != null && !leaves && top.getHostCard().getColor().hasRed()) {
            final SpellAbility sa = abilityOf(all, tender, ApiType.ChooseSource);
            if (sa != null && playable(ai, sa)) {
                log(ai, "Burrenton Forge-Tender stops " + top.getHostCard().getName());
                return sa;
            }
        }
        // Mother of Runes, Giver of Runes, then Benevolent Bodyguard: protection from the colour of the source
        final boolean coloured = !top.getHostCard().getColor().isColorless();
        for (final String guard : Arrays.asList("Mother of Runes", "Giver of Runes", "Benevolent Bodyguard")) {
            final Card g = mine(ai, guard);
            if (g == null || !coloured && !"Giver of Runes".equals(guard)) {
                continue;
            }
            final SpellAbility sa = abilityOf(all, g, ApiType.Protection);
            if (sa == null) {
                continue;
            }
            for (final Card t : top.getTargets().getTargetCards()) {
                if (t.getController() != ai || !(OSWALD.equals(t.getName()) || SERVANT.equals(t.getName()))) {
                    continue;
                }
                sa.resetTargets();
                if (sa.canTarget(t) && sa.getTargets().add(t) && playable(ai, sa)) {
                    log(ai, guard + " protects " + t.getName() + " from " + top.getHostCard().getName());
                    return sa;
                }
                sa.resetTargets();
            }
        }
        for (final Card t : top.getTargets().getTargetCards()) {
            if (t.getController() == ai && (OSWALD.equals(t.getName()) || SERVANT.equals(t.getName()))) {
                final SpellAbility save = saver(ai, all, top, t);
                if (save != null) {
                    return save;
                }
            }
        }
        if (oswald && !leaves && mine(ai, "Mithril Coat") == null && inHand(ai, "Mithril Coat") != null
                && mine(ai, "Stoneforge Mystic") != null) {
            final SpellAbility put = abilityOf(all, mine(ai, "Stoneforge Mystic"), ApiType.ChangeZone);
            if (put != null && playable(ai, put)) {
                log(ai, "Stoneforge Mystic brings Mithril Coat against " + top.getHostCard().getName());
                return put;
            }
        }
        if (oswald && !leaves && mine(ai, "Mithril Coat") == null) {
            final SpellAbility s = spellOf(all, "Mithril Coat");
            if (s != null && playable(ai, s)) {
                log(ai, "Mithril Coat answers " + top.getHostCard().getName());
                return s;
            }
        }
        final Card spirit = mine(ai, "Selfless Spirit");
        if (spirit != null && !leaves) {
            final SpellAbility sa = abilityOf(all, spirit, ApiType.PumpAll);
            if (sa != null && playable(ai, sa)) {
                log(ai, "Selfless Spirit answers " + top.getHostCard().getName());
                return sa;
            }
        }
        final SpellAbility shield = mantra(ai, all);
        if (shield != null) {
            return shield;
        }
        final SpellAbility no = rebuff(ai, all, top);
        if (no != null) {
            return no;
        }
        // Galadriel's Dismissal without kicker: the creature phases out and the spell finds nothing
        for (final SpellAbility sa : all) {
            if (sa == null || !sa.isSpell() || sa.getHostCard() == null || !"Galadriel's Dismissal".equals(sa.getHostCard().getName())) {
                continue;
            }
            for (final Card t : top.getTargets().getTargetCards()) {
                if (t.getController() != ai || !(OSWALD.equals(t.getName()) || SERVANT.equals(t.getName()))) {
                    continue;
                }
                sa.resetTargets();
                if (sa.canTarget(t) && sa.getTargets().add(t) && playable(ai, sa)) {
                    log(ai, "Galadriel's Dismissal phases out " + t.getName() + " against " + top.getHostCard().getName());
                    return sa;
                }
                sa.resetTargets();
            }
        }
        // last resort for the Servant: Parallax Wave takes it out of the way (it comes back when the Wave leaves)
        final Card wave = mine(ai, "Parallax Wave");
        final SpellAbility out = wave == null ? null : abilityOf(all, wave, ApiType.ChangeZone);
        if (out != null) {
            for (final Card t : top.getTargets().getTargetCards()) {
                if (t.getController() == ai && SERVANT.equals(t.getName())) {
                    out.resetTargets();
                    if (out.canTarget(t) && out.getTargets().add(t) && playable(ai, out)) {
                        log(ai, "Parallax Wave saves " + t.getName() + " from " + top.getHostCard().getName());
                        return out;
                    }
                    out.resetTargets();
                }
            }
        }
        return null;
    }

    /** Rebuff the Wicked counters the spell that aims at a permanent of the pilot. */
    static SpellAbility rebuff(final Player ai, final List<SpellAbility> all, final SpellAbility top) {
        if (!top.isSpell() || inHand(ai, "Rebuff the Wicked") == null) {
            return null;
        }
        final SpellAbility sa = spellOf(all, "Rebuff the Wicked");
        if (sa == null) {
            return null;
        }
        sa.resetTargets();
        if (sa.canTargetSpellAbility(top) && sa.getTargets().add(top) && playable(ai, sa)) {
            log(ai, "Rebuff the Wicked counters " + top.getHostCard().getName());
            return sa;
        }
        sa.resetTargets();
        return null;
    }

    // ------------------------------------------------------------------------------------ Reverent Mantra
    /** The colour Reverent Mantra names: the colour of the spell it answers. */
    private static final Map<Player, String> MANTRA_COLOR = Collections.synchronizedMap(new WeakHashMap<>());

    /** An opponent's spell or ability aims at Oswald or at Painter's Servant: Reverent Mantra, for free when a spare white card pays. */
    static SpellAbility mantra(final Player ai, final List<SpellAbility> all) {
        final SpellAbility brave = colourShield(ai, all, "Brave the Elements");
        return brave != null ? brave : colourShield(ai, all, "Reverent Mantra");
    }

    static SpellAbility colourShield(final Player ai, final List<SpellAbility> all, final String shield) {
        if (inHand(ai, shield) == null) {
            return null;
        }
        final SpellAbility top = ai.getGame().getStack().peekAbility();
        if (top == null || top.getActivatingPlayer() == null || !top.getActivatingPlayer().isOpponentOf(ai)
                || top.getHostCard() == null || !top.usesTargeting()) {
            return null;
        }
        boolean aimed = false;
        for (final Card t : top.getTargets().getTargetCards()) {
            aimed |= t.getController() == ai && (OSWALD.equals(t.getName()) || SERVANT.equals(t.getName()));
        }
        String color = null;
        for (final String c : forge.card.MagicColor.Constant.ONLY_COLORS) {
            if (top.getHostCard().getColor().hasAnyColor(forge.card.MagicColor.fromName(c))) {
                color = c;
                break;
            }
        }
        if (!aimed || color == null) {
            return null;
        }
        SpellAbility best = null;
        for (final SpellAbility sa : all) {
            if (sa != null && sa.isSpell() && sa.getHostCard() != null && shield.equals(sa.getHostCard().getName())
                    && playable(ai, sa)) {
                if (best == null || sa.getPayCosts() != null && sa.getPayCosts().getTotalMana().getCMC() == 0) {
                    best = sa;
                }
            }
        }
        if (best != null) {
            MANTRA_COLOR.put(ai, color);
            log(ai, shield + " (" + color + ") answers " + top.getHostCard().getName());
        }
        return best;
    }

    /** The colour for Reverent Mantra, or null to leave it to the rest of the AI. */
    public static String mantraColor(final Player ai, final List<String> choices) {
        final String c = MANTRA_COLOR.remove(ai);
        return c != null && choices != null && choices.contains(c) ? c : null;
    }

    // ------------------------------------------------------------------------------------ Cataclysm
    /**
     * Cataclysm when it costs the opponent more than the pilot: Oswald or Ensnaring Bridge stays, the opponent has two
     * or more creatures and at least as many permanents; or the table is lost anyway.
     */
    static SpellAbility castCataclysm(final Player ai, final List<SpellAbility> all) {
        final SpellAbility s = spellOf(all, "Cataclysm");
        if (s == null) {
            return null;
        }
        final Player o = opponent(ai);
        final int oppCreatures = o.getCreaturesInPlay().size();
        int oppPower = 0;
        for (final Card c : o.getCreaturesInPlay()) {
            oppPower += Math.max(0, c.getNetPower());
        }
        final boolean anchor = mine(ai, OSWALD) != null || mine(ai, "Ensnaring Bridge") != null;
        final boolean ahead = o.getCardsIn(ZoneType.Battlefield).size() >= ai.getCardsIn(ZoneType.Battlefield).size();
        final boolean lost = oppCreatures >= 3 && oppPower * 2 >= ai.getLife() && mine(ai, "Ensnaring Bridge") == null
                && !moatLike(ai);
        if (mine(ai, SERVANT) != null && mine(ai, GRINDSTONE) != null) {
            return null;
        }
        if ((anchor && ahead && oppCreatures >= 2 || lost) && playable(ai, s)) {
            log(ai, "casts Cataclysm: opponent " + o.getCardsIn(ZoneType.Battlefield).size() + " permanents, " + oppCreatures
                    + " creatures; own " + ai.getCardsIn(ZoneType.Battlefield).size());
            return s;
        }
        return null;
    }

    /** What the pilot keeps through Cataclysm among the options of one type, or null to leave it to the rest of the AI. */
    public static Card cataclysmKeep(final Player ai, final CardCollectionView options) {
        if (!active(ai) || options == null || options.isEmpty()) {
            return null;
        }
        final boolean oppCreatures = !opponent(ai).getCreaturesInPlay().isEmpty();
        Card best = null;
        int bestScore = Integer.MIN_VALUE;
        for (final Card c : options) {
            final String n = c.getName();
            int score = Math.min(40, want(ai, c, opp(ai)) / 2);
            if (OSWALD.equals(n)) {
                score = 200;
            } else if (SCEPTER.equals(n) && !c.getImprintedCards().isEmpty()) {
                score = 95;
            } else if ("Ensnaring Bridge".equals(n) || "Moat".equals(n) || SANCTUARY.equals(n) || REVERENCE.equals(n)) {
                score = oppCreatures ? 100 : 30;
            } else if (GRINDSTONE.equals(n) || SERVANT.equals(n)) {
                score = 70;
            } else if (c.isEquipment() && c.isEquipping() && OSWALD.equals(c.getEquipping().getName())) {
                score = 60;
            } else if (c.isLand()) {
                score = (c.isEnchanted() ? 100 : 0) + (n.contains("Plains") ? 50 : c.isArtifact() ? 5 : 20);
            } else if (c.isAura() && c.getEnchantingCard() != null && c.getEnchantingCard().isLand()) {
                score = 45; // On Thin Ice holds a creature
            }
            if (c.isArtifact() && (c.isCreature() || c.isLand()) && !SERVANT.equals(n)) {
                score -= 10; // the other choices can keep it
            }
            if (score > bestScore) {
                bestScore = score;
                best = c;
            }
        }
        log(ai, "Cataclysm keeps " + best.getName());
        return best;
    }

    // ------------------------------------------------------------------------------------ Scroll Rack
    static final String RACK = "Scroll Rack";
    static final Set<String> FETCHES = new HashSet<>(Arrays.asList("Arid Mesa", "Flooded Strand", "Marsh Flats",
            "Windswept Heath", "Prismatic Vista"));
    /** The cards the current activation of Scroll Rack puts back, read when the ability asks for them. */
    private static final Map<Player, List<Card>> RACK_OUT = Collections.synchronizedMap(new WeakHashMap<>());

    /** The cards in hand that do nothing now: spare lands, locks whose time has not come, hate and fetch targets already met. */
    static List<Card> rackJunk(final Player ai, final Opp opp) {
        final List<Card> junk = new java.util.ArrayList<>();
        final int lands = count(ai.getCardsIn(ZoneType.Battlefield), Card::isLand);
        int landsKept = lands >= 6 ? 0 : lands >= 4 ? 1 : 9;
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            final String n = c.getName();
            if (c.isLand()) {
                if (landsKept-- <= 0) {
                    junk.add(c);
                }
                continue;
            }
            if (SERVANT.equals(n) || GRINDSTONE.equals(n) || SCEPTER.equals(n) || CHANT.equals(n) || SILENCE.equals(n)
                    || PROTECTION.contains(n) || COMBAT_LOCKS.contains(n)) {
                continue;
            }
            if (SYMMETRIC_LOCKS.contains(n) ? !lockTime(ai, n, opp) : mine(ai, n) != null || want(ai, c, opp) <= 15) {
                junk.add(c);
            }
        }
        return junk;
    }

    /** A search that shuffles the library can follow this turn, with the mana left after Scroll Rack. */
    static boolean shuffleFollows(final Player ai, final int manaLeft) {
        final Card oswald = mine(ai, OSWALD);
        if (oswald != null && !oswald.isTapped() && !oswald.isSick() && manaLeft >= 1
                && count(ai.getCardsIn(ZoneType.Battlefield), c -> c.isArtifact() && !c.isLand() && !RACK.equals(c.getName())) > 0) {
            return true;
        }
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            if (fetch(c.getName()) && !c.isTapped()
                    || "Expedition Map".equals(c.getName()) && !c.isTapped() && manaLeft >= 2) {
                return true;
            }
        }
        return false;
    }

    /** Scroll Rack cleans the hand only when a shuffle follows, so the cards put back are not drawn again. */
    static SpellAbility rackStep(final Player ai, final List<SpellAbility> all, final Opp opp) {
        final Card rack = mine(ai, RACK);
        if (rack == null || rack.isTapped()) {
            return null;
        }
        final int mana = forge.ai.ComputerUtilMana.getAvailableManaEstimate(ai, false);
        if (mana < 1 || !shuffleFollows(ai, mana - 1)) {
            return null;
        }
        final List<Card> junk = rackJunk(ai, opp);
        if (junk.isEmpty() || junk.size() > ai.getCardsIn(ZoneType.Library).size()) {
            return null;
        }
        for (final SpellAbility sa : all) {
            if (sa != null && rack.equals(sa.getHostCard()) && sa.isAbility() && sa.getApi() == ApiType.ChangeZone && playable(ai, sa)) {
                RACK_OUT.put(ai, junk);
                log(ai, "Scroll Rack puts back " + junk + " before a shuffle");
                return sa;
            }
        }
        return null;
    }

    /** True when the choice belongs to an activation of Scroll Rack by the pilot. */
    public static boolean rackChoice(final Player ai, final SpellAbility sa) {
        return active(ai) && sa != null && sa.getHostCard() != null && RACK.equals(sa.getHostCard().getName());
    }

    /** The next card Scroll Rack puts back, or null when the planned ones are all gone. */
    public static Card rackPick(final Player ai, final CardCollectionView options) {
        final List<Card> out = RACK_OUT.get(ai);
        if (out == null) {
            return null;
        }
        for (final java.util.Iterator<Card> it = out.iterator(); it.hasNext();) {
            final Card c = it.next();
            it.remove();
            if (options.contains(c)) {
                return c;
            }
        }
        RACK_OUT.remove(ai);
        return null;
    }

    /** Getting closer to the missing half of the kill: the artifact one below it in mana value. */
    static int stepBonus(final Player ai, final Card g, final CardCollectionView library, final Opp opp) {
        int best = 0;
        for (final Card next : library) {
            if (next.isArtifact() && next.getCMC() == g.getCMC() + 1) {
                best = Math.max(best, want(ai, next, opp));
            }
        }
        return best >= 70 ? best / 4 : 0;
    }

    /**
     * The card a search of the pilot should take, or null to leave it to the rest of the AI: Oswald's planned
     * artifact, what goes under the Scepter, what Urza's Saga, Expedition Map and Enlightened Tutor bring.
     */
    public static Card pick(final Player ai, final SpellAbility sa, final ZoneType destination, final List<ZoneType> origin,
                            final CardCollectionView options) {
        if (!active(ai) || sa == null || sa.getHostCard() == null || options == null || options.isEmpty()) {
            return null;
        }
        final Card host = sa.getHostCard();
        final String hn = host.getName();
        final Opp opp = opp(ai);
        if (SCEPTER.equals(hn) && destination == ZoneType.Exile) {
            for (final String n : imprintOrder(opp)) {
                final Card c = named(options, n);
                if (c != null) {
                    log(ai, "Scepter imprints " + n);
                    return c;
                }
            }
            return null;
        }
        if ("Stoneforge Mystic".equals(hn) && origin.contains(ZoneType.Hand)) {
            for (final String n : Arrays.asList("Mithril Coat", "Nettlecyst", "Swiftfoot Boots", "Lavaspur Boots", "Lightning Greaves")) {
                if (named(options, n) != null) {
                    return named(options, n);
                }
            }
            return null;
        }
        if (!origin.contains(ZoneType.Library)) {
            return null;
        }
        if (host.isLand() && named(options, "Wastes") != null && needsColourless(ai)) {
            log(ai, hn + " fetches Wastes: Null Elemental Blast needs colourless mana");
            return named(options, "Wastes");
        }
        if (OSWALD.equals(hn)) {
            final String goal = GOAL.remove(host);
            if (goal != null && named(options, goal) != null) {
                return named(options, goal);
            }
        }
        if ("Stoneforge Mystic".equals(hn) || "Cloud, Midgar Mercenary".equals(hn)) {
            final boolean danger = opp.removalDeck() || opp.burnDeck();
            for (final String n : danger ? Arrays.asList("Mithril Coat", "Lightning Greaves", "Swiftfoot Boots", "Nettlecyst")
                    : Arrays.asList("Lightning Greaves", "Nettlecyst", "Mithril Coat", "Swiftfoot Boots")) {
                final Card c = named(options, n);
                if (c != null && !have(ai, n)) {
                    log(ai, hn + " finds " + n);
                    return c;
                }
            }
            return null;
        }
        // Tezzeret and Inventors' Fair search by the same wants: left to the default AI they took
        // whatever it rated highest, not the piece the plan was missing
        final boolean toHand = "Enlightened Tutor".equals(hn) || "Tezzeret, Cruel Captain".equals(hn) || "Inventors' Fair".equals(hn);
        if (OSWALD.equals(hn) || "Urza's Saga".equals(hn) || toHand || "Expedition Map".equals(hn)) {
            Card best = null;
            int bestWant = -1;
            for (final Card c : options) {
                int w = c.isLand() ? landWant(ai, c) : want(ai, c, opp);
                if (toHand && SERVANT.equals(c.getName()) && !have(ai, SERVANT)) {
                    // a tutor brings the Servant to the hand, where waiting for the turn of the kill costs nothing
                    w = Math.max(w, have(ai, GRINDSTONE) ? 100 : 60);
                }
                if (w > bestWant) {
                    bestWant = w;
                    best = c;
                }
            }
            if (best != null) {
                log(ai, hn + " finds " + best.getName());
            }
            return best;
        }
        return null;
    }

    static int landWant(final Player ai, final Card c) {
        switch (c.getName()) {
            case "Urza's Saga":
                return 60;
            case "Inventors' Fair":
                return 30;
            case "Dust Bowl":
            case "Ghost Quarter":
                return have(ai, "Crucible of Worlds") ? 40 : 15;
            default:
                return 10;
        }
    }

    // ------------------------------------------------------------------------------------ Isochron Scepter

    static SpellAbility castScepter(final Player ai, final List<SpellAbility> all) {
        if (mine(ai, SCEPTER) != null) {
            return null;
        }
        final SpellAbility s = spellOf(all, SCEPTER);
        if (s == null) {
            return null;
        }
        for (final String n : Arrays.asList(CHANT, SILENCE)) {
            if (inHand(ai, n) != null && playable(ai, s)) {
                log(ai, "casts Isochron Scepter for " + n);
                return s;
            }
        }
        // no Orim's Chant and no Silence: the Scepter is not a dead card. From the third land it takes the instant
        // that serves against this deck, a shield for Oswald and the pieces or a removal, every turn
        final String second = secondImprint(ai, opp(ai));
        if (second != null && landsInPlay(ai) >= 3 && playable(ai, s)) {
            log(ai, "casts Isochron Scepter for " + second + " (no Chant, no Silence in hand)");
            return s;
        }
        return null;
    }

    static final List<String> SCEPTER_SHIELDS = Arrays.asList("Surge of Salvation", "Blacksmith's Skill", "Loran's Escape");
    static final List<String> SCEPTER_REMOVAL = Arrays.asList("Swords to Plowshares", "Path to Exile", "Erode");

    /**
     * Cathedral Membrane for one mana and two life: when the life is there (12 or more, not against burn at 14 or
     * less) and the mana left after paying it in full would not cast another card the pilot wants this turn.
     */
    public static boolean lifeForPhyrexian(final Player ai, final SpellAbility sa) {
        if (!active(ai) || sa == null || !sa.isSpell() || sa.getHostCard() == null
                || !"Cathedral Membrane".equals(sa.getHostCard().getName()) || !sa.getHostCard().isInZone(ZoneType.Hand)) {
            return false;
        }
        final Opp opp = opp(ai);
        if (ai.getLife() < 12 || opp.burnDeck() && ai.getLife() <= 14) {
            return false;
        }
        final int mana = untappedMana(ai);
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            if (c == sa.getHostCard() || c.isLand()) {
                continue;
            }
            final int cmc = c.getCMC();
            final boolean wanted = SERVANT.equals(c.getName()) || GRINDSTONE.equals(c.getName()) || OSWALD.equals(c.getName())
                    || want(ai, c, opp) >= 40 || c.isArtifact() && cmc <= 1;
            if (wanted && cmc > mana - 2 && cmc <= mana - 1) {
                return true; // paid in full there is no room for it, with the two life there is
            }
        }
        for (final Card c : ai.getCardsIn(ZoneType.Command)) {
            if (OSWALD.equals(c.getName()) && mine(ai, OSWALD) == null) {
                final int cost = 2 + 2 * ai.getCommanderCast(c);
                if (cost > mana - 2 && cost <= mana - 1) {
                    return true;
                }
            }
        }
        return false;
    }

    static int landsInPlay(final Player ai) {
        int n = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            n += c.isLand() ? 1 : 0;
        }
        return n;
    }

    /** They aim removal, burn or bounce at the pieces often enough for a shield on the Scepter to pay. */
    static boolean shieldDeck(final Opp opp) {
        return opp.removalDeck() || opp.burnDeck() || opp.controlDeck() || opp.removal >= 6;
    }

    /** What goes under the Scepter against this deck, best first: the lock, then the shields or the removal. */
    static List<String> imprintOrder(final Opp opp) {
        final List<String> order = new ArrayList<>(Arrays.asList(CHANT, SILENCE));
        if (shieldDeck(opp)) {
            order.addAll(SCEPTER_SHIELDS);
            order.addAll(SCEPTER_REMOVAL);
        } else {
            order.addAll(SCEPTER_REMOVAL);
            order.addAll(SCEPTER_SHIELDS);
        }
        order.add("Mana Tithe");
        return order;
    }

    /** Without Orim's Chant and Silence: the instant in hand the Scepter is worth casting for against this deck, or null. */
    static String secondImprint(final Player ai, final Opp opp) {
        final boolean creatures = opp.swarmOrAggro() || opp.creatures >= 12 || bigCommander(ai);
        for (final String n : imprintOrder(opp)) {
            if (inHand(ai, n) == null || CHANT.equals(n) || SILENCE.equals(n)) {
                continue;
            }
            if (SCEPTER_SHIELDS.contains(n) && shieldDeck(opp) || SCEPTER_REMOVAL.contains(n) && creatures) {
                return n;
            }
        }
        return null;
    }

    static boolean shieldUnderScepter(final Player ai) {
        final Card scepter = mine(ai, SCEPTER);
        return scepter != null && !scepter.getImprintedCards().isEmpty()
                && SCEPTER_SHIELDS.contains(scepter.getImprintedCards().get(0).getName());
    }

    /**
     * A shield under the Scepter with Oswald or the Servant on the table: two mana stay open for it. Oswald himself
     * comes down only when the two mana stay open behind him.
     */
    static boolean scepterGuards(final Player ai) {
        return shieldUnderScepter(ai) && (mine(ai, OSWALD) != null || mine(ai, SERVANT) != null) && shieldDeck(opp(ai));
    }

    /** Against decks full of removal: the Scepter with a shield from the hand comes down before Oswald. */
    static SpellAbility scepterBeforeOswald(final Player ai, final List<SpellAbility> all, final Opp opp) {
        if (!shieldDeck(opp) || mine(ai, SCEPTER) != null || inHand(ai, SCEPTER) == null) {
            return null;
        }
        for (final String n : SCEPTER_SHIELDS) {
            final SpellAbility s = spellOf(all, SCEPTER);
            if (inHand(ai, n) != null && s != null && playable(ai, s)) {
                log(ai, "Isochron Scepter before Oswald: " + n + " under it against their removal");
                return s;
            }
        }
        return null;
    }

    private static final Map<Game, Card> SAVE_TARGET = Collections.synchronizedMap(new WeakHashMap<>());

    /** The shield under the Scepter, in answer to the removal on the stack that aims at {@code target}. */
    static SpellAbility scepterSave(final Player ai, final List<SpellAbility> all, final SpellAbility top, final Card target) {
        final Card scepter = mine(ai, SCEPTER);
        if (scepter == null || scepter.isTapped() || scepter.getImprintedCards().isEmpty()) {
            return null;
        }
        final String imprint = scepter.getImprintedCards().get(0).getName();
        if (!SCEPTER_SHIELDS.contains(imprint) || "Loran's Escape".equals(imprint) && !target.isArtifact() && !target.isCreature()) {
            return null;
        }
        final SpellAbility act = abilityOf(all, scepter, ApiType.Play);
        if (act == null || !playable(ai, act)) {
            return null;
        }
        SAVE_TARGET.put(ai.getGame(), target);
        log(ai, "Scepter: " + imprint + " saves " + target.getName() + " from " + top.getHostCard().getName());
        return act;
    }

    /**
     * The copy the Scepter makes of a shield: cast for sure, on the permanent the pilot fired the Scepter for.
     * False for any other spell (the rest of the AI decides).
     */
    public static boolean scepterCopy(final Player ai, final SpellAbility copy) {
        if (!active(ai) || copy == null || copy.getHostCard() == null || !SCEPTER_SHIELDS.contains(copy.getHostCard().getName())) {
            return false;
        }
        final Card target = SAVE_TARGET.remove(ai.getGame());
        if (target == null) {
            return false;
        }
        if (copy.usesTargeting()) {
            copy.resetTargets();
            if (!target.isInPlay() || !copy.canTarget(target) || !copy.getTargets().add(target)) {
                copy.resetTargets();
                return false;
            }
        }
        return true;
    }

    /** Scepter with Orim's Chant or Silence: in the opponent's upkeep. With removal: on a dangerous creature. */
    static SpellAbility scepterActivation(final Player ai, final List<SpellAbility> all, final Opp opp) {
        final Card scepter = mine(ai, SCEPTER);
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (scepter != null && scepter.isTapped() && !scepter.getImprintedCards().isEmpty() && ph.is(PhaseType.UPKEEP)
                && !ph.isPlayerTurn(ai)) {
            log(ai, "Scepter silent: tapped");
        }
        if (scepter == null || scepter.isTapped() || scepter.getImprintedCards().isEmpty()) {
            return null;
        }
        final String imprint = scepter.getImprintedCards().get(0).getName();
        final boolean lockSpell = CHANT.equals(imprint) || SILENCE.equals(imprint);
        if (!IMPRINT_ORDER.contains(imprint)) {
            return null; // a shield fires in answer to a removal (respond); anything else (Brave the Elements) never
        }
        if (lockSpell && !(ph.is(PhaseType.UPKEEP) && !ph.isPlayerTurn(ai))) {
            return null;
        }
        if (!lockSpell && !removalTime(ai, ph)) {
            return null;
        }
        final SpellAbility act = abilityOf(all, scepter, ApiType.Play);
        if (act != null && playable(ai, act)) {
            log(ai, "Scepter: " + imprint + (lockSpell ? " in the opponent's upkeep" : " on a dangerous creature"));
            return act;
        }
        if (lockSpell && act != null) {
            // the rest of the AI sets lands aside for a later step (a trick at the blocks, the second main phase):
            // the lock comes before any of that
            for (final forge.ai.AiCardMemory.MemorySet held : new forge.ai.AiCardMemory.MemorySet[] {
                    forge.ai.AiCardMemory.MemorySet.HELD_MANA_SOURCES_FOR_MAIN2,
                    forge.ai.AiCardMemory.MemorySet.HELD_MANA_SOURCES_FOR_DECLBLK,
                    forge.ai.AiCardMemory.MemorySet.HELD_MANA_SOURCES_FOR_ENEMY_DECLBLK,
                    forge.ai.AiCardMemory.MemorySet.HELD_MANA_SOURCES_FOR_NEXT_SPELL}) {
                forge.ai.AiCardMemory.clearMemorySet(ai, held);
            }
            if (playable(ai, act)) {
                log(ai, "Scepter: " + imprint + " in the opponent's upkeep (lands released)");
                return act;
            }
        }
        if (lockSpell) {
            log(ai, "Scepter silent: " + (act == null ? "no ability offered" : "cannot be played") + ", untapped "
                    + untappedMana(ai) + ", abilities " + all.size());
        }
        return null;
    }

    /**
     * Swords to Plowshares or Path to Exile under the Scepter: on an attacker that hurts in the opponent's combat, or in
     * the own main phase on a creature with 3 or more power or the opponent's commander when it does something.
     */
    static boolean removalTime(final Player ai, final PhaseHandler ph) {
        final Player o = opponent(ai);
        if (!ph.isPlayerTurn(ai) && ph.is(PhaseType.COMBAT_DECLARE_ATTACKERS) && ai.getGame().getCombat() != null) {
            for (final Card a : ai.getGame().getCombat().getAttackers()) {
                if (a.getNetPower() >= 2 || a.isCommander()) {
                    return true;
                }
            }
            return false;
        }
        if (ph.isPlayerTurn(ai) && ph.is(PhaseType.MAIN1)) {
            for (final Card c : o.getCreaturesInPlay()) {
                if (c.getNetPower() >= 3 || c.isCommander() && (c.getNetPower() >= 2 || !c.getSpellAbilities().isEmpty()
                        && c.getSpellAbilities().stream().anyMatch(SpellAbility::isActivatedAbility))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** How hard the pilot attacks: with Orim's Chant or Silence under the Scepter the opponent is locked out. */
    public static int lockAggression(final Player ai) {
        if (!active(ai)) {
            return 0;
        }
        if (millHandsTheWin(ai)) {
            return 5; // the Jace has to die: everything that can attack does
        }
        final Card scepter = mine(ai, SCEPTER);
        if (scepter == null || scepter.getImprintedCards().isEmpty()) {
            return 0;
        }
        final String imprint = scepter.getImprintedCards().get(0).getName();
        if (CHANT.equals(imprint)) {
            return 5; // kicked in their upkeep: no spells and no attacks, nothing to hold back for
        }
        return SILENCE.equals(imprint) ? 4 : 0;
    }

    /** The kicker of Orim's Chant (no attacks) when the opponent's creatures hurt; null for any other choice. */
    public static List<forge.game.spellability.OptionalCostValue> optionalCosts(final Player ai, final SpellAbility sa,
            final List<forge.game.spellability.OptionalCostValue> options) {
        if (active(ai) && sa != null && sa.getHostCard() != null && "Galadriel's Dismissal".equals(sa.getHostCard().getName())) {
            return new ArrayList<>(); // never kicked: it only takes Oswald or the Servant out of the way of a removal
        }
        if (!active(ai) || sa == null || sa.getHostCard() == null || !CHANT.equals(sa.getHostCard().getName())) {
            return null;
        }
        final List<forge.game.spellability.OptionalCostValue> out = new ArrayList<>();
        if (kickChant(ai) && forge.ai.ComputerUtilMana.getAvailableManaEstimate(ai, false) >= 1) {
            out.addAll(options);
            log(ai, "kicks Orim's Chant");
        }
        return out;
    }

    /** Orim's Chant copied from the Scepter is kicked when the opponent's creatures hurt. */
    public static boolean kickChant(final Player ai) {
        if (!active(ai)) {
            return false;
        }
        int power = 0;
        for (final Card c : opponent(ai).getCreaturesInPlay()) {
            power += Math.max(0, c.getNetPower());
        }
        return power >= 2;
    }

    // ------------------------------------------------------------------------------------ what not to play

    /** A play the pilot forbids (the rest of the AI would make it): logged once per reason. */
    /** The artifact in the library the pilot wants most in this game, or null. */
    static Card goal(final Player ai, final Opp opp) {
        Card goal = null;
        int best = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Library)) {
            if (c.isArtifact() && !c.isLand()) {
                final int w = want(ai, c, opp);
                if (w > best) {
                    best = w;
                    goal = c;
                }
            }
        }
        return goal;
    }

    static final Set<String> FINDERS = new HashSet<>(Arrays.asList("Thraben Inspector", "Novice Inspector", "Esper Sentinel",
            "Stoneforge Mystic", "Cloud, Midgar Mercenary", "Ranger-Captain of Eos", "Enlightened Tutor", "Expedition Map",
            "Palantír of Orthanc", "Arcum's Astrolabe", "Tezzeret, Cruel Captain"));

    /**
     * Why a card from the hand is played now, or null when there is no reason: it is part of the plan against this
     * deck, it answers something, it empties the hand under the Bridge, or it is a piece for Oswald to sacrifice.
     */
    static String reason(final Player ai, final Card h, final SpellAbility sa, final Opp opp) {
        final String n = h.getName();
        if (mine(ai, "Ensnaring Bridge") != null && !keptUnderBridge(ai, h)
                && !(mine(ai, REVERENCE) != null && ai.getCardsIn(ZoneType.Hand).size() <= 2)) {
            return "empties the hand under the Bridge";
        }
        if (SERVANT.equals(n) || GRINDSTONE.equals(n)) {
            return "a piece of the kill";
        }
        if (OSWALD.equals(n)) {
            return "the commander";
        }
        if (priority(ai, 0).contains(n)) {
            return "a priority against this deck";
        }
        if (finder(n)) {
            return "finds or draws cards";
        }
        if (h.isInstant() || h.isSorcery() || sa.usesTargeting()) {
            return "an answer";
        }
        final Plan plan = plan(opp);
        if (inPlanHand(plan, n)) {
            return "part of the plan " + plan;
        }
        final int threat = opponent(ai).getCreaturesInPlay().size();
        if (h.isCreature()) {
            return PROTECTION.contains(n) ? "a guard for the pieces" : h.isArtifact() ? "a piece for Oswald that also blocks"
                    : threat > 0 ? "a blocker" : "pressure while the table is quiet";
        }
        if (h.isArtifact()) {
            final Card goal = goal(ai, opp);
            if (goal != null && h.getCMC() == goal.getCMC() - 1) {
                return "the step to " + goal.getName();
            }
            if (want(ai, h, opp) >= 40) {
                return "wanted against this deck";
            }
            if (h.getCMC() <= 1) {
                return "a cheap piece for Oswald to sacrifice";
            }
            if ("Prized Statue".equals(n)) {
                return "a step at two that leaves a Treasure, a step at zero";
            }
            if (SCEPTER.equals(n) && secondImprint(ai, opp) != null) {
                return "takes " + secondImprint(ai, opp) + ": no Chant and no Silence in hand";
            }
            // a piece for Oswald to sacrifice: one mana above it the library holds an artifact worth having,
            // and no other artifact of this cost is on the table to climb from
            if (keep(ai, h, opp) < 50 && !stepOnTable(ai, h.getCMC(), opp)) {
                for (final Card c : ai.getCardsIn(ZoneType.Library)) {
                    if (c.isArtifact() && !c.isLand() && c.getCMC() == h.getCMC() + 1 && want(ai, c, opp) >= 50) {
                        return "a step for Oswald to " + c.getName();
                    }
                }
            }
            return null;
        }
        if ("Moat".equals(n) || SANCTUARY.equals(n) || REVERENCE.equals(n)) {
            return threat > 0 || opp.swarmOrAggro() || opp.fattyDeck() ? "stops the attackers" : null;
        }
        if ("Authority of the Consuls".equals(n)) {
            return opp.creatures >= 15 ? "their creatures enter tapped" : null;
        }
        return "no rule against it";
    }

    static boolean stepOnTable(final Player ai, final int cmc, final Opp opp) {
        for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
            if (c.isArtifact() && !c.isLand() && c.getCMC() == cmc && keep(ai, c, opp) < 50) {
                return true;
            }
        }
        return false;
    }

    /** The reason of a play the pilot allows, once a turn for each card. */
    static void why(final Player ai, final Card h, final String why) {
        final Game g = ai.getGame();
        if (LOG && !g.isSimulationCopy() && g.getPhaseHandler().isPlayerTurn(ai)) {
            final String key = g.getPhaseHandler().getTurn() + "|why|" + h.getName();
            if (HELD.computeIfAbsent(g, k -> Collections.synchronizedSet(new HashSet<>())).add(key)) {
                System.out.println("[Oswald] T" + g.getPhaseHandler().getTurn() + " WHY " + h.getName() + ": " + why);
            }
        }
    }

    private static final Map<Game, Set<String>> HELD = Collections.synchronizedMap(new WeakHashMap<>());

    /** A play the pilot holds back, written to the log once a turn with its reason: the pilot's thinking, for the diary. */
    static boolean hold(final Player ai, final Card h, final String why) {
        final Game g = ai.getGame();
        if (LOG && !g.isSimulationCopy() && (h.isInZone(ZoneType.Hand) || h.isInZone(ZoneType.Command) || h.isInPlay())) {
            final String key = g.getPhaseHandler().getTurn() + "|" + h.getName();
            if (HELD.computeIfAbsent(g, k -> Collections.synchronizedSet(new HashSet<>())).add(key)) {
                System.out.println("[Oswald] T" + g.getPhaseHandler().getTurn() + " HOLD " + h.getName() + ": " + why);
            }
        }
        return true;
    }

    public static boolean vetoed(final Player ai, final SpellAbility sa) {
        if (!active(ai) || sa == null || sa.getHostCard() == null) {
            return false;
        }
        final Card h = sa.getHostCard();
        final String n = h.getName();
        final Opp opp = opp(ai);
        if (sa.getApi() == ApiType.ChangeZone && "Library".equals(sa.getParamOrDefault("Origin", "")) && agentWatches(ai)) {
            return hold(ai, h, "no search under Opposition Agent: what is found would be theirs");
        }
        if (GRINDSTONE.equals(n) && sa.isAbility() && !millHandsTheWin(ai) && mine(ai, SERVANT) == null && grindAlone(ai)) {
            return false; // the table is locked: two cards a turn is a slow kill, but a kill
        }
        if (GRINDSTONE.equals(n) && sa.isAbility() && (mine(ai, SERVANT) == null || millHandsTheWin(ai))) {
            return true; // never without Painter's Servant, never into a Jace that wins on an empty library
        }
        if (sa.isSpell() && SYMMETRIC_LOCKS.contains(n)) {
            return !lockTime(ai, n, opp);
        }
        if (sa.isSpell() && SERVANT.equals(n) && holdServant(ai, opp, 2)) {
            return hold(ai, h, "the Servant waits for the turn of the kill");
        }
        if (sa.isSpell() && OSWALD.equals(n) && mine(ai, OSWALD) == null && opp.counterDeck() && !protectedNow(ai)
                && waitForSilence(ai)) {
            return hold(ai, h, "Oswald waits for the Silence that covers him");
        }
        if (sa.isAbility() && sa.isEquip() && ("Lightning Greaves".equals(n) || "Swiftfoot Boots".equals(n)
                || "Lavaspur Boots".equals(n) || "Mithril Coat".equals(n))) {
            return hold(ai, h, "they are for Oswald and only the pilot puts them on him: no walking from creature to creature");
        }
        if (sa.isSpell() && (SERVANT.equals(n) || GRINDSTONE.equals(n) || OSWALD.equals(n)) && hopeWillConnect(ai, opp)) {
            return hold(ai, h, "after the hit of Hope of Ghirapur nothing answers them");
        }
        if (sa.isAbility() && HOPE.equals(n)) {
            return hold(ai, h, "only the pilot sacrifices it");
        }
        if (sa.isSpell() && "Absolute Law".equals(n) && servantNamesRed(ai)) {
            return hold(ai, h, "everything is red already: the Law would shield every creature from all our cards");
        }
        if (sa.isSpell() && ARMAGEDDONS.contains(n)) {
            return !armageddonTime(ai);
        }
        if (sa.isSpell() && "Cataclysm".equals(n)) {
            return hold(ai, h, "only when the pilot decides it costs the opponent more");
        }
        if (sa.isSpell() && ("Galadriel's Dismissal".equals(n) || "Rebuff the Wicked".equals(n) || SAVERS.contains(n))) {
            return hold(ai, h, "only the pilot casts them, in answer to a removal");
        }
        if (sa.isSpell() && "Skyclave Apparition".equals(n) && !millHandsTheWin(ai) && jaceToCome(ai)
                && opponent(ai).getCreaturesInPlay().size() < 3) {
            return hold(ai, h, "the one clean answer to Jace waits for him, unless the table is on fire");
        }
        if (sa.isSpell() && ("Swords to Plowshares".equals(n) || "Path to Exile".equals(n) || "Dispatch".equals(n)
                || "Condemn".equals(n) || "Erode".equals(n)) && bigCommander(ai)
                && h.isInZone(ZoneType.Hand) && sa.usesTargeting() && !creaturePressure(ai, opp)) {
            boolean onCommander = false;
            for (final Card t : sa.getTargets().getTargetCards()) {
                onCommander |= t.isCommander() || isThreat(ai, t);
            }
            if (!onCommander && !sa.getTargets().getTargetCards().isEmpty()) {
                return hold(ai, h, "kept for their commander, who hits harder than this");
            }
        }
        if (sa.isSpell() && ATRAXA_ANSWERS.contains(n) && h.isInZone(ZoneType.Hand) && commanderIs(ai, "Atraxa, Grand Unifier")
                && !creaturePressure(ai, opp) && atraxaToCome(ai) && atraxaAnswersInHand(ai) <= 1
                && opponent(ai).getCardsIn(ZoneType.Battlefield).stream().noneMatch(c -> c.getName().startsWith("Jace, Wielder"))) {
            boolean worth = false;
            for (final Card t : sa.getTargets().getTargetCards()) {
                worth |= t.isCommander() || t.getName().startsWith("Jace, Wielder");
            }
            if (!worth) {
                // analysis of 175 games: an answer in hand when she is cast 69% won, none 20%
                return hold(ai, h, "the last answer that can take Atraxa waits for her");
            }
        }
        if (sa.isSpell() && COMMANDER_AURAS.contains(n) && h.isInZone(ZoneType.Hand) && !creaturePressure(ai, opp)) {
            return hold(ai, h, "kept for their commander: only the pilot puts it there");
        }
        if (sa.isSpell() && "Dispatch".equals(n) && h.isInZone(ZoneType.Hand) && artifactsOf(ai) < 3
                && !(ai.getGame().getCombat() != null && !ai.getGame().getPhaseHandler().isPlayerTurn(ai))) {
            return hold(ai, h, "without three artifacts it only taps: it waits for metalcraft");
        }
        if (sa.isSpell() && "Null Elemental Blast".equals(n) && h.isInZone(ZoneType.Hand) && !blastWorthIt(ai, sa)) {
            return hold(ai, h, "kept for their commander or a spell that matters");
        }
        if (sa.isSpell() && HELM.equals(n) && h.isInZone(ZoneType.Hand) && mine(ai, RIP) == null && inHand(ai, RIP) == null
                && !bridgeEmergency(ai)) {
            return hold(ai, h, "without Rest in Peace it does nothing: it waits, or it is a piece for Oswald");
        }
        if (sa.isSpell() && RIP.equals(n) && h.isInZone(ZoneType.Hand) && !restInPeaceTime(ai, opp)) {
            return hold(ai, h, "kept for the Helm, or for a deck that lives on its graveyard");
        }
        if (sa.isSpell() && "Mana Web".equals(n) && !webTime(ai, opp) && !bridgeEmergency(ai)) {
            return hold(ai, h, "only where it bites, or as the step to a four-mana artifact");
        }
        if (sa.isSpell() && "Defense Grid".equals(n) && gridWaits(ai)) {
            return hold(ai, h, "it would tax the Scepter: it waits for the turn of the kill");
        }
        if (scepterNeedsTheMana(ai, sa)) {
            return hold(ai, h, "two mana stay open: the Scepter fires in the opponent's upkeep, every turn");
        }
        if (sa.isSpell() && coatWaits(ai, n)) {
            return hold(ai, h, "it would land on another legendary creature");
        }
        if (sa.isAbility() && RACK.equals(n)) {
            return hold(ai, h, "only the pilot uses it, right before a shuffle");
        }
        if (sa.isAbility() && SCEPTER.equals(n) && sa.getApi() == ApiType.Play) {
            return true; // only the pilot fires it: the lock in their upkeep, the removal on a threat, the shield in answer
        }
        if (sa.isAbility() && sa.getApi() == ApiType.Tap && ("Pacification Array".equals(n) || "Blinkmoth Well".equals(n))) {
            return hold(ai, h, "only the pilot uses them: on its own Orb, or on the biggest creature before the attack");
        }
        if (sa.isAbility() && ("Relic Barrier".equals(n) || TRANSFIXER.equals(n))) {
            return hold(ai, h, "only the pilot uses it, on its own Orb at the opponent's end step");
        }
        if (sa.isSpell() && (CHANT.equals(n) || SILENCE.equals(n)) && h.isInZone(ZoneType.Hand)) {
            // kept for the Scepter or to protect the kill
            if (inHand(ai, SCEPTER) != null || mine(ai, SCEPTER) != null && mine(ai, SCEPTER).getImprintedCards().isEmpty()) {
                return true;
            }
            if (have(ai, SERVANT) || have(ai, GRINDSTONE)) {
                return !(mine(ai, SERVANT) != null && mine(ai, GRINDSTONE) != null);
            }
        }
        if (sa.isAbility() && OSWALD.equals(n) && sa.getApi() == ApiType.ChangeZone && !h.hasSVar("AIPreferenceOverride")) {
            return true; // Oswald climbs only where the pilot sends him
        }
        if (sa.isSpell() && h.isInZone(ZoneType.Hand) && !h.isLand()) {
            final String why = reason(ai, h, sa, opp);
            if (why == null) {
                return hold(ai, h, "no reason to play it now (not in the plan, no answer, no step needed)");
            }
            why(ai, h, why);
        }
        return false;
    }

    // ------------------------------------------------------------------------------------ Painter's Servant

    /** The colour Painter's Servant names: the opponent's main colour. */
    public static String servantColor(final Player ai, final List<String> choices) {
        if (!active(ai)) {
            return null;
        }
        String c = opp(ai).mainColor;
        if ("red".equals(c) && have(ai, "Absolute Law")) {
            // with Absolute Law a red world gives every creature protection from all our own cards
            c = choices.contains("green") ? "green" : c;
        }
        if (c != null && choices.contains(c)) {
            log(ai, "Painter's Servant names " + c);
            return c;
        }
        return null;
    }

    // ------------------------------------------------------------------------------------ mulligan

    static boolean whiteSource(final Card c) {
        if (!c.isLand()) {
            return false;
        }
        switch (c.getName()) {
            case "Arid Mesa": case "Flooded Strand": case "Marsh Flats": case "Windswept Heath": case "Prismatic Vista":
            case "Plaza of Heroes":
                return true;
            default:
                break;
        }
        for (final SpellAbility m : c.getManaAbilities()) {
            if (m.getManaPart() != null && m.getManaPart().canProduce("W", m)) {
                return true;
            }
        }
        return false;
    }

    static boolean action(final Card c) {
        final String n = c.getName();
        return !c.isLand() && (c.isArtifact() && c.getCMC() <= 1 || SERVANT.equals(n) || GRINDSTONE.equals(n)
                || PROTECTION.contains(n) || COMBAT_LOCKS.contains(n) || SCEPTER.equals(n)
                || "Thraben Inspector".equals(n) || "Novice Inspector".equals(n) || "Enlightened Tutor".equals(n))
                || "Urza's Saga".equals(n);
    }

    /** Which cards go to the bottom: extra lands (colourless first) beyond four, then the most expensive spells. */
    public static CardCollection toBottom(final Player ai, final CardCollectionView hand, final int n) {
        final List<Card> order = new ArrayList<>(hand);
        final long lands = hand.stream().filter(Card::isLand).count();
        order.sort((a, b) -> Integer.compare(bottomScore(b, lands), bottomScore(a, lands)));
        final CardCollection out = new CardCollection();
        for (int i = 0; i < n && i < order.size(); i++) {
            out.add(order.get(i));
        }
        return out;
    }

    private static int bottomScore(final Card c, final long lands) {
        if (c.isLand()) {
            if (lands <= 3) {
                return -100;
            }
            return whiteSource(c) ? 20 : 30;
        }
        if (SERVANT.equals(c.getName()) || GRINDSTONE.equals(c.getName())) {
            return -50;
        }
        return c.getCMC() * 10 - (action(c) ? 15 : 0);
    }

    /** Keep or mulligan, judged on the hand that stays after the bottom. */
    public static boolean keepHand(final Player ai, final CardCollectionView hand, final int toBottom) {
        final CardCollection kept = new CardCollection(hand);
        kept.removeAll(toBottom(ai, hand, toBottom));
        final int size = kept.size();
        final long lands = kept.stream().filter(Card::isLand).count();
        final boolean white = kept.stream().anyMatch(OswaldPilot::whiteSource);
        final boolean act = kept.stream().anyMatch(OswaldPilot::action);
        final boolean keep;
        Plan plan;
        try {
            plan = plan(opp(ai));
        } catch (final RuntimeException e) {
            plan = null;
        }
        final Plan needed = plan;
        final boolean holds = needed == null || kept.stream().anyMatch(c -> inPlanHand(needed, c.getName()));
        if (plan != null) {
            log(ai, "plan " + plan);
        }
        if (size >= 7 && !holds && !(white && act && lands >= 3 && lands <= 5)) {
            keep = false; // seven cards with neither a card of the plan nor a sound start: six cards find it more often
        } else if (size >= 7) {
            // three or four lands with white are a keep on their own; two lands need a play for Oswald, and are
            // not enough against counterspells and against Deadpool, where the fourth land decides
            final boolean needLands = plan == Plan.PROTECT || vsDeadpool(ai);
            // five lands with white and a play for Oswald still start the plan: a six-card hand wins less (61% against 68%)
            keep = white && (lands == 3 || lands == 4 || lands == 5 && act || lands == 2 && act && !needLands);
        } else if (size == 6) {
            keep = lands >= 2 && white;
        } else {
            keep = true;
        }
        log(ai, (keep ? "keeps " : "mulligans ") + size + ": " + kept);
        return keep;
    }
}

