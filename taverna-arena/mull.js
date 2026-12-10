const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch({proxy: {server: process.env.HTTPS_PROXY, bypass: '127.0.0.1,localhost'}});
  const p = await b.newPage({viewport: {width: 412, height: 892}});
  const errs = []; p.on('pageerror', e => errs.push('PAGEERR ' + e.message));
  await p.goto('http://127.0.0.1:8765/'); await p.waitForTimeout(2000);
  await p.click('#btnPlay');
  for (let i = 0; i < 40; i++) { await p.waitForTimeout(400); const t = await p.textContent('#pmsg'); if (/tenere/i.test(t)) break; if (/iniziare o pescare/.test(t)) { await p.click('#b1'); await p.waitForTimeout(800); } }
  console.log('prompt0', await p.textContent('#pmsg'), '| b1', await p.textContent('#b1'), '| b2', await p.textContent('#b2'));
  await p.click('#b2');
  await p.waitForTimeout(1500);
  console.log('prompt', await p.textContent('#pmsg'));
  console.log('hand sel', (await p.$$('#hand .cd.sel')).length, 'hand', (await p.$$('#hand .cd')).length);
  await p.screenshot({path: '/tmp/claude-0/shots/mull1.png'});
  const sel = await p.$$('#hand .cd.sel'); if (sel[0]) await sel[0].click({force: true});
  await p.waitForTimeout(800);
  console.log('after click prompt', await p.textContent('#pmsg'), 'hi', (await p.$$('#hand .cd.hi')).length);
  await p.screenshot({path: '/tmp/claude-0/shots/mull2.png'});
  const b1 = await p.$('#b1:not([disabled])'); console.log('b1', b1 && await b1.textContent());
  if (b1) await b1.click(); await p.waitForTimeout(1500);
  console.log('after ok prompt', await p.textContent('#pmsg'), 'hand', (await p.$$('#hand .cd')).length);
  await p.waitForTimeout(3000); console.log('later', await p.textContent('#pmsg'), 'b1', await p.textContent('#b1'), 'hand', (await p.$$('#hand .cd')).length); await p.screenshot({path: '/tmp/claude-0/shots/mull3.png'});
  console.log(errs); await b.close();
})();
