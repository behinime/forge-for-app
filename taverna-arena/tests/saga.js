const { chromium } = require('playwright');
(async()=>{const b=await chromium.launch(); const p=await b.newPage({viewport:{width:412,height:892}}); const er=[]; p.on('pageerror',e=>er.push(String(e)));
await p.goto('http://127.0.0.1:8771/'); await p.waitForTimeout(1500);
for(let i=0;i<60&&await p.$eval('#btnPlay',e=>e.disabled);i++) await p.waitForTimeout(500);
await p.$eval('#btnPlay',e=>e.click());
// mulligan once, then keep
let mull=0; for(let k=0;k<40;k++){await p.waitForTimeout(700); const m=(await p.textContent('#pmsg')).trim(), b2=(await p.textContent('#b2')).trim(), b1=(await p.textContent('#b1')).trim();
 const sh=await p.$('#sheet.on'); if(sh){console.log('sheet',(await p.textContent('#sheetBody')).slice(0,120)); await p.screenshot({path:'sheet.png'});}
 if(/Mulligan/i.test(b2)&&!mull){mull=1;console.log('mulligan');await p.click('#b2');continue;} if(/Inizia|Tieni/i.test(b1)){await p.click('#b1');continue;}
 if(/fondo/i.test(m)&&mull==1){ await p.$eval('#hand .cd',e=>e.click()); await p.waitForTimeout(500); await p.click('#b1'); mull=2; continue;}
 if(/verde|passa/i.test(m)) break;}
const st=`ActivePlayer=human
ActivePhase=upkeep
HumanLife=20
AILife=20
humanhand=Shock
humangraveyard=
humanbattlefield=Summon: Bahamut|Counters:LORE=1;Mountain;Mountain
humanlibrary=Ponder;Divination;Opt;Brainstorm;Mountain;Island;Swamp;Plains;Forest;Mountain
aihand=
aibattlefield=Mountain;Grizzly Bears;Memnite
ailibrary=Mountain;Mountain;Mountain;Mountain;Mountain;Mountain;Mountain
humancommand=Krenko, Mob Boss|IsCommander
aicommand=Muxus, Goblin Grandee|IsCommander
`;
await p.evaluate(async t=>{await fetch('/api/call',{method:'POST',body:JSON.stringify({fn:'state',text:t})})},st); await p.waitForTimeout(2500);
let last='',shots=0; const t0=Date.now(); while(Date.now()-t0<75000){ const m=(await p.textContent('#pmsg')).replace(/\s+/g,' ').trim(), s=(await p.textContent('#stack')).replace(/\s+/g,' ').trim(), ph=await p.$$eval('#phases .on',a=>a.map(e=>e.textContent).join()), h=await p.$$eval('#hand .cd',a=>a.length);
 const sh=await p.$('#sheet.on')?(await p.textContent('#sheetBody')).replace(/\s+/g,' ').slice(0,200):''; const l=[ph,'mano '+h,m.slice(0,150),'PILA '+s.slice(0,200),sh].join(' | '); if(l!==last){console.log(l);last=l;} if(/Bahamut|Distruggi|Pesca due|Megaflare/.test(s)&&shots<4) await p.screenshot({path:'st'+(shots++)+'.png'});
 if(sh){const o=await p.$('#sheet.on #anone, #sheet.on #aok'); if(o) await o.click().catch(()=>{});}
 else { if(/bersaglio/i.test(m)){ const c=await p.$('#oppField .cd.sel, #oppField .sel, #oppField .act'); if(c) await c.evaluate(e=>e.click()); await p.waitForTimeout(400);} if(!(await p.$eval('#b1',e=>e.disabled))) await p.click('#b1',{timeout:2000}).catch(()=>{}); }
 await p.waitForTimeout(500);} console.log('errori',er); await b.close();})();
