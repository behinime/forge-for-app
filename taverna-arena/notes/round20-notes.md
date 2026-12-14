# Round 20 (v2.7, agents t01-t10) — notes

Result: no blockers, ~45 full games clean, 2 majors (both fixed in v2.8):
- Foretold (face-down) card in exile made the bridge re-send state ~25/s forever (v2.7 actZ scan called getAllPossibleAbilities on face-down cards, which fired update events -> markDirty -> pushState loop). Fix: markDirty ignored while pushState builds the snapshot; face-down cards skipped.
- Remove-counter costs (Gnarlbark Elm): card not marked gold, English prompt. Fix: extraMarks handles HumanCostDecision.InputSelectCardToRemoveCounter; Italian prompt rule.

## Also fixed in v2.8
- Convoke: target highlight no longer shown during convoke selection (only the convoke map).
- Archidekt: "Compagno" category flags the companion; a non-companion in a Companion category goes to the deck with a toast; only one companion kept.
- Stack targets in graveyard/exile/hand are named (nameById covers all zones).
- Texts: Ghostly Flicker "Put onto the battlefield under your control", Ghostway "Return exiled creatures", Embalm/Eternalize after "Name - ", "pedine Pedina", "Già scelto:" with nothing chosen, reveal cost type (Drago), Bone Shards "sacrifica una creatura", "Select a card in a graveyard", "Would you like to put the land … tapped?", "per tu", "X must block Y if able", "Move N P1P1 counter from X to Y", duplicate "STAPpa all valid cards", Suspend N—cost reminder, "Scegli un tipo di carta" + card-type options (CTYPE), Surgical Extraction "other than a basic land card", block prompt token name.

## Still open (minor)
- Dromoka fight targets not in the gold header (no "(Targeting:" for fight); multi-target follow-up prompts with empty body (Decimate); Rancor trigger glued paragraph; Wretched Confluence English tail (+ Forge life-loss bug); Primitive Justice two identical announce questions; "to distribute damage to" singular prompt; attack-tax prompt stray "Name (id) -" line; trigger-order paraDup per sheet; Feral Contest ok now; Timely Interference repeated paragraph; Najeela "Guerriero Gettone" token name on field; Gix's Command / Druid of Purification / Unmask / Harsh Scrutiny / Kairi texts; Hold for Ransom granted ability; Chromatic Armor; Eerie Interlude delay missing; In Thrall to the Pit; Collect evidence prompt + silent abort; Treasure-only alt cost label; March of Otherworldly Light impossible number; Surgical Extraction sheet "di IA's" title and max; clash reveal English names; Heartfire confirm doubled name; Moxite label (offline only); explore reminder in English-only text.
