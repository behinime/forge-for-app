// Lands and artifacts that tap a creature for mana, and the bug button. DevServer running, then: P=8771 node tapland.js undo,autosel,bug
const { chromium } = require('playwright');
const PORT=process.env.P||8771;
const B="humanbattlefield=Survivors' Encampment;", M='Magda, Brazen Outlaw;Dwarven Grunt';
const sc={ undom:`humanhand=Dwarven Bloodboiler
${B}Mountain;Mountain;${M}`, bug:`humanhand=Shock
${B}${M}`, autosel:`humanhand=Dwarven Bloodboiler
${B}Mountain;Mountain;${M}`, mix:`humanhand=Robber of the Rich
${B}Mountain;${M}`, mixauto:`humanhand=Ember Hauler
${B}Mountain;Mountain;${M}`, one:`humanhand=Goblin Guide
${B}Mountain;${M}`,tes:`humanhand=Goblin Guide
${B}t:Treasure;${M}`, undo:`humanhand=Dwarven Bloodboiler
${B}Mountain;Mountain;${M}`, autogen:`humanhand=Metallic Mimic
${B}Mountain;${M}`, nocre:`humanhand=Dwarven Bloodboiler
${B}Mountain;Mountain;Magda, Brazen Outlaw|Tapped`, free:`humanhand=Shock
${B}${M}`, sick:`humanhand=Shock
${B}Magda, Brazen Outlaw|SummonSick;Dwarven Grunt|Tapped`, autoone:`humanhand=Ragavan, Nimble Pilferer
${B}${M}`, autotwo:`humanhand=Dwarven Bloodboiler
${B}Mountain;Mountain;${M}`, manone:`humanhand=Ragavan, Nimble Pilferer
${B}${M}`, gen:`humanhand=Metallic Mimic
${B}Mountain;${M}`};
(async()=>{const b=await chromium.launch(); 
for(const name of (process.argv[2]||'cast,two,free').split(',')){ console.log('=====',name);
const p=await b.newPage({viewport:{width:412,height:892}}); p.on('pageerror',e=>console.log('ERR',e));
await p.goto('http://127.0.0.1:'+PORT+'/'); await p.waitForTimeout(1000);
for(let i=0;i<60&&await p.$eval('#btnPlay',e=>e.disabled);i++) await p.waitForTimeout(500);
await p.$eval('#btnPlay',e=>e.click());
for(let k=0;k<30;k++){await p.waitForTimeout(500); const m=await p.textContent('#pmsg'),b1=await p.textContent('#b1'); if(/Inizia|Tieni/i.test(b1)){await p.click('#b1');continue;} if(/verde|passa|istantan/i.test(m)) break;}
const st=`ActivePlayer=human
ActivePhase=main1
HumanLife=20
AILife=20
${name==='sick'?'':'removesummoningsickness=true\n'}humangraveyard=
${sc[name]}
humanlibrary=Mountain;Mountain;Mountain;Mountain
aihand=
aibattlefield=Grizzly Bears
ailibrary=Forest;Forest;Forest;Forest
humancommand=
aicommand=Marwyn, the Nurturer|IsCommander
`;
await p.evaluate(async t=>{await fetch('/api/call',{method:'POST',body:JSON.stringify({fn:'state',text:t})})},st); await p.waitForTimeout(1800);
let n=0; const say=async l=>{ const s=await p.evaluate(()=>{const f=q=>[...document.querySelectorAll(q)].map(e=>(e.innerText||'').split('\n')[0]+'{'+e.className.replace(/\bcd\b|c[A-Z]\b/g,'').trim()+'}').join(' ; '); const tp=()=>[...document.querySelectorAll('#myField .tapw .cd')].map(e=>(e.innerText||'').split('\n')[0]).join(','); const t=q=>(document.querySelector(q)?.innerText||'').replace(/\s+/g,' '); return 'MSG '+t('#pmsg')+' | b1 '+t('#b1')+' b2 '+t('#b2')+'\n   mano '+f('#hand .cd')+'\n   campo '+f('#myField .cd')+'\n   TAPPATE '+tp()+' PILA '+t('#stack')+'\n   barra '+t('#myBar')+(document.querySelector('#sheet.on')?'\n   FOGLIO '+t('#sheetBody').slice(0,400):'');}); console.log('-- '+l+'\n   '+s); await p.screenshot({path:'enc-'+name+(n++)+'.png'}); };
const tap=async(q,re)=>{ const ok=await p.evaluate(([q,re])=>{const e=[...document.querySelectorAll(q)].find(x=>new RegExp(re,'i').test(x.innerText)); if(e) e.click(); return !!e;},[q,re]); await p.waitForTimeout(1100); await say('tocco '+re+(ok?'':' (NON TROVATO)')); };
await p.waitForTimeout(1500); for(let i=0;i<5&&/risolvere/.test(await p.textContent('#b1'));i++){await say('pila iniziale');await p.click('#b1');await p.waitForTimeout(900);} await say('inizio');
const L='Accamp', A2='2\\s*⟳';
if(name==='free'||name==='sick'){ await tap('#myField .cd',L); await tap('#sheet.on .opt','TAPpa una'); await tap('#myField .cd','Magda'); if(await p.$('#sheet.on')) await tap('#sheet.on .opt','Rosso'); await p.waitForTimeout(800); await say('dopo'); await p.click('#b1').catch(()=>{}); await p.waitForTimeout(900); await say('ok'); }
if(name==='autoone'){ await tap('#hand .cd','Ragavan'); await tap('#b1','.'); await p.waitForTimeout(800); await say('dopo auto'); }
if(name==='autotwo'){ await tap('#hand .cd','Bloodboiler|Istigatore'); await tap('#b1','.'); await p.waitForTimeout(800); await say('dopo auto'); }
if(name==='manone'){ await tap('#hand .cd','Ragavan'); await tap('#myField .cd',L); await tap('#myField .cd','Energumeno'); await p.waitForTimeout(800); await say('dopo'); }
if(name==='gen'){ await tap('#hand .cd','Mimic'); await tap('#myField .cd',L); if(await p.$('#sheet.on')) await tap('#sheet.on .opt','TAPpa una'); await tap('#myField .cd','Energumeno'); if(await p.$('#sheet.on')) await tap('#sheet.on .opt','Rosso'); await p.waitForTimeout(800); await say('dopo'); }
if(name==='undo'||name==='undom'){ await tap('#hand .cd','Bloodboiler|Istigatore'); await tap('#myField .cd',L); await tap('#myField .cd','Energumeno'); await p.click('#b2'); await p.waitForTimeout(1200); await say('annullata'); if(name==='undom'){ await tap('#hand .cd','.'); await tap('#b1','Auto'); await tap('#myField .cd','Magda'); await say('rilanciata'); } await tap('#b1','Passa|risolvere'); await tap('#hand .cd','Bloodboiler|Istigatore'); await tap('#b1','.'); await say('rilanciata auto');  }
if(name==='autogen'){ await tap('#hand .cd','Mimic'); await tap('#b1','.'); await p.waitForTimeout(800); await say('dopo auto'); }
if(name==='nocre'){ await tap('#hand .cd','Bloodboiler|Istigatore'); await tap('#myField .cd',L); }
if(name==='mix'){ await tap('#hand .cd','Compagno|Fellow|Sprint|Robber'); await say('x'); if(await p.$('#sheet.on')) await tap('#sheet.on .opt','normal'); await tap('#myField .cd',L); await tap('#sheet.on .opt','TAPpa una'); await tap('#myField .cd','Energumeno'); await say('dopo'); await tap('#b1','Auto'); }
if(name==='mixauto'||name==='tes'||name==='one'){ await tap('#hand .cd','.'); await tap('#b1','Auto'); }
if(name==='bug'){ await p.click('#bugBtn'); await p.waitForTimeout(300); await p.fill('#bugTxt','La terra non dà mana'); await p.screenshot({path:'bug1.png'}); await p.click('#bugYes'); await p.waitForTimeout(700); await say('dopo bug');
 await tap('#myField .cd',L); await p.screenshot({path:'bug2.png'}); await p.click('#bugFab'); await p.waitForTimeout(300); await p.screenshot({path:'bug3.png'}); await p.click('#bugYes'); await p.waitForTimeout(700); await say('dopo secondo');
 await p.setViewportSize({width:360,height:740}); await p.waitForTimeout(400); await p.screenshot({path:'bug4.png'}); }
if(name==='autosel'){ await tap('#hand .cd','Bloodboiler|Istigatore'); await tap('#b1','Auto'); await tap('#myField .cd','Energumeno'); await p.waitForTimeout(700); await say('dopo scelta'); await p.click('#b1'); await p.waitForTimeout(900); await say('risolta'); }
await say('fine'); await p.close(); } await b.close();})();
