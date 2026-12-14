# Round 9 (v1.4) notes
No blockers, no app stalls; 19 full pool games (i07) clean; lifecycle ok; Fell Stinger stall = bot artefact. All v1.4 regression checks passed.
## Majors
- i10-1: Vraska's Final Mercy (no IT oracle) shows Wail of the Nim modes: Forge sharedCache text in c.getText(); saLabel oldModes uses card.text. Fix: oldModes only on orac; Java: no tr -> English oracle when text has "; oppure".
- i06-1: Ugin's Binding reflexive trigger shows the spell's own line (Forge translateSingleIngameText Levenshtein; paraIt same). Fix: refuse target vs each/all, number mismatch; prefer substring.
- i06-3: Orzhov Pontiff ETB charm modes English (modeIdx not set for trigger charm). Fix: fallback to option index when all options are modes of same card.
- i10-2: Lightning Axe two identical labels (AlternateAdditionalCost).
- i09-1: new game while old waits on optional "up to N" targets -> StackOverflowError in TargetSelection.chooseTargets, false "partita bloccata" error on the new game.
- i04-1: Grapeshot/Twincast copies: original target not preselected (InputSelectTargets path), OK disabled.
- i08-1: cancel after improvise leaves artifacts tapped (Forge CostAdjustment addTappedForConvoke only for creatures).
- i01-1: lines without quantity dropped silently when list has quantities; "x1 Name"; i01-2: Scryfall never retried after offline import.
## Minors (selection)
- Import: "Commander—X" no spaces; "(Commander)" before set; LRM/RLM; "Creatures (2):".
- Texts: sacrifice/tap prompt types English (another creature, white creature, Octopus, Gate, artifact/enchantment/token); Conspire, Bargain, Gift, Entwine non-mana, Harmonize, Mutate, Saddle, Crewing, Unmanifest/Uncloak, champion "campo di battaglia tuo", "Tu chooses a source", "Tu names a card", "Tu looks at", "amount of life to pay", "Choose " prefix, Thought Hemorrhage nonland, Cavern "As X enters, choose a creature type", Twincast pay "Copy", "Tap X.", vanishing, initiative/Undercity, Cat Soldier token, "Il Zurgo", Raging River piles, Brilliant Ultimatum, Beast Hunt short paragraph (paraIt threshold), Neverending Torment subject, Share the Spoils, "1 volte".
- UI: stack preselected item not highlighted; "--PERMANENTS:--" headers tappable; name-a-card duplicates; Sylvan order sheet wording; player bar 2 rows at 360px; draw game-over subtitle empty; pawprint costs not shown; Prototype label generic; unpayable conspire/casualty offered; Plunge reveal shown twice.
