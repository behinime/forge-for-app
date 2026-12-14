// Phase 2-3 scenarios: combat and readable choices. Usage: node p2.js PORT [names]
const { chromium } = require('playwright');
const PORT = process.argv[2] || 8765;
const base = (s, active = 'human') => `ActivePlayer=${active}
ActivePhase=upkeep
HumanLife=20
removesummoningsickness=true
AILife=20
aigraveyard=
humangraveyard=
ailibrary=Mountain;Mountain;Mountain;Mountain;Mountain;Mountain
humanlibrary=Island;Island;Island;Island;Island;Island
humancommand=Muxus, Goblin Grandee|IsCommander
aicommand=Krenko, Tin Street Kingpin|IsCommander
` + s;
const SC = {
  attackpw: base(`humanhand=
humanbattlefield=Grizzly Bears|SummonSick:False;Serra Angel|SummonSick:False;Mountain
aihand=
aibattlefield=Jace Beleren|Counters:LOYALTY=3;Mountain`),
  block: base(`humanhand=Giant Growth
humanbattlefield=Grizzly Bears|SummonSick:False;Llanowar Elves|SummonSick:False;Forest;Forest
aihand=
aibattlefield=Colossal Dreadmaw|SummonSick:False;Serra Angel|SummonSick:False;Hill Giant|SummonSick:False;Mountain`, 'ai'),
  modes: base(`humanhand=Kolaghan's Command;Arc Lightning;Mulldrifter
humanbattlefield=Mountain;Mountain;Mountain;Swamp;Swamp;Island;Island;Island
aihand=Island;Island
aibattlefield=Hill Giant;Mountain`),
};
(async () => {
  const which = process.argv.slice(3);
  const b = await chromium.launch({proxy: {server: process.env.HTTPS_PROXY, bypass: '127.0.0.1,localhost'}});
  for (const name of (which.length ? which : Object.keys(SC))) {
    const p = await b.newPage({viewport: {width: 412, height: 892}});
    const errs = []; p.on('pageerror', e => errs.push('PAGEERR ' + e.message));
    await p.addInitScript(() => { window.__asks = []; Object.defineProperty(window, 'onArena', {configurable: true, set(f) { this._oa = f; }, get() { return raw => { try { const m = JSON.parse(raw); if (m.t === 'ask') window.__asks.push(m.kind + ' | ' + m.title + ' | ' + JSON.stringify((m.options || []).map(x => x.label)).slice(0, 300)); } catch (e) {} return this._oa(raw); }; }}); });
    const W = ms => p.waitForTimeout(ms);
    const st = async l => console.log(' ', l, '|', (await p.textContent('#pmsg')).replace(/\s+/g, ' ').slice(0, 110), '| b1', await p.textContent('#b1'), '| sheet', await p.$('#sheet.on') ? (await p.textContent('#sheetBody')).replace(/\s+/g, ' ').slice(0, 260) : 'no');
    const click = async (sel, re) => { for (const e of await p.$$(sel)) if (!re || re.test(await e.textContent())) { await e.click({force: true}); return true; } return false; };
    const cls = async sel => p.$$eval(sel, es => es.map(e => (e.querySelector('.cd') || e).className.replace('cd ', '') + ':' + e.textContent.replace(/\s+/g, ' ').slice(0, 40)));
    console.log('== ' + name);
    await p.goto('http://127.0.0.1:' + PORT + '/'); await W(2000);
    await p.click('#btnPlay');
    for (let i = 0; i < 60; i++) { await W(400); const t = await p.textContent('#pmsg'); if (/tenere/i.test(t)) { await p.click('#b1'); break; } if (/iniziare o pescare/.test(t)) { await p.click('#b1'); await W(800); } }
    for (let i = 0; i < 80; i++) { await W(400); if (/Tocca una carta|Tocca a te|Turno dell/.test(await p.textContent('#pmsg'))) break; if (await p.$('#sheet.on')) { const n = await p.$('#anone, #aok, #akeep'); if (n) await n.click(); } }
    await p.evaluate(s => fetch('/api/call', {method: 'POST', body: JSON.stringify({fn: 'state', text: s})}), SC[name]);
    await W(1200); await p.click('#b1'); await W(2500);
    await st('start');
    if (name === 'attackpw') {
      await p.click('#b1'); await W(2000); await st('attack prompt');
      console.log('  opp field', await cls('#oppField .cd'), '| opp bar', await p.getAttribute('#oppBar', 'class'));
      await click('#oppField .cd', /Jace/); await W(1000);
      await click('#myField .cd', /Orso|Grizzly/); await W(1000);
      await st('declared');
      console.log('  my field', await cls('#myField .cd'));
      await p.click('#b1'); await W(2500); await st('after attack');
      console.log('  opp field', await cls('#oppField .cd'));
    }
    if (name === 'block') {
      for (let i = 0; i < 30; i++) { await W(500); const t = await p.textContent('#pmsg'); if (/blocc/i.test(t)) break; if (/Turno dell|Tocca a te|Combattimento/.test(t)) await p.click('#b1'); }
      await st('block prompt');
      console.log('  opp field', await cls('#oppField .cd'));
      await click('#oppField .cd', /Gigante|Hill Giant/); await W(1000);
      await click('#myField .cd', /Orso|Grizzly/); await W(1000);
      await st('after picks');
      console.log('  my field', await cls('#myField .cd'));
      await p.click('#b1'); await W(2500); await st('after blocks');
      console.log('  hand', await cls('#hand .cd'));
    }
    if (name === 'modes') {
      await click('#hand .cd', /Kolaghan/); await W(1500); await st('command');
      console.log('  asks', await p.evaluate(() => window.__asks)); console.log('  full prompt', (await p.textContent('#pmsg')).slice(0, 600)); await p.screenshot({path: '/tmp/claude-0/shots/kc.png'});
      const n = await p.$('#anone'); if (n) await n.click(); await W(500);
      for (let i = 0; i < 3; i++) if (/Annulla/.test(await p.textContent('#b2'))) { await p.click('#b2'); await W(800); }
      await click('#hand .cd', /Vagabondo|Mulldrifter/); await W(1500); await st('mulldrifter');
      const n2 = await p.$('#anone'); if (n2) await n2.click(); await W(500);
      await click('#hand .cd', /Arco|Arc Lightning/); await W(1500); await st('arc');
      await click('#oppField .cd', /Gigante|Hill/); await W(600); await click('#oppBar'); await W(600);
      if (/OK/.test(await p.textContent('#b1'))) { await p.click('#b1'); await W(1500); }
      await st('split');
      if (await p.$('#dist')) {
        for (let i = 0; i < 4; i++) await (await p.$$('#dist button'))[0].click();
        for (let i = 0; i < 4; i++) await (await p.$$('#dist button'))[3].click();
        console.log('  split msg', await p.textContent('#dleft'), '| ok disabled', await p.$eval('#dok', e => e.disabled));
      }
    }
    console.log('  errors', errs);
    await p.close();
  }
  await b.close();
})();
