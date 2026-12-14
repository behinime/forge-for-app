const { chromium } = require('playwright');
const fs = require('fs');
(async () => {
  const b = await chromium.launch({proxy: {server: process.env.HTTPS_PROXY, bypass: '127.0.0.1,localhost'}});
  const p = await b.newPage({viewport: {width: 412, height: 892}});
  const errs = []; p.on('pageerror', e => errs.push('PAGEERR ' + e.message));
  p.on('console', m => { if (m.type() === 'error' && !/Failed to load resource/.test(m.text())) errs.push(m.text()); });
  const S = n => p.screenshot({path: '/tmp/claude-0/shots/m' + n + '.png'});
  await p.goto('http://127.0.0.1:8765/'); await p.waitForTimeout(1500);
  await p.click('#goDecks'); await p.waitForTimeout(800);
  await p.click('#btnImport'); await p.fill('#impName', 'Muxus'); await p.fill('#impText', fs.readFileSync('/tmp/claude-0/t/list.txt', 'utf8'));
  await p.click('#btnDoImport'); await p.waitForTimeout(10000);
  await S('1-deck');
  console.log('kicker', await p.textContent('#deckKicker'));
  console.log('sections', (await p.$$eval('#deckCards .sec', e => e.map(x => x.textContent))).join(' | '));
  console.log('has firesinger', (await p.textContent('#deckCards')).includes('Firesinger'));
  // replace Goblin King with Goblin Lord? -> Goblin Bushwhacker
  for (const r of await p.$$('#deckCards .crow')) if ((await r.textContent()).includes('Goblin King')) { await r.click(); break; }
  await p.waitForTimeout(400); await S('2-cardsheet');
  await p.click('#cRep'); await p.fill('#sq', 'goblin bushw'); await p.waitForTimeout(1500); await S('3-search');
  await p.click('#sres .opt'); await p.waitForTimeout(2500);
  console.log('replaced', (await p.textContent('#deckCards')).includes('Goblin Bushwhacker'), !(await p.textContent('#deckCards')).includes('Goblin King'));
  // mountain qty
  for (const r of await p.$$('#deckCards .crow')) if ((await r.textContent()).includes('Mountain')) { await r.click(); break; }
  await p.waitForTimeout(300); await p.click('#cMinus'); console.log('qty', await p.textContent('#cQ')); await p.click('[data-close]');
  console.log('kicker2', await p.textContent('#deckKicker'));
  // rename via menu
  await p.click('#deckMenu'); await p.waitForTimeout(300); await p.click('#mRename'); await p.waitForTimeout(300);
  await p.fill('#rnName', 'Goblin di Muxus'); await S('4-rename'); await p.click('#rnOk');
  console.log('title', await p.textContent('#deckTitle'));
  await p.click('#scrDeck [data-back]'); await p.waitForTimeout(3000);
  await S('5-list');
  console.log('count', await p.textContent('#deckCount'), await p.$$eval('#deckList .deck b', e => e.map(x => x.textContent)));
  await p.click('#deckSort [data-s="name"]'); console.log('byname', await p.$$eval('#deckList .deck b', e => e.map(x => x.textContent)));
  await p.click('#deckColors [data-c="G"]'); await p.waitForTimeout(200); console.log('green', await p.$$eval('#deckList .deck b', e => e.map(x => x.textContent)), await p.textContent('#deckCount'));
  await S('6-filter');
  await p.click('#deckColorsClr');
  // duplicate and delete from list
  await p.click('#deckList .deck .dm'); await p.waitForTimeout(300); await p.click('#mDup'); await p.waitForTimeout(300);
  console.log('after dup', await p.textContent('#deckCount'));
  const dms = await p.$$('#deckList .deck .dm'); await dms[0].click(); await p.waitForTimeout(300); await p.click('#mDel'); await p.waitForTimeout(300); await S('7-del'); await p.click('#mDelOk'); await p.waitForTimeout(300);
  console.log('after del', await p.textContent('#deckCount'));
  console.log('errors', errs);
  await b.close();
})();
