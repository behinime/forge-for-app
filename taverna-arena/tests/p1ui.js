// Phase 1 UI checks: long stack stays usable, Back+Resta restores the question, zoom tap closes.
const { chromium } = require('playwright');
const PORT = process.argv[2] || 8765;
const STATE = `ActivePlayer=human
ActivePhase=upkeep
HumanLife=20
removesummoningsickness=true
AILife=20
aigraveyard=
ailibrary=Mountain;Mountain;Mountain;Mountain;Mountain;Mountain
humancommand=Muxus, Goblin Grandee|IsCommander
aicommand=Krenko, Tin Street Kingpin|IsCommander
humanhand=Goblin Heelcutter;Lightning Bolt
humangraveyard=
humanbattlefield=Krenko, Mob Boss|SummonSick:False;Soul Warden;Soul Warden;Mountain;Mountain;Mountain;Mountain;Mountain
aihand=
aibattlefield=Mountain
humanlibrary=Island;Island;Island;Island;Island`;
(async () => {
  const b = await chromium.launch({proxy: {server: process.env.HTTPS_PROXY, bypass: '127.0.0.1,localhost'}});
  const p = await b.newPage({viewport: {width: 412, height: 892}});
  const errs = []; p.on('pageerror', e => errs.push('PAGEERR ' + e.message));
  const W = ms => p.waitForTimeout(ms);
  const click = async (sel, re) => { for (const e of await p.$$(sel)) if (!re || re.test(await e.textContent())) { await e.click({force: true}); return true; } return false; };
  await p.goto('http://127.0.0.1:' + PORT + '/'); await W(2000);
  await p.click('#btnPlay');
  for (let i = 0; i < 60; i++) { await W(400); const t = await p.textContent('#pmsg'); if (/tenere/i.test(t)) { await p.click('#b1'); break; } if (/iniziare o pescare/.test(t)) { await p.click('#b1'); await W(800); } }
  for (let i = 0; i < 80; i++) { await W(400); if (/Tocca una carta|Tocca a te/.test(await p.textContent('#pmsg'))) break; if (await p.$('#sheet.on')) { const n = await p.$('#anone, #aok, #akeep'); if (n) await n.click(); } }
  await p.evaluate(s => fetch('/api/call', {method: 'POST', body: JSON.stringify({fn: 'state', text: s})}), STATE);
  await W(1200); await p.click('#b1'); await W(2000);
  // zoom: long press Bolt, tap the big card: zoom closes, nothing is cast
  const bolt = (await p.$$('#hand .cd'))[1]; const bb = await bolt.boundingBox();
  await p.mouse.move(bb.x + 20, bb.y + 20); await p.mouse.down(); await W(600); await p.mouse.up(); await W(300);
  console.log('zoom open', !!(await p.$('#zoom.on')));
  await p.click('#zoom .cd.big'); await W(500);
  console.log('zoom closed', !(await p.$('#zoom.on')), '| prompt', (await p.textContent('#pmsg')).slice(0, 60));
  // Back + Resta during a question
  await click('#hand .cd', /Laceracalcagni|Heelcutter/); await W(1500);
  const q1 = await p.$('#sheet.on') ? (await p.textContent('#sheetBody .sh-head')).slice(0, 60) : 'no sheet';
  await p.evaluate(() => window.handleAndroidBack()); await W(400);
  await p.click('#leaveNo'); await W(400);
  const q2 = await p.$('#sheet.on') ? (await p.textContent('#sheetBody .sh-head')).slice(0, 60) : 'no sheet';
  console.log('question before', q1, '| after Resta', q2);
  const n = await p.$('#anone'); if (n) await n.click(); await W(800);
  // long stack: Krenko twice with Soul Wardens -> many triggers
  for (let k = 0; k < 2; k++) {
    await click('#myField .cd', /Krenko/); await W(1500);
    for (let i = 0; i < 5; i++) { if (await p.$('#sheet.on')) { const a = await p.$('#akeep, #aok:not([disabled]), #anone'); if (a) await a.click(); await W(800); } }
    await p.click('#b1'); await W(2500);
    for (let i = 0; i < 5; i++) { if (await p.$('#sheet.on')) { const a = await p.$('#akeep, #aok:not([disabled]), #anone'); if (a) await a.click(); await W(800); } }
  }
  await p.evaluate(() => { const s = document.getElementById('stack'); for (let i = 0; i < 40; i++) { const d = document.createElement('div'); d.className = 'sitem'; d.textContent = 'Guardiana dell\'Anima: guadagni 1 punto vita ' + i; s.appendChild(d); } });
  const items = (await p.$$('#stack .sitem')).length;
  const b1 = await (await p.$('#b1')).boundingBox();
  const fieldH = await p.$eval('#myField', e => e.clientHeight);
  console.log('stack items', items, '| b1 y', Math.round(b1.y), '(window 892) | my field height', fieldH);
  await p.screenshot({path: '/tmp/claude-0/shots/p1ui.png'});
  console.log('errors', errs);
  await b.close();
})();
