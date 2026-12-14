# Round 21 (v2.8, agents u01-u10) — notes

Result: no blockers, ~25 full games clean, idle state check 0 everywhere (v2.8 fix holds). 1 major (fixed in v2.9):
- Import: two partners (or commander + Background) + companion in a sideboard/tail block (3 cards) -> no commander, cards dropped. parseList now takes 3 q=1 candidates; unpicked companion becomes comp; sideboard cards are kept in the deck when no commander is found.

## Also fixed in v2.9
- CSV companion board/category -> companion. Remove-counter cost: target no longer "hi", cost card stays gold after the first tap. Counter-type choice options in Italian.
- Texts: Ghostway no duplicate return; "Return the exiled card to the battlefield" (Skyskipper Duo, Guardian of Ghirapur); Role Reversal (no final period); must-block rule only for real subjects ("La creatura scelta…"), no "this turn" doubling; Move counter only for known kinds (no "eachnoton"); Armored Skyhunter attach prompt; "Guardi la tua mano"; "(puoi far tornare…)" infinitives; "Scegli una creatura" (Tragic Arrogance); Grave Endeavor sheet title; rebound delayed trigger; "Quando lanci questa magia"; Gift a card; Behold; Runehorn Hellkite discard/draw; Increasing Ambition tail; "Quando X entra, guadagni N punti vita"; Thrull tokens (Forge it-IT "Fluttuare").

## Still open (minor)
- Haakon glows green in the command zone but can't be cast (Forge isActionable ignores CantBeCast).
- Refused block tap gives no reason; blockable gender in toasts; mode labels starting with "•"; Depth Defiler/Szat's Will tails; Mystic Snake inline arrow; Scent of Brine {ScentOfBrineX}; Dispelling Exhale {X}; Phalanx Formation/Diplomatic Escort English tails; Reanimate/Peerless Recycling "dal cimitero" rule order; Beast creature type in target prompts; Collective Brutality/Grave Endeavor resolved "0"/duplicate life sentences; Scapeshift pay text; Skull Raid condition; Mind Spiral gift text; Darigaaz name spacing (data); Walking Ballista confirm; Harnessed Lightning stack target; Marath X confirm; Oath of Eorl / Brago TgtPrompt tails; Conjurer's Closet confirm text; Voyager Staff plural return; Siege trigger English; convoke disabled Annulla (Forge).
