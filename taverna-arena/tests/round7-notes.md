# Round 7 (v1.2) wave 1 (g01-g05). All v1.2 fixes verified; no blockers, no exceptions.
## Major
- g01-1: commander line without quantity ("Commander: Krenko", "Commander\nKrenko" then numbered deck) dropped silently when other lines have qty; inline header sec lingers -> legend from 99 becomes commander.
- g01-2: "Commander: 1 X" inline + partner/background pair in 99 -> pair chosen (sec lingers). Inline header must apply to its own line only.
- g05-1: digToBottom flags any order during a resolution with a Dig-to-bottom in chain (Munda top ordering, Nissa's Revelation scry top). Restrict to top label "Più vicino alla cima"/lblClosestToTop and not titles with "cima".
- g02-1: English names in alt-cost pay prompts (card being cast not in G.stack/zones): send promptCard name/tname.
- g04-1/g02-2: own "counter unless" spells (Spell Pierce, Daze, Mana Leak) get unlessCost "Non pagare": only when top stack item not mine / optPay.
- g04-2: Phyrexian Fleshgorger "//PRT-Prototype_Mech//" in texts.
## Minor
- g01: numbered/bulleted chat lists, Deckstats [SET#n] prefix, zero-width spaces, CSV/xN/.dek, A- names, storage-full silent, meld result, Rendi comandante drops 2nd copy, can't drop one partner.
- g02: "Isolas" (Gush/Daze reminder rule case), emerge "X - X -" still repeated (order vs name map), Valakut/Gift/Harmonize/Fuse texts.
- g03: banding blocks un-declaring attackers (needs right-click); "Scegli chi attacca X" wording; trample msg names last row.
- g04: Counterspell "una carta" (ValidTgts Card); Emrakul/Saruman/Alpharael ward texts; Mana Drain/Pact duplicated counter text, stray "1"; Twincast "Copy Fulmine" in pay prompt; Flusterstorm run hung (unconfirmed).
- g05: "Cloaked Scudo"; Nissa "Tu reveals the top card of their library".
# Wave 2 (g06-g10). No blockers; 8 full games clean (AI <=8 s).
## Major
- g07-1/g09-1: Mindslaver turn uses stopsOpp -> skips upkeep/draw/MAIN1/MAIN2; use stopsMine when turn player is local (isLocalPlayer).
- g06-1: Cryptic Command text polluted by CardTranslation sharedCache (Austere's text); oldModes must use getTranslatedOracle(name) sent separately.
- g06-2/3: still English: Prismatic Ending, Bloodchief's Thirst kicker line, Unearth, Gamble shuffle, Fatal Push, Dismember/Tragic Slip "Target creature prende", Ephemerate, Deadly Dispute, Get Lost, Izzet Charm, Fire Covenant tail, Sylvan Library trigger.
- g10-1: toast shown before sheet stays full size, covers title (add compact in openSheet).
- g10-2: stack-target / unlessCost branches overwrite #pmsg with raw msg (lose instruction-first and ctl prefix).
- g10-3: "Forge non conosce" toast with 200 names -> 2900 px tall.
## Minor
- g06-4: grammar: "bersaglio" after qualifiers, comma lists, gender of first item, "card" only on last item, nonbasic, "with flying" pre-rule, Decree of Pain no spaces.
- g08: Phyrexian X prompts Paga last (rule 985 merges), Food Chain/Ashnod's Altar "a creature", Grim Monolith "this artifact", Cabal Coffers "for each", restricted mana pool unlabeled.
- g09: Demonic Consultation exile order says bottom (digToBottom: require DestinationZone Library? / title library), Windfall "zero", Doomsday title, Pongify "Ape", Generous Gift Elephant, Gilded Drake/Treachery/Dack texts, Clue "Traccia" vs "Indizio".
- g10: compact toast clipped no ellipsis; Mindslaver prefix long; .mdot/#deckColorsClr still <40px.
