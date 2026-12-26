// Phase 1 regression scenarios. Usage: node p1.js PORT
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
  gonti: base(`humanhand=Gonti, Lord of Luxury
humangraveyard=
humanbattlefield=Swamp;Swamp;Swamp;Swamp;Island
aihand=
aibattlefield=Mountain
ailibrary=Shock;Llanowar Elves;Grizzly Bears;Giant Growth;Mountain;Mountain
humanlibrary=Island;Island;Island;Island;Island`),
  future: base(`humanhand=
humangraveyard=
humanbattlefield=Future Sight;Island;Island;Island;Swamp
aihand=
aibattlefield=Mountain
humanlibrary=Lightning Bolt;Island;Divination;Island;Island`),
  preordain: base(`humanhand=Preordain;Curate;Ana Battlemage
humangraveyard=
humanbattlefield=Island;Island;Island;Island;Swamp;Swamp;Forest;Forest;Forest
aihand=
aibattlefield=Mountain
humanlibrary=Shock;Duress;Ponder;Brainstorm;Island;Mountain;Swamp;Forest;Plains;Gamble`),
  duress: base(`humanhand=Duress;Gitaxian Probe
humangraveyard=
humanbattlefield=Swamp;Island
aihand=Lightning Bolt;Shock;Counterspell;Mountain
aibattlefield=Mountain
humanlibrary=Island;Island;Island;Island;Island`),
};
(async () => {
  const which = process.argv.slice(3);
  const b = await chromium.launch({proxy: {server: process.env.HTTPS_PROXY, bypass: '127.0.0.1,localhost'}});
  for (const name of (which.length ? which : Object.keys(SC))) {
    const p = await b.newPage({viewport: {width: 412, height: 892}});
    const errs = []; p.on('pageerror', e => errs.push('PAGEERR ' + e.message));
    const W = ms => p.waitForTimeout(ms);
    const st = async l => console.log(' ', l, '|', (await p.textContent('#pmsg')).replace(/\s+/g, ' ').slice(0, 110), '| b1', await p.textContent('#b1'), '| sheet', await p.$('#sheet.on') ? (await p.textContent('#sheetBody')).replace(/\s+/g, ' ').slice(0, 220) : 'no');
    const click = async (sel, re) => { for (const e of await p.$$(sel)) if (!re || re.test(await e.textContent())) { await e.click({force: true}); return true; } return false; };
    const sheetPick = async re => { for (const e of await p.$$('#sheetBody .opt, #sheetBody .cwrap')) if (re.test(await e.textContent())) { await e.click(); return true; } return false; };
    const ok = async () => { const o = await p.$('#aok:not([disabled])'); if (o) { await o.click(); return true; } return false; };
    const resolve = async () => { for (let i = 0; i < 4; i++) { const t = await p.textContent('#b1'); if (/risolvere/i.test(t)) { await p.click('#b1'); await W(1500); } else break; } };
    console.log('== ' + name);
    await p.goto('http://127.0.0.1:' + PORT + '/'); await W(2000);
    await p.click('#btnPlay');
    for (let i = 0; i < 60; i++) { await W(400); const t = await p.textContent('#pmsg'); if (/tenere/i.test(t)) { await p.click('#b1'); break; } if (/iniziare o pescare/.test(t)) { await p.click('#b1'); await W(800); } }
    for (let i = 0; i < 80; i++) { await W(400); if (/Tocca una carta|Tocca a te/.test(await p.textContent('#pmsg'))) break; if (await p.$('#sheet.on')) { const n = await p.$('#anone, #aok, #akeep'); if (n) await n.click(); } }
    await p.evaluate(s => fetch('/api/call', {method: 'POST', body: JSON.stringify({fn: 'state', text: s})}), SC[name]);
    await W(1200); await p.click('#b1'); await W(2000);
    await st('main1');
    if (name === 'gonti') {
      await click('#hand .cd', /Gonti/); await W(1500);
      for (let i = 0; i < 3 && /Auto/.test(await p.textContent('#b1')); i++) { await p.click('#b1'); await W(1200); }
      await resolve(); await st('etb');
      for (let i = 0; i < 4; i++) { if (await p.$('#sheet.on')) { await st('sheet ' + i); if (/Stai guardando/.test(await p.textContent('#sheetBody'))) { await p.click('#anone'); } else if (!(await sheetPick(/Fulmine|Shock|Scossa|Orso|Grizzly|Elfi/))) { const n = await p.$('#anone'); if (n) await n.click(); } await W(300); await ok(); await W(1200); } }
      await resolve(); await st('after');
      console.log('  exile', await p.$$eval('#myBar [data-z]', e => e.map(x => x.className + ' ' + x.textContent)));
    }
    if (name === 'future') {
      console.log('  bar', await p.$$eval('#myBar [data-z]', e => e.map(x => x.className + ' ' + x.textContent)));
      if (await click('#myBar [data-z="library"]')) { await W(600); await st('lib sheet'); await click('#zc .cd', /Fulmine|Bolt/); await W(1500); await st('cast bolt'); }
    }
    if (name === 'preordain') {
      await click('#hand .cd', /Predestinare|Preordain/); await W(1200);
      for (let i = 0; i < 3 && /Auto/.test(await p.textContent('#b1')); i++) { await p.click('#b1'); await W(1200); }
      await resolve(); await st('scry');
      if (await p.$('#sheet.on')) { await sheetPick(/Scossa|Shock/); await W(300); await ok(); await W(1500); await st('after pick'); if (await p.$('#sheet.on')) { const k = await p.$('#akeep, #aok:not([disabled])'); if (k) await k.click(); await W(1500); } }
      await st('end scry');
      await click('#hand .cd', /Mago Combattente|Ana Battlemage/); await W(1500); await st('ana');
    }
    if (name === 'duress') {
      await click('#hand .cd', /Costrizione|Duress/); await W(1200);
      await st('target');
      if (!(await p.$('#sheet.on'))) { await p.click('#oppBar .pav'); }
      await W(800);
      for (let i = 0; i < 3 && /Auto/.test(await p.textContent('#b1')); i++) { await p.click('#b1'); await W(1200); }
      await resolve(); await st('reveal');
      for (let i = 0; i < 3; i++) if (await p.$('#sheet.on')) { if (/Stai guardando/.test(await p.textContent('#sheetBody'))) await p.click('#anone'); else { await sheetPick(/Contromagia|Counterspell/); await ok(); } await W(1200); await st('step ' + i); }
    }
    console.log('  errors', errs);
    await p.close();
  }
  await b.close();
})();
