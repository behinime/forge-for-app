# Round 12 (v1.7) notes - first part (l01, l06, l08); l02-05, l07, l09, l10 stopped by usage limit, rerun on v1.8
No blockers, no exceptions.
## Fixed in v1.8
- l06: v1.7 in-place translation regressions (Esika/Replicating Ring quoted lines, Creeping Chill, Crash Through reminder+double draw, Noxious Assault English tail, Explosive Getaway mixed text); paraIt replacing mostly-Italian texts; unglue false splits (K.O., InGen, Rooms).
- l01: "Commander: A x1 + B x1"; "x N" before set codes; set names with dashes/quotes/all caps; pickReplacement ci; multikicker prompt.
- l08: Prismari "to deal N damage to"; Death Cloud; Cabal Therapy; Planar Genesis; Rite of Renewal shuffle.
## Open minors
- l06: SA labels with paragraph twice (Expel the Interlopers...), Slaughter Pact no-target text, Humble the Brute reminder English, Ghostfire Blade/Wall of Swords zoom, join + sub-ability (Liquid Fire, Orim's Thunder, Roar of Challenge, Eiganjo Uprising) may still repeat.
- l01: sample decks without ci offline; "stampa più recente" uses Scryfall default; rename allows duplicate names; "(copia)" sort order.
- l08: mode bullets "• " inconsistent; trigger order needs every item tapped; more creature types untranslated; Cabal Therapy reveal title lowercase.
## Second part (v1.8: l02, l03, l04, l05, l07, l09, l10)
No blockers, no stalls, ~40 full games clean, no exceptions. False-loss fix, Monarch chips, target swap, mana chips, search dedupe all OK.
Majors: l09-1 emblems never shown (effect:true filtered); l09-2 split/aftermath/room names doubled ("Commit // Memory // Commit // Memory", 43 half-names map to the whole pair); l04-1 copy swap blocked by linked-target checks (different controllers, total CMC) + English "Cannot target" messages; l02-1 dungeon room choice English.
Minors: l03 zoom English when Forge text has translated name / reordered keywords (Smuggler's Copter, Noxious Gearhulk, Stratus Walk dup); l05 AI mana buttons spend your mana; kicker labels non-mana (Tap an untapped X, Sacrifice a land), overload "each nonland permanent", multikicker title, Dwarven Catapult, X missing, emerge doubled name, "The selected card"; l07 many texts (each valid permanent, pedina Pedina, segnalini arrowhead, suspend triggers, Waterbend, Soldier type, Celebrate the Harvest X, Tu draws cards equal...); l09 Ghostfire glued ".Equipaggiare", token copy singular, phases out, tipo di land, aura target = name, Fire//Ice "Tap", face-up lowercase; l10 Close Encounter raw filter, Snarl reveal, Witherbloom, Three Wishes, Temur Charm; l04 Grip of Desolation, Spelltwine, Primitive Justice debug, Feral Encounter dup, Jund Charm "Scegli uno".
