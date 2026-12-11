// v0.8 regression scenarios. Usage: node p1.js PORT
const { chromium } = require('playwright');
const PORT = process.argv[2] || 8765;
const base = s => `ActivePlayer=human
ActivePhase=upkeep
HumanLife=20
removesummoningsickness=true
AILife=20
aigraveyard=
ailibrary=Mountain;Mountain;Mountain;Mountain;Mountain;Mountain
humancommand=Muxus, Goblin Grandee|IsCommander
aicommand=Krenko, Tin Street Kingpin|IsCommander
` + s;
const SC = {
  loyalty: base(`humanhand=
humangraveyard=
humanbattlefield=Garruk Wildspeaker|Counters:LOYALTY=3;Forest;Forest;Forest
aihand=
aibattlefield=Mountain
humanlibrary=Island;Island;Island`),
  lure: base(`humanhand=
humangraveyard=
humanbattlefield=Craw Wurm|Id:50;Lure|AttachedTo:50;Forest
aihand=
aibattlefield=Hill Giant;Grizzly Bears;Mountain
humanlibrary=Island;Island;Island`),
  facedown: base(`humanhand=
humangraveyard=
humanbattlefield=Hill Giant|FaceDown;Forest
aihand=
aibattlefield=Mountain;Grizzly Bears|FaceDown
humanlibrary=Island;Island;Island`),
  bigx: base(`humanhand=Fireball
humangraveyard=
humanbattlefield=Mountain;Mountain;Mountain
aihand=
aibattlefield=Mountain
humanlibrary=Island;Island;Island`),
  reorder: base(`humanhand=
humangraveyard=
humanbattlefield=Phyrexian Arena;Dark Confidant;Mountain
aihand=
aibattlefield=Mountain
humanlibrary=Island;Island;Island;Island;Island;Island;Island;Island;Island;Island`),
  undo: base(`humanhand=Grizzly Bears
humangraveyard=
humanbattlefield=Forest;Forest;Forest
aihand=
aibattlefield=Mountain
humanlibrary=Island;Island;Island`),
  tokens: base(`humanhand=Pacifism
humangraveyard=
humanbattlefield=T:r_1_1_goblin;T:r_1_1_goblin;T:r_1_1_goblin|Id:60;Lightning Greaves|AttachedTo:60;Plains;Plains
aihand=
aibattlefield=Mountain;T:r_1_1_goblin;T:r_1_1_goblin;T:r_1_1_goblin
humanlibrary=Island;Island;Island`),
  fow: base(`humanhand=Force of Will;Brainstorm;Lightning Bolt
humangraveyard=
humanbattlefield=Mountain
aihand=
aibattlefield=Mountain
humanlibrary=Island;Island;Island`),
  hostage: base(`humanhand=Hostage Taker
humangraveyard=
humanbattlefield=Island;Island;Island;Island;Island;Swamp;Swamp;Swamp
aihand=
aibattlefield=Mountain;Grizzly Bears
humanlibrary=Island;Island;Island`),
};
(async () => {
  const which = process.argv.slice(3);
  const b = await chromium.launch({proxy: {server: process.env.HTTPS_PROXY, bypass: '127.0.0.1,localhost'}});
  for (const name of (which.length ? which : Object.keys(SC))) {
    const p = await b.newPage({viewport: {width: 412, height: 892}});
    const errs = []; await p.route(/scryfall\.io|scryfall\.com/, r => { if (/image|face=/.test(r.request().url())) console.log('  IMG', r.request().url().replace(/^.*exact=/, '')); r.abort(); }); p.on('pageerror', e => errs.push('PAGEERR ' + e.message));
    const W = ms => p.waitForTimeout(ms);
    const st = async l => console.log(' ', l, '|', (await p.textContent('#pmsg')).replace(/\s+/g, ' ').slice(0, 110), '| b1', await p.textContent('#b1'), '| sheet', await p.$('#sheet.on') ? (await p.textContent('#sheetBody')).replace(/\s+/g, ' ').slice(0, 220) : 'no');
    const click = async (sel, re) => { for (const e of await p.$$(sel)) if (!re || re.test(await e.textContent())) { await e.click({force: true}); return true; } return false; };
    const sheetPick = async re => { for (const e of await p.$$('#sheetBody .opt, #sheetBody .cwrap')) if (re.test(await e.textContent())) { await e.click(); return true; } return false; };
    const ok = async () => { const o = await p.$('#aok:not([disabled])'); if (o) { await o.click(); return true; } return false; };
    const resolve = async () => { for (let i = 0; i < 4; i++) { const t = await p.textContent('#b1'); if (/risolvere/i.test(t)) { await p.click('#b1'); await W(1500); } else break; } };
    console.log('== ' + name);
    await p.goto('http://127.0.0.1:' + PORT + '/'); await W(2000);
    await p.evaluate(() => { const o = window.onArena; window.onArena = r => { try { const m = JSON.parse(r); if (m.t === 'state') window.__last = m; } catch (e) {} o(r); }; });
    await p.click('#btnPlay');
    for (let i = 0; i < 60; i++) { await W(400); const t = await p.textContent('#pmsg'); if (/tenere/i.test(t)) { await p.click('#b1'); break; } if (/iniziare o pescare/.test(t)) { await p.click('#b1'); await W(800); } }
    for (let i = 0; i < 80; i++) { await W(400); if (/Tocca una carta|Tocca a te/.test(await p.textContent('#pmsg'))) break; if (await p.$('#sheet.on')) { const n = await p.$('#anone, #aok, #akeep'); if (n) await n.click(); } }
    await p.evaluate(s => fetch('/api/call', {method: 'POST', body: JSON.stringify({fn: 'state', text: s})}), SC[name]);
    await W(1200); await p.click('#b1'); await W(2000);
    await st('main1');
    const pay = async () => { for (let i = 0; i < 3 && /Auto|Paga/.test(await p.textContent('#b1')); i++) { await p.click('#b1'); await W(1200); } };
    const lifes = async () => (await p.$$eval('.life', e => e.map(x => x.textContent))).join('/');
    const field = async sel => p.$$eval(sel + ' .cd', e => e.map(x => (x.querySelector('.nm') || {}).textContent + ' ' + ((x.querySelector('.pt') || {}).textContent || '') + ' [' + [...x.querySelectorAll('.bd')].map(b => b.textContent).join(',') + '] ' + x.className));
    if (name === 'loyalty') {
      await click('#myField .cd', /Garruk/); await W(1200); await st('sheet1');
      await sheetPick(/\+1|Stappa|Untap/); await W(1200); await st('targets'); console.log('  field', await field('#myField'));
      for (let i = 0; i < 2; i++) { const ids = await p.evaluate(() => { const s = window.__last; const me = s.players.find(x => x.id === s.me); return me.battlefield.filter(c => c.sel && !c.hi).map(c => c.id); }); console.log('  sel ids', ids); await click('#myField .cd.sel:not(.hi)'); await W(900); console.log('  hi', await p.evaluate(() => { const s = window.__last; const me = s.players.find(x => x.id === s.me); return me.battlefield.filter(c => c.hi).map(c => c.id); }), (await p.textContent('#pmsg')).slice(0, 120)); }
      await st('picked'); if (await p.$('#b1:not([disabled])') && /OK/.test(await p.textContent('#b1'))) { await p.click('#b1'); await W(1200); }
      await resolve(); await st('after +1');
      await click('#myField .cd', /Garruk/); await W(1500); await st('second tap');
    }
    if (name === 'lure') {
      await p.click('#b1'); await W(1500); await st('attack');
      await click('#myField .cd', /Wurm|Verme/); await W(800); await p.click('#b1'); await W(3000); await st('declared');
      for (let i = 0; i < 4 && !(await p.$('#sheet.on')); i++) { await p.click('#b1'); await W(2000); }
      await st('dmg sheet');
      console.log('  rows', await p.$$eval('#dist .step .nm', e => e.map(x => x.textContent)));
      for (let k = 0; k < 2; k++) { await (await p.$$('#dist .step button[data-d="-1"]'))[0].click(); }
      for (let k = 0; k < 2; k++) { await (await p.$$('#dist .step button[data-d="1"]'))[1].click(); }
      console.log('  left', await p.textContent('#dleft'), 'ok disabled', await p.$eval('#dok', e => e.disabled));
      await p.click('#dok'); await W(2000); console.log('  life', await lifes()); await st('after');
    }
    if (name === 'facedown') { console.log('  opp', JSON.stringify(await field('#oppField'))); console.log('  me', JSON.stringify(await field('#myField'))); }
    if (name === 'bigx') {
      await click('#hand .cd', /Palla|Fireball/); await W(1500); await st('x');
      await sheetPick(/Altro/); await W(1000); await st('input');
      if (await p.$('#ain')) { await p.fill('#ain', '99999999999'); await p.click('#aok'); await W(1500); await st('after big'); }
      if (await p.$('#ain')) { await p.fill('#ain', '1'); await p.click('#aok'); await W(1500); await st('after 1'); }
    }
    if (name === 'reorder') {
      for (let t = 0; t < 12; t++) {
        await W(1200);
        if (await p.$('#sheet.on')) { const h = (await p.textContent('#sheetBody')).replace(/\s+/g, ' ').slice(0, 160); console.log('  sheet', h, 'opts', (await p.$$('#sheetBody .opt, #sheetBody .cwrap')).length); const k = await p.$('#akeep, #anone, #aok:not([disabled]), #sheetBody .sh-foot [data-i]'); if (k) await k.click(); continue; }
        const b2 = await p.$('#b2:not(.hide):not([disabled])'); if (b2 && /Concludi/.test(await b2.textContent())) await b2.click(); else await p.click('#b1');
      }
    }
    if (name === 'undo') {
      await click('#myField .cd', /Foresta|Forest/); await W(1200);
      console.log('  b3', await p.$eval('#b3', e => e.className), 'b2', await p.textContent('#b2'));
      await p.click('#b3'); await W(1200); console.log('  after undo field', await field('#myField'));
      await p.click('#b2'); await W(4000); await st('end turn');
    }
    if (name === 'tokens') { await W(2000); await st('tok');
      console.log('  me', JSON.stringify(await field('#myField')));
      await click('#hand .cd', /Pacifismo|Pacifism/); await W(1200); await click('#oppField .cd.sel'); await W(1200); await pay(); await resolve(); await W(1000);
      console.log('  opp', JSON.stringify(await field('#oppField')));
    }
    if (name === 'fow') {
      await click('#hand .cd', /Fulmine|Bolt/); await W(1200); await p.click('#oppBar'); await W(1200); await pay(); await W(800);
      await click('#hand .cd', /Forza|Force/); await W(1500); await st('fow sheet');
    }
    if (name === 'hostage') {
      await click('#hand .cd', /Sequestr|Hostage/); await W(1200); await pay(); await resolve(); await W(1500); await st('etb');
      if (!(await p.$('#sheet.on'))) { await click('#oppField .cd.sel'); await W(1500); }
      await resolve(); await W(1500); await st('resolved');
      await click('#oppBar [data-z="exile"]'); await W(800); await st('exile sheet');
      await click('#zc .cd'); await W(1500); await st('after tap');
    }
    console.log('  errors', errs.length ? errs : 'none');
    await p.close();
  }
  await b.close();
})();
