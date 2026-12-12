# Round 13 (v1.9) notes - 2026-12-12

10 agents (m01-m10). No blockers, no stalls, no Java exceptions; about 30 full games clean.
Simone then asked to suspend testing after the last update (v2.0).

## Fixed in v2.0 (code 20)
- Split halves: right half took the left half's name (Hustle//Bustle, Cease//Desist, 8 cards). halfOf asks CardDb for the side.
- Glue split ".)X" and '."X' restored (Shriekmaw, Act of Aggression, Urza's Rage... ~134 cards). Also in WebGuiGame.unglue.
- Snakeform: multi-line join accepts lines of 10+ chars ("Draw a card.").
- Copy target swap: a refused swap restores targets in their original order and refreshes OK.
- Banding: tapping an attacker while banding is possible asks "Ritira dall'attacco / Scegli o forma una banda"; illegal band join now explains why.
- Command zone: identical emblems grouped (xN), zone capped at 40% width, name/life never squeezed. Empty toast hidden.
- Emblems: Italian text from the planeswalker's oracle; "Emblem - Liliana Of The..." case-insensitive name.
- Sagas: zoom uses the oracle when Forge lost chapter lines; "Sacrifice after N." in Italian; trailing "//" removed.
- Text rules: dungeon choice + 3 AFR dungeons and rooms, [Room:]/[Giocatore:] dumps, refused-target messages, Crew, Equip, Partner with, token copy, Waylay cleanup, Unlock, two/three times, "Scegli one", Bog Down discards, "to deal the damage to", Price of Loyalty, Treasure/i, trailing " -", "Deals N damage to each creature", valore di mana in oracle fallback.
- Import: *f-etch*, "1 - Name" lines, CSV exports (Count,Name,Edition).

## Still open (minor)
- Room (door) zoom/prompts per door; Liliana of the Dark Realms ability sheet English.
- ChooseCard texts (Divine Reckoning, Juxtapose), Scent of Nightshade, Ghouls' Night Out title owner, Single Combat instruction line.
- Underfoot Underdogs short stack text; Berserk restriction line; Fire/Ice in Aggiungi offline; colour identity after commander change.
- Auto button silent when mana is insufficient (toast idea).
- 30-card hands at 360px are tight.
