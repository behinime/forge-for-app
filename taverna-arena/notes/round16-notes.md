# Round 16 (v2.3) notes and v2.4 fixes

Agents p01-p10 on v2.3, entropic pools (seeds 1601-1610). No blockers, no stalls, about 40 full games clean, no page errors.

## Fixed in v2.4 (code 24)
- REGRESSION (p06): dropDupEn dropped text on cards with no Italian oracle (Kavaron Turbodrone, Xu-Ifit, Secluded Starforge, Steelswarm Operator...). Now skipped when orac === oracEn, and a part is kept when paraIt returns the English paragraph itself.
- REGRESSION (p06): "Return X to its owner's hand" rules left X in English (Jace -2, Karoo lands, Snap, Hoodwink). New retIt(): translates only "target ..." / "a land you control" forms, otherwise leaves the English for the paraIt fallback.
- REGRESSION (p06): Cycling full reminder rule now accepts "Ciclo" and "Pesca una carta"; Clash rule only when the whole text is that sentence.
- MAJOR (p10): stack row targets were cut off by the ellipsis. Targets are now shown right after the card name (gold "→ ..."); stack zoom uses stackTxt (Italian + targets).
- MAJOR (p04): stack rows add missing target names in every branch (Roil Spout); token names mapped (Traccia Gettone -> Indizio); empty "→" removed.
- p10: counter badges capped at 2 + "+N altri" on field cards; P/T above badges; badges and P/T of tapped cards drawn upright on the wrapper.
- Ring: "L'Anello tenta Tu." fixed (case), duplicate tempt sentence dropped, "L'anello" name on command card -> "L'Anello".
- Doubled descriptions: dedupSent() drops a block of 2+ sentences repeated right after itself (281 audit rows shorter, e.g. Fight for the Throne, Tandem Takedown, Hostile Takeover); single repeated sentences (Bounty of Might) kept.
- Import (p01): MTGO .dek and Cockatrice .cod XML; MTGGoldfish "<prerelease>", "[SET]", "(F)" marks; Scryfall prints for names with double quotes.
- Abandon at the Companion question: no false engine-error toast (uncaught handler ignores muted/old games).
- Text rules: "(puoi fai", "un other target creature", "Cerchi cimitero and esilio tuo?", "[Fonte del danno: ...]" dump, "Revealed cards in", vote dump, "Scegli carte a <zona> tuo/dell'IA", Phyrexian note duplicate, lowercase "tap an untapped creature you control", Karai " * " bullets, basic land type choice (Jinx), "Rogue. Other da TAPpare", Bone Dragon "Exile seven Card. Other cards" + must-choose-all note, "Scegli an Isola", "Select a nonland card", Elementare->Elementale, Arachnus search confirm, "Tu prevents all combat damage", dangling "Tu puts N +1/+1 counters on."

## Still open (minor)
- Gix's Command English "greatest power" duplicate; Fight for the Throne resolved sentences + oracle paragraph; Kindred Dominance Forge text; Sauron's Ransom TwoPiles text; Fiery Gambit / Sink into Takenuma / Heed the Mists stack texts (prefer oracle); Lazav copy text.
- Emblem trigger texts in English in prompts (Venser); initiative reminder; Undercity stack source; suspend triggers English; Ballad of the Black Flag "I, II, II" data typo; Teamwork CARDNAME; Plot reminder; Court of Vantress, Search for Azcanta transform confirm; Time and Tide; Molten Duplication.
- Lashknife called "costo addizionale"; kicker pay prompt doesn't name chosen kickers; Ruthless Technomancer literal X; Muse Vortex "istantaneo"; At the Door "Crei".
- Murmurs from Beyond "dal suo grimorio" (Forge passes chooser as owner); Oltec modal bullets; Name-a-card list includes A- / Un-cards.
- Bone Dragon: choosing fewer than 7 still cancels (Forge min=0); now the title says so.
- Engine: {S} accepts non-snow mana; X list ignores available mana; Monarch effect copy noise in AI logs.
