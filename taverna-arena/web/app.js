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
decks.forEach(d => { if (d.sample) d.cards.forEach(c => { if (c.q === 62 && /^(Mountain|Forest)$/.test(c.n)) c.q = 60; }); });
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
        if (hit) { Object.assign(c, sfImages(hit)); c.type = hit.type_line || (hit.card_faces && hit.card_faces[0].type_line) || ''; c.ci = (hit.color_identity || []).join(''); if (!c.set) { c.dset = hit.set.toUpperCase(); c.dnum = hit.collector_number; } }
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
const WUBRG = 'WUBRG';
const ciOf = d => {
  const cm = d.cards.filter(c => c.cmdr);
  if (!cm.length || cm.some(c => c.ci == null)) return null;
  const set = new Set(cm.map(c => c.ci).join(''));
  return WUBRG.split('').filter(x => set.has(x)).join('');
};
const deckTime = d => Math.max(d.used || 0, d.edited || 0, d.created || +(String(d.id).match(/\d{10,}/) || [0])[0] || 0);
const touch = d => { d.edited = Date.now(); };
const pipsHtml = ci => ci == null ? '' : `<span class="pips">${(ci || 'C').split('').map(x => `<i class="${x}"></i>`).join('')}</span>`;
function sortedDecks() {
  const want = settings.colors || [];
  let list = decks.filter(d => {
    if (!want.length) return true;
    const ci = ciOf(d); if (ci == null) return false;
    if (want.includes('C')) return ci === '' && want.length === 1;
    return want.every(x => ci.includes(x));
  });
  const s = settings.sort || 'recent';
  const ord = ci => ci == null ? 99 : ci.length * 10 + (ci ? WUBRG.indexOf(ci[0]) : 0);
  list.sort((a, b) => s === 'name' ? a.name.localeCompare(b.name, 'it')
    : s === 'color' ? (ord(ciOf(a)) - ord(ciOf(b))) || a.name.localeCompare(b.name, 'it')
    : deckTime(b) - deckTime(a));
  return list;
}
function renderDecks() {
  $$('#deckSort button').forEach(b => b.classList.toggle('on', b.dataset.s === (settings.sort || 'recent')));
  $$('#deckColors .mdot').forEach(b => b.classList.toggle('on', (settings.colors || []).includes(b.dataset.c)));
  const list = sortedDecks();
  $('#deckCount').textContent = list.length === decks.length ? `${decks.length} mazzi` : `${list.length} mazzi su ${decks.length}`;
  $('#deckList').innerHTML = list.map(d => {
    const c = d.cards.find(x => x.cmdr) || {};
    return `<div class="deck" data-id="${esc(d.id)}"><button class="dm" data-m="${esc(d.id)}" aria-label="Opzioni">⋯</button><div class="art ${c.art ? '' : 'art-r mtn'}" style="${c.art ? `background-image:url('${c.art}')` : ''}"></div><div class="meta"><b>${esc(d.name)}</b><small>${esc(c.n || '')} · ${deckCount(d)} carte</small>${pipsHtml(ciOf(d))}</div></div>`;
  }).join('') || '<div class="note" style="grid-column:1/-1">Nessun mazzo con questi colori.</div>';
  $$('#deckList .deck').forEach(b => b.onclick = e => { if (e.target.closest('.dm')) return; openDeck(b.dataset.id); });
  $$('#deckList .dm').forEach(b => b.onclick = e => { e.stopPropagation(); deckMenu(deckById(b.dataset.m), 'list'); });
  decks.filter(d => !d.imgsDone).forEach(d => { d.imgsDone = true; sfCollection(d.cards).then(() => { saveDecks(); if (cur === 'scrDecks') renderDecks(); if (cur === 'scrHome') renderHome(); }); });
  // color identity for decks imported before v0.3
  const miss = decks.filter(d => !d.ciTried && ciOf(d) == null);
  if (miss.length) {
    const cm = miss.flatMap(d => { d.ciTried = true; return d.cards.filter(c => c.cmdr); });
    sfCollection(cm).then(() => { saveDecks(); if (cur === 'scrDecks') renderDecks(); });
  }
}
$$('#deckSort button').forEach(b => b.onclick = () => { settings.sort = b.dataset.s; saveSettings(); renderDecks(); });
$$('#deckColors .mdot').forEach(b => b.onclick = () => {
  let c = settings.colors || []; const x = b.dataset.c;
  if (c.includes(x)) c = c.filter(y => y !== x); else c = x === 'C' ? ['C'] : [...c.filter(y => y !== 'C'), x];
  settings.colors = c; saveSettings(); renderDecks();
});
$('#deckColorsClr').onclick = () => { settings.colors = []; saveSettings(); renderDecks(); };

let openDeckId = null, deckFilter = 'all';
function openDeck(id) { openDeckId = id; deckFilter = 'all'; renderDeck(); show('scrDeck'); }
$$('#deckFilter .chip').forEach(c => c.onclick = () => {
  if (c.dataset.f === 'add') { cardSearchSheet(deckById(openDeckId), null); return; }
  deckFilter = c.dataset.f; renderDeck();
});
const SECTIONS = [['cmdr', 'Comandante'], ['creature', 'Creature'], ['pw', 'Planeswalker'], ['instant', 'Istantanei'], ['sorcery', 'Stregonerie'], ['artifact', 'Artefatti'], ['enchant', 'Incantesimi'], ['battle', 'Battaglie'], ['land', 'Terre'], ['other', 'Altro'], ['bad', 'Non riconosciute']];
function sectionOf(c) {
  if (c.cmdr) return 'cmdr';
  if (c.bad) return 'bad';
  const t = (c.type || '').split(' // ')[0];
  if (/Creature/.test(t)) return 'creature';
  if (/Land/.test(t)) return 'land';
  if (/Planeswalker/.test(t)) return 'pw';
  if (/Instant/.test(t)) return 'instant';
  if (/Sorcery/.test(t)) return 'sorcery';
  if (/Artifact/.test(t)) return 'artifact';
  if (/Enchantment/.test(t)) return 'enchant';
  if (/Battle/.test(t)) return 'battle';
  return 'other';
}
function renderDeck() {
  const d = deckById(openDeckId); if (!d) return;
  $('#deckTitle').textContent = d.name;
  const n = deckCount(d);
  $('#deckKicker').textContent = `Mazzo · ${n} carte` + (n !== 100 ? ' (servono 100)' : '');
  $$('#deckFilter .chip').forEach(c => c.classList.toggle('on', c.dataset.f === deckFilter));
  const list = d.cards.map((c, i) => ({c, i})).filter(({c}) => deckFilter !== 'noset' || !c.set);
  const row = ({c, i}) => `<button class="crow ${c.bad ? 'bad' : ''}" data-i="${i}"><div class="th ${c.art ? '' : 'art-c'}" style="${c.art ? `background-image:url('${c.art}')` : ''}"></div>
    <div class="nm">${c.q > 1 ? c.q + '× ' : ''}${esc(c.n)}<small>${c.bad ? 'Forge non conosce questa carta' : esc((c.type || '').split(' — ')[0])}</small></div>
    ${c.set ? `<span class="pill">${esc(c.set)}${c.year ? ' · ' + c.year : ''}</span>` : `<span class="pill go">scegli</span>`}</button>`;
  let html = '';
  for (const [k, label] of SECTIONS) {
    const part = list.filter(({c}) => sectionOf(c) === k).sort((a, b) => a.c.n.localeCompare(b.c.n));
    if (!part.length) continue;
    html += `<div class="sec">${label}<small>${part.reduce((a, x) => a + x.c.q, 0)}</small></div>` + part.map(row).join('');
  }
  $('#deckCards').innerHTML = html || '<div class="note">Tutte le carte hanno già un\'edizione.</div>';
  $$('#deckCards .crow').forEach(b => b.onclick = () => cardSheet(d, d.cards[+b.dataset.i]));
}
$('#deckMenu').onclick = () => deckMenu(deckById(openDeckId), 'deck');

function deckMenu(d, from) {
  if (!d) return;
  openSheet(`<div class="sh-head"><h2>${esc(d.name)}</h2><p>${deckCount(d)} carte</p></div><div class="sh-body"><div class="opts">
    <button class="opt" id="mRename"><span class="n">✎</span>Rinomina</button>
    <button class="opt" id="mDup"><span class="n">⧉</span>Duplica il mazzo</button>
    ${from === 'deck' ? '<button class="opt" id="mAdd"><span class="n">+</span>Aggiungi una carta</button><button class="opt" id="mAllNew"><span class="n">★</span>Per le carte senza edizione usa la stampa più recente</button>' : ''}
    <button class="opt" id="mDel" style="color:#ff8a70"><span class="n">✕</span>Elimina il mazzo</button></div></div>
    <div class="sh-foot"><button class="btn b-ghost" data-close>Chiudi</button></div>`);
  const refresh = () => { if (cur === 'scrDeck') renderDeck(); else renderDecks(); };
  $('#mRename').onclick = () => renameSheet(d, refresh);
  $('#mDup').onclick = () => {
    const c = JSON.parse(JSON.stringify(d)); c.id = 'd' + Date.now(); c.name = d.name + ' (copia)'; c.sample = false; c.created = Date.now(); c.used = 0; c.edited = 0;
    decks.push(c); saveDecks(); closeSheet(); refresh(); toast('Creato "' + c.name + '"');
  };
  if ($('#mAdd')) $('#mAdd').onclick = () => cardSearchSheet(d, null);
  if ($('#mAllNew')) $('#mAllNew').onclick = () => { d.cards.forEach(c => { if (!c.set && c.dset) { c.set = c.dset; c.num = c.dnum; } }); touch(d); saveDecks(); renderDeck(); closeSheet(); };
  $('#mDel').onclick = () => {
    openSheet(`<div class="sh-head"><h2>Eliminare "${esc(d.name)}"?</h2><p>Il mazzo sparisce dall'app. Non si può annullare.</p></div>
      <div class="sh-foot"><button class="btn b-ghost" data-close>Annulla</button><button class="btn b-main" id="mDelOk" style="background:var(--bad)">Elimina</button></div>`);
    $('#mDelOk').onclick = () => {
      decks = decks.filter(x => x !== d);
      if (settings.mine === d.id) settings.mine = decks[0] && decks[0].id;
      if (settings.ai === d.id) settings.ai = (decks[1] || decks[0] || {}).id;
      saveDecks(); saveSettings(); closeSheet();
      if (cur === 'scrDeck') back(); else renderDecks();
      toast('Mazzo eliminato');
    };
  };
}
function renameSheet(d, done) {
  openSheet(`<div class="sh-head"><h2>Rinomina il mazzo</h2></div><div class="sh-body"><input class="field" id="rnName" maxlength="60"></div>
    <div class="sh-foot"><button class="btn b-ghost" data-close>Annulla</button><button class="btn b-keep" id="rnOk">Salva</button></div>`);
  const f = $('#rnName'); f.value = d.name; setTimeout(() => { f.focus(); f.select(); }, 250);
  const ok = () => { const n = f.value.trim(); if (!n) { f.focus(); return; } d.name = n; touch(d); saveDecks(); closeSheet(); done(); };
  $('#rnOk').onclick = ok; f.onkeydown = e => { if (e.key === 'Enter') ok(); };
}
function cardSheet(d, card) {
  const lands = /Basic/.test(card.type || '') || /^(Mountain|Island|Swamp|Forest|Plains|Wastes)$/.test(card.n);
  openSheet(`<div class="cprev">${card.img ? `<img src="${card.img}" alt="">` : '<div class="ph art-c"></div>'}<div><span class="kicker">${card.cmdr ? 'Comandante' : esc((card.type || '').split(' — ')[0])}</span><h2 style="font-family:var(--display);font-size:20px;line-height:1.15">${esc(card.n)}</h2>${card.set ? `<small style="color:var(--muted)">${esc(card.set)}${card.year ? ' · ' + card.year : ''}</small>` : ''}</div></div>
    <div class="sh-body"><div class="opts">
      <button class="opt" id="cEd"><span class="n">◈</span>Scegli l'edizione</button>
      <button class="opt" id="cRep"><span class="n">⇄</span>Sostituisci con un'altra carta</button>
      ${card.cmdr ? '' : `<div class="qty"><span style="flex:1;font-weight:800">Copie</span><button id="cMinus">−</button><b id="cQ">${card.q}</b><button id="cPlus">+</button></div>`}
      ${card.cmdr ? '' : '<button class="opt" id="cDel" style="color:#ff8a70"><span class="n">✕</span>Togli dal mazzo</button>'}
    </div></div><div class="sh-foot"><button class="btn b-ghost" data-close>Chiudi</button></div>`);
  $('#cEd').onclick = () => editionSheet(d, card);
  $('#cRep').onclick = () => cardSearchSheet(d, card);
  const setQ = q => { card.q = Math.max(1, Math.min(lands ? 99 : 1, q)); $('#cQ').textContent = card.q; touch(d); saveDecks(); renderDeck(); if (!lands && q > 1) toast('In Commander ogni carta va messa una sola volta, tranne le terre base'); };
  if ($('#cMinus')) { $('#cMinus').onclick = () => setQ(card.q - 1); $('#cPlus').onclick = () => setQ(card.q + 1); }
  if ($('#cDel')) $('#cDel').onclick = () => { d.cards = d.cards.filter(c => c !== card); touch(d); saveDecks(); closeSheet(); renderDeck(); toast(card.n + ' tolta dal mazzo'); };
}
function cardSearchSheet(d, card) {
  openSheet(`<div class="sh-head"><span class="kicker">${card ? 'Sostituisci ' + esc(card.n) : 'Aggiungi al mazzo'}</span><h2>Cerca una carta</h2></div>
    <div style="padding:0 16px 4px"><input class="field" id="sq" placeholder="Nome in inglese, es. Lightning Bolt" autocomplete="off"></div>
    <div class="sh-body"><div class="sres opts" id="sres"><div class="note">Scrivi almeno 2 lettere.</div></div></div>
    <div class="sh-foot"><button class="btn b-ghost" data-close>Annulla</button></div>`, {tall: true});
  const f = $('#sq'); setTimeout(() => f.focus(), 250);
  let tmr = 0, seq = 0;
  f.oninput = () => {
    clearTimeout(tmr); const q = f.value.trim();
    if (q.length < 2) { $('#sres').innerHTML = '<div class="note">Scrivi almeno 2 lettere.</div>'; return; }
    tmr = setTimeout(async () => {
      const my = ++seq;
      let names = [];
      try { const r = await fetch(SF + '/cards/autocomplete?q=' + encodeURIComponent(q)); names = (await r.json()).data || []; } catch (e) { names = [q]; }
      if (my !== seq) return;
      if (!names.length) { $('#sres').innerHTML = '<div class="note">Nessuna carta trovata.</div>'; return; }
      $('#sres').innerHTML = names.map(n => `<button class="opt" data-n="${esc(n)}">${esc(n)}</button>`).join('');
      $$('#sres .opt').forEach(b => b.onclick = () => pickReplacement(d, card, b.dataset.n));
    }, 300);
  };
}
async function pickReplacement(d, card, name) {
  let info = null;
  try { info = (await Bridge.cardInfo([name]))[name]; } catch (e) { console.warn(e); }
  if (!info || !info.ok) { toast('Forge non conosce "' + name + '": non si può usare in partita', 4000); return; }
  const fresh = {n: info.name, q: 1, cmdr: card ? card.cmdr : false, set: '', num: ''};
  if (!card && d.cards.some(c => c.n === fresh.n)) { toast(fresh.n + ' è già nel mazzo'); return; }
  await sfCollection([fresh]);
  if (card) { const old = card.n; for (const k of Object.keys(card)) delete card[k]; Object.assign(card, fresh); toast(old + ' → ' + fresh.n); }
  else { d.cards.push(fresh); toast(fresh.n + ' aggiunta'); }
  touch(d); saveDecks(); closeSheet(); renderDeck();
}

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
  $('#puse').onclick = () => { const p = prints[chosen]; Object.assign(card, {set: p.set, num: p.num, year: p.year, img: p.img, art: p.art}); touch(deck); saveDecks(); closeSheet(); renderDeck(); toast(card.n + ': ' + p.setName); };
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
    rest = rest.replace(/\s*\^[^^]*\^/g, '').replace(/\s+\*[A-Z]+\*/gi, '').replace(/\s+#.*$/, '').trim();
    let cats = ''; const cm = rest.match(/\s+\[([^\]]*)\]\s*$/);
    if (cm) { cats = cm[1]; rest = rest.slice(0, cm.index).replace(/\s+\*[A-Z]+\*/gi, '').trim(); }
    if (/maybeboard|sideboard|considering/i.test(cats)) continue;
    let set = '', num = '';
    let mm = rest.match(/^(.*?)\s+\(([A-Za-z0-9]{2,6})\)(?:\s+([\w★\-]+))?\s*$/);
    if (mm) { rest = mm[1]; set = mm[2].toUpperCase(); num = mm[3] || ''; }
    else if ((mm = rest.match(/^([^|]+)\|([A-Za-z0-9]{2,6})(?:\|\[([\w\-★]+)\])?/))) { rest = mm[1]; set = mm[2].toUpperCase(); num = mm[3] || ''; }
    rest = rest.replace(/\s+\[[^\]]*\]\s*$/, '').trim();
    const cmdr = cmdrTag || /COMMANDER|COMANDANTE/.test(sec) || /^commander/i.test(cats.split(/[,{]/)[0].trim());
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
  const d = {id: 'd' + Date.now(), created: Date.now(), name: $('#impName').value.trim() || (cards.find(c => c.cmdr) || cards[0]).n, cards, imgsDone: true};
  decks.push(d); saveDecks();
  const bad = cards.filter(c => c.bad);
  if (bad.length) toast('Forge non conosce: ' + bad.map(c => c.n).join(', '), 5000);
  cur = hist.pop() || 'scrDecks'; openDeck(d.id);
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
  const m = (c.color && c.color !== 'C' ? c.color : (c.cost || '')).match(/[WUBRG]/g) || [];
  const u = [...new Set(m)];
  return u.length > 1 ? 'cM' : u.length === 1 ? 'c' + u[0] : 'cC';
}
function cardImg(c) {
  if (c.hidden || !c.name) return '';
  if (c.backFace) return namedImg(c.name) + '&face=back';
  const k = c.name.toLowerCase();
  if (imgByName[k] !== undefined) return imgByName[k];
  return c.token ? '' : namedImg(c.name);
}
const CNT = {LORE: 'saga', LOYALTY: 'fed.', DEFENSE: 'dif.', CHARGE: 'car.', TIME: 'tempo', STUN: 'stord.', SHIELD: 'scudo', OIL: 'olio', AGE: 'età', FADE: 'svan.', ENERGY: 'energia', POISON: 'veleno', EXPERIENCE: 'esper.'};
let nameById = {}, attachMap = {};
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
  if (c.facedown) bd.push('<span class="bd fd">coperta</span>');
  if (c.token && opt.field) bd.push('<span class="bd tk">pedina</span>');
  if (opt.field && attachMap[c.id]) bd.push(`<span class="bd at">📎 ${esc(attachMap[c.id].join(', '))}</span>`);
  if (c.counters) for (const [k, v] of Object.entries(c.counters)) { if (c.pw && /^loyal/i.test(k)) continue; bd.push(`<span class="bd">${k === 'P1P1' || k === '+1/+1' ? '+' + v : k === 'M1M1' || k === '-1/-1' ? '−' + v : v + ' ' + esc(CNT[k.toUpperCase()] || k.toLowerCase().slice(0, 5))}</span>`); }
  if (c.attTo) bd.push(`<span class="bd att">⚔ ${esc(c.attToName || '')}</span>`);
  if (c.blocks && c.blocks.length) bd.push(`<span class="bd blk">🛡 ${esc(c.blocks.map(id => nameById[id] || '').join(', '))}</span>`);
  if (c.dmg) bd.push(`<span class="bd dmg">−${c.dmg}</span>`);
  if (bd.length) el.insertAdjacentHTML('beforeend', `<div class="badges">${bd.join('')}</div>`);
  if (c.sick && c.creature && opt.field) el.insertAdjacentHTML('beforeend', '<div class="sick">💤</div>');
  if (!opt.noBind) bindCard(el, c, opt.group);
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
    else if (myIds.has(target.id) && !pendingAsk && !c.hidden) act({a: 'card', id: target.id});
    else openZoom(c);
  });
  el.addEventListener('contextmenu', e => e.preventDefault());
}
function openZoom(c) {
  const z = $('#zoom'); z.innerHTML = '';
  const big = cardEl(Object.assign({}, c, {sel: false, act: false, att: false, blk: false, hi: false}), Math.min(innerWidth * .78, 340), {noBind: true});
  big.classList.add('big'); z.appendChild(big);
  if (!c.hidden) z.insertAdjacentHTML('beforeend', `<div class="txt"><b>${esc(c.tname || c.name)}</b>${c.tname && c.tname !== c.name ? ` <small style="color:var(--muted)">(${esc(c.name)})</small>` : ''}<br><small style="color:var(--muted)">${esc(c.type || '')} ${esc(c.cost || '')}</small><br>${esc(c.text || '')}${zoomExtra(c)}</div>`);
  z.classList.add('on');
}
function zoomExtra(c) {
  const x = [];
  if (c.facedown) x.push('<i>Carta a faccia in giù: solo tu la vedi.</i>');
  if (c.named) x.push('Carta nominata: <b>' + esc(c.named) + '</b>');
  if (c.chosenType) x.push('Tipo scelto: <b>' + esc(c.chosenType) + '</b>');
  if (c.chosenColors) x.push('Colore scelto: <b>' + esc(itColors(c.chosenColors)) + '</b>');
  if (attachMap[c.id]) x.push('Con: <b>' + esc(attachMap[c.id].join(', ')) + '</b>');
  if (c.attachedTo !== undefined && nameById[c.attachedTo]) x.push('Assegnata a: <b>' + esc(nameById[c.attachedTo]) + '</b>');
  if (c.alt) x.push(`<span style="color:var(--muted)">Altra faccia:</span> <b>${esc(c.alt.tname || c.alt.name)}</b><br><small style="color:var(--muted)">${esc(c.alt.type || '')}</small><br>${esc(c.alt.text || '')}`);
  return x.length ? '<br><br>' + x.join('<br>') : '';
}
const IT_COLORS = {white: 'bianco', blue: 'blu', black: 'nero', red: 'rosso', green: 'verde', colorless: 'incolore'};
const itColors = s => String(s).replace(/\b(white|blue|black|red|green|colorless)\b/gi, m => IT_COLORS[m.toLowerCase()]);
function closeZoom() { $('#zoom').classList.remove('on'); }
$('#zoom').onclick = closeZoom;

/* ------------------------------------------------------------------ game */
let G = null, myId = -1, pendingAsk = null, gameMeta = null;
function act(o) { if (pendingAsk && o.a !== 'answer') return; Bridge.action(o); }
function startGame() {
  const m = deckById(settings.mine), a = deckById(settings.ai);
  if (!m || !a || !engineReady) return;
  m.used = a.used = Date.now(); saveDecks();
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
  <div class="sh-foot"><button class="btn b-ghost" id="leaveNo">Resta</button><button class="btn b-mull" id="leaveYes">Abbandona</button></div>`);
  $('#leaveNo').onclick = () => { closeSheet(); if (pendingAsk) renderAsk(pendingAsk); };
  $('#leaveYes').onclick = () => { closeSheet(); pendingAsk = null; Bridge.action({a: 'concede'}); setTimeout(() => { if (cur === 'scrGame') { show('scrHome', false); hist.length = 0; renderHome(); } }, 600); };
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
const MANA_BYTE = {W: 1, U: 2, B: 4, R: 8, G: 16, C: 32};

let myIds = new Set(), openZone = null, autoZoneFor = '';
function renderGame() {
  if (!G || !G.players) return;
  const me = G.players.find(p => p.id === myId) || G.players[0];
  const opp = G.players.find(p => p !== me) || G.players[1];
  nameById = {}; attachMap = {}; G.players.forEach(pl => ['battlefield', 'command'].forEach(z => (pl[z] || []).forEach(c => { nameById[c.id] = c.tname || c.name; })));
  G.players.forEach(pl => (pl.battlefield || []).forEach(c => { if (c.attachedTo !== undefined) (attachMap[c.attachedTo] = attachMap[c.attachedTo] || []).push(c.tname || c.name); }));
  myIds = new Set(['hand', 'battlefield', 'graveyard', 'exile', 'command', 'library'].flatMap(z => (me[z] || []).map(c => c.id)));
  renderBar($('#oppBar'), opp, false);
  renderBar($('#myBar'), me, true);
  renderField($('#oppField'), opp, false);
  renderField($('#myField'), me, true);
  if (openZone) refreshZoneSheet();
  else if (!pendingAsk && !$('#sheet').classList.contains('on')) {
    const visibleSel = [me, opp].some(p => p.sel || [...(p.hand || []), ...p.battlefield, ...p.command].some(c => c.sel)) || (G.stack || []).some(x => x.sel);
    const key = (G.prompt || '') + '|' + (G.turn || '');
    if (!visibleSel && autoZoneFor !== key) {
      for (const p of [me, opp]) for (const z of ['graveyard', 'exile', 'library']) if (!openZone && (p[z] || []).some(c => c.sel)) { autoZoneFor = key; zoneSheet(p, z, p === me); }
    }
  }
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
  if (isPrio) msg = G.stack.length ? 'Tocca a te: puoi rispondere con una magia istantanea o lasciar risolvere.' : /^COMBAT/.test(G.phase || '') ? 'Combattimento: puoi giocare istantanei (trucchi) o passare ai danni.' : (myTurn ? 'Tocca una carta col bordo verde per giocarla, o passa.' : "Turno dell'IA: puoi giocare istantanei o passare.");
  const cv = msg.match(/Choose (artifact or creature|creature|artifact) to tap for (\w+)\.\s*Remaining mana cost is ([^.\n]*)/);
  if (cv) msg = `${cv[2] === 'Convoke' ? 'Convocare' : cv[2] === 'Improvise' ? 'Improvvisare' : cv[2]}: tocca ${cv[1] === 'creature' ? 'le creature' : cv[1] === 'artifact' ? 'gli artefatti' : 'artefatti o creature'} col bordo dorato da tappare, poi OK. Costo che resta: ${cv[3]}`;
  const bm = msg.match(/Seleziona le creature da bloccare\s*(.+?) o seleziona un altro attaccante/);
  if (bm) { const en = bm[1].trim(); let it = en; G.players.forEach(pl => (pl.battlefield || []).forEach(c => { if (c.name === en && c.tname) it = c.tname; })); msg = `Blocchi contro ${it}: tocca le tue creature per bloccarlo, oppure tocca un altro attaccante. Poi OK.`; }
  const lm = msg.match(/Poni (\d+) carte in fondo/);
  if (lm) msg = +lm[1] ? `Mulligan: tocca ${lm[1] === '1' ? 'la carta' : lm[1] + ' carte'} da mettere in fondo al grimorio, poi OK.` : 'Fatto: premi OK per confermare (tocca di nuovo una carta per cambiarla).';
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
const TXT = [
  [/\bdi Tu's\b/g, 'tuo'], [/\bdi IA's\b/g, "dell'IA"], [/\bTu's\b/g, 'tuo'], [/\bIA's\b/g, "dell'IA"], [/\bdi dell'IA\b/g, "dell'IA"], [/\bdi tu's\b/gi, 'tuo'],
  [/(\w[\w ,'-]*) deals (\d+|X) damage to (any target|target creature|each opponent|each creature|target player|target opponent|you|it)/g, (m, a, n, t) => `${a} infligge ${n} danni a ${({'any target': 'un bersaglio', 'target creature': 'una creatura bersaglio', 'each opponent': 'ogni avversario', 'each creature': 'ogni creatura', 'target player': 'un giocatore bersaglio', 'target opponent': 'un avversario bersaglio', you: 'te', it: 'essa'})[t]}`],
  [/\bdeals (\d+|X) damage\b/g, 'infligge $1 danni'],
  [/\bdanni to (\S+)/g, 'danni a $1'], [/\bto IA\b/g, "all'IA"],
  [/\bdraws (a|one) card\b/g, 'pesca una carta'], [/\bdraws (\w+) cards\b/g, 'pesca $1 carte'], [/\bDraw a card\b/g, 'Pesca una carta'],
  [/\badds \{(\w)\}/g, 'aggiunge $1'],
  [/\b(WHITE|BLUE|BLACK|RED|GREEN|COLORLESS)\b/g, m => IT_COLORS[m.toLowerCase()]],
  [/^(.+?): If a commander is in a graveyard or in exile and that card was put into that zone since the last time state-based actions were checked, its owner may put it into the command zone\./, 'Vuoi rimettere $1 nella zona di comando? (Sì: torna nella zona di comando, No: resta dov\'è)'],
  [/If a commander would be put into its owner's hand or library from anywhere, its owner may put it into the command zone instead\./, 'Il comandante sta per finire in mano o nel grimorio: puoi rimetterlo invece nella zona di comando.'],
  [/\bSelect any target\b/g, 'Scegli il bersaglio: tocca una creatura, un planeswalker o un giocatore'],
  [/\b(?:Select|Choose) targets? (creature|card|player|permanent|spell|artifact|land|enchantment|planeswalker|opponent|creature or planeswalker|artifact or enchantment|nonland permanent|instant or sorcery)s?\b/g, (m, w) => 'Scegli il bersaglio: ' + ({creature: 'una creatura', card: 'una carta', player: 'un giocatore', permanent: 'un permanente', spell: 'una magia sulla pila', artifact: 'un artefatto', land: 'una terra', enchantment: 'un incantesimo', planeswalker: 'un planeswalker', opponent: 'un avversario', 'creature or planeswalker': 'una creatura o un planeswalker', 'artifact or enchantment': 'un artefatto o un incantesimo', 'nonland permanent': 'un permanente non terra', 'instant or sorcery': 'un istantaneo o una stregoneria'})[w]],
  [/\bdi Tu\b/g, 'tuo'], [/\bdi IA\b/g, "dell'IA"],
];
function cleanText(t) {
  t = String(t || ''); for (const [a, b] of TXT) t = t.replace(a, b);
  return t.replace(/\{T\}/g, '⟳').replace(/Add \{(\w)\}\.?/g, 'Aggiungi $1').replace(/\s*\[[^\]]*\]\s*$/, '').replace(/\(\d+\)/g, '').trim();
}
function renderBar(el, p, mine) {
  el.classList.toggle('sel', !!p.sel);
  el.classList.toggle('hi', !!p.hi);
  const cmdr = mine ? gameMeta && gameMeta.myCmdr : gameMeta && gameMeta.aiCmdr;
  const mana = Object.entries(p.mana || {}).map(([k, v]) => `<button data-c="${k}" style="background:${MANA_CSS[k]}">${v}${k}</button>`).join('');
  const cd = Object.values(p.cmdDamage || {}).reduce((a, b) => Math.max(a, b), 0);
  el.innerHTML = `<div class="pav ${cmdr && cmdr.art ? '' : mine ? 'art-r' : 'art-g'}" style="${cmdr && cmdr.art ? `background-image:url('${cmdr.art}')` : ''}"></div>
   <div class="pi"><div class="pn">${p.prio ? '<span class="prio"></span>' : ''}${esc(mine ? 'Tu' : 'IA')} · ${esc(cmdr ? cmdr.n.split(',')[0] : p.name)}</div>
   <div class="pz">${mine ? '' : `<span class="z">✋ ${p.handN}</span>`}<span class="z">📚 ${p.lib}</span>${(p.library || []).length ? `<button class="z btnz${zmark(p.library)}" data-z="library">👁 ${p.library.length}</button>` : ''}<button class="z btnz${zmark(p.graveyard)}" data-z="graveyard">🪦 ${p.graveyard.length}</button>${p.exile.length ? `<button class="z btnz${zmark(p.exile)}" data-z="exile">✦ ${p.exile.length}</button>` : ''}${Object.entries(p.counters || {}).map(([k, v]) => `<span class="z">${/poison/i.test(k) ? '☠ ' + v + '/10' : v + ' ' + esc(CNT[k.toUpperCase()] || k.toLowerCase())}</span>`).join('')}<span class="mana">${mana}</span></div></div>
   <div class="cmdz"></div><div class="life">${p.life}</div>`;
  // command zone (commander castable from there)
  const cz = el.querySelector('.cmdz');
  p.command.forEach(c => cz.appendChild(cardEl(c, 30)));
  el.querySelectorAll('[data-z]').forEach(b => b.onclick = e => { e.stopPropagation(); zoneSheet(p, b.dataset.z, mine); });
  el.querySelectorAll('.mana button').forEach(b => b.onclick = e => { e.stopPropagation(); act({a: 'mana', color: MANA_BYTE[b.dataset.c]}); });
  el.onclick = () => { if (p.sel) act({a: 'player', id: p.id}); };
}
const zmark = cs => cs.some(c => c.sel) ? ' zsel' : cs.some(c => c.act) ? ' zact' : '';
function zoneSheet(p, z, mine) {
  const cards = p[z] || [];
  openZone = {pid: p.id, z, mine, hadSel: cards.some(c => c.sel)};
  const multi = cards.some(c => c.sel) && (G.selMax || 1) > 1;
  const hint = multi ? 'Tocca le carte col bordo dorato da scegliere (quelle scelte si illuminano), poi premi il pulsante giallo.' : cards.some(c => c.sel) ? 'Tocca una carta col bordo dorato per sceglierla.' : cards.some(c => c.act) ? 'Tocca una carta col bordo verde per giocarla.' : (mine ? 'Tocca una carta per provare a giocarla, tieni premuto per leggerla.' : 'Tieni premuto una carta per leggerla.');
  openSheet(`<div class="sh-head"><h2>${z === 'graveyard' ? 'Cimitero' : z === 'library' ? 'Cima del grimorio' : 'Esilio'} ${mine ? 'tuo' : "dell'IA"}</h2><p>${cards.length} carte · ${hint}</p></div><div class="sh-body"><div class="ocards" id="zc"></div></div><div class="sh-foot"><button class="btn b-ghost" id="zclose">Chiudi</button>${multi ? `<button class="btn b-main" id="zok" ${G.buttons && G.buttons.e1 ? '' : 'disabled'}>${esc((G.buttons && G.buttons.l1) || 'OK')}</button>` : ''}</div>`, {tall: cards.length > 6});
  $('#zclose').onclick = () => { openZone = null; closeSheet(); };
  if ($('#zok')) $('#zok').onclick = () => { openZone = null; closeSheet(); act({a: 'ok'}); };
  const sorted = (z === 'library' ? cards.slice() : cards.slice().reverse()).sort((x, y) => (y.sel - x.sel) || (y.act - x.act));
  sorted.forEach(c => $('#zc').appendChild(cardEl(c, 92)));
  $$('#zc .cd').forEach((e, i) => e.addEventListener('click', () => { const c = sorted[i]; if (c.sel && (G.selMax || 1) > 1) return; if (c.sel || c.act || (mine && !pendingAsk)) { openZone = null; closeSheet(); } }));
}
function refreshZoneSheet() {
  if (!openZone || !$('#sheet').classList.contains('on') || !$('#zc')) { openZone = null; return; }
  const p = G.players.find(x => x.id === openZone.pid);
  if (p && openZone.hadSel && !(p[openZone.z] || []).some(c => c.sel)) { openZone = null; closeSheet(); return; }
  if (p) zoneSheet(p, openZone.z, openZone.mine);
}
function groupKey(c) {
  return [c.name, c.tapped, c.sick, c.token, c.pow, c.tou, c.att, c.blk, c.attTo, JSON.stringify(c.blocks || []), (c.att && c.sel) || (c.blk) ? c.id : '', c.dmg, JSON.stringify(c.counters), c.attachedTo, c.hi].join('|');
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
function saLabel(o) {
  let t = cleanText(o.label || '');
  const n = o.card ? (o.card.tname || o.card.name || '') : '';
  if (n && t.startsWith(n + ' - ')) t = t.slice(n.length + 3);
  return t || n;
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
      let bad = '';
      if (q.atLeastOne && vals.some(v => v < 1)) bad = 'Ogni bersaglio deve ricevere almeno 1';
      if (q.ordered) q.targets.forEach((t, i) => { if (t.lethal != null && vals[i] < t.lethal && vals.slice(i + 1).some(v => v > 0)) bad = `Prima assegna danno letale (${t.lethal}) a ${t.card ? (t.card.tname || t.card.name) : 'questo bloccante'}`; });
      if (bad) $('#dleft').textContent = bad;
      $('#dok').disabled = sum !== q.amount || !!bad;
      $$('#dist button').forEach(b => b.onclick = () => { const i = +b.dataset.i, d = +b.dataset.d; const s = vals.reduce((a, x) => a + x, 0); if (d > 0 && s >= q.amount) return; vals[i] = Math.max(0, vals[i] + d); draw(); });
    };
    openSheet(`<div class="sh-head"><h2>${esc(title)}</h2><p id="dleft"></p></div><div class="sh-body"><div class="opts" id="dist"></div></div><div class="sh-foot"><button class="btn b-main" id="dok">Conferma</button></div>`, {locked: true});
    $('#dok').onclick = () => answer(vals); draw();
    return;
  }
  // choose / order
  const isOrder = q.kind === 'order';
  const opts = q.options || [];
  const pileHeads = opts.map((o, i) => o.card && /^-- Pile \d/.test(o.card.name || '') ? i : -1).filter(i => i >= 0);
  if (!isOrder && pileHeads.length === 2) { renderPiles(q, title, opts, pileHeads); return; }
  const allCards = opts.length && opts.every(o => o.card && !o.sa);
  const picked = [];
  const info = !isOrder && q.max < 0;
  const min = isOrder ? opts.length : Math.max(0, q.min), max = isOrder ? opts.length : Math.max(0, q.max);
  const single = !isOrder && max === 1 && min <= 1;
  const numeric = opts.length && opts.every(o => /^\s*\d+\s*$/.test(o.label || ''));
  const big = !allCards && opts.length > 30;
  const optText = o => cleanText(o.card ? (o.sa ? saLabel(o) : o.label && !/^\w[\w ,'-]* \(\d+\)$/.test(o.label) ? o.label : (o.card.tname || o.card.name)) : o.player !== undefined ? (o.player === myId ? 'Tu' : 'IA') : o.label);
  const optBtn = i => { const o = opts[i]; return `<button class="opt" data-i="${i}">${numeric || big ? '' : o.sa && o.card && o.card.img ? '' : `<span class="n">${i + 1}</span>`}<span style="flex:1">${esc(optText(o))}</span></button>`; };
  const sub = info ? '' : isOrder ? (q.top ? cleanText(q.top) : 'Tocca le carte nell\'ordine che vuoi: la prima toccata va in cima.') : max === 0 ? '' : min === max ? (max === 1 ? 'Scegline una' : `Scegline ${max}`) : `Da ${min} a ${max}`;
  openSheet(`<div class="sh-head"><h2>${esc(title)}</h2><p>${esc(sub)}</p></div>
    ${q.reveal && q.reveal.length ? '<div class="sh-body" style="flex:none;max-height:30%"><div class="ocards" id="rev"></div></div>' : ''}
    ${big ? '<div style="padding:0 16px 6px"><input class="field" id="aq" placeholder="Cerca per nome (in inglese)…" autocomplete="off"></div>' : ''}
    <div class="sh-body">${allCards ? '<div class="ocards" id="oc"></div>' : `<div class="opts" id="olist">${big ? '' : opts.map((_, i) => optBtn(i)).join('')}</div>`}</div>
    <div class="sh-foot">${!isOrder && min === 0 ? `<button class="btn b-ghost" id="anone">${max === 0 ? 'OK' : 'Nessuno'}</button>` : ''}${max > 0 && !single ? `<button class="btn b-main" id="aok">${isOrder ? 'Conferma ordine' : 'Conferma'}</button>` : ''}${isOrder ? '<button class="btn b-ghost" id="akeep">Va bene così</button>' : ''}</div>`, {locked: true, tall: (allCards && opts.length > 4) || big});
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
  else if (big) {
    const lower = opts.map(o => optText(o).toLowerCase());
    const draw = () => {
      const f = ($('#aq').value || '').trim().toLowerCase();
      const hits = [];
      for (let i = 0; i < opts.length && hits.length < 60; i++) if (!f || lower[i].includes(f) || picked.includes(i)) hits.push(i);
      if (f) hits.sort((a, b) => (lower[b].startsWith(f) - lower[a].startsWith(f)));
      $('#olist').innerHTML = hits.map(optBtn).join('') + (hits.length >= 60 ? '<div class="note">Scrivi qualche lettera per trovare la carta.</div>' : !hits.length ? '<div class="note">Nessun risultato.</div>' : '');
      $$('#olist .opt').forEach(b => b.onclick = () => toggle(+b.dataset.i));
      refresh();
    };
    $('#aq').oninput = draw; draw();
  }
  else $$('#sheetBody .opt').forEach(b => b.onclick = () => toggle(+b.dataset.i));
  if ($('#anone')) $('#anone').onclick = () => answer([]);
  if ($('#aok')) $('#aok').onclick = () => {
    if (isOrder) { const rest = opts.map((_, i) => i).filter(i => !picked.includes(i)); answer(picked.concat(rest)); }
    else answer(picked);
  };
  if ($('#akeep')) $('#akeep').onclick = () => answer(opts.map((_, i) => i));
  refresh();
}

function renderPiles(q, title, opts, heads) {
  const piles = heads.map((h, k) => ({h, cards: opts.slice(h + 1, k + 1 < heads.length ? heads[k + 1] : opts.length).map(o => o.card)}));
  const cnt = h => +((opts[h].card.name.match(/\((\d+) cards?\)/) || [])[1] || 0);
  openSheet(`<div class="sh-head"><h2>Scegli una pila</h2><p>Tocca una carta o il nome della pila per prenderla.</p></div>
    <div class="sh-body">${piles.map((p, k) => `<div class="pile" data-h="${p.h}"><button class="opt" data-h="${p.h}"><span class="n">${k + 1}</span><span style="flex:1">Pila ${k + 1} · ${cnt(p.h)} ${cnt(p.h) === 1 ? 'carta' : 'carte'}${p.cards.length ? '' : ' (coperte)'}</span></button><div class="ocards" id="pile${k}"></div></div>`).join('')}</div>`, {locked: true, tall: true});
  piles.forEach((p, k) => p.cards.forEach(c => { const e = cardEl(Object.assign({}, c, {sel: false, act: false}), 74, {noBind: true}); $('#pile' + k).appendChild(e); }));
  $$('#sheetBody .pile').forEach(e => e.onclick = () => answer([+e.dataset.h]));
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
