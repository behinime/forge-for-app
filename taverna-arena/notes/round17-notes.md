# Round 17 (v2.4) notes and v2.5 fixes

Agents q01-q10 on v2.4, entropic pools seeds 1701-1710. No blockers, no stalls, ~25 full games clean.

## Fixed in v2.5 (code 25)
- REGRESSION: "Select up to N target X" prompts left English (rule "Select up to" ran before tgtIt rule); now "Scegli fino a 2 bersagli: creatura".
- REGRESSION: "Return <half-translated target> to its owner's hand" stayed English (Cyclonic Rift, Active Volcano); retIt undoes "che (non) controlli" and handles basic land types.
- REGRESSION: clash: "Name - Clash with an opponent." translated mid-text; stack rows complete "Se vinci…" from the Italian oracle (Research the Deep, Fire Juggler, Pulling Teeth).
- REGRESSION: abandoning at "Scegli un Compagno" still toasted an engine error: handler now also ignores a conceding game.
- Stack: player targets not re-appended when already named (Fulmine → IA ...); modal spells with several arrows keep them inline and the gold header lists all targets; coin-flip self target dropped; spell targets (Redirect) shown via new "ts" field; English card name in "Name - " sub-prefix replaced; stack zoom keeps the card name; dedupSent also on assembled stack text, ignores "X - " prefixes, merges adjacent number variants (Snap "due"/"2").
- Tokens: Traccia -> Indizio, Elementare -> Elementale on the field; +1/+1 and -1/-1 counters always first among badges.
- Texts: [Aggiunto una volta: …] and (Exiled=N) dumps removed, March of Wretched Sorrow count prompt, "Exile a creature card from your graveyard", Regenerate mid-text, Ring level 3, "per via di X: Defender", Tomb "an artifact, a creature, or a land", "Each player discards two cards", splice "(con X unita)", "sacrifice two creatures", "[Esplora]", multikicker sheet title.
- Import: Dragon Shield "sep=," line, CSV "Categories" column, "(F) [SET]", XML numeric entities and single-quoted attributes.

## Still open (minor)
- Bounty of Might 7 copies in first target prompt (Forge description); Tandem Takedown prompt doubled; paraIt picks cost/keyword paragraph for some target prompts (Fireball, Fruit of Tizerus, Roil Spout awaken).
- Partial word substitution inside English sentences on cards without Italian oracle (The Moment, Duskwatch Hunter...): consider keeping fully English sentences.
- Awaken "has base power and toughness 0/0 and becomes a creature Elemental and gains haste"; Genju; Elder Gargaroth modal trigger; Dewdrop Cure "Gift a card"; raw Forge type filters (Mistvein Borderpost, Rogue AI); Dystopia; Kavu Chameleon; Atropal token text; dungeon stack source names; Louisoix's Sacrifice cost; Mind Rake overload paragraph; Truth or Tale pile text and pile-1 instruction; Krosan Reclamation, Brain Pry, Misfortune; clash reveal names English; Surrounded by Orcs "If che non controlli one".
- Mazzi: no "Rendi compagno"/"Sposta nel mazzo"; partner sheet can't unpair.
- UX: no feedback when tapping a creature that can't block; bands not shown; command zone with 5 items has no scroll hint; badges still a column on small cards; face-down "Scegli X per" empty; "carta coperta -" lowercase.
- Engine: AI rollout fails on phased-out cards (log noise).
