# Round 8 (v1.3) wave 1 (h01-h05), with entropic pools. No blockers, no stalls, no exceptions.
## Major
- h01-1 REGRESSION: in a COMMANDER section, "Creatures (3)"/"Lands (94)" headers get '1 ' prefix (v1.3 rule) -> fake cards, sec stays COMMANDER, pair from 99 wins. Exclude generic Word (N) header; any header ends COMMANDER.
- h01-2: "Commander: X" + list without quantities -> "1 1 Krenko" (double prefix; hasQty computed before inline split).
- h02-2/3: Casualty sheet English/garbled (rule order), "Pay for Offspring?", "Choose amount for Squad/Replicate", "Choose X for Casualty".
- h02-5: Web-slinging "Return a Creature.tapped you control".
- h02-9: Shining Shoal alt cost label drops "mana value X"; cast cancels silently.
- h04-1: Flusterstorm copy retarget: OK with nothing tapped retargets to own spell; no "(copia N di M)".
## Minor
- h01: Rendi comandante toast "altre 0 copie" (read q before timeout); lines without qty dropped silently when hasQty; "Commander — X" dash; "1. 1x"; ## headers, "Commander (1):", "(Commander)" tag, "A & B"; U+2060/U+00AD; † numbers.
- h02: emerge dedupe needs (id) after first name; Bargain/Offering labels; "puoi fai tornare"; Plot reminder; Mutate texts; Prototype label.
- h03: "Enlist Attackers?"; Dethrone/Training/Melee/Extort reminders English; Carrion Wurm unless-exile prompt; Dawn Charm pay prompt English; "Scegli chi attacca X" -> "Scegli chi attaccare con X".
- h04: Fleshgorger //PRT-Prototype_Mech//; Mana Drain/Pact duplicate; Twincast "Copy"; "una carta" target; Emrakul/Saruman/Alpharael/Ygra ward texts; Defiler "Pay 2 life", Perch Protection/Cobra Trap token texts, Spy Network, Harbinger, Lutri grammar.
- h05: "Cloaked\r\nWard" CRLF; English oracle on "Vuoi giocare X?" sheets (txt.contains(en) fails: normalise whitespace); exile order sheet says "in cima"; Demonic Consultation/Knowledge Exploitation/Thunderous Debut/Spy Network texts; Curator piles English names.

## Wave 2 (h06-h10)
- No blockers, no app stalls, no bridge exceptions. h07: 16 full pool games ok, lifecycle (reload/undo/abbandona/rivincita) ok, Mindslaver ok. h09: Mindslaver + Consultation ok.
- h06 (texts): Ephemerate + Get Lost stack still English; Fatal Push/Get Lost "Distrugge"->"Distruggi"; Deadly Dispute 2nd token sentence English; Austere stack "with mana value 3 or less" + "costo di mana convertito"; Decree ")Quando" spacing; Boros Charm/Snapdax "giocatore bersaglio o planeswalker"; Finale "and" + Forge "libreria/capacità". Offline: 192/494 pool cards keep English; best generic fix = map English oracle paragraph -> Italian paragraph (est. 61%); second: generic token-creation rule.
- h07: unreproduced Fell Stinger target-player stall (maybe tap on hand zone button when AI hand visible).
- h08 (mana): Plunge into Darkness entwine modes wrong (entwine line as mode, mode 2 English, no cancel); "Necravolveroo" name replace needs word boundary; "Scegli N permanenti" should be "fino a N"; English "Pay N life:", "Tap an untapped X you control:", "Choose keyword to grant"; Thriving Grove replacement labels.
- h09 (choices): Sylvan Library 2nd sentence English + "Remembered:" line; creature-type choice English types; Bend or Break first sheet unclear; Karn/Aminatou/Echocasting/Intuition/Bend stack texts; Sensei's Top label 2.
- h10 (layout): player bar 3 rows with many counters; outer hand P/T under prompt; "IA assigns:" toast; Radiation/Gwen Stacy "Choose"/"Do not discard a card"/Thran Portal basic types/Fiora/Stuffy Doll; lore badge "saga".
