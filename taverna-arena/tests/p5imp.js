// v0.9 import scenarios: MTGO trailing newline, SB with a non-commander, partner pair, Rendi comandante. Usage: node p5imp.js PORT
const { chromium } = require('playwright');
const PORT = process.argv[2] || 8765;
const filler = Array.from({length: 30}, (_, i) => '1 ' + ['Sol Ring', 'Lightning Bolt', 'Counterspell', 'Grizzly Bears', 'Hill Giant', 'Shock', 'Giant Growth', 'Llanowar Elves', 'Brainstorm', 'Ponder'][i % 10]).slice(0, 10).join('\n') + '\n20 Mountain\n20 Island';
const T = {
  mtgoTrailing: filler + '\n\n1 Krenko, Tin Street Kingpin\n',
  sbNonCmdr: filler + '\nSB: 1 Sol Ring\nSB: 1 Krenko, Tin Street Kingpin\n',
  partners: filler + '\n\n1 Thrasios, Triton Hero\n1 Tymna the Weaver\n',
  noDeckHdr: 'Commander\n1 Krenko, Tin Street Kingpin\n\n1 Sol Ring\n1 Lightning Bolt\n42 Mountain\n42 Island\n',
  typeHdrs: 'Commander (1)\n1 Krenko, Tin Street Kingpin\nArtifacts (3)\n1 Sol Ring\n1 Mind Stone\n1 Arcane Signet\nLands (80)\n40 Mountain\n40 Island\n',
  plainNames: 'Sol Ring\nLightning Bolt\nCounterspell\nBrainstorm\nPonder\nKrenko, Tin Street Kingpin\n',
  sbNoPair: filler + '\n1 Muxus, Goblin Grandee\nSB: 1 Krenko, Tin Street Kingpin\n',
};
(async () => {
  const b = await chromium.launch({proxy: {server: process.env.HTTPS_PROXY, bypass: '127.0.0.1,localhost'}});
  const p = await b.newPage({viewport: {width: 412, height: 892}});
  const errs = []; p.on('pageerror', e => errs.push(String(e)));
  await p.route(/scryfall/, r => r.abort());
  await p.goto('http://127.0.0.1:' + PORT + '/'); await p.waitForTimeout(2500);
  for (const [k, text] of Object.entries(T)) {
    await p.$eval('#btnImport', e => e.click()); await p.waitForTimeout(300);
    await p.fill('#impName', k); await p.fill('#impText', text);
    await p.$eval('#btnDoImport', e => e.click());
    for (let i = 0; i < 40; i++) { await p.waitForTimeout(300); if (await p.evaluate(n => JSON.parse(localStorage.getItem('ta_decks_v1')).some(d => d.name === n), k)) break; }
    const d = await p.evaluate(n => JSON.parse(localStorage.getItem('ta_decks_v1')).find(d => d.name === n), k);
    console.log(k, '| cmdr:', d.cards.filter(c => c.cmdr).map(c => c.n).join(' + '), '| cards', d.cards.reduce((a, c) => a + c.q, 0), '| SolRing', d.cards.filter(c => c.n === 'Sol Ring').map(c => c.q).join(','));
  }
  // Rendi comandante on the last imported deck (sbNoPair: Krenko commander, Muxus is not a partner)
  await p.waitForTimeout(1500);
  const tap = async re => { const els = await p.$$('#scrDeck *'); for (const e of els) { const t = (await e.evaluate(x => x.children.length ? '' : x.textContent)) || ''; if (re.test(t)) { await e.click({force: true}); return true; } } return false; };
  console.log('screen has deck', await p.$eval('#deckTitle', e => e.textContent));
  const openCard = async re => { for (const e of await p.$$('#deckCards .crow')) if (re.test(await e.textContent())) { await e.click({force: true}); await p.waitForTimeout(500); return true; } return false; };
  const closeS = async () => { await p.$eval('#sheet [data-close]', e => e.click()).catch(() => {}); await p.waitForTimeout(400); };
  await openCard(/Sol Ring/); console.log('  Sol Ring: Rendi comandante offered', !!(await p.$('#cMk'))); await closeS();
  await openCard(/Muxus/); console.log('  Muxus (in deck?) offered', !!(await p.$('#cMk')));
  if (await p.$('#cMk')) { await p.$eval('#cMk', e => e.click()); await p.waitForTimeout(1500); }
  console.log('  after: cmdr', await p.evaluate(() => JSON.parse(localStorage.getItem('ta_decks_v1')).find(d => d.name === 'sbNoPair').cards.filter(c => c.cmdr).map(c => c.n)));
  console.log('errors', errs);
  await b.close();
})();
