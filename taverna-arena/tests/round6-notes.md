# Round 6 (v1.1). No blockers, no crashes; 12 full games completed (f07), AI turns <10 s.
## Major
- f01-1: Aggiungi/Sostituisci can put a 2nd copy of commander/companion in the 99 (pickReplacement `same` skips cmdr/comp rows); import accepts card as both commander and companion.
- f02-1: spree ModeCost missing: options are SpellAbilityView; look up AbilitySub via host card.
- f04-1: ward-sacrifice (Vein Ripper) no "Non pagare"; prompt lacks "(o:"; typos "creature da scarificare".
- f05-1: dig "rest on bottom in any order" text says top and order is inverted (Impulse, Duskwatch, Anticipate).
- f06-1: target prompts half-English (rule 122 strips trailing s; "or planeswalker" rule runs first; another/up to/non-X/with mana value).
- f06-2: tutor stack texts half-English, AI Vampiric second person; "da grimorio and cimitero".
- f06-3: "Distruggi/Esilia X ... bersaglio" garbled when qualifier (236/1407).
- f06-4: old-style modal cards (Austere/Cryptic Command, Charms) English modes: split Italian "; oppure".
- f08-1: Birthing Pod: "Paga" line not first (only last line moved).
- f09-1: Mindslaver: controlled AI turn stalls (bridge ignores PlayerControllerHuman for AI player).
- f10-1 (e10-2 not fixed): zoom "Sulla pila" after rules text: render first in openZoom.
- f10-2: reveal body max-height:30% no effect; option list shrinks to 10px at 560px (use vh).
## Minor
- f01: Cid anyN copies dropped; "Commander: 1 X" one line; "Compagno" header; type headers in plain list; <5 rows refused; misspelled commander not named.
- f02: modeSeq reset between spree picks; English names in pay prompts, Warped/Impending/Web-Slinging; Casualty/Offspring/Squad/Replicate/Harmonize/Multikicker texts; ALT_IT missing WebSlinging, Mayhem, Sneak, Freerunning, Prototype label; Bargain/Gift, Fish="Pescare"; Fury/Solitude; jump-start Nessuno silent.
- f03: "Scegli quale bloccante attaccare con"; Odric "le tue creature"; trample msg "il giocatore" for PW; same-name rows; Cunning Giant English.
- f04: Ward {N} garbled by R5 generic rule (regression); trigger-order sheet lacks source name; "triggered ability you control"; Counterspell target "una carta"->"una magia"; "puoi esilia".
- f05: ta_running turn 0; MayPlayIgnoreType not green; Lim-Dul's Vault min=max asked twice; Cloaked Ward text.
- f06: Add {G}{G} without period; planeswalker/Unearth/Dismember/Fire Covenant/Sylvan Library texts; Cycling label; "Cimitero tuo" order.
- f08: Cavern "Spend this mana only"; lands glow when can't pay (snow etc.); emerge "X - X -" dedupe; Food Chain text; commander-zone question English name.
- f09: Grim Lavamancer optional cost min 0 cancels silently + English title; Cultivate SelectPrompt English; X input range no feedback (max 999); Fiery Gambit/Wishclaw "Tu gains control"/Mindslaver/Clue texts; Tooth and Nail entwine text.
- f10: toast covers sheet title (e10-6); CSS order stack max-height 560 vs 650; Mazzi small targets.
