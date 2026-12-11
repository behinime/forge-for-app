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

This is ROUND 2 (app v0.7). Round 1 found ~45 bugs; these were FIXED in v0.4-v0.7, so if you hit any
of them again report it as a REGRESSION (high value): graveyard/exile casting (Emry), improvise/convoke
taps (Ironheart), London mulligan bottom choice, library searches and revealed hands now shown as
choice sheets, scry/look-at-top choices, ability/mode sheets with labels, priority after blockers and
in combat, attacking planeswalkers, picking other attackers when blocking, divided damage (>=1 each),
combat damage assignment order/lethal, Phyrexian life payment by tapping own bar, back+"Resta",
zoom closing, long stack layout, colorless mana in pool, Fact or Fiction piles, name-a-card search box,
multi-target choices in the graveyard sheet (stays open, chosen cards glow, OK button), targeting a
spell on the stack (counterspells), auto mana ability choice when paying, back faces of transformed
cards, face-down cards, attachment badges (📎) and token badges, Italian apostrophes and many
English prompts, Archidekt/Moxfield import (categories [..], ^tags^, *F*).
Known and NOT fixed yet (don't re-report): untapped lands that can't produce the needed color still
glow green while paying; back-face names stay English.
Working regression scripts you can copy: /home/user/arena/tests/p1.js, p1ui.js, p2.js, p3.js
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
Card options: "Name|Tapped", "|SummonSick:False", "|Counters:P1P1=2", "|Id:1" and "|AttachedTo:1".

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
