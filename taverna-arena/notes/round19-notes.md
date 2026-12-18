# Round 19 (v2.6, agents s01-s10) — notes

Result: no blockers, no major bugs, no stalls; ~25 full games clean. The T0 "new game after closing a page" hang
was not reproduced in ~90 cycles (s01, s02): likely a DevServer shared-poll artefact (closed page's poll swallows a message). Closed.

## Fixed in v2.7
- Gold stack header for modal / sub-ability targets: stackTN parses "(Targeting: Name (id))" and "(Targeting: IA|Tu)" (Kolaghan's/Dromoka's Command, Active Volcano, Gearbane Orangutan).
- Targets with commas ("Thalia, Protettrice di Thraben") no longer listed twice: tailIsTargets() matches whole names; addT case-insensitive (carta coperta, pedina Ninja).
- Target prompts: Italian basic land nouns (Select target Isola); "to fight/block/attack" tails; " other than a basic land", " that share a card type".
- Clash pay prompts: doubled "Name (id) - Name - " collapsed; "Se vinci" completion and stray "Name - " strip also on prompts (clashFix).
- Ring lvl3 rule keeps the blocker's name for non-Ring cards (Basalt Golem). "Do you want to …?" only translated when the rest is Italian (infinitive fix crea→creare).
- Pay notes: no "Annulla" note when b2 is "Non pagare" (attack tax, Koya).
- Banding: 0-damage blocker no longer opens an empty damage sheet (assignCombatDamage damage<=0).
- order() identical-label shortcut only for remMin==remMax==0 (Leyline x N "any number" sheet).
- Graveyard/exile cards castable by static alternative cost marked green (Scourge of Nel Toth) via getAllPossibleAbilities.
- Archidekt [Companion{noDeck}] kept as companion.
- Names: Autorità Infinita, Crepuscolo (Dusk) in cardnames-it-IT (RES_VERSION 9).
- Texts: flicker "Tu puts from their all onto the battlefield", exchanges controller, Reveal a Dragon card, Harnessed Lightning tail, Map token explore + reminder, "Activate only as a sorcery", Echo upkeep, "e te", Embalm/Eternalize stack keywords, Manifest dread, Manifested, Scavenge "puts zero", investigate, "Crei X … Pedina Y tokens", suspend message Italian name, "puoi esilia", "(Scavare)"→"(Esumare)", "una card", "Scegli X bersagli:" collapse, esc2 "creature(s)", Ashaya "can be your commander" stack row, tapped cards cap counter badges at 2 types, A- Alchemy names hidden in name-a-card list (shown when searching "a-"), token zoom name (Pedina Indizio).
- paraIt drops reminder-only "( … )" paragraphs when paragraph counts differ (Synthesis Pod, Saga chapters).

## Still open (minor)
- Second fight prompt of Dromoka's Command dumps the full oracle; Hungry Flames second prompt body.
- Optional "up to one" target without TgtPrompt (Excava) reads as required; bridge could send min/max.
- Companion failing its condition dropped silently (no toast).
- Fight for the Throne delayed trigger shows the whole spell; Occult Epiphany pay tail; Thespian's Stage copy; Raffi nickname "Commander"; Glyph of Doom mixed; Sleep of the Dead "Tap X." prefix; Folk Medicine stack cut short; Fates' Reversal "Esplora" for venture; Council's Judgment vote prompt.
- Auto pay picks lands with Forge AI logic (sometimes leaves later spells unpayable).
- Known classes: no-Italian-oracle cards stay English/mixed; counter names (mining); Duel Commander lock text English.
