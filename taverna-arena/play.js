const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch({proxy: {server: process.env.HTTPS_PROXY, bypass: '127.0.0.1,localhost'}});
  const p = await b.newPage({viewport: {width: 412, height: 892}, deviceScaleFactor: 1});
  const errs = [];
  p.on('console', m => { if (m.type() === 'error' && !/Failed to load resource/.test(m.text())) errs.push(m.text()); });
  p.on('pageerror', e => errs.push('PAGEERR ' + e.message));
  await p.goto('http://127.0.0.1:8765/');
  await p.waitForTimeout(2500);
  await p.screenshot({path: '/tmp/claude-0/shots/01-home.png'});
  await p.click('#btnPlay');
  let shot = 2, steps = 0;
  const maxSteps = +(process.argv[2] || 400);
  while (steps++ < maxSteps) {
    await p.waitForTimeout(350);
    if (await p.$('.over')) { await p.screenshot({path: '/tmp/claude-0/shots/99-over.png'}); console.log('GAME OVER', await p.textContent('.over h2')); break; }
    const sheetOn = await p.$('#sheet.on');
    if (sheetOn) {
      if (shot < 12 && Math.random() < 0.5) await p.screenshot({path: `/tmp/claude-0/shots/${String(shot++).padStart(2, '0')}-ask.png`});
      const t = await p.textContent('#sheetBody .sh-head h2').catch(() => '');
      console.log('ASK', t.slice(0, 80));
      if (await p.$('#sheetBody .sh-foot [data-i]')) { await p.click('#sheetBody .sh-foot [data-i]'); continue; }
      const opt = await p.$('#sheetBody .cwrap, #sheetBody .opt');
      if (opt) await opt.click({timeout: 5000}).catch(async e => { await p.screenshot({path: "/tmp/claude-0/shots/fail.png"}); console.log("CLICKFAIL", (await p.innerHTML("#sheetBody")).slice(0, 1500)); throw e; });
      const ok = await p.$('#aok:not([disabled]), #dok:not([disabled]), #akeep, #anone');
      if (ok) await ok.click();
      continue;
    }
    const r = Math.random();
    const sel = await p.$$('#scrGame .cd.sel, .pbar.sel');
    const act = await p.$$('#hand .cd.act, #myField .cd.act, #myBar .cd.act');
    if (sel.length && r < 0.6) { await sel[Math.floor(Math.random() * sel.length)].click({force: true}); continue; }
    if (act.length && r < 0.5) { await act[Math.floor(Math.random() * act.length)].click({force: true}); continue; }
    const b1 = await p.$('#b1:not([disabled]):not(.hide)');
    if (b1) {
      if (shot < 12 && Math.random() < 0.15) await p.screenshot({path: `/tmp/claude-0/shots/${String(shot++).padStart(2, '0')}-board.png`});
      await b1.click(); continue;
    }
    const b2 = await p.$('#b2:not([disabled]):not(.hide)');
    if (b2 && Math.random() < 0.3) await b2.click();
    if (await p.$('#zoom.on')) await p.click('#zoom');
  }
  await p.screenshot({path: '/tmp/claude-0/shots/98-last.png'});
  console.log('steps', steps, 'errors', errs.slice(0, 10));
  await b.close();
})();
