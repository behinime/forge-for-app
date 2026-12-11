# Round 10 (v1.5) notes
No blockers, no stalls, no Java exceptions. 13+ full pool games (j07), lifecycle and leave-during-choice regression pass. All v1.5 checks pass except listed.
## Majors
- j04-1: Twincast/Grapeshot copy of a PLAYER-targeted spell: OK disabled, tapping another player gives the copy 2 targets (InputSelectTargets constructor copies only target cards).
- j04-2: preselected creature target: tapping another creature adds a 2nd target instead of replacing (max 1).
- j06-1: entwine/old modal cards: buildOracleMapping pairs "• mode" lines with "Intrecciare" line (31 cards: Wail, Tooth and Nail...), stack shows "Intrecciare {B}".
- j06-2: hybrid guildmages: Italian has extra reminder line -> labels shifted (Orzhov/Azorius/Boros/Golgari Guildmage).
- j06-3: v1.5 reverse-substring rule truncates two-line descriptions (Brimstone Volley, Cabal Ritual...).
- j08-3: Bullseye GenericChoice: both options same Italian paragraph (paraIt).
- j08-1: "da tapapre" typo bypasses v1.5 tap-cost rule (Gate, token, creature).
- j10-2: floating mana buttons hidden off the scrolled chip row at 360px; scroll resets on render.
- j10-3: while a player is a target, taps on bar zone chips open zone sheets instead of targeting.
## Minors
- Import: "1×", "Name x1", "+2 Mace", MTGA "About/Name", Sideboard companion, "(Set Name)", "A + B" commanders.
- Texts: champion "di tu's" variant, creature AlternateAdditionalCost "(Additional cost: ...)", protection colours, Hideaway, Encore, Unearth, "Commander Effect", pile results English names, A- names in name-a-card, Bone Shards "sacrifica a creature", Buyback sacrifice, "for Harmonize", Plot reminder, Switcheroo, Solar Tide "all creatures", votes Time/Money, Liliana "IA and Tu discard", Toils, mills, "Tu takes an extra turn", "gets N Poison counters", "Transformed cards in", "Scegli carte a mano tuo", NICKNAME, keyword+trigger glued, Class "Level N", Copy pay prompt needs m flag, Aether Spike doubled stack, Splice "mills", "carte land", duplicate empty headers, "{1}2", Heroism Non pagare, life total becomes, "amount of mana to pay", X counters, Jitte charge.
- UI: chips shrink/wrap (flex-shrink), phase strip cut at 360px from T10, commander tax not shown.
