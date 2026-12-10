// Test: Emry (play an artifact from the graveyard) and Ironheart (improvise: tap artifacts to pay).
const { chromium } = require('playwright');
const STATE = `ActivePlayer=human
ActivePhase=upkeep
HumanLife=20
humanhand=Ironheart, Clever Champion
humangraveyard=Sol Ring;Mind Stone
humanbattlefield=Emry, Lurker of the Loch|SummonSick:False;Island;Island;Island;Ornithopter;Ornithopter;Ornithopter
removesummoningsickness=true
AILife=20
aihand=
aibattlefield=Mountain
aigraveyard=
ailibrary=Mountain;Mountain;Mountain;Mountain;Mountain
humanlibrary=Island;Island;Island;Island;Island
humancommand=Muxus, Goblin Grandee
aicommand=Krenko, Tin Street Kingpin`;
(async () => {
  const b = await chromium.launch({proxy: {server: process.env.HTTPS_PROXY, bypass: '127.0.0.1,localhost'}});
  const p = await b.newPage({viewport: {width: 412, height: 892}});
  const errs = []; p.on('pageerror', e => errs.push('PAGEERR ' + e.message));
  const st = async l => console.log(l, '|', (await p.textContent('#pmsg')).replace(/\s+/g, ' ').slice(0, 140), '| b1', await p.textContent('#b1'), '| b2', await p.textContent('#b2'), '| sheet', !!(await p.$('#sheet.on')));
  const shot = n => p.screenshot({path: '/tmp/claude-0/shots/' + n + '.png'});
  const clickName = async (sel, re) => { for (const e of await p.$$(sel)) if (re.test(await e.textContent())) { await e.click({force: true}); return true; } return false; };
  const W = ms => p.waitForTimeout(ms);
  await p.goto('http://127.0.0.1:8765/'); await W(2000);
  await p.click('#btnPlay');
  for (let i = 0; i < 60; i++) { await W(400); const t = await p.textContent('#pmsg'); if (/tenere/i.test(t)) { await p.click('#b1'); break; } if (/iniziare o pescare/.test(t)) { await p.click('#b1'); await W(800); } }
  for (let i = 0; i < 80; i++) { await W(400); if (/Tocca una carta|Tocca a te/.test(await p.textContent('#pmsg'))) break; if (await p.$('#sheet.on')) { const n = await p.$('#anone, #aok'); if (n) await n.click(); } }
  await p.evaluate(s => fetch('/api/call', {method: 'POST', body: JSON.stringify({fn: 'state', text: s})}), STATE);
  await W(1200); await p.click('#b1'); await W(2000);
  await st('main1');
  console.log('emry', await clickName('#myField .cd', /Emry/)); await W(1500);
  await st('after emry'); await shot('e2');
  console.log('zone sheet cards', await p.$$eval('#zc .cd', es => es.map(e => e.className + ':' + e.textContent.slice(0, 20))).catch(() => 'none'));
  console.log('pick mind stone', await clickName('#zc .cd', /Pietra della Mente|Mind Stone/)); await W(1200);
  await st('after target');
  if (/OK|Conferma/.test(await p.textContent('#b1')) && !(await p.$('#b1[disabled]'))) { await p.click('#b1'); await W(1200); await st('after ok'); }
  // let ability resolve
  if (/risolvere/i.test(await p.textContent('#b1'))) { await p.click('#b1'); await W(2000); }
  await st('resolved');
  console.log('grave btn', await p.getAttribute('#myBar [data-z="graveyard"]', 'class'));
  await p.click('#myBar [data-z="graveyard"]'); await W(600); await shot('e3');
  console.log('zone sheet', await p.$$eval('#zc .cd', es => es.map(e => e.className + ':' + e.textContent.slice(0, 20))).catch(() => 'none'));
  console.log('cast mind stone', await clickName('#zc .cd', /Pietra della Mente|Mind Stone/)); await W(1500);
  await st('paying');
  if (await p.$('#sheet.on')) console.log('SHEET', (await p.textContent('#sheetBody')).replace(/\s+/g, ' ').slice(0, 200));
  for (let i = 0; i < 3 && /Auto/.test(await p.textContent('#b1')); i++) { await p.click('#b1'); await W(1200); }
  if (/risolvere/i.test(await p.textContent('#b1'))) { await p.click('#b1'); await W(2000); }
  await st('after mind stone');
  console.log('field', await p.$$eval('#myField .cd', es => es.map(e => e.textContent.slice(0, 22))));
  // Ironheart with improvise
  console.log('hand', await p.$$eval('#hand .cd', es => es.map(e => e.className + ':' + e.textContent.slice(0, 22))));
  console.log('ironheart', await clickName('#hand .cd', /Ironheart/)); await W(1500);
  await st('ironheart'); await shot('e4');
  if (await p.$('#sheet.on')) console.log('SHEET', (await p.textContent('#sheetBody')).replace(/\s+/g, ' ').slice(0, 300));
  console.log('sel now', await p.$$eval('#myField .cd.sel, #myField .cd.act', es => es.map(e => e.className + ':' + e.textContent.slice(0, 16))));
  // pay: tap the Island and Mind Stone for mana, then improvise with the Ornithopters
  for (let i = 0; i < 12; i++) {
    const t = await p.textContent('#pmsg');
    const sel = await p.$$('#myField .cd.sel:not(.hi)');
    if (!/Choose arti|improv|artefatt/i.test(t) || !sel.length) break;
    await sel[0].click({force: true}); await W(900);
    await st('pay step ' + i); console.log('  hi', (await p.$$('#myField .cd.hi')).length, 'tapped?', await p.$$eval('#myField .tapw', e => e.length));
  }
  await shot('e5');
  for (let i = 0; i < 3 && /OK|Conferma/.test(await p.textContent('#b1')); i++) { await p.click('#b1'); await W(1200); await st('ok'); }
  if (/risolvere/i.test(await p.textContent('#b1'))) { await p.click('#b1'); await W(2000); }
  await st('end');
  console.log('field end', await p.$$eval('#myField .cd', es => es.map(e => e.textContent.slice(0, 22))));
  console.log(errs); await b.close();
})();
