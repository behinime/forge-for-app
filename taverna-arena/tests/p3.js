// Phase 4-7 regression scenarios. Usage: node p1.js PORT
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
  fof: base(`humanhand=Fact or Fiction
humangraveyard=
humanbattlefield=Island;Island;Island;Island
aihand=
aibattlefield=Mountain
humanlibrary=Lightning Bolt;Shock;Divination;Ponder;Brainstorm;Island;Island`),
  needle: base(`humanhand=Pithing Needle
humangraveyard=
humanbattlefield=Island
aihand=
aibattlefield=Mountain
humanlibrary=Island;Island;Island`),
  counter: base(`humanhand=Lightning Bolt;Counterspell
humangraveyard=
humanbattlefield=Mountain;Island;Island
aihand=
aibattlefield=Mountain
humanlibrary=Island;Island;Island`),
  table: base(`humanhand=
humangraveyard=
humanbattlefield=Delver of Secrets|Transformed;Grizzly Bears|Id:77;Rancor|AttachedTo:77;Forest
aihand=
aibattlefield=Mountain
humanlibrary=Island;Island;Island`),
  pay: base(`humanhand=Lightning Bolt;Grizzly Bears
humangraveyard=
humanbattlefield=Karplusan Forest;Mountain|Tapped;Forest
aihand=
aibattlefield=Mountain
humanlibrary=Island;Island;Island`),
  plunder: base(`humanhand=Morbid Plunder
humangraveyard=Grizzly Bears;Hill Giant;Llanowar Elves
humanbattlefield=Swamp;Swamp;Swamp
aihand=
aibattlefield=Mountain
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
    if (name === 'fof') {
      await click('#hand .cd', /Finzione|Fiction/); await W(1200); await pay(); await resolve(); await W(2000);
      for (let i = 0; i < 3; i++) { if (await p.$('#sheet.on') && /Sto mostrando/.test(await p.textContent('#sheetBody'))) { await st('reveal'); const k = await p.$('#anone, #aok:not([disabled]), #sheetBody .sh-foot .btn'); if (k) await k.click(); await W(1500); } }
      await st('piles');
      const piles = await p.$$('#sheetBody .pile');
      console.log('  piles', piles.length, await p.$$eval('#sheetBody .pile', e => e.map(x => x.querySelectorAll('.cd').length)));
      if (piles.length) { await piles[0].click(); await W(2000); }
      await st('after'); console.log('  hand', await p.$$eval('#hand .cd', e => e.length));
    }
    if (name === 'needle') {
      await click('#hand .cd', /Pithing|Ago/); await W(1200); await pay(); await resolve(); await W(1500);
      await st('name');
      if (await p.$('#aq')) { await p.fill('#aq', 'Krenko, Tin'); await W(500); console.log('  hits', await p.$$eval('#olist .opt', e => e.map(x => x.textContent).slice(0, 5))); await sheetPick(/Krenko, Tin/); await W(1500); }
      await st('after');
      console.log('  zoom named', await p.evaluate(() => { const g = window.__G; return ''; }));
    }
    if (name === 'counter') {
      await click('#hand .cd', /Fulmine|Bolt/); await W(1200); await st('target');
      await p.click('#oppBar'); await W(1200); await pay(); await W(800); await st('bolt on stack');
      await click('#hand .cd', /Contromagia|Counterspell/); await W(1200); await st('cs target');
      console.log('  stack sel', await p.$$eval('#stack .sitem', e => e.map(x => x.className + ' ' + x.textContent.slice(0, 40))));
      await click('#stack .sitem.sel'); await W(1200); await pay(); await W(800); await st('cs cast');
      await resolve(); await W(1500); await st('resolved'); console.log('  life', await lifes());
    }
    if (name === 'table') {
      console.log('  names', await p.$$eval('#myField .cd', e => e.map(x => x.querySelector('.nm').textContent + ' ' + x.className)));
      console.log('  badges', await p.$$eval('#myField .bd', e => e.map(x => x.textContent)));
    }
    if (name === 'pay') {
      await click('#hand .cd', /Fulmine|Bolt/); await W(1200); await p.click('#oppBar'); await W(1200); await st('paying');
      console.log('  lands', await p.$$eval('#myField .cd', e => e.map(x => x.querySelector('.nm').textContent + ' ' + x.className)));
      await click('#myField .cd', /Karplus/); await W(1500); await st('after tap');
      await resolve(); await W(1000); console.log('  life', await lifes());
    }
    if (name === 'plunder') {
      await click('#hand .cd', /Razzia|Plunder/); await W(1500); await st('targets');
      let n = 0;
      for (let i = 0; i < 2; i++) { const c = await p.$('#zc .cd.sel:not(.hi)'); if (c) { await c.click(); n++; await W(1000); } await st('after tap ' + i); }
      await W(1500); console.log('  dbg', await p.evaluate(() => { const s = window.__last; if (!s) return 'none'; const me = s.players.find(x => x.id === s.me) || s.players[0]; return s.prompt.slice(0, 40) + ' gy=' + JSON.stringify(me.graveyard.map(c => [c.name, c.sel, c.hi])) + ' sheet=' + !!document.querySelector('#sheet.on'); }));
      console.log('  tapped', n); console.log('  hi', await p.$$eval('#zc .cd', e => e.map(x => x.className))); if (await p.$('#sheet.on #zok')) { await p.click('#zok'); await W(1000); }
      await pay(); await resolve(); await W(1200); await st('resolved'); console.log('  hand', await p.$$eval('#hand .cd', e => e.map(x => x.textContent.slice(0, 20))));
    }
    console.log('  errors', errs.length ? errs : 'none');
    await p.close();
  }
  await b.close();
})();
