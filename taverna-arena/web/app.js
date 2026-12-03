/* Taverna Arena: web UI for Forge's engine (Duel Commander vs AI). */
(() => {
'use strict';
const $ = (s, r = document) => r.querySelector(s);
const $$ = (s, r = document) => Array.from(r.querySelectorAll(s));
const esc = s => String(s == null ? '' : s).replace(/[&<>"]/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]));
const LS = {
  get(k, d) { try { const v = localStorage.getItem(k); return v ? JSON.parse(v) : d; } catch (e) { return d; } },
  set(k, v) { try { localStorage.setItem(k, JSON.stringify(v)); } catch (e) {} }
};

/* ------------------------------------------------------------------ bridge */
const isAndroid = !!window.Arena;
let engineReady = false;
const Bridge = isAndroid ? {
  prepare() { Arena.prepare(); },
  start(my, ai, prof) { Arena.start(my, ai, prof); },
  action(o) { Arena.action(JSON.stringify(o)); },
  cardInfo(names) { return Promise.resolve(JSON.parse(Arena.cardInfo(JSON.stringify(names)))); }
} : {
  prepare() { setTimeout(() => window.onReady('motore di prova'), 50); this.poll(); },
  post(o) { return fetch('/api/call', {method: 'POST', body: JSON.stringify(o)}); },
  start(my, ai, prof) { this.post({fn: 'start', my, ai, profile: prof}); },
  action(o) { this.post({fn: 'action', json: JSON.stringify(o)}); },
  cardInfo(names) { return this.post({fn: 'cardInfo', names: JSON.stringify(names)}).then(r => r.json()); },
  async poll() {
    for (;;) {
      try { const r = await fetch('/api/poll'); const arr = await r.json(); for (const m of arr) window.onArena(JSON.stringify(m)); }
      catch (e) { await new Promise(r => setTimeout(r, 1000)); }
    }
  }
};
window.onStatus = s => { $('#engineStatus').textContent = s; $('#playSub').textContent = s; };
window.onReady = s => { engineReady = true; $('#engineStatus').textContent = ''; renderHome(); };
window.onError = s => { $('#engineStatus').textContent = 'Errore del motore: ' + s.split('\n')[0]; console.error(s); };
window.onArena = raw => { try { handle(JSON.parse(raw)); } catch (e) { console.error(e, raw); } };
window.handleAndroidBack = () => {
  if ($('#zoom').classList.contains('on')) { closeZoom(); return true; }
  if ($('#sheet').classList.contains('on') && !sheetLocked) { closeSheet(); return true; }
  if (cur === 'scrGame') { confirmLeave(); return true; }
  if (cur !== 'scrHome') { back(); return true; }
  return false;
};

/* ------------------------------------------------------------------ navigation */
let cur = 'scrHome'; const hist = [];
function show(id, push = true) {
  if (push && cur !== id) hist.push(cur);
  $$('.screen').forEach(s => s.classList.toggle('is-active', s.id === id));
  cur = id;
}
function back() { show(hist.pop() || 'scrHome', false); if (cur === 'scrHome') renderHome(); if (cur === 'scrDecks') renderDecks(); }
$$('[data-back]').forEach(b => b.onclick = back);
function toast(msg, ms = 2600) { const t = $('#toast'); t.textContent = msg; t.classList.add('on'); clearTimeout(toast.t); toast.t = setTimeout(() => t.classList.remove('on'), ms); }

/* ------------------------------------------------------------------ data */
let decks = LS.get('ta_decks_v1', null);
if (!decks) { decks = (window.SAMPLE_DECKS || []).map(d => ({...d, sample: true})); LS.set('ta_decks_v1', decks); }
const settings = Object.assign({mine: decks[0] && decks[0].id, ai: decks[1] && decks[1].id, level: 'Default'}, LS.get('ta_settings_v1', {}));
let history = LS.get('ta_hist_v1', []);
const saveDecks = () => LS.set('ta_decks_v1', decks);
const saveSettings = () => LS.set('ta_settings_v1', settings);
const deckById = id => decks.find(d => d.id === id);
const cmdrOf = d => (d.cards.find(c => c.cmdr) || {}).n || '';
const deckCount = d => d.cards.reduce((a, c) => a + c.q, 0);

/* ------------------------------------------------------------------ scryfall */
const SF = 'https://api.scryfall.com';
const sleep = ms => new Promise(r => setTimeout(r, ms));
function sfImages(c) {
  const f = c.card_faces && !c.image_uris ? c.card_faces[0] : c;
  const iu = f.image_uris || c.image_uris || {};
  return {img: iu.normal || '', art: iu.art_crop || '', small: iu.small || ''};
}
async function sfCollection(cards) {
  // cards: deck entries; fills img/art/type info using set+number when known, name otherwise
  for (let i = 0; i < cards.length; i += 75) {
    const chunk = cards.slice(i, i + 75);
    const ids = chunk.map(c => c.set && c.num ? {set: c.set.toLowerCase(), collector_number: c.num} : {name: c.n.split(' // ')[0]});
    try {
      const r = await fetch(SF + '/cards/collection', {method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify({identifiers: ids})});
      const j = await r.json();
      const byName = {}; (j.data || []).forEach(c => { byName[c.name.toLowerCase()] = c; byName[c.name.split(' // ')[0].toLowerCase()] = c; if (c.set) byName[c.set + '/' + c.collector_number] = c; });
      for (const c of chunk) {
        const hit = (c.set && c.num && byName[c.set.toLowerCase() + '/' + c.num]) || byName[c.n.toLowerCase()] || byName[c.n.split(' // ')[0].toLowerCase()];
        if (hit) { Object.assign(c, sfImages(hit)); c.type = hit.type_line || (hit.card_faces && hit.card_faces[0].type_line) || ''; if (!c.set) { c.dset = hit.set.toUpperCase(); c.dnum = hit.collector_number; } }
      }
    } catch (e) { console.warn('scryfall', e); }
    await sleep(120);
  }
}
async function sfPrints(name) {
  let url = SF + '/cards/search?unique=prints&order=released&dir=desc&q=' + encodeURIComponent('!"' + name.split(' // ')[0] + '"');
  const out = [];
  while (url && out.length < 400) {
    const r = await fetch(url); const j = await r.json();
    (j.data || []).forEach(c => out.push({set: c.set.toUpperCase(), setName: c.set_name, num: c.collector_number, year: (c.released_at || '').slice(0, 4), setType: c.set_type, frame: c.frame, full: c.full_art, border: c.border_color, ...sfImages(c)}));
    url = j.has_more ? j.next_page : null; if (url) await sleep(110);
  }
  return out;
}
const namedImg = n => SF + '/cards/named?format=image&version=normal&exact=' + encodeURIComponent(n.split(' // ')[0]);

/* ------------------------------------------------------------------ home */
const LEVELS = {Cautious: 'Facile', Default: 'Normale', Hard: 'Difficile'};
function renderHome() {
  const m = deckById(settings.mine), a = deckById(settings.ai);
  $('#myDeckName').textContent = m ? m.name : 'Scegli un mazzo';
  $('#myDeckCmdr').textContent = m ? cmdrOf(m) : 'tocca per scegliere';
  $('#aiDeckName').textContent = a ? a.name : 'Scegli un mazzo';
  const mc = m && m.cards.find(c => c.cmdr);
  $('#heroArt').style.backgroundImage = mc && mc.art ? `linear-gradient(180deg,transparent 40%,rgba(0,0,0,.66)),url("${mc.art}")` : '';
  $$('#aiLevel .chip').forEach(c => c.classList.toggle('on', c.dataset.v === settings.level));
  const sub = $('#playSub');
  if (!engineReady) sub.textContent = sub.textContent || 'preparo il motore…';
  else sub.textContent = m && a ? `${cmdrOf(m) || m.name} contro ${cmdrOf(a) || a.name} · IA ${LEVELS[settings.level] || ''}` : 'scegli i due mazzi';
  $('#btnPlay').disabled = !engineReady || !m || !a;
  const won = history.filter(h => h.r === 'w').length;
  $('#recSum').textContent = history.length ? `${won} vinte su ${history.length}` : '';
  $('#recent').innerHTML = history.length ? history.slice(0, 5).map(h => `<div class="panel row"><span class="res ${h.r}">${h.r === 'w' ? 'Vinta' : h.r === 'l' ? 'Persa' : 'Pari'}</span><div style="flex:1;font-weight:700;font-size:14px">contro ${esc(h.ai)}</div><span style="color:var(--muted);font-size:12.5px">turno ${h.turn}</span></div>`).join('')
    : '<div class="note">Ancora nessuna partita. Scegli i mazzi e premi Gioca.</div>';
}
$$('#aiLevel .chip').forEach(c => c.onclick = () => { settings.level = c.dataset.v; saveSettings(); renderHome(); });
$('#pickMine').onclick = () => pickDeck('Il tuo mazzo', id => { settings.mine = id; saveSettings(); renderHome(); });
$('#pickAi').onclick = () => pickDeck("Mazzo dell'IA", id => { settings.ai = id; saveSettings(); renderHome(); });
$('#goDecks').onclick = () => { renderDecks(); show('scrDecks'); };
$('#goRules').onclick = () => openSheet(`<div class="sh-head"><h2>Come si gioca</h2></div><div class="sh-body" style="font-size:14.5px;line-height:1.45">
<p>• Le carte che puoi usare adesso hanno il <b style="color:#8fe08f">bordo verde</b>: toccale per giocarle o attivarle.</p><br>
<p>• Quando il motore ti chiede di scegliere (bersagli, attaccanti, bloccanti, carte da scartare) le carte valide hanno il <b style="color:var(--gold)">bordo dorato</b>.</p><br>
<p>• Il riquadro in basso dice cosa sta succedendo. Il pulsante giallo conferma o passa la priorità, quello scuro annulla o salta.</p><br>
<p>• Tieni premuta una carta per vederla in grande con il testo.</p><br>
<p>• Il mana si paga da solo con "Paga in automatico", oppure tocca tu le terre.</p></div>
<div class="sh-foot"><button class="btn b-main" data-close>Ho capito</button></div>`);
$('#btnPlay').onclick = startGame;

function pickDeck(title, cb) {
  openSheet(`<div class="sh-head"><h2>${esc(title)}</h2></div><div class="sh-body"><div class="opts">${decks.map(d => `<button class="opt" data-id="${esc(d.id)}"><span class="n">${deckCount(d)}</span><span style="flex:1;min-width:0"><b>${esc(d.name)}</b><br><small style="color:var(--muted)">${esc(cmdrOf(d))}</small></span></button>`).join('')}</div></div>
  <div class="sh-foot"><button class="btn b-ghost" data-close>Annulla</button></div>`);
  $$('#sheetBody .opt').forEach(b => b.onclick = () => { closeSheet(); cb(b.dataset.id); });
}

/* ------------------------------------------------------------------ decks */
function renderDecks() {
  $('#deckList').innerHTML = decks.map(d => {
    const c = d.cards.find(x => x.cmdr) || {};
    return `<button class="deck" data-id="${esc(d.id)}"><div class="art ${c.art ? '' : 'art-r mtn'}" style="${c.art ? `background-image:url('${c.art}')` : ''}"></div><div class="meta"><b>${esc(d.name)}</b><small>${esc(c.n || '')} · ${deckCount(d)} carte</small></div></button>`;
  }).join('');
  $$('#deckList .deck').forEach(b => b.onclick = () => openDeck(b.dataset.id));
  decks.filter(d => !d.imgsDone).forEach(d => { d.imgsDone = true; sfCollection(d.cards).then(() => { saveDecks(); if (cur === 'scrDecks') renderDecks(); if (cur === 'scrHome') renderHome(); }); });
}
let openDeckId = null, deckFilter = 'all';
function openDeck(id) { openDeckId = id; deckFilter = 'all'; renderDeck(); show('scrDeck'); }
$$('#deckFilter .chip').forEach(c => c.onclick = () => { deckFilter = c.dataset.f; renderDeck(); });
function renderDeck() {
  const d = deckById(openDeckId); if (!d) return;
  $('#deckTitle').textContent = d.name;
  $$('#deckFilter .chip').forEach(c => c.classList.toggle('on', c.dataset.f === deckFilter));
  const kind = c => /Land/.test(c.type || '') ? 'land' : /Creature/.test(c.type || '') ? 'creature' : 'other';
  const list = d.cards.map((c, i) => ({c, i})).filter(({c}) => deckFilter === 'all' || (deckFilter === 'noset' ? !c.set : kind(c) === deckFilter));
  list.sort((a, b) => (b.c.cmdr - a.c.cmdr) || a.c.n.localeCompare(b.c.n));
  $('#deckCards').innerHTML = list.map(({c, i}) => `<button class="crow ${c.bad ? 'bad' : ''}" data-i="${i}"><div class="th ${c.art ? '' : 'art-c'}" style="${c.art ? `background-image:url('${c.art}')` : ''}"></div>
    <div class="nm">${c.q > 1 ? c.q + '× ' : ''}${esc(c.n)}<small>${c.cmdr ? 'Comandante · ' : ''}${c.bad ? 'Forge non conosce questa carta' : esc((c.type || '').split(' — ')[0])}</small></div>
    ${c.set ? `<span class="pill">${esc(c.set)}${c.year ? ' · ' + c.year : ''}</span>` : `<span class="pill go">scegli</span>`}</button>`).join('');
  $$('#deckCards .crow').forEach(b => b.onclick = () => editionSheet(d, d.cards[+b.dataset.i]));
}
$('#deckMenu').onclick = () => {
  const d = deckById(openDeckId);
  openSheet(`<div class="sh-head"><h2>${esc(d.name)}</h2><p>${deckCount(d)} carte</p></div><div class="sh-body"><div class="opts">
    <button class="opt" id="mRename"><span class="n">✎</span>Rinomina</button>
    <button class="opt" id="mAllNew"><span class="n">★</span>Per le carte senza edizione usa la stampa più recente</button>
    <button class="opt" id="mDel" style="color:#ff8a70"><span class="n">✕</span>Elimina il mazzo</button></div></div>
    <div class="sh-foot"><button class="btn b-ghost" data-close>Chiudi</button></div>`);
  $('#mRename').onclick = () => { const n = prompt('Nuovo nome', d.name); if (n) { d.name = n.trim(); saveDecks(); renderDeck(); } closeSheet(); };
  $('#mAllNew').onclick = () => { d.cards.forEach(c => { if (!c.set && c.dset) { c.set = c.dset; c.num = c.dnum; } }); saveDecks(); renderDeck(); closeSheet(); };
  $('#mDel').onclick = () => { if (!confirm('Eliminare "' + d.name + '"?')) return; decks = decks.filter(x => x !== d); saveDecks(); closeSheet(); back(); renderDecks(); };
};

let printFilter = 'all', printQuery = '';
async function editionSheet(deck, card) {
  printFilter = 'all'; printQuery = '';
  openSheet(`<div class="sh-head"><span class="kicker">Scegli l'edizione</span><h2>${esc(card.n)} <small style="font:700 13px var(--body);color:var(--muted)" id="pcount">· cerco le stampe…</small></h2></div>
    <div style="padding:0 16px 8px"><input class="field" id="pq" placeholder="Cerca set, anno o numero…"></div>
    <div class="chips" id="pf"><button class="chip on" data-f="all">Tutte</button><button class="chip" data-f="commander">Commander</button><button class="chip" data-f="sld">Secret Lair</button><button class="chip" data-f="old">Bordo vecchio</button><button class="chip" data-f="full">Arte estesa</button></div>
    <div class="sh-body"><div class="pgrid" id="pgrid"></div></div>
    <div class="sh-foot"><button class="btn b-ghost" data-close>Annulla</button><button class="btn b-keep" id="puse" disabled>Usa questa</button></div>`, {tall: true});
  let prints = [];
  try { prints = await sfPrints(card.n); } catch (e) { $('#pcount').textContent = '· Scryfall non risponde'; return; }
  $('#pcount').textContent = '· ' + prints.length + ' stampe';
  let chosen = prints.findIndex(p => p.set === card.set && p.num === card.num);
  const draw = () => {
    const q = printQuery.toLowerCase();
    const vis = prints.map((p, i) => ({p, i})).filter(({p}) => {
      if (printFilter === 'commander' && p.setType !== 'commander') return false;
      if (printFilter === 'sld' && p.set !== 'SLD') return false;
      if (printFilter === 'old' && !(p.frame === '1993' || p.frame === '1997')) return false;
      if (printFilter === 'full' && !(p.full || p.border === 'borderless')) return false;
      return !q || (p.set + ' ' + p.setName + ' ' + p.year + ' ' + p.num).toLowerCase().includes(q);
    });
    $('#pgrid').innerHTML = vis.map(({p, i}) => `<button class="p ${i === chosen ? 'on' : ''}" data-i="${i}">${p.small ? `<img loading="lazy" src="${p.small}" alt="">` : '<div class="ph art-c"></div>'}<small><b>${esc(p.set)} · ${esc(p.year)}</b><br>n. ${esc(p.num)}</small></button>`).join('') || '<div class="note">Nessuna stampa con questo filtro.</div>';
    $$('#pgrid .p').forEach(b => b.onclick = () => { chosen = +b.dataset.i; draw(); });
    $('#puse').disabled = chosen < 0;
    $('#puse').innerHTML = chosen >= 0 ? `<span class="bi">✓</span>Usa ${esc(prints[chosen].set)}` : 'Usa questa';
  };
  $('#pq').oninput = e => { printQuery = e.target.value; draw(); };
  $$('#pf .chip').forEach(c => c.onclick = () => { printFilter = c.dataset.f; $$('#pf .chip').forEach(x => x.classList.toggle('on', x === c)); draw(); });
  $('#puse').onclick = () => { const p = prints[chosen]; Object.assign(card, {set: p.set, num: p.num, year: p.year, img: p.img, art: p.art}); saveDecks(); closeSheet(); renderDeck(); toast(card.n + ': ' + p.setName); };
  draw();
}

/* import */
$('#btnImport').onclick = () => { $('#impName').value = ''; $('#impText').value = ''; $('#impMsg').textContent = ''; show('scrImport'); };
function parseList(text) {
  const out = []; let sec = '';
  for (let line of String(text).split(/\r?\n/)) {
    line = line.trim(); if (!line) continue;
    let h = null;
    if (/^\[.*\]$/.test(line)) h = line.slice(1, -1); else if (/^\/\//.test(line)) h = line.replace(/^\/\/\s*/, '');
    else if (/^(commander|comandante|sideboard|maybeboard|companion|deck|mazzo|main|mainboard)\s*:?$/i.test(line)) h = line.replace(/:$/, '');
    if (h !== null) { sec = h.toUpperCase(); continue; }
    if (/SIDEBOARD|MAYBEBOARD|CONSIDERING|METADATA/.test(sec)) continue;
    const m = line.match(/^(\d+)\s*x?\s+(.+)$/i); if (!m) continue;
    let rest = m[2]; const cmdrTag = /\*CMDR\*/i.test(rest);
    rest = rest.replace(/\s+\*[A-Z]+\*/gi, '').replace(/\s+#.*$/, '').trim();
    let set = '', num = '';
    let mm = rest.match(/^(.*?)\s+\(([A-Za-z0-9]{2,6})\)(?:\s+([\w★\-]+))?\s*$/);
    if (mm) { rest = mm[1]; set = mm[2].toUpperCase(); num = mm[3] || ''; }
    else if ((mm = rest.match(/^([^|]+)\|([A-Za-z0-9]{2,6})(?:\|\[?([\w\-]+)\]?)?/))) { rest = mm[1]; set = mm[2].toUpperCase(); num = mm[3] || ''; }
    rest = rest.replace(/\s+\[[^\]]*\]\s*$/, '').trim();
    const cmdr = cmdrTag || /COMMANDER|COMANDANTE/.test(sec);
    const ex = out.find(c => c.n.toLowerCase() === rest.toLowerCase() && !cmdr && !c.cmdr);
    if (ex) ex.q += +m[1]; else out.push({n: rest, q: +m[1], cmdr, set, num});
  }
  if (out.length && !out.some(c => c.cmdr)) out[0].cmdr = true;
  return out;
}
$('#btnDoImport').onclick = async () => {
  const cards = parseList($('#impText').value);
  if (cards.length < 5) { $('#impMsg').textContent = 'Non trovo carte: incolla una riga per carta, come "1 Sol Ring".'; return; }
  $('#impMsg').textContent = 'Controllo le carte…';
  try {
    const info = await Bridge.cardInfo(cards.map(c => c.n));
    cards.forEach(c => { const i = info[c.n]; if (!i || !i.ok) c.bad = true; else c.n = i.name; });
  } catch (e) { console.warn(e); }
  $('#impMsg').textContent = 'Cerco le immagini…';
  await sfCollection(cards);
  cards.forEach(c => { if (c.set && c.img) { c.year = c.year || ''; } });
  const d = {id: 'd' + Date.now(), name: $('#impName').value.trim() || (cards.find(c => c.cmdr) || cards[0]).n, cards, imgsDone: true};
  decks.push(d); saveDecks();
  const bad = cards.filter(c => c.bad);
  if (bad.length) toast('Forge non conosce: ' + bad.map(c => c.n).join(', '), 5000);
  hist.pop(); openDeck(d.id);
};

function forgeDeckText(d) {
  const line = c => `${c.q} ${c.n}${c.set ? '|' + c.set + (c.num ? '|[' + c.num + ']' : '') : ''}`;
  return `[metadata]\nName=${d.name}\n[Commander]\n${d.cards.filter(c => c.cmdr && !c.bad).map(line).join('\n')}\n[Main]\n${d.cards.filter(c => !c.cmdr && !c.bad).map(line).join('\n')}\n`;
}

/* ------------------------------------------------------------------ sheet */
let sheetLocked = false;
function openSheet(html, opt = {}) {
  $('#sheetBody').innerHTML = html;
  $('#sheet').style.height = opt.tall ? '88%' : '';
  sheetLocked = !!opt.locked;
  $('#veil').classList.add('on'); $('#sheet').classList.add('on');
  $$('#sheetBody [data-close]').forEach(b => b.onclick = closeSheet);
}
function closeSheet() { $('#veil').classList.remove('on'); $('#sheet').classList.remove('on'); sheetLocked = false; }
$('#veil').onclick = () => { if (!sheetLocked) closeSheet(); };

/* ------------------------------------------------------------------ cards */
let imgByName = {};
function colorClass(c) {
  if (c.hidden) return 'back';
  if (c.land) return 'cL';
  const m = (c.cost || '').match(/[WUBRG]/g) || [];
  const u = [...new Set(m)];
  return u.length > 1 ? 'cM' : u.length === 1 ? 'c' + u[0] : 'cC';
}
function cardImg(c) {
  if (c.hidden || !c.name) return '';
  const k = c.name.toLowerCase();
  if (imgByName[k] !== undefined) return imgByName[k];
  return c.token ? '' : namedImg(c.name);
}
function cardEl(c, w, opt = {}) {
  const el = document.createElement('div');
  el.className = 'cd ' + colorClass(c) + (c.sel ? ' sel' : c.act ? ' act' : '') + (c.hi ? ' hi' : '') + (c.att ? ' att' : '') + (c.blk ? ' blk' : '');
  el.style.setProperty('--w', w + 'px');
  el.dataset.id = c.id;
  const src = cardImg(c);
  const name = c.hidden ? '' : (c.tname || c.name || '');
  el.innerHTML = `<div class="fake"><div class="nm">${esc(name)}</div><div class="a ${c.hidden ? '' : 'art-' + (colorClass(c)[1] || 'c').toLowerCase()}"></div><div class="tl">${esc((c.type || '').split(' - ')[0])}</div><div class="tx">${w > 90 ? esc(c.text || '') : ''}</div></div>` + (src ? `<img src="${esc(src)}" alt="" onerror="this.remove()">` : '');
  if (c.creature && c.pow !== undefined) el.insertAdjacentHTML('beforeend', `<div class="pt">${c.pow}/${c.tou}</div>`);
  if (c.loy) el.insertAdjacentHTML('beforeend', `<div class="pt">${esc(c.loy)}</div>`);
  const bd = [];
  if (opt.n > 1) bd.push(`<span class="bd n">×${opt.n}</span>`);
  if (c.counters) for (const [k, v] of Object.entries(c.counters)) bd.push(`<span class="bd">${k === 'P1P1' || k === '+1/+1' ? '+' + v : v + ' ' + esc(k.toLowerCase().slice(0, 4))}</span>`);
  if (c.dmg) bd.push(`<span class="bd dmg">−${c.dmg}</span>`);
  if (bd.length) el.insertAdjacentHTML('beforeend', `<div class="badges">${bd.join('')}</div>`);
  if (c.sick && c.creature && opt.field) el.insertAdjacentHTML('beforeend', '<div class="sick">💤</div>');
  bindCard(el, c, opt.group);
  if (c.tapped && opt.field) { const w2 = document.createElement('div'); w2.className = 'tapw'; w2.style.width = (w * 88 / 63) + 'px'; w2.style.height = w + 'px'; w2.appendChild(el); return w2; }
  return el;
}
function bindCard(el, c, group) {
  let timer = null, long = false;
  el.addEventListener('pointerdown', () => { long = false; timer = setTimeout(() => { long = true; openZoom(c); }, 420); });
  ['pointerup', 'pointerleave', 'pointercancel'].forEach(ev => el.addEventListener(ev, () => clearTimeout(timer)));
  el.addEventListener('click', e => {
    e.stopPropagation(); if (long) return;
    const target = group ? (group.find(x => x.sel) || group.find(x => x.act) || c) : c;
    if (target.sel || target.act) act({a: 'card', id: target.id});
    else openZoom(c);
  });
  el.addEventListener('contextmenu', e => e.preventDefault());
}
function openZoom(c) {
  const z = $('#zoom'); z.innerHTML = '';
  const big = cardEl(Object.assign({}, c, {sel: false, act: false, att: false, blk: false, hi: false}), Math.min(innerWidth * .78, 340));
  big.classList.add('big'); z.appendChild(big);
  if (!c.hidden) z.insertAdjacentHTML('beforeend', `<div class="txt"><b>${esc(c.tname || c.name)}</b>${c.tname && c.tname !== c.name ? ` <small style="color:var(--muted)">(${esc(c.name)})</small>` : ''}<br><small style="color:var(--muted)">${esc(c.type || '')} ${esc(c.cost || '')}</small><br>${esc(c.text || '')}</div>`);
  z.classList.add('on');
}
function closeZoom() { $('#zoom').classList.remove('on'); }
$('#zoom').onclick = closeZoom;

/* ------------------------------------------------------------------ game */
let G = null, myId = -1, pendingAsk = null, gameMeta = null;
function act(o) { if (pendingAsk && o.a !== 'answer') return; Bridge.action(o); }
function startGame() {
  const m = deckById(settings.mine), a = deckById(settings.ai);
  if (!m || !a || !engineReady) return;
  imgByName = {};
  [...m.cards, ...a.cards].forEach(c => { if (c.img) imgByName[c.n.toLowerCase()] = c.img; });
  gameMeta = {ai: a.name, mine: m.name, myCmdr: m.cards.find(c => c.cmdr), aiCmdr: a.cards.find(c => c.cmdr)};
  G = null; pendingAsk = null;
  $('#oppField').innerHTML = $('#myField').innerHTML = $('#hand').innerHTML = $('#stack').innerHTML = '';
  $('#pmsg').textContent = 'Mescolo i mazzi…'; $('#b1').classList.add('hide'); $('#b2').classList.add('hide');
  document.querySelectorAll('.over').forEach(x => x.remove());
  show('scrGame');
  Bridge.start(forgeDeckText(m), forgeDeckText(a), settings.level);
}
function confirmLeave() {
  openSheet(`<div class="sh-head"><h2>Lasci la partita?</h2><p>Se esci adesso la partita conta come persa.</p></div>
  <div class="sh-foot"><button class="btn b-ghost" data-close>Resta</button><button class="btn b-mull" id="leaveYes">Abbandona</button></div>`);
  $('#leaveYes').onclick = () => { closeSheet(); Bridge.action({a: 'concede'}); setTimeout(() => { if (cur === 'scrGame') { show('scrHome', false); hist.length = 0; renderHome(); } }, 600); };
}

function handle(m) {
  switch (m.t) {
    case 'start': myId = m.me; break;
    case 'state': G = m; if (m.me >= 0) myId = m.me; renderGame(); break;
    case 'ask': pendingAsk = m; renderAsk(m); break;
    case 'alert': if (navigator.vibrate) navigator.vibrate(30); break;
    case 'flash': toast('Non si può fare adesso'); break;
    case 'message': if (m.message) toast(m.message, 4000); break;
    case 'error': console.error(m.msg); toast('Errore del motore: ' + String(m.msg).split('\n')[0], 6000); break;
    case 'gameover': gameOver(m); break;
  }
}

const PH = [['Mant.', ['UNTAP', 'UPKEEP']], ['Pesca', ['DRAW']], ['Princ. 1', ['MAIN1']], ['⚔ Combatt.', ['COMBAT_BEGIN', 'COMBAT_DECLARE_ATTACKERS', 'COMBAT_DECLARE_BLOCKERS', 'COMBAT_FIRST_STRIKE_DAMAGE', 'COMBAT_DAMAGE', 'COMBAT_END']], ['Princ. 2', ['MAIN2']], ['Fine', ['END_OF_TURN', 'CLEANUP']]];
const MANA_CSS = {W: '#f5edd0', U: '#7fb6e6', B: '#a593b8', R: '#f08a6a', G: '#8ccf7a', C: '#cfc7bd'};
const MANA_BYTE = {W: 1, U: 2, B: 4, R: 8, G: 16, C: 0};

function renderGame() {
  if (!G || !G.players) return;
  const me = G.players.find(p => p.id === myId) || G.players[0];
  const opp = G.players.find(p => p !== me) || G.players[1];
  renderBar($('#oppBar'), opp, false);
  renderBar($('#myBar'), me, true);
  renderField($('#oppField'), opp, false);
  renderField($('#myField'), me, true);
  // phases
  const myTurn = G.active === me.id;
  $('#phases').innerHTML = PH.map(([l, ps]) => `<span class="pill ${ps.includes(G.phase) ? 'on' : ''}">${l}</span>`).join('') + `<span class="tn">T${G.turn} · ${myTurn ? 'tuo' : 'IA'}</span>`;
  // stack
  $('#stack').innerHTML = '';
  G.stack.forEach(s => {
    const b = document.createElement('button');
    b.className = 'sitem' + (s.sel ? ' sel' : '');
    const src = s.src ? cardImg(s.src) : '';
    const who = s.by === me.id ? 'tu' : 'IA';
    b.innerHTML = `<div class="sth art-c" style="${src ? `background-image:url('${esc(src)}')` : ''}"></div><span class="stt"><b>${esc(s.src ? (s.src.tname || s.src.name) : '')}</b> ${esc(cleanText(s.text))}</span><span class="pill">${who}</span>`;
    b.onclick = () => s.sel ? act({a: 'stack', id: s.id}) : (s.src && openZoom(s.src));
    $('#stack').appendChild(b);
  });
  // hand
  const hand = $('#hand'); hand.innerHTML = '';
  const n = me.hand.length, W = Math.min(innerWidth, 520) - 12, cw = 66;
  const step = n > 1 ? Math.min(cw + 4, (W - cw) / (n - 1)) : 0;
  const start = (W - (cw + step * (n - 1))) / 2;
  me.hand.forEach((c, i) => {
    const el = cardEl(c, cw);
    el.style.left = (start + i * step) + 'px';
    const mid = (n - 1) / 2; el.style.transform = `rotate(${(i - mid) * (n > 6 ? 3 : 5)}deg)`;
    el.style.top = (8 + Math.abs(i - mid) * 3 - (c.act || c.sel ? 8 : 0)) + 'px';
    hand.appendChild(el);
  });
  // prompt
  let msg = G.prompt || '';
  const isPrio = /^Priorit/.test(msg);
  if (isPrio) msg = G.stack.length ? 'Tocca a te: puoi rispondere con una magia istantanea o lasciar risolvere.' : (myTurn ? 'Tocca una carta col bordo verde per giocarla, o passa.' : "Turno dell'IA: puoi giocare istantanei o passare.");
  $('#pmsg').textContent = cleanText(msg);
  const b = G.buttons || {};
  let l1 = b.l1, l2 = b.l2;
  if (isPrio) { l1 = G.stack.length ? 'Lascia risolvere' : 'Passa'; }
  setBtn($('#b1'), l1, b.e1, () => act({a: 'ok'}));
  setBtn($('#b2'), l2, b.e2, () => act({a: 'cancel'}));
}
function setBtn(el, label, en, fn) {
  el.textContent = label || '';
  el.classList.toggle('hide', !label && !en);
  el.disabled = !en; el.onclick = fn;
}
function cleanText(t) {
  return String(t || '').replace(/\{T\}/g, '⟳').replace(/Add \{(\w)\}\.?/g, 'Aggiungi $1').replace(/\s*\[[^\]]*\]\s*$/, '').replace(/\(\d+\)/g, '').trim();
}
function renderBar(el, p, mine) {
  el.classList.toggle('sel', !!p.sel);
  const cmdr = mine ? gameMeta && gameMeta.myCmdr : gameMeta && gameMeta.aiCmdr;
  const mana = Object.entries(p.mana || {}).map(([k, v]) => `<button data-c="${k}" style="background:${MANA_CSS[k]}">${v}${k}</button>`).join('');
  const cd = Object.values(p.cmdDamage || {}).reduce((a, b) => Math.max(a, b), 0);
  el.innerHTML = `<div class="pav ${cmdr && cmdr.art ? '' : mine ? 'art-r' : 'art-g'}" style="${cmdr && cmdr.art ? `background-image:url('${cmdr.art}')` : ''}"></div>
   <div class="pi"><div class="pn">${p.prio ? '<span class="prio"></span>' : ''}${esc(mine ? 'Tu' : 'IA')} · ${esc(cmdr ? cmdr.n.split(',')[0] : p.name)}</div>
   <div class="pz">${mine ? '' : `<span class="z">✋ ${p.handN}</span>`}<span class="z">📚 ${p.lib}</span><button class="z btnz" data-z="graveyard">🪦 ${p.graveyard.length}</button>${p.exile.length ? `<button class="z btnz" data-z="exile">✦ ${p.exile.length}</button>` : ''}${cd ? `<span class="z" title="danni da comandante">⚔ ${cd}/21</span>` : ''}<span class="mana">${mana}</span></div></div>
   <div class="cmdz"></div><div class="life">${p.life}</div>`;
  // command zone (commander castable from there)
  const cz = el.querySelector('.cmdz');
  p.command.forEach(c => cz.appendChild(cardEl(c, 30)));
  el.querySelectorAll('[data-z]').forEach(b => b.onclick = () => zoneSheet(p, b.dataset.z, mine));
  el.querySelectorAll('.mana button').forEach(b => b.onclick = e => { e.stopPropagation(); act({a: 'mana', color: MANA_BYTE[b.dataset.c]}); });
  el.onclick = () => { if (p.sel) act({a: 'player', id: p.id}); };
}
function zoneSheet(p, z, mine) {
  const cards = p[z] || [];
  openSheet(`<div class="sh-head"><h2>${z === 'graveyard' ? 'Cimitero' : 'Esilio'} ${mine ? 'tuo' : "dell'IA"}</h2><p>${cards.length} carte</p></div><div class="sh-body"><div class="ocards" id="zc"></div></div><div class="sh-foot"><button class="btn b-ghost" data-close>Chiudi</button></div>`, {tall: cards.length > 6});
  cards.slice().reverse().forEach(c => $('#zc').appendChild(cardEl(c, 92)));
  $$('#zc .cd').forEach(e => e.addEventListener('click', () => closeSheet()));
}
function groupKey(c) {
  return [c.name, c.tapped, c.sick, c.token, c.pow, c.tou, c.att, c.blk, c.dmg, JSON.stringify(c.counters), c.attachedTo, c.hi].join('|');
}
function renderField(el, p, mine) {
  el.innerHTML = '';
  const bf = p.battlefield;
  const attached = bf.filter(c => c.attachedTo !== undefined);
  const free = bf.filter(c => c.attachedTo === undefined);
  const crea = free.filter(c => c.creature || c.pw);
  const lands = free.filter(c => c.land && !c.creature);
  const other = free.filter(c => !c.land && !c.creature && !c.pw);
  const rows = mine ? [[other.concat(attached), 46], [crea, 58], [lands, 44]] : [[lands, 44], [other.concat(attached), 46], [crea, 58]];
  for (const [list, w] of rows) {
    if (!list.length) continue;
    const row = document.createElement('div'); row.className = 'bfrow';
    const groups = [];
    for (const c of list) {
      const k = groupKey(c);
      const g = (c.creature && !c.token) ? null : groups.find(x => x.k === k);
      if (g) g.cards.push(c); else groups.push({k, cards: [c]});
    }
    for (const g of groups) {
      const c = g.cards.find(x => x.sel) || g.cards.find(x => x.act) || g.cards[0];
      const shown = Object.assign({}, c, {sel: g.cards.some(x => x.sel), act: g.cards.some(x => x.act)});
      row.appendChild(cardEl(shown, w, {field: true, n: g.cards.length, group: g.cards.length > 1 ? g.cards : null}));
    }
    el.appendChild(row);
  }
  if (!bf.length) el.innerHTML = `<div class="note" style="text-align:center;opacity:.6">${mine ? 'Il tuo campo è vuoto' : "Il campo dell'IA è vuoto"}</div>`;
}

/* ------------------------------------------------------------------ asks */
function answer(v) {
  const q = pendingAsk; if (!q) return;
  pendingAsk = null; closeSheet();
  Bridge.action({a: 'answer', q: q.q, v});
}
function renderAsk(q) {
  const title = cleanText(q.title || q.message || 'Scegli');
  if (q.kind === 'buttons') {
    const card = q.card ? '<div class="ocards" id="acard"></div>' : '';
    openSheet(`<div class="sh-head"><h2>${esc(title)}</h2>${q.message && q.title ? `<p>${esc(cleanText(q.message))}</p>` : ''}</div><div class="sh-body">${card}</div>
      <div class="sh-foot" style="flex-direction:column">${q.choices.map((c, i) => `<button class="btn ${i === (q.def || 0) ? 'b-main' : 'b-ghost'}" data-i="${i}">${esc(c)}</button>`).join('')}</div>`, {locked: true});
    if (q.card) $('#acard').appendChild(cardEl(q.card, 150));
    $$('#sheetBody .sh-foot .btn').forEach(b => b.onclick = () => answer(+b.dataset.i));
    return;
  }
  if (q.kind === 'input') {
    if (q.choices) {
      openSheet(`<div class="sh-head"><h2>${esc(title)}</h2><p>${esc(q.message || '')}</p></div><div class="sh-body"><div class="opts">${q.choices.map((c, i) => `<button class="opt" data-i="${i}">${esc(c)}</button>`).join('')}</div></div>`, {locked: true});
      $$('#sheetBody .opt').forEach(b => b.onclick = () => answer(q.choices[+b.dataset.i]));
    } else {
      openSheet(`<div class="sh-head"><h2>${esc(title)}</h2><p>${esc(q.message || '')}</p></div><div class="sh-body"><input class="field" id="ain" ${q.numeric ? 'type="number" inputmode="numeric"' : ''} value="${esc(q.initial)}"></div>
       <div class="sh-foot"><button class="btn b-ghost" id="ano">Annulla</button><button class="btn b-main" id="aok">OK</button></div>`, {locked: true});
      $('#aok').onclick = () => answer($('#ain').value); $('#ano').onclick = () => answer(null);
    }
    return;
  }
  if (q.kind === 'distribute') {
    const vals = q.targets.map(t => t.value || 0);
    const draw = () => {
      const sum = vals.reduce((a, b) => a + b, 0);
      $('#dist').innerHTML = q.targets.map((t, i) => `<div class="step"><span class="nm">${esc(t.card ? (t.card.tname || t.card.name) : t.label)}</span><button data-i="${i}" data-d="-1">−</button><b>${vals[i]}</b><button data-i="${i}" data-d="1">+</button></div>`).join('');
      $('#dleft').textContent = sum === q.amount ? 'Tutto assegnato' : `Mancano ${q.amount - sum}`;
      $('#dok').disabled = sum !== q.amount;
      $$('#dist button').forEach(b => b.onclick = () => { const i = +b.dataset.i, d = +b.dataset.d; const s = vals.reduce((a, x) => a + x, 0); if (d > 0 && s >= q.amount) return; vals[i] = Math.max(0, vals[i] + d); draw(); });
    };
    openSheet(`<div class="sh-head"><h2>${esc(title)}</h2><p id="dleft"></p></div><div class="sh-body"><div class="opts" id="dist"></div></div><div class="sh-foot"><button class="btn b-main" id="dok">Conferma</button></div>`, {locked: true});
    $('#dok').onclick = () => answer(vals); draw();
    return;
  }
  // choose / order
  const isOrder = q.kind === 'order';
  const opts = q.options || [];
  const allCards = opts.length && opts.every(o => o.card);
  const picked = [];
  const info = !isOrder && q.max < 0;
  const min = isOrder ? opts.length : Math.max(0, q.min), max = isOrder ? opts.length : Math.max(0, q.max);
  const single = !isOrder && min === 1 && max === 1;
  const sub = info ? '' : isOrder ? (q.top ? cleanText(q.top) : 'Tocca le carte nell\'ordine che vuoi: la prima toccata va in cima.') : max === 0 ? '' : min === max ? (max === 1 ? 'Scegline una' : `Scegline ${max}`) : `Da ${min} a ${max}`;
  openSheet(`<div class="sh-head"><h2>${esc(title)}</h2><p>${esc(sub)}</p></div>
    ${q.reveal && q.reveal.length ? '<div class="sh-body" style="flex:none;max-height:30%"><div class="ocards" id="rev"></div></div>' : ''}
    <div class="sh-body">${allCards ? '<div class="ocards" id="oc"></div>' : `<div class="opts">${opts.map((o, i) => `<button class="opt" data-i="${i}"><span class="n">${i + 1}</span><span style="flex:1">${esc(cleanText(o.card ? (o.label && !/^\w[\w ,'-]* \(\d+\)$/.test(o.label) ? o.label : (o.card.tname || o.card.name)) : o.player !== undefined ? (o.player === myId ? 'Tu' : 'IA') : o.label))}</span></button>`).join('')}</div>`}</div>
    <div class="sh-foot">${!isOrder && min === 0 ? `<button class="btn b-ghost" id="anone">${max === 0 ? 'OK' : 'Nessuno'}</button>` : ''}${max > 0 && !single ? `<button class="btn b-main" id="aok">${isOrder ? 'Conferma ordine' : 'Conferma'}</button>` : ''}${isOrder ? '<button class="btn b-ghost" id="akeep">Va bene così</button>' : ''}</div>`, {locked: true, tall: allCards && opts.length > 4});
  if (q.reveal) q.reveal.forEach(c => $('#rev').appendChild(cardEl(c, 70)));
  const refresh = () => {
    $$('#sheetBody [data-i]').forEach(e => { const i = +e.dataset.i, k = picked.indexOf(i); e.classList.toggle('on', k >= 0); const o = e.querySelector('.ord'); if (o) o.remove(); if (isOrder && k >= 0) e.insertAdjacentHTML('afterbegin', `<span class="ord">${k + 1}</span>`); });
    const ok = $('#aok'); if (ok) ok.disabled = picked.length < min || picked.length > max;
  };
  const toggle = i => {
    if (single) { answer([i]); return; }
    const k = picked.indexOf(i);
    if (k >= 0) picked.splice(k, 1); else if (picked.length < max) picked.push(i);
    refresh();
  };
  if (allCards) opts.forEach((o, i) => {
    const w = document.createElement('div'); w.className = 'cwrap'; w.dataset.i = i;
    const c = cardEl(Object.assign({}, o.card, {sel: false, act: false}), opts.length > 6 ? 80 : 100);
    c.onclick = null; w.appendChild(c);
    w.addEventListener('click', e => { e.stopPropagation(); toggle(i); }, true);
    $('#oc').appendChild(w);
  });
  else $$('#sheetBody .opt').forEach(b => b.onclick = () => toggle(+b.dataset.i));
  if ($('#anone')) $('#anone').onclick = () => answer([]);
  if ($('#aok')) $('#aok').onclick = () => {
    if (isOrder) { const rest = opts.map((_, i) => i).filter(i => !picked.includes(i)); answer(picked.concat(rest)); }
    else answer(picked);
  };
  if ($('#akeep')) $('#akeep').onclick = () => answer(opts.map((_, i) => i));
  refresh();
}

function gameOver(m) {
  const won = m.winner && m.winner !== 'IA' && m.winner !== 'null';
  const r = m.draw ? 'd' : won ? 'w' : 'l';
  if (gameMeta) { history.unshift({r, ai: gameMeta.ai, turn: m.turn, at: Date.now()}); history = history.slice(0, 50); LS.set('ta_hist_v1', history); }
  closeSheet();
  const o = document.createElement('div'); o.className = 'over';
  o.innerHTML = `<div class="panel box"><span class="kicker">Turno ${m.turn}</span><h2>${r === 'w' ? 'Hai vinto!' : r === 'l' ? 'Hai perso' : 'Pareggio'}</h2><p class="note" style="padding:0 0 14px">${r === 'w' ? "L'IA è a terra. Un'altra?" : r === 'l' ? "L'IA ha avuto la meglio. Rivincita?" : ''}</p>
    <div class="grid2"><button class="btn b-ghost sm" id="ovHome">Home</button><button class="btn b-main sm" id="ovAgain">Rivincita</button></div></div>`;
  document.body.appendChild(o);
  $('#ovHome').onclick = () => { o.remove(); show('scrHome', false); hist.length = 0; renderHome(); };
  $('#ovAgain').onclick = () => { o.remove(); startGame(); };
}

/* ------------------------------------------------------------------ boot */
renderHome();
Bridge.prepare();
})();
