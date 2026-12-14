# Round 18 (v2.5) notes and v2.6 fixes

Agents r01-r10 on v2.5, seeds 1801-1810. No blockers, no stalls, ~30 full games clean.

## Fixed in v2.6 (code 26)
- REGRESSION: "up to N" prompts read "Scegli il bersaglio: fino a …": the collapse rule ran before the rule that builds it (R5_PRE is unshifted) and its regex didn't match "bersaglio". Now applied at the end of cleanText.
- Pre-existing major: "Select target X you don't control" lost its noun (generic " you don't control" rule ran before TGT lookup): moved to R5_POST (Cyclonic Rift, Blustersquall, Titanic Brawl).
- REGRESSION: Cyclonic Rift overload "Return ogni permanente…": retIt back-conversion only for "target …".
- Active Volcano: retIt accepts Italian basic land names (card-name swap ran first).
- Clash: pay prompts translated ("X - Clash with an opponent." also before "(X=N)"); stack completion keeps "Altrimenti…" and "(X=N)", stray "Name - " removed.
- Multikicker sheet title produced directly in Italian.
- Stack header: gold list only when the tail is really a target list (Dromoka's Command); targets parsed from "(Targeting: …)" ids when Forge sends none (modal spells); nested "[[], [X]]" targeting lists; "Pedina X" vs "X" not re-appended.
- Tokens: Map -> Mappa, Egg -> Uovo, no extra "pedina" badge for "… Token"; Ring name capitalised on the stack; "pedina Pedina" collapsed.
- Badges: "+N altri" only when 4+ counter types (N >= 2).
- Trample/ordered damage warning names the first blocker lacking lethal.
- Texts: Kylox "altre creature da sacrificare", Snap untap prompt, "Pagare {E}{E}?", Discover, explores, zone grammar "dal tuo cimitero"/"nel campo di battaglia dell'IA", "Carte scelte", initiative reminder, Ring level-3 delayed trigger, optional untap question, suspend triggers, "Do you want to … with haste?", "(Original)".

## Still open
- MAJOR, intermittent (r01, DevServer): starting a new game after closing a page without leaving can hang at T0 or raise IndexOutOfBounds in Match.prepareAllZones. Not seen on device; needs ArenaMatch.start to end the previous match synchronously.
- Coin-flip self target still in pay prompt (Stitch in Time, Molten Birth); redirect of divided damage leaves stale stack text; Bounty of Might "It prende"; Fire // Ice artist name in prompt; Ghired populate English tail; Thoughtweft "STAPpa all valid cards"; cascade confirm shows source card; Sevinne's Reclamation, Ancient Excavation, Rofellos's Gift, Petra Sphinx, Primitive Justice English; Breach the Multiverse title; Volrath copy texts; Folio of Fancies; Atla Palani egg "with defender"; Teamwork/Collect evidence labels; Duel Commander partner lock text English; Kediss zoom English line; Plot reminder; counter names (omen, divinity, velocity); Alpine Moon "nonbasic land"; attack-tax prompt repeats name; Archidekt "[RAMP]" category read as set; TappedOut CSV Commander/Printing columns; CSV companion board; "+2 Mace" bare line.
