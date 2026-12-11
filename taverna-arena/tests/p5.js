// v0.9 regression scenarios. Usage: node p1.js PORT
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
  orgg: base(`humanhand=
humangraveyard=
humanbattlefield=Butcher Orgg;Forest
aihand=
aibattlefield=Grizzly Bears;Mountain
humanlibrary=Island;Island;Island`),
  optpay: base(`humanhand=Grizzly Bears
humangraveyard=
humanbattlefield=Forest;Forest;Forest
aihand=
aibattlefield=Rhystic Study;Island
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
    if (name === 'orgg') {
      await p.click('#b1'); await W(1500); await st('attack');
      await click('#myField .cd', /Orgg|Macellaio/); await W(800); await p.click('#b1'); await W(3000); await st('declared');
      for (let i = 0; i < 4 && !(await p.$('#sheet.on')); i++) { await p.click('#b1'); await W(2000); }
      await st('question');
      const yes = (await p.$$('#sheetBody .sh-foot .btn'))[0]; if (yes) { console.log('  yes btn', await yes.textContent()); await yes.click(); await W(2000); }
      await st('dmg sheet');
      console.log('  rows', await p.$$eval('#dist .step .nm', e => e.map(x => x.textContent)));
    }
    if (name === 'optpay') {
      await click('#hand .cd', /Orso|Grizzly/); await W(1500); await st('cast'); await pay(); await W(2500); await st('paid');
      for (let i = 0; i < 6; i++) { const t = await p.textContent('#b2'); if (/Non pagare/.test(t)) break; if (/risolvere|Passa/.test(await p.textContent('#b1')) && !(await p.$('#sheet.on'))) { await p.click('#b1'); await W(2000); } else await W(1000); await st('wait'); }
      console.log('  b2', await p.textContent('#b2'));
      await st('optpay');
      if (/Non pagare/.test(await p.textContent('#b2'))) { await p.click('#b2'); await W(2000); await st('after no-pay'); }
    }
    console.log('  errors', errs.length ? errs : 'none');
    await p.close();
  }
  await b.close();
})();
