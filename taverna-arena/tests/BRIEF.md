# Taverna Arena bug hunt: brief for test agents

Taverna Arena is an Android app (WebView UI + the Forge MTG engine in Java) for playing
Duel Commander 1v1 against Forge's AI. The person plays on a phone; the UI was written by us,
the rules engine is Forge (Card-Forge/forge, GPL-3). Players report that "many cards don't work":
so far every case was our UI/bridge, not Forge's rules (e.g. cards in the graveyard could not be
clicked, London mulligan cards were not selectable, improvise artifacts were not selectable).
Your job: find more of these bugs in your assigned area, with reproducible scenarios.

## Code (read-only for you: do NOT edit anything outside your own folder)
- Web UI: /home/user/arena/web/ (index.html, app.js, app.css). Game rendering: renderGame,
  renderField, renderBar, zoneSheet, renderAsk (question sheets), bindCard (taps), handle(m).
- Java bridge: /home/user/arena/engine/src/it/simone/forgearena/WebGuiGame.java (Forge
  AbstractGuiGame -> JSON snapshots {t:'state'} + blocking questions {t:'ask'}; actions
  {a: card|player|stack|ok|cancel|mana|undo|concede|alpha|stops|answer}), ArenaMatch.java,
  SimRunner.java (deck parsing), CardInfo.java.
- Forge source: /home/user/card-forge/forge (forge-gui/src/main/java/forge/gamemodes/match/input/
  holds the Input* prompts the human player gets; forge-gui/res/cardsfolder has card scripts).
- Card names in decks are English. The UI shows Italian names.

## Your own test server (one per agent, own port)
```
cd /home/user/arena
CP=$(cat /tmp/claude-0/cpfull.txt)
nohup java -Xmx900m -cp "build/cls:engine/tcls:$CP" it.simone.forgearena.DevServer \
  /home/user/arena/resmin/ /home/user/arena/web <PORT> > agents/<you>/dev.log 2>&1 &
# ready when the log says "DevServer on <PORT>" (about 10-20 s). Kill only YOUR server
# at the end: pkill -f "DevServer .* <PORT>"
```
HTTP API (POST /api/call, JSON body): {fn:'start', my:<deckText>, ai:<deckText>, profile:'Default'},
{fn:'action', json:'<action json>'}, {fn:'cardInfo', names:'["Sol Ring"]'},
{fn:'state', text:'<Forge GameState text>'} (test only: rewrites the board of the running game).
GET /api/poll long-polls the messages the page would receive. Normally drive it through the page.

Deck text format (Forge): "[metadata]\nName=X\n[Commander]\n1 Muxus, Goblin Grandee\n[Main]\n1 Sol Ring\n60 Mountain\n".
The page normally builds this from decks saved in localStorage 'ta_decks_v1'
(array of {id,name,cards:[{n,q,cmdr}]}) and settings 'ta_settings_v1' {mine,ai,level}. You can
seed localStorage with your own decks before loading the page (page.addInitScript) and press #btnPlay.

## Driving the page with Playwright (preinstalled; require('playwright'))
```
const b = await chromium.launch({proxy: {server: process.env.HTTPS_PROXY, bypass: '127.0.0.1,localhost'}});
const p = await b.newPage({viewport: {width: 412, height: 892}});
await p.goto('http://127.0.0.1:<PORT>/');
```
Key elements: #btnPlay (start), #pmsg (prompt text), #b1 / #b2 (main / secondary button),
#hand .cd, #myField .cd, #oppField .cd (cards; classes: act = green playable, sel = gold
selectable, hi = chosen, tapped cards wrapped in .tapw), #myBar / #oppBar (player bars; graveyard
button [data-z=graveyard], exile [data-z=exile], classes zsel/zact when they hold choices),
#stack .sitem, #sheet.on with #sheetBody (question sheets: options .opt / .cwrap, buttons #aok,
#anone, #akeep), #zoom (card zoom on long press), .over (game over). Images from cards.scryfall.io
are blocked in this cloud: placeholders are normal, ignore those network errors.
Collect page errors with p.on('pageerror') and console errors; check agents/<you>/dev.log for Java
exceptions (ignore MissingResourceException about missing translations).

Note: commanders in the state text need "|IsCommander" (e.g. humancommand=Krenko, Tin Street Kingpin|IsCommander).

This is ROUND 12 (app v1.8: v1.7 plus fixes from the first three round-12 reports). Also new in v1.8 (REGRESSION if broken): an oracle line quoted inside another ability (Esika's granted "{T}: Aggiungi…") no longer turns the text into mixed English/Italian; no English reminder text or duplicated draw after Italian (Crash Through); an English sentence repeated after its Italian paragraph is dropped (Noxious Assault); mostly-Italian stack texts are no longer replaced by a single paragraph; glued-paragraph split only at real sentence/keyword boundaries; import "Commander: A x1 + B x1", "Name x1 (SET) 123", set names with dashes/quotes/all caps; offline replacements keep colour identity; Death Cloud, Cabal Therapy, multikicker "Quante volte vuoi pagare", Planar Genesis, Rite of Renewal, "Return exiled permanent" texts. Base version notes: Your folder is agents/lNN (NN = your number), your server port is 88NN (8810 for l10). Stop only your own processes, by PID or by your own port (never a broad pkill: other agents run the same scripts).
New in v1.7 (report as REGRESSION if broken): a copy whose original had the maximum number of targets (Frost Breath + Twincast) swaps out the earliest target when you tap a new one, never adds a third; two-paragraph spells (Brimstone Volley, Arrow Storm, Kamahl's Sledge) show both Italian paragraphs in target prompts and the base effect plus the ability-word line in pay/stack texts; bargain (Torch the Tower) pay/stack text keeps the damage part; Italian oracles with glued paragraphs (Thraximundar, Blighted Cataract) show separate paragraphs in zoom and the right text per ability; abandoning then starting a new game at once never shows a false "Hai perso"; Monarch / Initiative / City's Blessing shown as chips in the player bar; floating mana buttons target their player while that player is a target (they still pay during a payment), bar scroll kept also with commanders in the command zone and reset to the mana buttons during a payment; library searches no longer show the same cards twice; name-a-card search shows the exact name first; import: one-word set names "(Kaldheim)" and "(Magic 2010) 146", "Commander: 1 A + 1 B" and with (SET) numbers, "Name x 1", "Commander: X x1", colour identity of decks imported offline, duplicated decks numbered "(copia 2)"; texts: cumulative upkeep, empty "X -" prompts, doubled names, "* " mode bullets, 1 punto vita, Transform, bargain/kicker/buyback costs, " and " in target lists, "from the graveyard", Explosive Singularity, trigger dumps "[Carta: …]", Balor, Enlist, Saddling, Crew stack, Ninjutsu, Gilgamesh, Renown, Spark Double, "Goblin Shaman Token" in texts, Betrayer's Bargain, Tap or untap, Investigate, Pentagram, Tablet of the Guilds colours, "Tu chooses a creature type", Jilt, "Transformed cards in", divided-damage sheet title, "puoi esiliare", "1 danno", Grave Upheaval, Mizzium Mortars, Cannibalize, Blaster Mage, Misdirection prompts, more creature types (Hero, Orb, Alien, Android, Army).
Known and NOT fixed yet (don't re-report): mode choice while casting has no cancel; storm copies don't say "(copia N di M)"; Shining Shoal alt-cost label lacks "mana value X"; preselected stack target not highlighted; pawprint costs not shown on modes; Prototype label generic; unpayable Conspire/Casualty still offered; Raging River pile texts; English texts on cards that have no Italian oracle at all (report only if a prompt is unreadable or wrong). Also from round 10, not fixed yet: Sideboard companion import, champion "di tu's" variant, protection colours, Hideaway/Encore/Unearth texts, pile result names in English, commander tax not shown, phase strip cut at 360px late in the game. Also from round 11, not fixed yet: copies of divided-damage spells start without targets; second partner not castable has no explanation; Jace 0 prompt has no destination; Lobotomy/Intimidation Tactics stack texts; granted abilities (Rime Transfusion) English; Grizzly Fate in a loaded state (unconfirmed).
ENTROPIC POOLS for round 12 contain ONLY cards not tested in rounds 8-11 (seen list agents/entropy/seen_upto11.txt).
Previous round (11, v1.6): New in v1.6 (report as REGRESSION if broken): copy spells (Twincast, Grapeshot copies) of a spell that targets a PLAYER start with that player chosen and OK enabled; with one target allowed and one preselected, tapping another creature or player REPLACES the target (no second target); entwine / old one-paragraph modal cards (Tooth and Nail, Wail of the Nim…) show their Italian modes on stack and pay prompts, never "Intrecciare {B}"; hybrid guildmages (Orzhov/Azorius/Boros/Golgari Guildmage) show the right Italian text for each ability; two-line spell descriptions (Brimstone Volley, Cabal Ritual) are no longer cut to one line; options that would show the same Italian paragraph (Bullseye) show their own texts; "da tapapre" tap prompts ("Seleziona un Cancello / una creatura bianca da TAPpare"); "Copia X." in multi-line pay prompts; player bar: floating mana buttons come first in the chip row, the row keeps its scroll position, chips never shrink; while a player is a target, tapping that player's chip row targets the player (zone sheet only when the zone holds choices); import: "1× Name", "Name x1", MTGA "About / Name X" block skipped, set written by full name "(Commander Legends)" dropped, "Commander: A + B" makes two commanders.
Previous round (10, v1.5): New in v1.5 (report as REGRESSION if broken): a modal card with no Italian text (Vraska's Final Mercy) shows its OWN modes, never another card's; Forge's Italian line matching no longer picks a sibling ability (Ugin's Binding "when you do, return each…"); Orzhov Pontiff-style trigger charms show Italian modes; Lightning Axe-style AlternateAdditionalCost choices show their cost ("· Costo: {R}, scarta una carta" / "{5}{R}"); leaving a game while it waits on an optional "up to N targets" choice no longer shows "La partita si è bloccata" in the next game; storm/copy spells that target creatures or players (Grapeshot, Twincast) start with the original target chosen (OK keeps it); cancelling a spell after improvise untaps the artifacts; import: lines without quantity inside a list with quantities count as 1 copy, "x1 Name", "Commander—X", "(Commander)" before the set code, LRM/RLM marks, "Creatures (2):"; decks imported offline retry Scryfall images/colours later; texts: sacrifice/tap prompts ("un'altra creatura", "una creatura bianca", "un artefatto, un incantesimo o una pedina"), Bargain, Gift, Conspire, "As an additional cost…", web-slinging return prompt, entwine "Sacrifica tre terre", "Quanti punti vita vuoi pagare?", Harmonize, Mutate, Saddle, Crewing, Unmanifest/Uncloak, champion "dal tuo campo di battaglia", "Scegli una fonte", "Nomini una carta", "Guardi la mano dell'IA", "Choose Quanta…", "nonland", "As X enters, choose a creature type/colour", "Copia X." in pay prompts, "TAPpa X.", two-word tokens ("Pedina Soldato Felino"); name-a-card list without duplicate names; "--PERMANENTS:--" rows shown as section titles; draw game-over subtitle; player bar chips never wrap to a second row.
Previous round (9, v1.4): New in v1.4 (report as REGRESSION if broken): import: "Commander (1)" then a name without quantity followed by type headers "Creatures (3)"/"Lands (94)" (the headers end the commander section); "Commander: X" followed by a list without quantities (no "1 1 X"); "## Commander" markdown headers, "Commander (1):", "Commander — X", "1. 1x X", "X (Commander)" tag, U+2060/U+00AD; "L'altra copia di X è stata tolta" toast. Texts: English stack/pay/ability texts now fall back to the matching paragraph of the card's Italian oracle (Ephemerate, Get Lost, Sylvan Library…); generic token creation ("crea due pedine Mappa", "quattro pedine Serpente 1/1"); "Distruggi" (not "Distrugge"); "Scegli fino a N creature da sacrificare" when optional; creature-type choice shows Italian types (search box "Cerca tipo…"), basic land types in Italian; Necravolver-style names no longer doubled ("Necravolveroo"); Plunge into Darkness / Second Sight modes in Italian (entwine line not a mode); Pay N life:, Tap an untapped X you control:, Casualty ("Danno collaterale"), Offspring ("Prole"), Squad/Replicate amount, Web-slinging cost, "with mana value N or less", "costo di mana convertito"→"valore di mana", Boros Charm "giocatore o planeswalker bersaglio", Radiation trigger, "enters with N defense counters", "As X enters, choose a player", "Scegli chi attaccare con X", "IA assigns:"; "Remembered:" debug lines removed from card text. Storm/copy retarget (Flusterstorm): the copy's target is preselected to the original target (OK keeps it), and counterspells preselect the topmost opponent item. Layout: player counters compact (⚡ energy, ✧ experience, ☢ rad, 🎟 ticket); hand cards drawn above the prompt panel; lore badge "cap.".
ENTROPIC CARD POOLS (required): besides staples, every agent must test cards drawn from many editions. Your folder has pool/deck0-2.dck (100-card Commander decks, many different first-printing sets each, chosen greedily to maximise the variety of sets, types, keywords, ability kinds and triggers) and pool/singles.txt (300 varied single cards). Each round's pools contain ONLY cards not tested in earlier rounds (about 3000 new singles across the 10 agents). Generator: /home/user/arena/agents/entropy/gen.py (SEEN=file python3 gen.py SEED N OUTDIR). Spend about a third of your time on these: start games with these decks (as yours and/or the AI's), and put cards from singles.txt that fit your area into scripted states and actually cast/activate them. Report which of these cards misbehave (can't be played, sheet with no answer, wrong prompt, English/garbled text, stall). Unknown/unsupported cards in Forge are not our bugs; mention them only as a count.
Previous round (8, v1.3): New in v1.3 (report as REGRESSION if broken): Mindslaver turns now stop in the AI's main phases (you can play its lands/creatures; prompt prefix "[Controlli l'IA]"); Cryptic Command and other old one-paragraph modal cards show their own Italian modes and zoom text; "cards go to the bottom" order text only for rest-to-bottom digs (not Munda, Nissa's Revelation, Demonic Consultation); your own "counter unless" spells (Spell Pierce, Daze, Mana Leak) show Annulla, not "Non pagare"; English card names in alt-cost pay prompts translated; import: "Commander: X" without quantity, bullets "- 1 X"/"• X", numbered "1. X", Deckstats "[SET#n] X", zero-width spaces; inline header applies to its line only; toasts capped at 30vh and compact (3 lines) whenever a sheet is open; "Forge non conosce" lists 5 names + "e altre N"; target grammar ("bersaglio" after the noun, gender of mixed lists, "nonbasic"); many texts (Food Chain, Ashnod's Altar, Grim Monolith, Cabal Coffers, Cloaked, Gush/Daze, Prismatic Ending, Bloodchief's Thirst, Dismember/Tragic Slip, Ephemerate, Deadly Dispute, Izzet Charm, Fire Covenant, Sylvan Library, Pongify, Generous Gift).
Previous round (7, v1.2): New in v1.2 (report as REGRESSION if broken): spree "+ cost —" on every mode; Mindslaver: you get the AI's prompts and hand during its controlled turn; ward "sacrifice" shows "Non pagare"; Impulse/Duskwatch/Anticipate order sheet says the cards go to the BOTTOM (first tapped ends deepest); target prompts translated ("una creatura non nera", "un permanente controllato da un avversario", "fino a 2 bersagli: ..."); tutor stack texts in Italian; old modal cards (Austere/Cryptic Command, Charms) show Italian modes; stack zoom shows "Sulla pila" first; revealed-card sheets keep room for the options on short screens; toasts shrink while a sheet is open; Paga line first in Phyrexian prompts; deck edits refuse a 2nd copy of the commander/companion; import handles "Commander: 1 X" on one line, "Compagno" header, Cid any-number copies, short lists by card count; misspelled commander named; trigger order sheet shows the source card name; X input range validated; Grim Lavamancer needs exactly 2 cards; jump-start sheet explains it is mandatory; keyword labels for web-slinging/mayhem/sneak/freerunning; Fish token "Pesce"; Mindslaver/Cavern/Food Chain/Cycling texts.
Known and NOT fixed (don't re-report): lands glow while paying a cost they can't pay (snow etc., Forge highlighting); MayPlayIgnoreType cards not green; Lim-Dûl's Vault asks the 5 cards twice; same-name rows in damage sheets; Cunning Giant English oracle; planeswalker stack texts partly English; landscape (app is portrait-only).
Previous round (6, v1.1): Rounds 1-5 found ~200 bugs. FIXED in v0.4-v0.9 (report as REGRESSION if broken):
graveyard/exile casting, improvise/convoke, London mulligan, library searches and revealed hands, scry/look-at-top,
labelled ability/mode sheets, priority in combat, attacking planeswalkers, blocks, divided damage, Phyrexian life
payment, back+"Resta", colorless mana, Fact or Fiction piles, name-a-card search, multi-target graveyard sheet,
stack targeting, auto mana ability, back faces, attachments, Archidekt/Moxfield/MTGO import, unplayable abilities
hidden, combat damage assignment (trample, free split, Butcher Orgg-style "as though unblocked" keeps the player row),
AI face-down cards hidden (also on the stack) / yours shown, huge X refused, trigger reorder, phase stops sheet
(tap the phase bar; MAIN1 forced on), undo button #b3 + "Concludi il turno", token groups, phased-out cards,
day/night icon, casting from the AI's exile, companion section, commander checks.
New in v1.1: import with "Commander" header and no Deck header, type headers like "Lands (80)", plain name lists, "Commanders", "# !Commander", Fire/Ice; Sostituisci keeps copies of basics and merges rows; Background creatures (Faceless One) can be commander alone; commander copies removed from the main deck; trample over planeswalkers uses loyalty; Orgg/Thorn alternative damage only when you answered Sì; Auto disabled for emerge/offering (tap lands); spree "+ cost —" labels; Android back during a question or on the game-over screen; loss recorded on Abbandona immediately and after an app restart mid-game; long prompts show the instruction line first; Liliana piles instruction; AI revealed top card shown; stack item zoom shows "Sulla pila" first; selected stack item scrolled into view; smaller hand cards on short screens; name-a-card lists show raw English names; many text rules. Also v1.0: no stuck game thread when abandoning during a library search or with AI face-down cards (loss still recorded); Butcher Orgg split honoured; Backgrounds only as a pair, Sostituisci checks pairs, companions kept, merged spellings, {noDeck} skipped; labels for fuse/split halves/adventure/foretell/plot; long confirm sheets scroll; AI hand viewable with Telepathy-like effects (✋ button); trigger order sheet shows source cards; modal sheets say "(scelta N)"; counter prompts tell you to tap the stack; many more Italian texts. Duel Commander has NO 21 commander-damage rule (not a bug). Also v0.9: alternative and keyword costs always labelled ("Lancia normalmente · Costo: …", "Lancia con Evocare",
"Lancia a faccia in giù (creatura 2/2)", "Lancia con il costo alternativo" for Force of Will/Daze…); optional
"unless you pay" payments show b2 "Non pagare"; import keeps only legal commanders, partner/background pairs are
recognised, SB guesses that are not commanders are dropped, singleton warning; "Rendi comandante" only for legal
commanders and makes a pair when legal; Italian oracle text on cards; many more Italian text rules (cleanText);
effect cards hidden from the command zone; leftover questions dropped after leaving a game; starting a new game
concedes the old one silently.
Known and NOT fixed yet (don't re-report): Phyrexian-payable spells not glowing green; crowded battlefields need
scrolling; storm copies have no "copia" marker; some card type lines English; back-face names English; Sensei's Top
ability labels; some long stack descriptions still partly English (report only if a prompt is unreadable or wrong).
Working regression scripts you can copy: /home/user/arena/tests/p1.js, p1ui.js, p2.js, p3.js, p4.js, p5.js, p5imp.js
(they show how to start a game, load a state and drive taps).

Setting up a board: start a game, keep the hand, wait for your priority, then POST {fn:'state'} with
a GameState text and press #b1 once (start the state at ActivePhase=upkeep so Forge recomputes the
prompt when it moves to main1). Example (all lines are needed, both players, plus command zones):
```
ActivePlayer=human
ActivePhase=upkeep
HumanLife=20
humanhand=Ironheart, Clever Champion
humangraveyard=Sol Ring;Mind Stone
humanbattlefield=Emry, Lurker of the Loch|SummonSick:False;Island;Island;Ornithopter
removesummoningsickness=true
AILife=20
aihand=
aibattlefield=Mountain
aigraveyard=
ailibrary=Mountain;Mountain;Mountain;Mountain;Mountain
humanlibrary=Island;Island;Island;Island;Island
humancommand=Muxus, Goblin Grandee
aicommand=Krenko, Tin Street Kingpin
```
A complete worked example is /home/user/arena/test-emry.js (read it first). Other examples:
/home/user/arena/play.js (random full game), /tmp/claude-0/mull.js (mulligan).
Tokens: "T:r_1_1_goblin" or "T:c_a_treasure_sac". Load a state only after you have priority in main 1 (earlier gives "Turns already started"). "|FaceDown:Manifested" crashes the loader.
Card options: "Name|Tapped", "|SummonSick" (makes it sick; any SummonSick option means sick), "|Counters:P1P1=2", "|Id:1" and "|AttachedTo:1".

## What counts as a bug
Anything that stops a real player from doing a legal Magic action, or makes the UI lie/stall:
a card that should be playable but cannot be tapped/selected, a question sheet with no way to
answer, a prompt in English or garbled, a stuck game (no button works), wrong info shown
(life, counters, P/T, tapped state, who has priority), Java exceptions, page errors, AI taking
forever (> 30 s per action), crashes. Compare with Magic rules and with what Forge's own desktop
GUI would allow. When unsure whether Forge's rules engine or our UI is at fault, look at the
relevant Input* class or card script and say which.

## Resources
The machine has 4 cores and 15 GB RAM shared by several agents: one server, one browser,
one page at a time; no Maven builds; don't start the server twice. Use at most ~45 minutes.
Work only in /home/user/arena/agents/<you>/ (scripts, screenshots, logs).

## Report
Return the report as your final message (max ~1500 words) (do not try to write a report file; the tool refuses it):
for each bug: title, severity (blocker / major / minor), exact repro (state text + steps or
deck + steps), expected vs actual, suspected cause with file and function, and a fix idea.
Also list what you tested that WORKED (so we know the coverage), and how many games/scenarios
you ran. Be factual: only report what you reproduced.
