# Round 11 (v1.6) notes
No blockers, no app stalls, no Java exceptions. 24 full pool games (k07) + 7 (k02) + 2 (k10) + 5 (k01) clean. All v1.6 checks pass except where noted.
## Majors
- k04-1: copy with 2 preselected targets (Frost Breath + Twincast) accepts a 3rd target; other creatures glow; "(-1 more can be targeted)" English, OK disabled.
- k04-2: copies of divided-damage spells (Forked Bolt) start with no targets; division sheet "Select how much damage to deal" English.
- k06-1: two-paragraph spell descriptions (Brimstone Volley, Arrow Storm, Kamahl's Sledge, Impossible Inferno; 16 cards) still show only one paragraph (the "instead" one) - Java substring/levenshtein + paraIt single paragraph.
- k06-2: 566 Italian oracles have paragraphs glued with no \n (Thraximundar, Blighted Cataract): blob on line 0, other lines English. Split on lowercase/period followed by uppercase when count matches.
- k05-1: Bargain (Torch the Tower) stack/pay text shows only the replacement+scry sub-ability, not the damage.
- k02-1: Abbandona then quick Gioca: late gameover of the old game shows "Hai perso" on the new game and records a wrong loss.
- k02-2: Monarch / Initiative never shown (effect cards filtered from command zone).
- k01-2: "Commander: 1 A + 1 B" and with (SET) num: second commander lost.
- k10-4: unrestricted library searches show the whole library twice (#rev + options), tiny option grid at 360px.
- k07-5 (unconfirmed, state-only): Grizzly Fate green but tap does nothing in loaded state.
## Minors
- Import: one-word set names "(Kaldheim)", "(Magic 2010) 146"; "Name x 1"; "Commander: X x1"; offline import no ci / edition picker (use cardInfo prints); duplicate names "(copia)".
- Bar: mana buttons ignore taps while player targeted; scroll restore before cmdz append (30px clamp); scroll to 0 when paying.
- Texts: Cumulative upkeep for X; empty " - " target prompt (sub-ability); aura "X - X"; "* " mode bullets; 1 punti vita; Transform; "tu's" hand; Bargain target prompt; kicker "Sacrifice two lands"/"Discard two cards"; " and " in target lists/returns; "from the graveyard"; Explosive Singularity "how many creatures to tap", "(Tapped=N)"; "[Carta: ...]" trigger dump; doubled name prefix; granted abilities (Rime Transfusion); Balor "<take no action>"; Enlist prompts; Saddling:; crew "becomes an artifact creature"; ninjutsu "unblocked attacker"; Gilgamesh; Renown; Unquenchable Fury; Spark Double copy; "Goblin Shaman Token" in texts; Jace 0 destination; partner second commander not castable unexplained; name-a-card search cut at 60 before sort; Betrayer's Bargain "creature or enchantment"; Lobotomy/Intimidation Tactics; Cannibalize; Twitch/Twiddle "Tap or untap"; Investigate two times; Promise of Loyalty; Pentagram; Tablet of the Guilds colours title + "and"; Harmonized Crescendo "Tu chooses a creature type"; Jilt kicked text + missing target noun; "Transformed cards in"; Fireslinger up to two; creature types missing (Hero, Orb, Alien...); counterspell "una carta" -> "una magia"; Misdirection/Geistblast/Blaster Mage noun; "puoi esilia"; Forked Bolt "and", "1 danni"; Sudden Salvation; Mizzium Mortars "you don't control"; Grave Upheaval; Extirpate "from the graveyard"; stale OK during "In attesa dell'IA" (unconfirmed).
