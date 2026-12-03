const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch({proxy: {server: process.env.HTTPS_PROXY, bypass: '127.0.0.1,localhost'}});
  const p = await b.newPage({viewport: {width: 412, height: 892}, deviceScaleFactor: 1});
  const errs = [];
  p.on('pageerror', e => errs.push('PAGEERR ' + e.message));
  p.on('dialog', d => d.accept());
  await p.goto('http://127.0.0.1:8765/');
  await p.waitForTimeout(1500);
  await p.click('#goDecks');
  await p.waitForTimeout(4000);
  await p.screenshot({path: '/tmp/claude-0/shots/d1-decks.png'});
  await p.click('#btnImport');
  await p.fill('#impName', 'Zada prova');
  await p.fill('#impText', `1 Zada, Hedron Grinder (BFZ) 162 *CMDR*\n1 Sol Ring (C21) 263\n1 Lightning Bolt\n1 Brute Force (MMA) 108\n1 Expedite\n1 Crimson Wisps\n1 Fire Diplomat\n30 Mountain\n1 Invented Card Name\n`);
  await p.click('#btnDoImport');
  await p.waitForTimeout(6000);
  await p.screenshot({path: '/tmp/claude-0/shots/d2-deck.png'});
  const rows = await p.$$('#deckCards .crow');
  console.log('rows', rows.length, await p.textContent('#deckCards'));
  // open edition sheet on Sol Ring
  for (const r of rows) { if ((await r.textContent()).includes('Lightning Bolt')) { await r.click(); break; } }
  await p.waitForTimeout(5000);
  await p.screenshot({path: '/tmp/claude-0/shots/d3-edition.png'});
  console.log('count', await p.textContent('#pcount'));
  await p.click('#pf .chip[data-f="old"]');
  await p.waitForTimeout(500);
  const first = await p.$('#pgrid .p'); if (first) await first.click();
  await p.screenshot({path: '/tmp/claude-0/shots/d4-edition-old.png'});
  await p.click('#puse');
  await p.waitForTimeout(800);
  await p.screenshot({path: '/tmp/claude-0/shots/d5-after.png'});
  console.log('errors', errs);
  await b.close();
})();
