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
  start(my, ai, prof, training) { if (Arena.startTraining) Arena.startTraining(my, ai, prof, !!training); else Arena.start(my, ai, prof); },
  options(deep) { try { if (Arena.options) Arena.options(!!deep); } catch (e) {} },
  training(text) { try { if (Arena.training) Arena.training(text); } catch (e) {} },
  unsent() { try { const p = String(Arena.unsent ? Arena.unsent() : '0,0').split(','); return Promise.resolve({n: +p[0] || 0, t: +p[1] || 0}); } catch (e) { return Promise.resolve({n: 0, t: 0}); } },
  sendUnsent() { if (Arena.sendUnsent) Arena.sendUnsent(); },
  markSent() { try { return Arena.markSent ? Arena.markSent() : 0; } catch (e) { return 0; } },
  action(o) { Arena.action(JSON.stringify(o)); },
  cardInfo(names) { return Promise.resolve(JSON.parse(Arena.cardInfo(JSON.stringify(names)))); },
  trained(deck) { try { return Promise.resolve(!!(Arena.trained && Arena.trained(deck))); } catch (e) { return Promise.resolve(false); } },
  logCount() { try { return Promise.resolve(Arena.logCount ? Arena.logCount() : 0); } catch (e) { return Promise.resolve(0); } },
  exportLogs() { if (Arena.exportLogs) Arena.exportLogs(); },
  clearLogs() { try { return Promise.resolve(Arena.clearLogs ? Arena.clearLogs() : 0); } catch (e) { return Promise.resolve(0); } },
  note(text) { try { if (Arena.note) Arena.note(text); } catch (e) {} },
  bug(text, shown) { try { return Promise.resolve(!!(Arena.bug && Arena.bug(text, shown))); } catch (e) { return Promise.resolve(false); } }
} : {
  trained(deck) { return this.post({fn: 'trained', deck}).then(r => r.json()).catch(() => false); },
  logCount() { return this.post({fn: 'logCount'}).then(r => r.json()).catch(() => 0); },
  exportLogs() { this.post({fn: 'exportLogs'}).then(r => r.json()).then(v => window.onLogsExported(String(v))).catch(() => window.onLogsExported('errore')); },
  clearLogs() { return this.post({fn: 'clearLogs'}).then(r => r.json()).catch(() => 0); },
  note(text) { this.post({fn: 'note', text}); },
  bug(text, shown) { return this.post({fn: 'bug', text, shown}).then(r => r.json()).catch(() => false); },
  prepare() { setTimeout(() => window.onReady('motore di prova'), 50); this.poll(); },
  post(o) { return fetch('/api/call', {method: 'POST', body: JSON.stringify(o)}); },
  start(my, ai, prof, training) { this.post({fn: 'start', my, ai, profile: prof, training: !!training}); },
  options() {}, training(text) { this.post({fn: 'training', text}); },
  unsent() { return this.post({fn: 'unsent'}).then(r => r.json()).then(v => { const p = String(v).split(','); return {n: +p[0] || 0, t: +p[1] || 0}; }).catch(() => ({n: 0, t: 0})); },
  sendUnsent() { this.post({fn: 'sendUnsent'}).then(r => r.json()).then(v => window.onDataSent(String(v))).catch(() => window.onDataSent('errore')); },
  markSent() { this.post({fn: 'markSent'}); return 0; },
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
  if ($('#bugOver')) { closeBug(); return true; }
  if ($('#zoom').classList.contains('on')) { closeZoom(); return true; }
  if ($('.over') && $('#ovHome')) { $('#ovHome').click(); return true; }
  if ($('#sheet').classList.contains('on') && !sheetLocked) { const wasLeave = !!$('#leaveYes'); closeSheet(); if (wasLeave && pendingAsk) renderAsk(pendingAsk); return true; }
  if (cur === 'scrGame') { confirmLeave(); return true; }
  if (cur !== 'scrHome') { back(); return true; }
  return false;
};

/* ------------------------------------------------------------------ navigation */
let cur = 'scrHome'; const hist = [];
function show(id, push = true) {
  document.body.classList.toggle('ingame', id === 'scrGame');
  if (push && cur !== id) hist.push(cur);
  $$('.screen').forEach(s => s.classList.toggle('is-active', s.id === id));
  cur = id;
}
function back() { show(hist.pop() || 'scrHome', false); if (cur === 'scrHome') renderHome(); if (cur === 'scrDecks') renderDecks(); }
$$('[data-back]').forEach(b => b.onclick = back);
function toast(msg, ms = 2600) { const t = $('#toast'); t.textContent = typeof cleanText === 'function' && cur === 'scrGame' ? cleanText(String(msg)) : msg; t.classList.toggle('compact', !!document.querySelector('#sheet.on')); t.classList.add('on'); clearTimeout(toast.t); toast.t = setTimeout(() => t.classList.remove('on'), ms); }

/* ------------------------------------------------------------------ data */
let decks = LS.get('ta_decks_v1', null);
if (!decks) { decks = (window.SAMPLE_DECKS || []).map(d => ({...d, sample: true})); LS.set('ta_decks_v1', decks); }
// once: the decks the expert AI was trained on (Oswald and the metagame) join the list; they can be deleted like any other
if (!LS.get('ta_meta_v1', false)) { (window.META_DECKS || []).forEach(d => { if (!decks.some(x => x.id === d.id)) decks.push(JSON.parse(JSON.stringify(d))); }); LS.set('ta_decks_v1', decks); LS.set('ta_meta_v1', true); }
decks.forEach(d => { if (d.sample) d.cards.forEach(c => { if (c.q === 62 && /^(Mountain|Forest)$/.test(c.n)) c.q = 60; }); });
if (!LS.get('ta_meta_v2', false)) { (window.META_DECKS || []).forEach(d => { const i = decks.findIndex(x => x.id === d.id); if (i < 0) decks.push(JSON.parse(JSON.stringify(d))); else if (d.id === 'meta_oswald') decks[i] = JSON.parse(JSON.stringify(d)); }); LS.set('ta_decks_v1', decks); LS.set('ta_meta_v2', true); }
const settings = Object.assign({mine: decks[0] && decks[0].id, ai: decks[1] && decks[1].id, level: 'Default'}, LS.get('ta_settings_v1', {}));
let history = LS.get('ta_hist_v1', []);
{ const run = LS.get('ta_running', null); if (run && run.ai) { history.unshift({r: 'l', ai: run.ai, turn: run.turn || 0, at: Date.now()}); history = history.slice(0, 50); LS.set('ta_hist_v1', history); } LS.set('ta_running', null); }
const saveDecks = () => LS.set('ta_decks_v1', decks);
const saveSettings = () => LS.set('ta_settings_v1', settings);
const deckById = id => decks.find(d => d.id === id);
const cmdrOf = d => d.cards.filter(c => c.cmdr && !c.bad).map(c => c.tn || c.n).join(' + ');
const deckCount = d => d.cards.reduce((a, c) => a + (c.bad || c.comp ? 0 : c.q), 0);
const hasCmdr = d => d && d.cards.some(c => c.cmdr && !c.bad && c.canCmdr !== false);

/* ------------------------------------------------------------------ scryfall */
const SF = 'https://api.scryfall.com';
const sleep = ms => new Promise(r => setTimeout(r, ms));
function sfImages(c) {
  const f = c.card_faces && !c.image_uris ? c.card_faces[0] : c;
  const iu = f.image_uris || c.image_uris || {};
  return {img: iu.normal || '', art: iu.art_crop || '', small: iu.small || ''};
}
async function sfCollection(cards) {
  // cards: deck entries; fills img/art/type info using set+number when known, name otherwise. Returns false when Scryfall could not be reached.
  let ok = true;
  for (let i = 0; i < cards.length; i += 75) {
    const chunk = cards.slice(i, i + 75);
    const ids = chunk.map(c => c.set && c.num ? {set: c.set.toLowerCase(), collector_number: c.num} : {name: c.n.split(' // ')[0]});
    try {
      let r = null;
      for (let t = 0; t < 4; t++) { r = await fetch(SF + '/cards/collection', {method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify({identifiers: ids})}); if (r.status !== 429) break; await sleep(1200 * (t + 1)); }
      if (!r.ok) throw new Error('scryfall ' + r.status);
      const j = await r.json();
      const byName = {}; (j.data || []).forEach(c => { byName[c.name.toLowerCase()] = c; byName[c.name.split(' // ')[0].toLowerCase()] = c; if (c.set) byName[c.set + '/' + c.collector_number] = c; });
      for (const c of chunk) {
        const hit = (c.set && c.num && byName[c.set.toLowerCase() + '/' + c.num]) || byName[c.n.toLowerCase()] || byName[c.n.split(' // ')[0].toLowerCase()];
        if (!hit) c.sfMiss = true;
        if (hit) { delete c.sfMiss; Object.assign(c, sfImages(hit)); c.type = hit.type_line || (hit.card_faces && hit.card_faces[0].type_line) || ''; c.ci = (hit.color_identity || []).join(''); if (!c.set) { c.dset = hit.set.toUpperCase(); c.dnum = hit.collector_number; } }
      }
    } catch (e) { console.warn('scryfall', e); ok = false; }
    await sleep(120);
  }
  return ok;
}
// card images for the decks, one deck at a time (all at once Scryfall answers "too many requests" and the decks stayed without images)
const sfNeed = d => d.cards.filter(c => !c.img && !c.sfMiss && !c.bad);
let sfBusy = false;
async function sfQueueDecks() {
  if (sfBusy) return; sfBusy = true;
  try {
    for (;;) {
      const d = decks.find(x => (!x.imgsDone || sfNeed(x).length) && (!x.sfFail || Date.now() - x.sfFail > 60000));
      if (!d) break;
      const need = sfNeed(d);
      const ok = need.length ? await sfCollection(need) : true;
      if (!ok) d.sfFail = Date.now(); else { delete d.sfFail; d.imgsDone = true; }
      saveDecks();
      if (cur === 'scrDecks') renderDecks(); else if (cur === 'scrHome') renderHome(); else if (cur === 'scrDeck' && openDeckId === d.id) renderDeck();
    }
  } finally { sfBusy = false; }
}
async function sfPrints(name) {
  let url = SF + '/cards/search?unique=prints&order=released&dir=desc&q=' + encodeURIComponent((n => /"/.test(n) ? "!'" + n + "'" : '!"' + n + '"')(name.split(' // ')[0]));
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
const LEVELS = {Cautious: 'Facile', Default: 'Normale', Hard: 'Difficile', Experimental: 'Esperta'};
// once: the expert level becomes the choice of who already had the app (it can be changed back at any time)
if (!LS.get('ta_expert_v1', false)) { settings.level = 'Experimental'; LS.set('ta_expert_v1', true); LS.set('ta_settings_v1', settings); }
let trainedSeq = 0;
function renderAiNote() {
  const a = deckById(settings.ai), el = $('#aiNote'), seq = ++trainedSeq;
  if (!el) return;
  if (settings.level !== 'Experimental') { el.textContent = ''; return; }
  const tr = settings.training ? ' Modalità training attiva: a fine partita ti faccio qualche domanda.' : '';
  el.textContent = "Esperta: l'IA cerca le mosse in profondità. È più lenta a pensare." + tr;
  if (!engineReady || !a || !hasCmdr(a)) return;
  Bridge.trained(forgeDeckText(a)).then(t => {
    if (seq !== trainedSeq) return;
    el.textContent = (t ? `Esperta: l'IA conosce ${cmdrOf(a)} e lo gioca con il pilota allenato. È più lenta a pensare.`
      : `Esperta: ${cmdrOf(a) || 'questo mazzo'} non è tra i mazzi allenati, l'IA usa il pilota generale. È più lenta a pensare.`) + tr;
  });
}
function renderLogs() {
  if (!engineReady) return;
  Bridge.logCount().then(n => { $('#logSum').textContent = n ? `${n} salvate` : 'nessuna'; $('#logExport').disabled = !n; $('#logClear').disabled = !n; });
}
window.onLogsExported = s => {
  if (/^ok:/.test(s)) toast(`Esportate ${s.slice(3)} partite. Manda il file zip in chat.`, 4200);
  else if (s !== 'annullato') toast('Esportazione non riuscita: ' + s, 4200);
};
/* ------------------------------------------------------------------ settings, training, sending the data */
const TRAIN_Q = [
  ['come', 'Come hai giocato la partita?'],
  ['strategia', 'Quale strategia hai usato?'],
  ['mano', 'Perché hai tenuto o cambiato la mano iniziale?'],
  ['carte', 'Quali sono state le carte decisive?'],
  ['momento', 'Qual è stato il momento che ha deciso la partita?'],
  ['attese', "Cosa ti aspettavi dal mazzo dell'IA? Attorno a quali carte hai giocato?"],
  ['risposte', 'Hai tenuto risposte in mano? Per cosa, e quando le hai usate?'],
  ['difficolta', 'Quali difficoltà hai incontrato?'],
  ['ia', "Cosa non ti ha convinto delle azioni dell'IA avversaria?"],
  ['ia_migliore', "Qual è stata la giocata migliore dell'IA?"],
  ['ia_tempi', "L'IA ha usato bene comandante, rimozioni e counter, nel momento giusto?"],
  ['vero', 'Cosa avrebbe fatto un giocatore vero al suo posto?'],
  ['sinergie', "Quali giocate forti o combinazioni del tuo mazzo dovrebbe conoscere l'IA?"],
  ['umana', "Quanto ti è sembrata umana l'IA? (1 per niente, 5 come un giocatore vero)", 5],
  ['difficile', 'Quanto è stata difficile da battere? (1 facilissima, 5 durissima)', 5],
  ['problemi', "Errori dell'app o carte che non funzionano?"]
];
function openSettings() {
  const sw = (id, on, title, sub) => `<label class="opt" style="align-items:flex-start;margin-bottom:8px"><input type="checkbox" id="${id}" ${on ? 'checked' : ''} style="width:22px;height:22px;margin-top:2px;flex-shrink:0;accent-color:var(--acc)"><span style="flex:1"><span>${title}</span><small style="display:block;font-weight:400;color:var(--muted);font-size:13px;margin-top:2px">${sub}</small></span></label>`;
  openSheet(`<div class="sh-head"><h2>Impostazioni</h2></div><div class="sh-body">
    <div class="sec">Tema</div>
    <div class="note" style="padding:0 2px 8px">Cambia colori, caratteri, forme, tavolo e icone secondo la razza scelta.</div>
    ${window.TaTheme ? TaTheme.grid() : ''}
    <div class="sec">IA esperta</div>
    ${sw('setTraining', settings.training, 'Modalità training', "Vale con l'IA Esperta. A fine partita ti faccio alcune domande: come hai giocato, la strategia, le carte decisive, le difficoltà, cosa non ti ha convinto dell'IA e altro ancora. Le risposte vengono salvate insieme alla partita.")}
    ${sw('setDeep', settings.deep, 'Pensiero profondo (sperimentale)', "Prima delle giocate decisive l'IA prova le scelte su copie della partita. Molto più lenta sul telefono. Vale dal prossimo avvio dell'app.")}
    <div class="sec">Dati per allenare l'IA</div>
    <div class="note" style="padding:0 2px 8px" id="setUnsent">Conto le partite…</div>
    <button class="btn b-main sm" id="setSend" style="width:100%" disabled>Invia i dati non ancora inviati</button>
    <div class="note" style="padding:8px 2px 0">Si apre la tua app di posta con il file già allegato e il destinatario già scritto: devi solo premere Invia. Una copia del file resta nella cartella Download/DCTrainer.</div>
    <div style="height:10px"></div><button class="btn b-ghost sm" data-close style="width:100%">Chiudi</button></div>`, {tall: true});
  $$('#sheetBody .ttile').forEach(t => t.onclick = () => { TaTheme.apply(t.dataset.t); $$('#sheetBody .ttile').forEach(x => x.classList.toggle('on', x === t)); renderHome(); });
  $('#setTraining').onchange = e => { settings.training = e.target.checked; if (settings.training && settings.level !== 'Experimental') { settings.level = 'Experimental'; toast("Training attivo: ho scelto l'IA Esperta."); } saveSettings(); renderHome(); };
  $('#setDeep').onchange = e => { settings.deep = e.target.checked; saveSettings(); toast("Vale dal prossimo avvio dell'app."); };
  $('#setSend').onclick = () => { $('#setSend').disabled = true; toast('Preparo il file…'); Bridge.sendUnsent(); };
  renderUnsent();
}
function renderUnsent() {
  const el = $('#setUnsent'); if (!el) return;
  if (!engineReady) { el.textContent = 'Il motore si sta ancora avviando, riprova tra poco.'; return; }
  Bridge.unsent().then(u => {
    if (!$('#setUnsent')) return;
    el.textContent = u.n ? `${u.n} ${u.n === 1 ? 'partita' : 'partite'} da inviare${u.t ? `, di cui ${u.t} in modalità training` : ''}.` : 'Nessuna partita nuova da inviare.';
    $('#setSend').disabled = !u.n;
  });
}
window.onDataSent = s => {
  if (/^(ok|nomail):/.test(s)) {
    const p = s.split(':'), n = +p[1], file = p.slice(2).join(':');
    const ask = () => {
      openSheet(`<div class="sh-head"><h2>Hai inviato l'email?</h2><p>${s.startsWith('nomail') ? `Non ho trovato un'app di posta. Il file ${file} è nella cartella Download/DCTrainer: allegalo a mano a un'email.` : `Il file con ${n} ${n === 1 ? 'partita' : 'partite'} era allegato all'email. Lo trovi anche in Download/DCTrainer come ${file}.`}</p></div>
        <div class="sh-body"><button class="btn b-main sm" id="sentYes" style="width:100%;margin-bottom:8px">Sì, inviata</button><button class="btn b-ghost sm" id="sentNo" style="width:100%">No, le rimando dopo</button></div>`, {locked: true});
      $('#sentYes').onclick = () => { Bridge.markSent(); closeSheet(); toast('Fatto: quelle partite non verranno più proposte.'); };
      $('#sentNo').onclick = () => { closeSheet(); toast('Va bene: restano da inviare.'); };
    };
    setTimeout(ask, 600);
  } else if (s === 'vuoto') { toast('Nessuna partita nuova da inviare.'); renderUnsent(); }
  else if (s === 'vecchio') toast('Su questo telefono usa "Esporta partite" e allega il file a mano.', 4500);
  else { toast('Invio non riuscito: ' + s, 4500); renderUnsent(); }
};
function renderHome() {
  renderAiNote(); renderLogs();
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
  $('#btnPlay').disabled = !engineReady || !m || !a || !hasCmdr(m) || !hasCmdr(a);
  if (engineReady && m && a && (!hasCmdr(m) || !hasCmdr(a))) sub.textContent = `Il mazzo ${!hasCmdr(m) ? m.name : a.name} non ha un comandante valido`;
  const won = history.filter(h => h.r === 'w').length;
  $('#recSum').textContent = history.length ? `${won} vinte su ${history.length}` : '';
  $('#recent').innerHTML = history.length ? history.slice(0, 5).map(h => `<div class="panel row"><span class="res ${h.r}">${h.r === 'w' ? 'Vinta' : h.r === 'l' ? 'Persa' : 'Pari'}</span><div style="flex:1;font-weight:700;font-size:14px">contro ${esc(h.ai)}</div><span style="color:var(--muted);font-size:12.5px">turno ${h.turn}</span></div>`).join('')
    : '<div class="note">Ancora nessuna partita. Scegli i mazzi e premi Gioca.</div>';
}
{ const b = $('#goSettings'); if (b) b.onclick = openSettings; }
$$('#aiLevel .chip').forEach(c => c.onclick = () => { settings.level = c.dataset.v; saveSettings(); renderHome(); });
$('#pickMine').onclick = () => pickDeck('Il tuo mazzo', id => { settings.mine = id; saveSettings(); renderHome(); });
$('#pickAi').onclick = () => pickDeck("Mazzo dell'IA", id => { settings.ai = id; saveSettings(); renderHome(); });
$('#logExport').onclick = () => Bridge.exportLogs();
$('#logClear').onclick = () => openSheet(`<div class="sh-head"><h2>Svuoti le partite salvate?</h2><p>I file già esportati restano dove li hai messi. Quelli nell'app vengono cancellati.</p></div>
  <div class="sh-foot"><div class="grid2"><button class="btn b-ghost sm" id="lcNo">No</button><button class="btn b-main sm" id="lcYes">Svuota</button></div></div>`);
document.addEventListener('click', e => {
  if (e.target.id === 'lcNo') closeSheet();
  if (e.target.id === 'lcYes') { closeSheet(); Bridge.clearLogs().then(n => { toast(`${n} partite cancellate.`); renderLogs(); }); }
});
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
  }).join('') || (decks.length ? '<div class="note" style="grid-column:1/-1">Nessun mazzo con questi colori.</div>' : '<div class="note" style="grid-column:1/-1">Non hai mazzi. Importane uno o <button class="btn b-ghost sm" id="restoreSamples">rimetti i mazzi di esempio</button></div>');
  if ($('#restoreSamples')) $('#restoreSamples').onclick = () => { decks = (window.SAMPLE_DECKS || []).map(x => ({...x, sample: true, cards: x.cards.map(c => ({...c}))})); settings.mine = decks[0] && decks[0].id; settings.ai = decks[1] && decks[1].id; saveDecks(); saveSettings(); renderDecks(); };
  $$('#deckList .deck').forEach(b => b.onclick = e => { if (e.target.closest('.dm')) return; openDeck(b.dataset.id); });
  $$('#deckList .dm').forEach(b => b.onclick = e => { e.stopPropagation(); deckMenu(deckById(b.dataset.m), 'list'); });
  const sfRetry = d => !d.sfFail || Date.now() - d.sfFail > 60000;
  sfQueueDecks();
  // color identity for decks imported before v0.3
  const miss = decks.filter(d => !d.ciTried && ciOf(d) == null && sfRetry(d));
  if (miss.length) {
    const cm = miss.flatMap(d => { d.ciTried = true; return d.cards.filter(c => c.cmdr); });
    sfCollection(cm).then(ok => { if (!ok) miss.forEach(d => { d.ciTried = false; d.sfFail = Date.now(); }); saveDecks(); if (cur === 'scrDecks') renderDecks(); });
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
const SECTIONS = [['cmdr', 'Comandante'], ['comp', 'Compagno'], ['creature', 'Creature'], ['pw', 'Planeswalker'], ['instant', 'Istantanei'], ['sorcery', 'Stregonerie'], ['artifact', 'Artefatti'], ['enchant', 'Incantesimi'], ['battle', 'Battaglie'], ['land', 'Terre'], ['other', 'Altro'], ['bad', 'Non riconosciute']];
function sectionOf(c) {
  if (c.cmdr) return 'cmdr';
  if (c.comp) return 'comp';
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
  const nb = d.cards.filter(c => c.bad).length;
  $('#deckKicker').textContent = `Mazzo · ${n} carte` + (n !== 100 ? ' (servono 100)' : '') + (nb ? ` · ${nb} non usabili` : '') + (hasCmdr(d) ? '' : ' · manca il comandante');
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
    const c = JSON.parse(JSON.stringify(d)); c.id = 'd' + Date.now(); { const base = d.name.replace(/ \(copia(?: \d+)?\)$/, ''), names = new Set(decks.map(x => x.name)); let nm = base + ' (copia)', k = 2; while (names.has(nm)) nm = base + ' (copia ' + (k++) + ')'; c.name = nm; } c.sample = false; c.created = Date.now(); c.used = 0; c.edited = 0;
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
  const lands = /Basic/.test(card.type || '') || /^(Snow-Covered )?(Mountain|Island|Swamp|Forest|Plains|Wastes)$/.test(card.n);
  openSheet(`<div class="cprev">${card.img ? `<img src="${card.img}" alt="">` : '<div class="ph art-c"></div>'}<div><span class="kicker">${card.cmdr ? 'Comandante' : esc((card.type || '').split(' — ')[0])}</span><h2 style="font-family:var(--display);font-size:20px;line-height:1.15">${esc(card.n)}</h2>${card.set ? `<small style="color:var(--muted)">${esc(card.set)}${card.year ? ' · ' + card.year : ''}</small>` : ''}</div></div>
    <div class="sh-body"><div class="opts">
      <button class="opt" id="cEd"><span class="n">◈</span>Scegli l'edizione</button>
      <button class="opt" id="cRep"><span class="n">⇄</span>Sostituisci con un'altra carta</button>
      ${!card.cmdr && !card.bad && (card.canCmdr === true || card.bg || (card.canCmdr === undefined && /Legendary (Creature|Planeswalker)|Leggendari/.test(card.type || ''))) ? '<button class="opt" id="cMk"><span class="n">♛</span>Rendi comandante</button>' : ''}
      ${card.cmdr ? '' : `<div class="qty"><span style="flex:1;font-weight:800">Copie</span><button id="cMinus">−</button><b id="cQ">${card.q}</b><button id="cPlus">+</button></div>`}
      ${card.cmdr ? '' : '<button class="opt" id="cDel" style="color:#ff8a70"><span class="n">✕</span>Togli dal mazzo</button>'}
    </div></div><div class="sh-foot"><button class="btn b-ghost" data-close>Chiudi</button></div>`);
  $('#cEd').onclick = () => editionSheet(d, card);
  if ($('#cMk')) $('#cMk').onclick = async () => {
    const cur = d.cards.filter(c => c.cmdr && !c.bad && c !== card);
    let mate = null;
    try {
      const info = await Bridge.cardInfo([...cur.map(c => c.n), card.n]); const i = info[card.n];
      if (i && i.ok) { card.canCmdr = i.commander && (!i.background || i.creature); card.bg = !!i.background && !i.creature; }
      mate = i ? cur.find(c => (i.pairs || []).includes(c.n)) || null : null;
    } catch (e) { console.warn(e); }
    if (card.bg && !mate) { closeSheet(); toast(card.n + ' è uno Sfondo: può essere comandante solo insieme a un comandante con "Scegli uno Sfondo"', 5000); return; }
    if (card.canCmdr === false && !card.bg) { closeSheet(); toast(card.n + ' non può essere un comandante', 4000); return; }
    d.cards.forEach(c => { if (c !== mate) c.cmdr = false; });
    if ((card.q || 1) > 1 && (card.anyN || 1) > 1) { const rest = Object.assign({}, card, {q: card.q - 1, cmdr: false, comp: false}); d.cards.splice(d.cards.indexOf(card) + 1, 0, rest); }
    else if (d.cards.some(c => c !== card && c.n === card.n && (c.cmdr || c.comp))) { closeSheet(); toast(card.n + ' è già il tuo comandante o compagno', 4000); return; }
    if ((card.q || 1) > 1 && !((card.anyN || 1) > 1)) { const dq = card.q - 1, dn = card.n; setTimeout(() => toast(dq > 1 ? `Le altre ${dq} copie di ${dn} sono state tolte: in Commander è una sola` : `L'altra copia di ${dn} è stata tolta: in Commander è una sola`, 4500), 1500); }
    card.cmdr = true; card.comp = false; card.q = 1; touch(d); saveDecks(); closeSheet(); renderDeck();
    toast(mate ? mate.n + ' e ' + card.n + ' sono i comandanti' : card.n + ' è il comandante');
  };
  $('#cRep').onclick = () => cardSearchSheet(d, card);
  const lim = lands ? 99 : (card.anyN || 1);
  const setQ = q => { card.q = Math.max(1, Math.min(Math.max(lim, q < card.q ? q : card.q), q)); $('#cQ').textContent = card.q; touch(d); saveDecks(); renderDeck(); if (q > lim && q > card.q) toast(lim > 1 ? `Questa carta può avere al massimo ${lim} copie` : 'In Commander ogni carta va messa una sola volta, tranne le terre base'); };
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
      $$('#sres .opt').forEach(b => b.onclick = () => pickReplacement(d, card, normName(b.dataset.n)));
    }, 300);
  };
}
async function pickReplacement(d, card, name) {
  let info = null;
  try { info = (await Bridge.cardInfo([name]))[name]; } catch (e) { console.warn(e); }
  if (!info || !info.ok) { toast('Forge non conosce "' + name + '": non si può usare in partita', 4000); return; }
  const fresh = {n: info.name, q: 1, cmdr: card ? !!(card.cmdr || card.wasCmdr) : false, comp: card ? !!card.comp && !!info.companion : false, set: '', num: '', canCmdr: info.commander && (!info.background || info.creature), bg: !!info.background && !info.creature, anyN: info.anyN, type: info.type};
  if (info.tname && info.tname !== info.name) fresh.tn = info.tname;
  if (info.ci != null) fresh.ci = String(info.ci).replace(/C/g, '');
  if (fresh.cmdr) {
    const other = d.cards.find(c => c.cmdr && !c.bad && c !== card);
    let ok = fresh.canCmdr && !other;
    if (other) { try { const pi = (await Bridge.cardInfo([other.n, fresh.n]))[fresh.n]; ok = !!(pi && (pi.pairs || []).includes(other.n)); } catch (e) { ok = false; } }
    if (!ok) { toast(other ? fresh.n + ' non può fare coppia con ' + other.n + ' come comandante' : fresh.n + ' non può essere un comandante (serve una creatura leggendaria)', 4500); return; }
  }
  const isBasic = n => /^(Snow-Covered )?(Plains|Island|Swamp|Mountain|Forest|Wastes)$/.test(n);
  const many = isBasic(fresh.n) ? 99 : (info.anyN || 1);
  const dupCC = d.cards.find(c => c !== card && (c.cmdr || c.comp) && !c.bad && c.n === fresh.n);
  if (dupCC && many < 2) { toast(fresh.n + ' è già il tuo ' + (dupCC.cmdr ? 'comandante' : 'compagno'), 4000); return; }
  const same = d.cards.find(c => c.n === fresh.n && c !== card && !c.cmdr && !c.comp);
  if (same && many < 2) { toast(fresh.n + ' è già nel mazzo'); return; }
  if (card && !card.cmdr && !card.comp && many > 1) fresh.q = Math.min(card.q || 1, many);
  if (card && card.comp && !info.companion) toast(fresh.n + ' non è un compagno: va nel mazzo', 4000);
  if (same) { same.q = Math.min(99, same.q + fresh.q); if (card) d.cards = d.cards.filter(c => c !== card); touch(d); saveDecks(); closeSheet(); renderDeck(); toast((card ? card.n + ' → ' : '') + fresh.n); return; }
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
const normName = n => String(n).replace(/[\u2018\u2019\u02bc]/g, "'").replace(/[\u201c\u201d]/g, '"').replace(/\u00c6/g, 'Ae').replace(/\u00e6/g, 'ae').replace(/\s+/g, ' ').trim();
const csvSplit = l => { const r = []; let cur = '', q = false; for (const ch of String(l)) { if (ch === '"') q = !q; else if (ch === ',' && !q) { r.push(cur.trim()); cur = ''; } else cur += ch; } r.push(cur.trim()); return r; };
// CSV exports (Deckbox, Moxfield…): "Count,Name,Edition…" header → plain lines
function csvToList(text) {
  const ls = String(text).split(/\r?\n/).filter((l, i, a) => !/^\s*"?sep=.?"?\s*$/i.test(l)); const hi = ls.findIndex(l => l.trim());
  if (hi < 0 || !/,/.test(ls[hi])) return text;
  const hdr = csvSplit(ls[hi]).map(x => x.toLowerCase());
  const qi = hdr.findIndex(h => /^(count|qty|quantity|quantit[àa])$/.test(h)), ni = hdr.findIndex(h => /^(name|card name|card|nome)$/.test(h));
  if (qi < 0 || ni < 0) return text;
  const ei = hdr.findIndex(h => /^(edition|edition code|set|set code|set_code)$/.test(h)), bi = hdr.findIndex(h => /^(board|section|categor(?:y|ies))$/.test(h));
  return ls.slice(hi + 1).filter(l => l.trim()).map(l => { const c = csvSplit(l); const q = +c[qi] || 1, n = c[ni] || ''; if (!n) return ''; const e = ei >= 0 && /^[A-Za-z0-9]{2,6}$/.test(c[ei] || '') ? ` (${c[ei].toUpperCase()})` : ''; const b = bi >= 0 ? (c[bi] || '').toLowerCase() : ''; if (/maybe|consider|side/.test(b)) return ''; return (/command/.test(b) ? 'Commander: ' : /compan|compagn/.test(b) ? 'Companion: ' : '') + q + ' ' + n + e; }).filter(Boolean).join('\n');
}
function xmlToList(text) {
  const t = String(text);
  if (!/<\?xml|<Deck\b|<Cards\s|<cockatrice_deck|<zone\s/i.test(t)) return text;
  const at = (s, k) => { const m = s.match(new RegExp('\\b' + k + '\\s*=\\s*(?:"([^"]*)"|\'([^\']*)\')', 'i')); return m ? (m[1] !== undefined ? m[1] : m[2]).replace(/&#x([0-9a-f]+);/gi, (q, h) => String.fromCodePoint(parseInt(h, 16))).replace(/&#(\d+);/g, (q, d) => String.fromCodePoint(+d)).replace(/&amp;/g, '&').replace(/&quot;/g, '"').replace(/&apos;|&#39;/g, "'") : ''; };
  const out = [];
  if (/<Cards\s/i.test(t)) { const main = [], side = []; for (const m of t.matchAll(/<Cards\s[^>]*>/gi)) { const n = at(m[0], 'Name'), q = +at(m[0], 'Quantity') || 1; if (n) (/^true$/i.test(at(m[0], 'Sideboard')) ? side : main).push(q + ' ' + n); } return main.join('\n') + (side.length ? '\n' + side.map(x => 'SB: ' + x).join('\n') : ''); }
  let zone = 'main';
  for (const m of t.matchAll(/<zone\s[^>]*>|<card\s[^>]*>/gi)) { if (/^<zone/i.test(m[0])) { zone = at(m[0], 'name').toLowerCase(); continue; } const n = at(m[0], 'name'), q = +at(m[0], 'number') || 1; if (n && zone !== 'tokens') out.push((zone === 'side' ? 'SB: ' : '') + q + ' ' + n); }
  return out.join('\n');
}
function parseList(text) {
  text = csvToList(xmlToList(text));
  const out = []; let sec = '', blankAfterCards = false, newBlock = false, tail = [];
  const lines = String(text).replace(/[\u200B-\u200F\u202A-\u202E\u2060-\u2069\u00AD\uFEFF]/g, '').split(/\r?\n/).map(l => l.trim().replace(/\*\*/g, '').replace(/^(\d+)\s*[-–]\s+(?=\S)/, '$1 ').replace(/^[-*•·]\s+/, '').replace(/^\d+[.)]\s+(?=\d+\s*x?\s)/i, '').replace(/^(\d+)[.)]\s+(?=[A-Za-z])/, (m, n) => /^\d+[.)]\s/.test(m) ? '1 ' : m).replace(/^#{2,}\s*/, '').replace(/^(commanders?|comandant[ei]|companion|compagno|deck|mazzo|sideboard)\s*(\(\d+\))\s*:\s*$/i, '$1 $2').replace(/^(commanders?|comandant[ei]|companion|compagno|deck|mazzo|sideboard)(?:\s+-\s+|\s*[—–]\s*)(?=\S)/i, '$1: ').replace(/^(\d+)\s*×\s*/, '$1 ').replace(/^(?!(?:commanders?|comandant[ei]|companion|compagno|deck|mazzo|sideboard)\s*:)([A-Za-zÀ-ÿ"'].*?)\s+[x×]\s*(\d+)(?=\s+[(\[]|$)/i, '$2 $1').replace(/^x(\d+)\s+/i, '$1 ').replace(/^([A-Za-zÀ-ÿ][A-Za-zÀ-ÿ \/&-]*\s*\(\d+\))\s*:$/, '$1'));
  // a plain list of names (no quantities): one copy each
  const hasQty = lines.some(l => /^\s*\d+\s*x?\s*\S/i.test(l));
  let restoreSec = null;
  for (let line of lines) {
    let inl = false;
    if (restoreSec !== null) { sec = restoreSec; restoreSec = null; }
    line = line.trim();
    { const ih = line.match(/^(commanders?|comandant[ei]|companion|compagno|deck|mazzo|sideboard)\s*:\s*(\S.*)$/i); if (ih) { restoreSec = sec; sec = ih[1].toUpperCase(); line = ih[2].replace(/^(?!\d)(.+?)\s+[x×]\s*(\d+)(?=\s+[(\[]|$)/i, '$2 $1'); if (!/^\d/.test(line)) line = '1 ' + line; inl = true; } }
    if (hasQty && /COMMANDER|COMANDANT|COMPANION|COMPAGNO/.test(sec) && !/^\d/.test(line) && !/^(\[|\/\/|#)/.test(line) && line && !/^(commanders?|comandant[ei]|sideboard|maybeboard|companion|compagno|deck|mazzo|main|mainboard|tokens?|pedine)\s*:?(\s*\(\d+\))?$/i.test(line) && !/^[A-Za-zÀ-ÿ][A-Za-zÀ-ÿ \/&-]*\s*\(\d+\)$/.test(line)) line = '1 ' + line;
    if (!line) { if (out.length) { blankAfterCards = true; newBlock = true; } if (/COMMANDER|COMANDANT|COMPANION|COMPAGNO/.test(sec) && out.length) sec = ''; continue; }
    if (hasQty && !inl && line && !/^\d/.test(line) && !/^(\[|\/\/|#|SB:)/i.test(line) && !/[=]/.test(line) && !/MAYBEBOARD|CONSIDERING|METADATA|TOKENS?$/.test(sec) && !/^(commanders?|comandant[ei]|sideboard|maybeboard|companion|compagno|deck|mazzo|main|mainboard|tokens?|pedine|about|name)\s*:?(\s*\(\d+\))?$/i.test(line) && !/^[A-Za-zÀ-ÿ][A-Za-zÀ-ÿ \/&-]*\s*\(\d+\)$/.test(line) && /^[A-Za-zÀ-ÿ"'(]/.test(line)) line = '1 ' + line;
    if (!hasQty && !inl && !/^(\[|\/\/|#)/.test(line) && !/^(commanders?|comandant[ei]|sideboard|maybeboard|companion|compagno|deck|mazzo|main|mainboard|tokens?|pedine)\s*:?$/i.test(line) && !/^[A-Za-zÀ-ÿ][A-Za-zÀ-ÿ \/&-]*\s*\(\d+\)$/.test(line)) line = '1 ' + line;
    if (/^about$/i.test(line)) { sec = 'METADATA'; continue; }
    let sb = false;
    if (/^SB:\s*/i.test(line)) { line = line.replace(/^SB:\s*/i, ''); sb = true; }
    let h = null;
    if (/^\[.*\]$/.test(line)) h = line.slice(1, -1); else if (/^\/\//.test(line)) h = line.replace(/^\/\/\s*/, '');
    else if (/^(commanders?|comandant[ei]|sideboard|maybeboard|companion|compagno|deck|mazzo|main|mainboard|tokens?|pedine)\s*:?(\s*\(\d+\))?$/i.test(line)) h = line.replace(/\s*\(\d+\)$/, '').replace(/:$/, '');
    else if (/^[A-Za-zÀ-ÿ][A-Za-zÀ-ÿ \/&-]*\s*\(\d+\)$/.test(line)) h = line.replace(/\s*\(\d+\)$/, '');
    if (h !== null) { sec = h.toUpperCase(); continue; }
    if (/MAYBEBOARD|CONSIDERING|METADATA|TOKENS?$/.test(sec)) continue;
    const m = line.match(/^(\d+)(?:\s*x\s+|x(?=[A-Za-z])|\s+)(.+)$/i); if (!m) continue;
    const side = sb || /SIDEBOARD/.test(sec), comp = /COMPANION|COMPAGNO/.test(sec);
    let rest = m[2]; const cmdrTag = /\*CMDR\*|#\s*!Commander|\s\((commander|comandante)\)/i.test(rest); rest = rest.replace(/\s+\((commander|comandante)\)(?=\s|$)/i, '').trim();
    rest = rest.replace(/\s*\^[^^]*\^/g, '').replace(/\s+\*[A-Z-]+\*/gi, '').replace(/\s+#.*$/, '').trim();
    rest = rest.replace(/\s+<[^>]+>/g, '').replace(/\s+\((?:F|Foil|E|Etched)\)(?=\s*(?:\[[A-Z0-9]{2,6}\])?\s*$)/i, '').trim();
    let cats = '', brSet = ''; const cm = rest.match(/\s+\[([^\]]*)\]\s*$/);
    if (cm) { cats = cm[1]; rest = rest.slice(0, cm.index).replace(/\s+\*[A-Z-]+\*/gi, '').trim(); if (/^[A-Z0-9]{2,6}$/.test(cats)) { brSet = cats; cats = ''; } }
    if (/maybeboard|sideboard|considering|\{noDeck\}|^tokens?\b/i.test(cats) && !/companion|compagno/i.test(cats)) continue;
    // "Commander: A + B" (each part may carry its own quantity and set): parse the parts as commander lines
    if ((cmdrTag || /COMMANDER|COMANDANTE/.test(sec)) && /\s\+\s/.test(rest) && !/^\+/.test(rest)) { for (let part of rest.split(/\s+\+\s+/)) if ((part = part.trim().replace(/^(?!\d)(.+?)\s+[x×]\s*(\d+)(?=\s+[(\[]|$)/i, '$2 $1'))) for (const e of parseList('Commander\n' + (/^\d/.test(part) ? '' : '1 ') + part)) out.push(Object.assign(e, {cmdr: true})); continue; }
    let set = '', num = '';
    { const dp = rest.match(/^\[([A-Za-z0-9]{2,6})(?:#([\w★\-]+))?\]\s+(.+)$/); if (dp) { set = dp[1].toUpperCase(); num = dp[2] || ''; rest = dp[3]; } }
    // a set written by its full name, "(Commander Legends)": not a code Forge knows, drop it
    { const sn = rest.match(/^(.+?)\s+\(([A-Z](?=[^)]*[a-z])[A-Za-z0-9:'’&,. \-—–"]{3,}|[A-Z][A-Z0-9 :'’&,.\-—–]{6,})\)(?:\s+[\w★\-]+)?$/); if (sn && !/^B\.F\.M\./.test(rest) && !/^Not /.test(sn[2])) rest = sn[1]; }
    let mm = rest.match(/^(.*?)\s+\(([A-Za-z0-9]{2,6})\)(?:\s+([\w★\-]+))?\s*$/);
    if (mm) { rest = mm[1]; set = mm[2].toUpperCase(); num = mm[3] || ''; }
    else if ((mm = rest.match(/^([^|]+)\|([A-Za-z0-9]{2,6})(?:\|\[([\w\-★]+)\])?/))) { rest = mm[1]; set = mm[2].toUpperCase(); num = mm[3] || ''; }
    if (!set && brSet) set = brSet;
    rest = normName(rest.replace(/\s+\[[^\]]*\]\s*$/, '')).replace(/\s+\/\s+(?!\/)/, ' // ').replace(/^([^/]*[A-Za-z])\/([A-Za-z][^/]*)$/, '$1 // $2');
    const cmdr = cmdrTag || /COMMANDER|COMANDANTE/.test(sec) || /^commander/i.test(cats.split(/[,{]/)[0].trim());
    const entry = {n: rest, q: +m[1], cmdr, set, num};
    if (comp || /companion|compagno/i.test(cats)) entry.comp = true;
    else if (side && !cmdr) entry.side = true;
    if (blankAfterCards && !sec) { if (newBlock) { tail = []; newBlock = false; } tail.push(entry); }
    const ex = !(blankAfterCards && !sec) && out.find(c => c.n.toLowerCase() === rest.toLowerCase() && !cmdr && !c.cmdr && !c.side && !c.comp && !entry.side && !entry.comp);
    if (ex) ex.q += +m[1]; else out.push(entry);
  }
  // MTGO / Apprentice exports put the commander(s) after a blank line or as sideboard: mark them as candidates
  if (!out.some(c => c.cmdr)) {
    const sd = out.filter(c => c.side), one = a => a.every(c => (c.q || 1) === 1);
    const cand = sd.length && (sd.length <= 2 ? sd.some(c => c.q === 1) : sd.length === 3 && one(sd)) ? sd : sd.length > 3 && sd.some(c => c.q === 1) ? sd.filter(c => c.q === 1) : tail.length && (tail.length <= 2 || (tail.length === 3 && one(tail))) ? tail : [];
    cand.forEach(c => { if (c.side) c.fromSide = true; c.cmdr = true; c.side = false; c.guess = true; });
  } else out.forEach(c => { if (c.side && (c.q || 1) === 1) { c.side = false; c.fromSide = true; c.sideComp = true; } });
  // a sideboard card next to a commander header can only be the companion (decided after cardInfo)
  return out.filter(c => !c.side);
}
$('#btnDoImport').onclick = async () => {
  const cards = parseList($('#impText').value);
  if (!cards.length || cards.reduce((a, c) => a + (c.q || 1), 0) < 5) { $('#impMsg').textContent = 'Non trovo carte: incolla una riga per carta, come "1 Sol Ring".'; return; }
  $('#impMsg').textContent = 'Controllo le carte…';
  try {
    const info = await Bridge.cardInfo(cards.map(c => c.n));
    cards.forEach(c => { const i = info[c.n]; if (!i || !i.ok) c.bad = true; else { c.n = i.name; c.canCmdr = i.commander && (!i.background || i.creature); c.bg = !!i.background && !i.creature; c.compKw = !!i.companion; c.anyN = i.anyN; c.pairs = i.pairs || []; if (i.tname && i.tname !== i.name) c.tn = i.tname; if (i.type) c.ftype = i.type; if (i.ci != null && c.ci == null) c.ci = String(i.ci).replace(/C/g, ''); } });
    // keep only legal commanders; two of them only if they are a legal pair (partner, background...)
    cards.forEach(c => { if (c.bad && c.cmdr) c.wasCmdr = true; });
    const marked = cards.filter(c => c.cmdr && (c.canCmdr || c.bg));
    cards.forEach(c => { c.cmdr = false; });
    // best choice: a legal pair, else a single commander (a companion only if nothing else), never a lone Background
    let pick = null;
    for (const a of marked) for (const b of marked) if (!pick && a !== b && (a.pairs || []).includes(b.n)) pick = [a, b];
    if (!pick) { const one = marked.find(c => c.canCmdr && !c.compKw) || marked.find(c => c.canCmdr); if (one) pick = [one]; }
    if (pick) pick.forEach(c => { c.cmdr = true; c.q = 1; });
    for (let i = cards.length - 1; i >= 0; i--) { const c = cards[i]; if (!c.cmdr && (c.anyN || 1) < 2 && cards.some(x => x !== c && (x.cmdr || (x.comp && !c.comp)) && x.n === c.n)) cards.splice(i, 1); }
    for (let i = cards.length - 1; i >= 0; i--) { const c = cards[i]; if (c.comp && !c.cmdr && cards.some(x => x.cmdr && x.n === c.n)) cards.splice(i, 1); }
    // a guessed companion that lost stays as companion; other losers that came from the sideboard leave the deck
    cards.forEach(c => { if ((c.fromSide || c.guess) && !c.cmdr && c.compKw && (pick || c.sideComp)) c.comp = true; });
    { let one = false; cards.forEach(c => { if (!c.comp || c.bad) return; if (!c.compKw) { c.comp = false; toast(`${c.n} non è un compagno: va nel mazzo`, 3500); } else if (one) c.comp = false; else one = true; }); }
    // guessed sideboard cards that are not the commander stay out of the deck
    for (let i = cards.length - 1; i >= 0; i--) if (cards[i].fromSide && !cards[i].cmdr && !cards[i].comp && (pick || cards[i].sideComp)) cards.splice(i, 1);
    // same card under two spellings: merge
    for (let i = cards.length - 1; i >= 0; i--) { const j = cards.findIndex(c => c !== cards[i] && !c.bad && c.n === cards[i].n && !c.cmdr && !c.comp && !cards[i].cmdr && !cards[i].comp); if (j >= 0 && j < i) { cards[j].q += cards[i].q; cards.splice(i, 1); } }
    cards.forEach(c => { delete c.guess; delete c.fromSide; delete c.sideComp; });
    const over = cards.filter(c => !c.cmdr && !c.bad && c.q > (c.anyN || 1) && !/^(Plains|Island|Swamp|Mountain|Forest|Wastes|Snow-Covered .*)$/.test(c.n));
    if (over.length) setTimeout(() => toast('In Commander ogni carta va messa una sola volta: controlla ' + over.map(c => c.n).join(', '), 6000), 7500);
  } catch (e) { console.warn(e); }
  $('#impMsg').textContent = 'Cerco le immagini…';
  const sfOk = await sfCollection(cards);
  cards.forEach(c => { if (c.set && c.img) { c.year = c.year || ''; } if (!c.type && c.ftype) c.type = c.ftype; delete c.ftype; });
  const d = {id: 'd' + Date.now(), created: Date.now(), name: $('#impName').value.trim() || (cards.find(c => c.cmdr) || cards[0]).n, cards, imgsDone: sfOk};
  decks.push(d); saveDecks();
  const bad = cards.filter(c => c.bad);
  const noCmdr = !cards.some(c => c.cmdr && !c.bad);
  if (bad.length) toast('Forge non conosce: ' + bad.slice(0, 5).map(c => c.n).join(', ') + (bad.length > 5 ? ` e altre ${bad.length - 5}` : '') + (noCmdr ? '. Tocca la carta e usa Sostituisci per correggerla.' : ''), 6000);
  if (noCmdr) setTimeout(() => toast('Non trovo un comandante valido: apri una carta leggendaria del mazzo e scegli "Rendi comandante".', 6000), bad.length ? 6200 : 0);
  cur = hist.pop() || 'scrDecks'; openDeck(d.id);
};

function forgeDeckText(d) {
  const line = c => `${c.q} ${c.n}${c.set ? '|' + c.set + (c.num ? '|[' + c.num + ']' : '') : ''}`;
  const comp = d.cards.filter(c => c.comp && !c.bad);
  return `[metadata]\nName=${d.name}\n[Commander]\n${d.cards.filter(c => c.cmdr && !c.bad).map(line).join('\n')}\n[Main]\n${d.cards.filter(c => !c.cmdr && !c.comp && !c.bad).map(line).join('\n')}\n` + (comp.length ? `[Sideboard]\n${comp.map(line).join('\n')}\n` : '');
}

/* ------------------------------------------------------------------ sheet */
let sheetLocked = false;
function openSheet(html, opt = {}) {
  { const t = $('#toast'); if (t) t.classList.add('compact'); }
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
const PCI = {ENERGY: '⚡', EXPERIENCE: '✧', RAD: '☢', TICKET: '🎟'};
const CNT = {LEVEL: 'liv.', QUEST: 'miss.', VERSE: 'verso', DIVINITY: 'divin.', VELOCITY: 'veloc.', FUSE: 'miccia', STORAGE: 'dep.', SPORE: 'spora', BLOOD: 'sangue', DOOM: 'cond.', ICE: 'ghiaccio', PAGE: 'pag.', PLAGUE: 'piaga', GROWTH: 'cresc.', LUCK: 'fort.', BOUNTY: 'taglia', GEM: 'gemma', FLOOD: 'inond.', FATE: 'fato', EGG: 'uovo', FEATHER: 'piuma', FINALITY: 'final.', FLYING: 'volare', STUDY: 'studio', WISH: 'desid.', DEPLETION: 'esaur.', KI: 'ki', LORE: 'cap.', LOYALTY: 'fed.', DEFENSE: 'dif.', CHARGE: 'car.', TIME: 'tempo', STUN: 'stord.', SHIELD: 'scudo', OIL: 'olio', AGE: 'età', FADE: 'svan.', ENERGY: 'energia', POISON: 'veleno', EXPERIENCE: 'esper.'};
let nameById = {}, attachMap = {};
function cardEl(c, w, opt = {}) {
  const el = document.createElement('div');
  el.className = 'cd ' + colorClass(c) + (c.sel ? ' sel' : c.act ? ' act' : '') + (c.hi ? ' hi' : '') + (c.att ? ' att' : '') + (c.blk ? ' blk' : '') + (c.phased ? ' phased' : '');
  el.style.setProperty('--w', w + 'px');
  el.dataset.id = c.id;
  const src = cardImg(c);
  const name = c.hidden ? '' : tokName(c.tname || c.name || '');
  el.innerHTML = `<div class="fake"><div class="nm">${esc(name)}</div><div class="a ${c.hidden ? '' : 'art-' + (colorClass(c)[1] || 'c').toLowerCase()}"></div><div class="tl">${esc((c.type || '').split(' - ')[0])}</div><div class="tx">${w > 90 ? esc(cleanText(c.text || '')) : ''}</div></div>` + (src ? `<img src="${esc(src)}" alt="" onerror="this.remove()">` : '');
  if (c.creature && c.pow !== undefined) el.insertAdjacentHTML('beforeend', `<div class="pt">${c.pow}/${c.tou}</div>`);
  if (c.loy) el.insertAdjacentHTML('beforeend', `<div class="pt${c.creature ? ' loy' : ''}">${esc(c.loy)}</div>`);
  const bd = [];
  if (opt.n > 1) bd.push(`<span class="bd n">×${opt.n}</span>`);
  if (c.facedown) bd.push('<span class="bd fd">coperta</span>');
  if (c.token && opt.field && !/Gettone|Token|pedina/i.test(c.tname || '')) bd.push('<span class="bd tk">pedina</span>');
  if (opt.field && attachMap[c.id]) bd.push(`<span class="bd at">📎 ${esc(attachMap[c.id].join(', '))}</span>`);
  if (c.counters) for (const [k, v] of Object.entries(c.counters).sort((a, b) => (/^(P1P1|M1M1|\+1\/\+1|-1\/-1)$/i.test(b[0]) ? 1 : 0) - (/^(P1P1|M1M1|\+1\/\+1|-1\/-1)$/i.test(a[0]) ? 1 : 0))) { if (c.pw && /^loyal/i.test(k)) continue; bd.push(`<span class="bd">${k === 'P1P1' || k === '+1/+1' ? '+' + v : k === 'M1M1' || k === '-1/-1' ? '−' + v : v + ' ' + esc(CNT[k.toUpperCase()] || k.toLowerCase().slice(0, 5))}</span>`); }
  if (c.attTo) { const an = /Nothing|^</.test(c.attToName || '') ? '' : c.attToName || ''; bd.push(`<span class="bd att">⚔${an ? ' ' + esc(an) : ''}</span>`); }
  if (c.phased) bd.push('<span class="bd fd">fuori fase</span>');
  if (c.ringBearer) bd.push('<span class="bd" title="Portatore dell\'Anello">💍</span>');
  if (c.blocks && c.blocks.length) bd.push(`<span class="bd blk">🛡 ${esc(c.blocks.map(id => nameById[id] || '').join(', '))}</span>`);
  if (c.dmg) bd.push(`<span class="bd dmg">−${c.dmg}</span>`);
  if (opt.field && w < 90) { const ci = bd.map((x, i) => /^<span class="bd">/.test(x) && !/💍/.test(x) ? i : -1).filter(i => i >= 0); if (ci.length > (c.tapped ? 2 : 3)) { const extra = ci.slice(c.tapped ? 1 : 2); bd[extra[0]] = `<span class="bd">+${extra.length} altri</span>`; for (const i of extra.slice(1).reverse()) bd.splice(i, 1); } }
  if (bd.length) el.insertAdjacentHTML('beforeend', `<div class="badges">${bd.join('')}</div>`);
  if (c.sick && c.creature && opt.field) el.insertAdjacentHTML('beforeend', '<div class="sick">💤</div>');
  if (!opt.noBind) bindCard(el, c, opt.group, opt.zone);
  if (c.tapped && opt.field) { const w2 = document.createElement('div'); w2.className = 'tapw'; w2.style.width = (w * 88 / 63) + 'px'; w2.style.height = w + 'px'; w2.style.setProperty('--w', w + 'px'); w2.appendChild(el); el.querySelectorAll(':scope>.badges,:scope>.pt').forEach(x => w2.appendChild(x)); return w2; }
  return el;
}
// English text left after cleanText: show the matching paragraph of the card's Italian oracle instead
const EN_W = /\b(chooses|nonchosencard|reveals|the|you|your|target|creatures?|until|of|and|with|that|this|cards?|each|players?|gets?|gains?|puts?|from|into|onto|enters|its|their|it|or|may|if|then|controls?|returns?|exile|create|tokens?|draws?|life|damage|deals|other|can't|has|have|instead|when|whenever|at|beginning|turn|opponent|two|three|four|five|colorless|destroy|creates|discards?|sacrifices?|search|library|graveyard|battlefield|counters?|attacking|blocking|spell|ability|value|less|more|power|toughness|green|red|blue|black|white|instead|tapped|untap)\b/gi;
const enIsh = t => (String(t).match(EN_W) || []).length >= 2;
function paraIt(t, card) {
  if (!card || !card.orac || !card.oracEn || !enIsh(t)) return null;
  // mostly Italian already (Forge translated part of it): one paragraph would replace good text and drop the rest
  { const itN = (String(t).match(/\b(il|lo|la|le|gli|di|del|della|che|una|un|infligge|danni|carta|carte|creatura|creature|sul|campo|battaglia|metti|puoi|ogni|tuo|tua|fino|alla|fine|turno|bersaglio|pesca|guadagni|esilia|rimetti|controlli)\b/gi) || []).length, enN = (String(t).match(EN_W) || []).length; if (itN >= 4 && itN >= enN) return null; }
  // "X deals 4 damage to Y. Raid — If …, instead …": translate the first sentence on its own and map only the ability-word line
  { const sp = String(t).match(/^([\s\S]+?\.)\s+([A-Z][\w' ]{2,30} — [\s\S]+)$/); if (sp) { const p2 = paraIt(sp[2], card), c1 = cleanText(sp[1]); if (p2 && !enIsh(c1)) return c1 + ' ' + p2; } }
  const rem = x => /^\([^()]*\)$/.test(x); let en = card.oracEn.split(/\n+/).map(x => x.trim()).filter(Boolean), it = card.orac.split(/\n+/).map(x => x.trim()).filter(Boolean);
  if (en.length !== it.length) { en = en.filter(x => !rem(x)); it = it.filter(x => !rem(x)); }
  if (en.length !== it.length) return null;
  const nm = [card.name, card.tname].filter(Boolean).map(x => x.toLowerCase());
  const norm = x => { x = String(x).toLowerCase().replace(/\([^)]*\)/g, ' '); for (const n of nm) x = x.split(n).join(' '); return new Set(x.replace(/[^a-z0-9{}\/+\-' ]/g, ' ').split(/\s+/).map(w => w.replace(/'s$/, '')).filter(w => w.length > 2)); };
  const tw = norm(t); if (tw.size < 3) return null;
  // text made of two or more whole paragraphs (a spell and its "Raid — … instead" line): give them all
  { const full = []; const covered = new Set(); en.forEach((p, i) => { const ps = norm(p); if (ps.size < 4) return; let hit = 0; for (const w of ps) if (tw.has(w)) hit++; if (hit / ps.size >= 0.8) { full.push(i); for (const w of ps) if (tw.has(w)) covered.add(w); } });
    if (full.length >= 2 && full.every((x, k) => !k || x === full[k - 1] + 1) && covered.size / tw.size >= 0.75) return full.map(i => it[i].replace(/\s*\([^)]*\)\s*$/, '').trim()).join(' '); }
  let best = -1, bs = 0, second = 0;
  const tT = /\btarget\b/i.test(t), tE = /\b(each|all)\b/i.test(t);
  en.forEach((p, i) => { const ps = norm(p); if (!ps.size) return; if (en.length > 1 && tT !== /\btarget\b/i.test(p) && tE !== /\b(each|all)\b/i.test(p)) return; let hit = 0; for (const w of tw) if (ps.has(w)) hit++; let sc = 2 * hit / (tw.size + ps.size); if (en.length === 1 && tw.size >= 5) sc = Math.max(sc, hit / tw.size * 0.8); if (sc > bs) { second = bs; bs = sc; best = i; } else if (sc > second) second = sc; });
  if (best < 0 || bs < 0.45 || bs - second < 0.08) return null;
  const r = it[best].replace(/\s*\([^)]*\)\s*$/, '').trim().replace(/\bcosto di mana convertito\b/g, 'valore di mana');
  return r || null;
}
// an English sentence whose Italian paragraph is already in the text (a sub-ability repeated by Forge): drop it
function dropDupEn(t, card) {
  if (!card || !card.orac || !enIsh(t) || (card.oracEn && card.orac === card.oracEn)) return t;
  const parts = String(t).split(/(?<=\.)\s+(?=[A-Z])/);
  if (parts.length < 2) return t;
  const ns = x => String(x).replace(/\s+/g, ' ').trim().replace(/\.$/, '').toLowerCase();
  const itIn = ns(t).includes(ns(card.orac)), enAll = ns(card.oracEn || '');
  const keep = parts.filter(p => { if (!enIsh(p)) return true; if (itIn && ns(p).length > 15 && enAll.includes(ns(p))) return false; const pi = paraIt(p, card); if (!pi || (enAll && enAll.includes(ns(pi).slice(0, 40)))) return true; const pc = pi.replace(/[.\s]+$/, ''); const body = pc.replace(/^[^:]{1,60}:\s*/, ''); return !(String(t).includes(pc.slice(-40)) && (String(t).includes(pc.slice(0, 40)) || String(t).includes(body.slice(0, 40)))); });
  return keep.length && keep.length < parts.length ? keep.join(' ') : t;
}
const nmIt = n => { if (typeof G === 'undefined' || !G || !G.players) return n; for (const pl of G.players) for (const z of ['hand', 'battlefield', 'graveyard', 'exile', 'command']) for (const c of pl[z] || []) if (c && c.name === n && c.tname) return c.tname; return n; };
const swName = (t, en, it) => String(t).replace(new RegExp('(?<![\\wÀ-ÿ])' + en.replace(/[.*+?^${}()|[\]\\]/g, '\\$&') + '(?![\\wÀ-ÿ])', 'g'), () => it);
function stackTN(s) {
  const self = s.src ? [s.src.tname, s.src.name].filter(Boolean) : [];
  if (!(s.tc || []).length && !(s.tp || []).length && !(s.ts || []).length) {
    const out = [], txt = String(s.text || ''); const add = n0 => { const n = String(n0 || '').trim(); if (!n) return; const v = /^(IA|Tu|You)$/.test(n) ? (n === 'IA' ? 'IA' : 'Tu') : cleanText(/(?:Gettone|Token)$/.test(n) ? tokName(n) : n); if (!out.includes(v)) out.push(v); };
    for (const m of txt.matchAll(/Targeting: \[([^()]*?(?:\(\d+\)[^()]*?)*)\]\)?/g)) for (const q of m[1].matchAll(/([^\[\],]+?) \((\d+)\)/g)) add(nameById[+q[2]] || q[1]);
    for (const m of txt.matchAll(/\(Targeting: ([^()\[\]]+?) \((\d+)\)\)/g)) add(nameById[+m[2]] || m[1]);
    for (const m of txt.matchAll(/\(Targeting: (IA|Tu|You)\)/g)) add(m[1]);
    // the source itself only when it is one of several targets (coin flips list the source alone)
    const selfIt = self.map(n => cleanText(n));
    return out.length > 1 ? out : out.filter(v => !selfIt.includes(v) && !self.includes(v));
  }
  return [...(s.tc || []).map(id => nameById[id]).filter(n => n && (!self.includes(n) || (s.tc || []).length > 1)).map(n => cleanText(/(?:Gettone|Token)$/.test(n) ? tokName(n) : n)), ...(s.tp || []).map(id => id === myId ? 'Tu' : 'IA'), ...(s.ts || []).map(id => { const o = (G && G.stack || []).find(x => x.id === id); return o && o.src ? tokName(o.src.tname || o.src.name) : null; }).filter(Boolean)];
}
function tailIsTargets(tail, tnAll) {
  const toks = [...new Set([...tnAll, ...tnAll.map(n => n.replace(/^Pedina /, '')), 'Tu', 'IA'])].filter(Boolean).sort((a, b) => b.length - a.length).map(x => x.toLowerCase());
  let r = String(tail).trim().toLowerCase(), k = 0;
  while (r && k++ < 20) { const t = toks.find(x => r.startsWith(x)); if (!t) return false; r = r.slice(t.length).replace(/^ \(\d+ dann[oi]\)/, '').replace(/^(, | e )/, '').trim(); }
  return !r;
}
function clashFix(t, orac) {
  t = String(t).replace(/(\.)\s+[^.\n]{1,60} - (?=Scontrati con un avversario)/, '$1 ');
  if (orac && /Scontrati con un avversario\.(\s*\(X=\d+\))?\s*$/.test(t) && !/Se vinci/.test(t)) { const m = String(orac).match(/[Ss]contrati con un avversario\.([^\n(]*?Se vinci[^\n(]*\.)/); if (m) t = t.replace(/Scontrati con un avversario\.(\s*\(X=\d+\))?\s*$/, (q, x) => 'Scontrati con un avversario.' + m[1].replace(/\s+$/, '') + (x || '')); }
  return t;
}
function stackTxt(s) {
  let t = cleanText(s.text || '');
  if (!s.src) return t;
  t = dropDupEn(t, s.src);
  if (/^[^.\n]{2,80} can be your commander\.?\s*$/.test(t) && s.src.orac) { const ps = String(s.src.orac).split(/\n+/).map(x => x.trim()).filter(x => x && !/comandante/i.test(x)); if (ps.length) t = cleanText(ps.join(' ')); }
  const tn = stackTN(s);
  if (s.src.name && s.src.tname && s.src.name !== s.src.tname) t = swName(t, s.src.name, s.src.tname);
  t = t.replace(/(^|- |\. )Clash with an opponent\.\s*$/, '$1Scontrati con un avversario.');
  if (/Scontrati con un avversario\.(\s*\(X=\d+\))?\s*$/.test(t) && !/Se vinci/.test(t) && s.src.orac) { const m = String(s.src.orac).match(/[Ss]contrati con un avversario\.([^\n(]*?Se vinci[^\n(]*\.)/); if (m) t = t.replace(/Scontrati con un avversario\.(\s*\(X=\d+\))?\s*$/, (q, x) => 'Scontrati con un avversario.' + m[1].replace(/\s+$/, '') + (x || '')); }
  t = t.replace(/(\.)\s+[^.\n]{1,60} - (?=Scontrati con un avversario)/, '$1 ');
  for (const n of [s.src.tname, s.src.name].filter(Boolean)) t = t.split(' → ' + n).join('');
  const addT = x0 => { const x = dedupSent(x0); const miss = tn.filter(n => !(n === 'IA' ? /\bIA\b/.test(x) : n === 'Tu' ? /\b(?:Tu|te|ti|tuo)\b/i.test(x) : x.toLowerCase().includes(n.toLowerCase()) || x.toLowerCase().includes(n.replace(/^Pedina /, '').toLowerCase()))); return miss.length ? x.replace(/\s*→\s*$/, '') + ' → ' + miss.join(', ') : x; };
  if (enIsh(t)) { const raw = String(s.text || '').replace(/^[^-]{1,60} - /, ''); const pi = paraIt(raw, s.src); if (pi) return addT(cleanText(pi)); }
  const names = [s.src.tname, s.src.name, s.src.tname && tokName(s.src.tname)].filter(Boolean);
  for (const n of names) { if (t === n + '.' && s.src.orac) { const pi = paraIt(String(s.text || '').replace(/^[^-]{1,60} - /, ''), s.src); if (pi) return addT(cleanText(pi)); } if (t === n || t === n + '.') return tn.length ? '→ ' + tn.join(', ') : ''; if (t.startsWith(n + ' - ')) t = t.slice(n.length + 3); else if (t.startsWith(n + ' ')) t = t.slice(n.length + 1); }
  return addT(t);
}
const TOK_FIX = {Fluttuare: 'Thrull', Pescare: 'Pesce', Traccia: 'Indizio', Elementare: 'Elementale', Map: 'Mappa', Egg: 'Uovo'};
const tokName = n => String(n).replace(/^L'anello$/, "L'Anello").replace(/^(\w+) (\w+) (?:Gettone|Token)$/, (m, a, b) => 'Pedina ' + (CTYPE[b] || b) + ' ' + (CTYPE[a] || a)).replace(/^(.+?) (?:Gettone|Token)$/, (m, x) => 'Pedina ' + (TOK_FIX[x] || CTYPE[x] || x));
function bindCard(el, c, group, zone) {
  let timer = null, long = false;
  el.addEventListener('pointerdown', () => { long = false; timer = setTimeout(() => { long = true; openZoom(c); }, 420); });
  ['pointerup', 'pointerleave', 'pointercancel'].forEach(ev => el.addEventListener(ev, () => clearTimeout(timer)));
  el.addEventListener('click', e => {
    e.stopPropagation(); if (long) return;
    const target = group ? (group.find(x => x.sel && !x.hi) || group.find(x => x.sel) || group.find(x => x.act) || c) : c;
    if (target.sel || target.act) act({a: 'card', id: target.id});
    else if ((myIds.has(target.id) || zone) && !pendingAsk && !c.hidden) act({a: 'card', id: target.id});
    else openZoom(c);
  });
  el.addEventListener('contextmenu', e => e.preventDefault());
}
// card text for the zoom: English lines (Forge could not match them) become their Italian oracle paragraph
function zoomTxt(c) {
  const r = zoomTxt0(c);
  return String(r).replace(/\s*\/\/\s*$/, '');
}
function zoomTxt0(c) {
  const t = cleanText(c.text || '');
  // Sagas: Forge's text can lose chapter lines ("I, II, III, IV — …"): the oracle has them all
  { const ch = x => (String(x).match(/^\(?[IVX]+(?:, [IVX]+)* —/gm) || []).length; if (c.orac && ch(c.orac) > ch(t)) return cleanText(c.orac); }
  if (!c.orac || !enIsh(t)) return t;
  let bad = false;
  const out = t.split(/\n+/).map(l => { if (!enIsh(l)) return l; const d = dropDupEn(l, c); if (d !== l && !enIsh(d)) return d; const pi = paraIt(l, c); if (pi) return pi; bad = true; return l; });
  if (!bad) return out.filter((l, i) => !l.trim() || out.indexOf(l) === i).join('\n');
  return cleanText(c.orac);
}
function openZoom(c) {
  const z = $('#zoom'); z.innerHTML = '';
  const big = cardEl(Object.assign({}, c, {sel: false, act: false, att: false, blk: false, hi: false}), Math.min(innerWidth * .78, 340), {noBind: true});
  big.classList.add('big'); z.appendChild(big);
  if (!c.hidden) z.insertAdjacentHTML('beforeend', `<div class="txt">${c.stackText ? '<b style="color:var(--acc)">Sulla pila:</b> ' + esc(c.stackClean ? c.stackText : cleanText(c.stackText)) + '<br><br>' : ''}${c.room ? '<b style="color:var(--acc)">Stanza attuale: ' + esc(cleanText(c.room)) + '</b><br><br>' : ''}${c.ringBearer ? '<b style="color:var(--acc)">💍 Portatore dell\'Anello</b><br><br>' : ''}<b>${esc(tokName(c.tname || c.name))}</b>${c.tname && c.name && c.tname !== c.name && !c.fdHidden && !/(?:Gettone|Token)$/.test(c.tname) ? ` <small style="color:var(--muted)">(${esc(c.name)})</small>` : ''}<br><small style="color:var(--muted)">${esc(c.ttype || c.type || '')} ${esc(c.cost || '')}</small><br>${esc(zoomTxt(c))}${zoomExtra(c)}</div>`);
  z.classList.add('on');
}
function zoomExtra(c) {
  const x = [];
  if (c.facedown) x.push(c.fdHidden ? "<i>Carta a faccia in giù dell'IA: non puoi vedere cos'è.</i>" : '<i>Carta a faccia in giù: solo tu la vedi.</i>');
  if (c.named) x.push('Carta nominata: <b>' + esc(c.named) + '</b>');
  if (c.chosenType) x.push('Tipo scelto: <b>' + esc(c.chosenType) + '</b>');
  if (c.chosenColors) x.push('Colore scelto: <b>' + esc(itColors(c.chosenColors)) + '</b>');
  if (attachMap[c.id]) x.push('Con: <b>' + esc(attachMap[c.id].join(', ')) + '</b>');
  if (c.attachedTo !== undefined && nameById[c.attachedTo]) x.push('Assegnata a: <b>' + esc(nameById[c.attachedTo]) + '</b>');
  if (c.alt) x.push(`<span style="color:var(--muted)">Altra faccia:</span> <b>${esc(c.alt.tname || c.alt.name)}</b><br><small style="color:var(--muted)">${esc(c.alt.type || '')}</small><br>${esc(cleanText(c.alt.text || ''))}`);
  return x.length ? '<br><br>' + x.join('<br>') : '';
}
const IT_COLORS = {white: 'bianco', blue: 'blu', black: 'nero', red: 'rosso', green: 'verde', colorless: 'incolore'};
const itColors = s => String(s).replace(/\b(white|blue|black|red|green|colorless)\b/gi, m => IT_COLORS[m.toLowerCase()]);
function closeZoom() { $('#zoom').classList.remove('on'); }
$('#zoom').onclick = closeZoom;

/* ------------------------------------------------------------------ game */
let trainingGame = false; let lastLeave = 0; let modeSeq = {}; let G = null, myId = -1, pendingAsk = null, gameMeta = null, leaving = false, stopsSent = false;
function act(o) { if (pendingAsk && o.a !== 'answer') return; Bridge.action(o); }
function startGame() {
  const m = deckById(settings.mine), a = deckById(settings.ai);
  if (!m || !a || !engineReady) return;
  m.used = a.used = Date.now(); saveDecks();
  imgByName = {};
  [...m.cards, ...a.cards].forEach(c => { if (c.img) imgByName[c.n.toLowerCase()] = c.img; });
  LS.set('ta_running', {ai: a.name});
  gameMeta = {ai: a.name, mine: m.name, myCmdr: m.cards.find(c => c.cmdr), aiCmdr: a.cards.find(c => c.cmdr)};
  G = null; pendingAsk = null; leaving = false;
  $('#oppField').innerHTML = $('#myField').innerHTML = $('#hand').innerHTML = $('#stack').innerHTML = '';
  $('#pmsg').textContent = 'Mescolo i mazzi…'; $('#b1').classList.add('hide'); $('#b2').classList.add('hide');
  document.querySelectorAll('.over').forEach(x => x.remove());
  show('scrGame');
  trainingGame = !!settings.training && settings.level === 'Experimental';
  Bridge.start(forgeDeckText(m), forgeDeckText(a), settings.level, trainingGame);
}
function recordLeave() {
  // the loss counts at once: the engine's own game-over message may never come (abandoned mid-search, quick restart)
  if (gameMeta) { history.unshift({r: 'l', ai: gameMeta.ai, turn: (G && G.turn) || 0, at: Date.now()}); history = history.slice(0, 50); LS.set('ta_hist_v1', history); gameMeta = null; }
  LS.set('ta_running', null);
}
/* a bug noted while playing goes straight into the game's file, with what the page shows at that moment */
let bugs = [], bugTrail = [];
{ const act = Bridge.action.bind(Bridge); Bridge.action = o => { bugTrail.push('tocco: ' + JSON.stringify(o) + (o && o.id !== undefined && nameById[o.id] ? ' ' + nameById[o.id] : '')); bugTrail = bugTrail.slice(-12); act(o); }; }
function bugShown() {
  const one = e => ((e && e.innerText) || '').replace(/\s+/g, ' ').trim();
  const out = [`turno ${G ? G.turn : '?'} fase ${G ? G.phase : '?'} ${G && G.active === myId ? '(del giocatore)' : "(dell'IA)"}`, 'messaggio: ' + one($('#pmsg')), 'tasti: ' + ['#b3', '#b2', '#b1'].map(q => $(q)).filter(b => b && !b.classList.contains('hide')).map(one).join(' | ')];
  if ($('#sheet').classList.contains('on')) out.push('foglio aperto: ' + one($('#sheetBody')).slice(0, 900));
  if ($('#stack') && one($('#stack'))) out.push('pila: ' + one($('#stack')).slice(0, 600));
  return out.concat(bugTrail).join('\n');
}
function closeBug() { const o = $('#bugOver'); if (o) o.remove(); }
function bugSheet() {
  if (cur !== 'scrGame' || $('#bugOver')) return;
  const shown = bugShown(), o = document.createElement('div'); o.className = 'over bugover'; o.id = 'bugOver';
  o.innerHTML = `<div class="panel box"><h2>Segnala un bug</h2><p class="note">Scrivi cosa non va. Salvo da solo anche il momento della partita, poi parte con «Invia i dati».</p>
    <textarea id="bugTxt" rows="3" placeholder="Es.: ho toccato la terra e non è successo niente"></textarea>
    ${bugs.length ? `<div class="buglist"><b>Già in coda in questa partita: ${bugs.length}</b>${bugs.map(b => `<div>T${b.turn} · ${esc(b.text || 'senza descrizione')}</div>`).join('')}</div>` : ''}
    <div class="grid2"><button class="btn b-ghost sm" id="bugNo">Annulla</button><button class="btn b-main sm" id="bugYes">Metti in coda</button></div></div>`;
  document.body.appendChild(o);
  $('#bugNo').onclick = closeBug;
  $('#bugYes').onclick = () => { const text = $('#bugTxt').value.trim(), turn = G ? G.turn : 0; $('#bugYes').disabled = true; Bridge.bug(text, shown).then(ok => { closeBug(); if (ok) bugs.push({turn, text}); toast(ok ? 'Bug in coda: parte con i dati della partita' : 'Non sono riuscito a salvarlo: la partita non è registrata', 3000); }); };
}
$('#bugBtn').onclick = bugSheet; $('#bugFab').onclick = bugSheet;

function confirmLeave() {
  openSheet(`<div class="sh-head"><h2>Lasci la partita?</h2><p>Se esci adesso la partita conta come persa.</p></div>
  <div class="sh-foot"><button class="btn b-ghost" id="leaveNo">Resta</button><button class="btn b-mull" id="leaveYes">Abbandona</button></div>`);
  $('#leaveNo').onclick = () => { closeSheet(); if (pendingAsk) renderAsk(pendingAsk); };
  $('#leaveYes').onclick = () => { closeSheet(); pendingAsk = null; leaving = true; lastLeave = Date.now(); recordLeave(); Bridge.action({a: 'concede'}); setTimeout(() => { if (cur === 'scrGame') { show('scrHome', false); hist.length = 0; renderHome(); } }, 600); };
}

function handle(m) {
  switch (m.t) {
    case 'start': bugs = []; bugTrail = []; closeBug(); myId = m.me; pendingAsk = null; stopsSent = false; if (settings.stops) { sendStops(); stopsSent = true; } break;
    case 'state': if (cur !== 'scrGame' || leaving) break; if (/^Priorit/.test(m.prompt || '') && !(m.stack || []).length && !(modeSeq.t && Date.now() - modeSeq.t < 2500)) modeSeq = {}; if (m.turn && (!G || G.turn !== m.turn)) { const rr = LS.get('ta_running', null); if (rr) { rr.turn = m.turn; LS.set('ta_running', rr); } } G = m; if (m.me >= 0) myId = m.me; if (!stopsSent && settings.stops) { sendStops(); stopsSent = true; } renderGame(); break;
    case 'ask': if (cur !== 'scrGame' || leaving) { pendingAsk = null; break; } if (!(m.kind === 'choose' && /modalit/i.test(cleanText(m.title || '')))) modeSeq = {};
    if (m.kind === 'choose' && /modalit/i.test(cleanText(m.title || ''))) { const k = m.title; modeSeq = modeSeq.k === k && Date.now() - modeSeq.t < 60000 ? {k, n: modeSeq.n + 1, t: Date.now()} : {k, n: 1, t: Date.now()}; m.title = cleanText(k) + ' (scelta ' + modeSeq.n + ')'; } pendingAsk = m; renderAsk(m); $('#pmsg').textContent = 'Rispondi alla domanda qui sotto.'; break;
    case 'alert': if (navigator.vibrate) navigator.vibrate(30); break;
    case 'flash': toast('Non si può fare adesso'); break;
    case 'message': if (m.message) toast(m.message, 4000); break;
    case 'error': console.error(m.msg); toast('Errore del motore: ' + String(m.msg).split('\n')[0], 6000); break;
    // the conceded game's gameover can arrive after a new game has started: it belongs to the old one
    case 'gameover': if (Date.now() - lastLeave < 6000 && (!G || !G.turn)) break; gameOver(m); break;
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
  nameById = {}; attachMap = {}; G.players.forEach(pl => ['graveyard', 'exile', 'hand', 'battlefield', 'command'].forEach(z => (pl[z] || []).forEach(c => { if (c.tname === "L'anello") c.tname = "L'Anello"; nameById[c.id] = c.tname || c.name; })));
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
  $('#phases').innerHTML = PH.map(([l, ps]) => `<span class="pill ${ps.includes(G.phase) ? 'on' : ''}">${l}</span>`).join('') + `<span class="tn">${G.day === 'day' ? '☀ ' : G.day === 'night' ? '☾ ' : ''}T${G.turn} · ${myTurn ? 'tuo' : 'IA'} ⚙</span>`;
  $('#phases').onclick = stopsSheet;
  // stack
  $('#stack').innerHTML = '';
  G.stack.forEach(s => {
    const b = document.createElement('button');
    b.className = 'sitem' + (s.sel ? ' sel' : '');
    const src = s.src ? cardImg(s.src) : '';
    const who = s.by === me.id ? 'tu' : 'IA';
    const sfull = stackTxt(s).replace(s.src ? new RegExp('^(' + [s.src.tname, s.src.name].filter(Boolean).map(x => x.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('|') + ')\\s*-\\s*') : /^$/, '');
    const tnAll = s.src ? stackTN(s) : [];
    const ai = sfull.lastIndexOf('→'), tail = ai >= 0 ? sfull.slice(ai + 1).replace(/\.\s*$/, '').trim() : '';
    const single = ai >= 0 && sfull.indexOf('→') === ai && !/[.:]/.test(tail) && tailIsTargets(tail, tnAll);
    const stg = single ? sfull.slice(ai + 1).replace(/\.\s*$/, '').trim() : ai >= 0 && tnAll.length ? tnAll.join(', ') : '';
    const sbody = single ? sfull.slice(0, ai).trim() : sfull;
    b.innerHTML = `<div class="sth art-c" style="${src ? `background-image:url('${esc(src)}')` : ''}"></div><span class="stt"><b>${esc(s.src ? tokName(s.src.tname || s.src.name) : '')}</b> ${stg ? `<span class="stg">→ ${esc(stg)}</span> ` : ''}${esc(sbody)}</span><span class="pill">${who}</span>`;
    b.onclick = () => s.sel ? act({a: 'stack', id: s.id}) : s.src ? openZoom(Object.assign({}, s.src, {stackText: (x => /^[a-zà-ù]/.test(x) ? tokName(s.src.tname || s.src.name) + ' ' + x : x)(stackTxt(s) || cleanText(s.text || '')), stackClean: true})) : toast(cleanText(s.text || ''), 6000);
    $('#stack').appendChild(b);
  });
  { const ss = $('#stack .sitem.sel'); if (ss && ss.scrollIntoView) ss.scrollIntoView({block: 'nearest'}); }
  // hand
  const hand = $('#hand'); hand.innerHTML = '';
  const ctlP = G.ctl >= 0 && G.ctl !== myId ? G.players.find(p => p.id === G.ctl) : null, handP = ctlP || me;
  const n = handP.hand.length, W = Math.min(innerWidth, 520) - 24, cw = innerHeight <= 560 ? 46 : innerHeight <= 700 ? 74 : 88;
  hand.style.height = Math.round(cw * 88 / 63 + 16) + 'px';
  const step = n > 1 ? Math.min(cw + 4, (W - cw) / (n - 1)) : 0;
  const start = (W - (cw + step * (n - 1))) / 2;
  handP.hand.forEach((c, i) => {
    const el = cardEl(c, cw);
    el.style.left = (6 + start + i * step) + 'px';
    const mid = (n - 1) / 2; el.style.transform = `rotate(${(i - mid) * (n > 9 ? 1 : n > 6 ? 2 : 5) * (n > 1 ? 1 : 0)}deg)`;
    el.style.top = (4 + Math.min(10, Math.abs(i - mid) * (n > 6 ? 1 : 3)) - (c.act || c.sel ? 6 : 0)) + 'px';
    hand.appendChild(el);
  });
  // prompt
  let msg = G.prompt || '';
  const isPrio = /^Priorit/.test(msg);
  if (isPrio) msg = G.stack.length ? 'Tocca a te: puoi rispondere con una magia istantanea o lasciar risolvere.' : /^COMBAT/.test(G.phase || '') ? 'Combattimento: puoi giocare istantanei (trucchi) o passare ai danni.' : (myTurn || (G.ctl >= 0 && G.ctl !== myId && G.active === G.ctl) ? 'Tocca una carta col bordo verde per giocarla, o passa.' : "Turno dell'IA: puoi giocare istantanei o passare.");
  const cv = msg.match(/Choose (artifact or creature|creature|artifact) to tap for (\w+)\.\s*Remaining mana cost is ([^.\n]*)/);
  if (cv) msg = `${cv[2] === 'Convoke' ? 'Convocare' : cv[2] === 'Improvise' ? 'Improvvisare' : cv[2]}: tocca ${cv[1] === 'creature' ? 'le creature' : cv[1] === 'artifact' ? 'gli artefatti' : 'artefatti o creature'} col bordo dorato da tappare, poi OK. Costo che resta: ${cv[3]}`;
  const bm = msg.match(/Seleziona le creature da bloccare\s*(.+?) o seleziona un altro attaccante/);
  if (bm) { let en = bm[1].trim().replace(/\s*:$/, ''); const idm = en.match(/^(.*?)\s*\((\d+)\)$/); if (idm) en = idm[1]; let it = en; G.players.forEach(pl => (pl.battlefield || []).forEach(c => { if ((idm ? c.id === +idm[2] : c.name === en) && c.tname) it = c.tname; })); const mineAtt = ((G.players.find(p => p.id === myId) || {}).battlefield || []).some(c => (idm ? c.id === +idm[2] : c.name === en)); msg = `Blocchi contro ${tokName(it)}: tocca ${mineAtt ? "le creature dell'IA" : 'le tue creature'} per bloccarlo, oppure tocca un altro attaccante. Poi OK.`; }
  const esc2 = msg.match(/Seleziona altre ?(\d+) (?:card|carta|carte|creature)\S* da scartare/);
  if (esc2) msg = `Costo aggiuntivo: tocca ${esc2[1] === '1' ? 'una carta' : esc2[1] + ' carte'} in mano col bordo dorato da scartare, poi OK.`;
  const lm = msg.match(/Poni (\d+) carte in fondo/);
  if (lm) msg = +lm[1] ? `Mulligan: tocca ${lm[1] === '1' ? 'la carta' : lm[1] + ' carte'} da mettere in fondo al grimorio, poi OK.` : 'Fatto: premi OK per confermare (tocca di nuovo una carta per cambiarla).';
  { const nm = {}; G.players.forEach(pl => [...(pl.hand || []), ...(pl.battlefield || []), ...(pl.graveyard || []), ...(pl.exile || []), ...(pl.command || [])].forEach(c => { if (c && c.name && c.tname && c.tname !== c.name && c.name.length > 3) nm[c.name] = c.tname; })); (G.stack || []).forEach(x => { const c = x.src; if (c && c.name && c.tname && c.tname !== c.name) nm[c.name] = c.tname; }); if (G.pcName && G.pcTname && G.pcName !== G.pcTname) nm[G.pcName] = G.pcTname;
    const ks = Object.keys(nm).sort((a, b) => b.length - a.length); for (const k of ks) if (msg.includes(k)) msg = swName(msg, k, nm[k]); }
  msg = msg.replace(/^(.{3,60}?)(?:\s*\(\d+\))?\s+\1(?:\s*\(\d+\))?\s+-\s+/, '$1 - ').replace(/^(.{3,60}?)(?:\s*\(\d+\))?\s+-\s+\1\s+-\s+/, '$1 - ');
  { const cl = cleanText(msg).split(/\n+/).map(x => x.trim()).filter(Boolean).map(x => { if (G.pcOrac) x = dropDupEn(x, {name: G.pcName, tname: G.pcTname, orac: G.pcOrac, oracEn: G.pcOracEn}); if (!G.pcOrac || !enIsh(x)) return x; const m = x.match(/^(.{2,60}?) - (.+)$/); const pi = m && paraIt(m[2], {name: G.pcName, tname: G.pcTname, orac: G.pcOrac, oracEn: G.pcOracEn}); return pi ? m[1] + ' - ' + pi : x; }).map(x => clashFix(x, G.pcOrac)); const li = cl.length - 1;
    const INSTR = /^(Paga|Seleziona|Scegli|Dividi|Tocca|Esilia|Sacrifica|Scarta|Rivela|Metti)/;
    if (li > 0) { let ii = -1; for (let k = li; k > 0; k--) if (INSTR.test(cl[k])) { ii = k; break; }
      if (ii > 0) { const ins = cl.splice(ii, 1); const hi = cl.findIndex((x, k) => k > 0 && /^\(Fai clic/.test(x)); if (hi > 0) ins.push(cl.splice(hi, 1)[0]); cl.unshift(...ins); } }
    let shown = cl.join('\n');
    if (/^Dividi le carte in due pile/.test(shown)) shown = 'Dividi in due pile: tocca i permanenti da mettere nella pila 1 (si illuminano), gli altri vanno nella pila 2. Poi OK.\n' + cl.slice(1).join('\n');
    $('#pmsg').textContent = shown; }
  const b = G.buttons || {};
  let l1 = b.l1, l2 = b.l2, e1 = b.e1;
  if (isPrio) { l1 = G.stack.length ? 'Lascia risolvere' : 'Passa'; }
  const ctlAi = G.ctl >= 0 && G.ctl !== myId;
  if (ctlAi) $('#pmsg').textContent = "[Controlli l'IA] " + $('#pmsg').textContent;
  else if (isPrio && !me.prio) { $('#pmsg').textContent = "Tocca all'IA…"; e1 = false; }
  const st0 = (G.stack || [])[0];
  const wardSac = !!(st0 && st0.by !== myId && /^(Ward|Egida|Scudo)\b|\bWard\b|a meno che|unless/i.test(st0.text || '') && /sacrific|scarificare/i.test(G.prompt || '') && /Annulla|Cancel/i.test(l2 || ''));
  const seenIds = new Set(); G.players.forEach(pl => ['hand', 'battlefield', 'graveyard', 'exile', 'command', 'library'].forEach(z => (pl[z] || []).forEach(c => seenIds.add(c.id)))); (G.stack || []).forEach(x => { if (x.src) seenIds.add(x.src.id); });
  const castingOwn = G.promptCard >= 0 && !seenIds.has(G.promptCard);
  const unlessCost = (/\((?:o|or): |unless its controller pays|Ward/.test(G.prompt || '') || wardSac) && !/^Priorit/.test(G.prompt || '') && !castingOwn;
  if ((b.optPay || unlessCost) && l2 && !pendingAsk) { l2 = 'Non pagare'; $('#pmsg').textContent = $('#pmsg').textContent + (b.optPay && !e1 ? ' Non hai abbastanza mana: tocca "Non pagare".' : unlessCost ? ' Il pagamento è facoltativo: paga oppure tocca "Non pagare".' : ` Il pagamento è facoltativo: paga con le terre${l1 ? ' o con "' + cleanText(l1) + '"' : ''}, oppure tocca "Non pagare".`); }
  else if (!pendingAsk && (G.stack || []).some(x => x.sel) && !G.players.some(pl => pl.sel || ['hand', 'battlefield', 'graveyard', 'exile', 'command'].some(z => (pl[z] || []).some(c => c.sel)))) $('#pmsg').textContent = $('#pmsg').textContent.replace(/([^.!?])$/, '$1.') + ' Tocca nella pila (sopra) la magia o abilità bersaglio.';
  if (b.noAuto && !pendingAsk) $('#pmsg').textContent += ' Tocca le terre una alla volta per pagare.';
  else if (!pendingAsk && /^Auto$/i.test(String(l1 || '').trim()) && !e1 && /Paga|Pay/.test(G.prompt || '') && l2 !== 'Non pagare') { const ph = /\/P\}/.test(G.prompt || ''); const note = ph ? 'Per il mana phyrexiano tocca il tuo totale di punti vita (o le terre adatte).' : 'Il mana disponibile non basta per pagare tutto il costo: Annulla, oppure tocca le terre a mano se ne hai di adatte.'; const ls = $('#pmsg').textContent.split('\n').map(x => ph ? x.replace(/\s*\(Fai clic sul totale[^)]*\)/, '') : x).filter(x => x.trim()); ls.splice(1, 0, note); $('#pmsg').textContent = ls.join('\n'); }
  if (pendingAsk) $('#pmsg').textContent = 'Rispondi alla domanda qui sotto.';
  setBtn($('#b1'), l1, e1, () => { const before = G && G.prompt, isAuto = /^Auto$/i.test(String(l1 || '').trim()); act({a: 'ok'}); if (isAuto) setTimeout(() => { if (G && G.prompt === before && /Paga|Pay/.test(before || '') && !pendingAsk && !$('#sheet').classList.contains('on')) toast('Il mana disponibile non basta per pagare in automatico: tocca le terre a mano oppure Annulla.', 3800); }, 1500); });
  setBtn($('#b2'), l2, b.e2, () => act({a: b.undo ? 'endturn' : 'cancel'}));
  const b3 = $('#b3'); b3.classList.toggle('hide', !b.undo); b3.onclick = () => act({a: 'undo'});
}
const STEPS = [['UPKEEP', 'Mantenimento'], ['DRAW', 'Acquisizione'], ['MAIN1', 'Fase principale 1'], ['COMBAT_BEGIN', 'Inizio combattimento'], ['COMBAT_DECLARE_ATTACKERS', 'Dopo gli attaccanti'], ['COMBAT_DECLARE_BLOCKERS', 'Dopo i bloccanti'], ['COMBAT_FIRST_STRIKE_DAMAGE', 'Danni di attacco improvviso'], ['COMBAT_DAMAGE', 'Danni da combattimento'], ['COMBAT_END', 'Fine combattimento'], ['MAIN2', 'Fase principale 2'], ['END_OF_TURN', 'Fase finale']];
const STOPS_DEF = {mine: ['MAIN1', 'COMBAT_DECLARE_BLOCKERS', 'COMBAT_FIRST_STRIKE_DAMAGE', 'MAIN2'], opp: ['COMBAT_BEGIN', 'COMBAT_DECLARE_ATTACKERS', 'COMBAT_DECLARE_BLOCKERS', 'COMBAT_FIRST_STRIKE_DAMAGE', 'END_OF_TURN']};
const stops = () => settings.stops || STOPS_DEF;
const sendStops = () => Bridge.action({a: 'stops', mine: stops().mine, opp: stops().opp});
function stopsSheet() {
  if (pendingAsk) return;
  const st = JSON.parse(JSON.stringify(stops()));
  const draw = () => {
    $('#stl').innerHTML = STEPS.map(([k, l]) => `<div class="strow"><span style="flex:1;font-weight:700">${l}</span><button class="chip ${st.mine.includes(k) ? 'on' : ''}" data-w="mine" data-k="${k}">tuo turno</button><button class="chip ${st.opp.includes(k) ? 'on' : ''}" data-w="opp" data-k="${k}">turno IA</button></div>`).join('');
    $$('#stl .chip').forEach(c => c.onclick = () => { const l = st[c.dataset.w], k = c.dataset.k; const i = l.indexOf(k); if (i >= 0) l.splice(i, 1); else l.push(k); draw(); });
  };
  openSheet(`<div class="sh-head"><h2>Quando fermarsi</h2><p>Nelle fasi accese il gioco si ferma e puoi giocare istantanei o abilità anche se la pila è vuota. Se l'avversario gioca qualcosa ti fermi sempre.</p></div><div class="sh-body"><div id="stl"></div></div>
    <div class="sh-foot"><button class="btn b-ghost" id="stDef">Predefinite</button><button class="btn b-main" id="stOk">Salva</button></div>`, {tall: true});
  draw();
  $('#stDef').onclick = () => { st.mine = STOPS_DEF.mine.slice(); st.opp = STOPS_DEF.opp.slice(); draw(); };
  $('#stOk').onclick = () => { if (!st.mine.includes('MAIN1') && !st.mine.includes('MAIN2')) { st.mine.push('MAIN1'); toast('Ho lasciato accesa la fase principale 1 del tuo turno, altrimenti non potresti giocare magie'); } settings.stops = st; saveSettings(); sendStops(); closeSheet(); toast('Fermate salvate'); };
}
function setBtn(el, label, en, fn) {
  el.textContent = label ? cleanText(label) : '';
  el.classList.toggle('hide', !label && !en);
  el.disabled = !en; el.onclick = fn;
}
const NUM_IT = {one: 'una', two: 'due', three: 'tre', four: 'quattro', five: 'cinque', six: 'sei', seven: 'sette', eight: 'otto', nine: 'nove', ten: 'dieci', X: 'X'};
const TGT = {creature: 'una creatura', card: 'una carta', 'creature card': 'una carta creatura', player: 'un giocatore', permanent: 'un permanente', spell: 'una magia sulla pila', 'noncreature spell': 'una magia non creatura sulla pila', 'instant or sorcery spell': 'un istantaneo o una stregoneria sulla pila', ability: "un'abilità sulla pila", 'activated or triggered ability': "un'abilità sulla pila", artifact: 'un artefatto', land: 'una terra', enchantment: 'un incantesimo', planeswalker: 'un planeswalker', opponent: 'un avversario', 'creature or planeswalker': 'una creatura o un planeswalker', 'artifact or enchantment': 'un artefatto o un incantesimo', 'nonland permanent': 'un permanente non terra', 'instant or sorcery': 'un istantaneo o una stregoneria', 'instant or sorcery card': 'una carta istantaneo o stregoneria', 'creature you control': 'una creatura che controlli', 'creature an opponent controls': "una creatura dell'avversario", 'artifact or creature': 'un artefatto o una creatura', battle: 'una battaglia', Forest: 'una Foresta', Island: 'un\'Isola', Mountain: 'una Montagna', Plains: 'una Pianura', Swamp: 'una Palude', Isola: 'un\'Isola', Montagna: 'una Montagna', Foresta: 'una Foresta', Pianura: 'una Pianura', Palude: 'una Palude'};
/* v1.2: generic translation of English target phrases ("nonblack creature an opponent controls"...) */
const TG_N = {creature: ['creatura', 'f', 'creature'], permanent: ['permanente', 'm', 'permanenti'], artifact: ['artefatto', 'm', 'artefatti'], enchantment: ['incantesimo', 'm', 'incantesimi'], planeswalker: ['planeswalker', 'm', 'planeswalker'], land: ['terra', 'f', 'terre'], player: ['giocatore', 'm', 'giocatori'], card: ['carta', 'f', 'carte'], spell: ['magia', 'f', 'magie'], battle: ['battaglia', 'f', 'battaglie'], opponent: ['avversario', 'm', 'avversari'], token: ['pedina', 'f', 'pedine'], instant: ['istantaneo', 'm', 'istantanei'], sorcery: ['stregoneria', 'f', 'stregonerie'], ability: ['abilità', 'f', 'abilità'], 'Equipment': ['Equipaggiamento', 'm', 'Equipaggiamenti'], 'Aura': ['Aura', 'f', 'Aure'], Vehicle: ['Veicolo', 'm', 'Veicoli'], equipment: ['Equipaggiamento', 'm', 'Equipaggiamenti'], Island: ['Isola', 'f', 'Isole'], Isola: ['Isola', 'f', 'Isole'], Mountain: ['Montagna', 'f', 'Montagne'], Montagna: ['Montagna', 'f', 'Montagne'], Forest: ['Foresta', 'f', 'Foreste'], Foresta: ['Foresta', 'f', 'Foreste'], Plains: ['Pianura', 'f', 'Pianure'], Pianura: ['Pianura', 'f', 'Pianure'], Swamp: ['Palude', 'f', 'Paludi'], Palude: ['Palude', 'f', 'Paludi']};
const TG_COL = {white: ['bianco', 'bianca'], blue: ['blu', 'blu'], black: ['nero', 'nera'], red: ['rosso', 'rossa'], green: ['verde', 'verde'], colorless: ['incolore', 'incolore'], multicolored: ['multicolore', 'multicolore'], monocolored: ['monocolore', 'monocolore']};
const TG_ADJ = {nonbasic: 'non base', attacking: 'attaccante', blocking: 'bloccante', tapped: 'TAPpato', untapped: 'STAPpato', legendary: 'leggendario', basic: 'base', nontoken: 'non pedina', historic: 'storico', snow: 'innevato'};
const TG_Q = [
  [/ an opponent controls$/, g => g === 'f' ? ' controllata da un avversario' : ' controllato da un avversario'],
  [/ you don't control$/, () => ' che non controlli'], [/ you control$/, () => ' che controlli'],
  [/ you own$/, () => ' di tua proprietà'], [/ defending player controls$/, (g) => g === 'f' ? ' controllata dal giocatore in difesa' : ' controllato dal giocatore in difesa'], [/ that player controls$/, (g) => g === 'f' ? ' controllata da quel giocatore' : ' controllato da quel giocatore'], [/ each opponent controls$/, (g) => g === 'f' ? ' controllata da ogni avversario' : ' controllato da ogni avversario'], [/ damaged player controls$/, (g) => g === 'f' ? ' controllata dal giocatore danneggiato' : ' controllato dal giocatore danneggiato'],
  [/ from a graveyard$/, () => ' da un cimitero'], [/ from an opponent's graveyard$/, () => " dal cimitero di un avversario"], [/ with defender$/, () => ' con difensore'], [/ that was dealt damage this turn$/, () => ' a cui è stato inflitto danno in questo turno'], [/ target player controls$/, g => g === 'f' ? ' controllata dal giocatore bersaglio' : ' controllato dal giocatore bersaglio'],
  [/ with mana value (\d+|X) or (less|greater)$/, (g, m) => ` con valore di mana ${m[1]} o ${m[2] === 'less' ? 'inferiore' : 'superiore'}`],
  [/ with (power|toughness) (\d+|X) or (less|greater)$/, (g, m) => ` con ${m[1] === 'power' ? 'forza' : 'costituzione'} ${m[2]} o ${m[3] === 'less' ? 'inferiore' : 'superiore'}`],
  [/ with total power and toughness (\d+) or (less|greater)$/, (g, m) => ` con forza e costituzione totali ${m[1]} o ${m[2] === 'less' ? 'inferiore' : 'superiore'}`],
  [/ with flying$| con volare$/, () => ' con volare'], [/ with an? \+1\/\+1 counter on it$|with an? \+1\/\+1 counter$/, () => ' con un segnalino +1/+1'], [/ that share a creature type$/, () => ' che condividono un tipo di creatura'], [/ without flying$/, () => ' senza volare'],
  [/ with no counters on it$/, () => ' senza segnalini'], [/ with a counter on it$/, () => ' con un segnalino'],
  [/ in your graveyard$/, () => ' nel tuo cimitero'], [/ in a graveyard$/, () => ' in un cimitero'], [/ in an opponent's graveyard$/, () => ' nel cimitero di un avversario'], [/ from your graveyard$/, () => ' dal tuo cimitero'],
  [/ that's attacking or blocking$/, () => ' che sta attaccando o bloccando'], [/ that's attacking$/, () => ' che sta attaccando'], [/ that's blocking$/, () => ' che sta bloccando'],
  [/ not named (.+)$/, (g, m) => (g === 'f' ? ' non chiamata ' : ' non chiamato ') + m[1]],
  [/ other than a basic land(?: card)?$/, () => ' diversa da una terra base'], [/ that share a card type$/, () => ' (devono condividere un tipo di carta)'],
  [/ on the stack$/, () => ' sulla pila'], [/ you cast$/, () => ' che hai lanciato'], [/ with a single target$/, () => ' con un solo bersaglio'],
];
function tgHead(h) {
  // "nonblack creature", "creature or enchantment", "artifact, enchantment, or planeswalker", "creature card"
  const parts = h.replace(/,? (?:and\/or|or) /g, ',').split(/\s*,\s*/).filter(Boolean);
  const out = []; let g0 = null;
  for (const part of parts) {
    const ws = part.split(' '); let noun = null, g = 'm', extra = [], card = false;
    for (let i = ws.length - 1; i >= 0; i--) { const w = ws[i]; if (!noun && w === 'card' && i > 0) { card = true; continue; } if (!noun && TG_N[w.replace(/s$/, '')] && !TG_N[w]) { noun = TG_N[w.replace(/s$/, '')]; continue; } if (!noun && TG_N[w]) { noun = TG_N[w]; continue; } extra.unshift(w); }
    if (!noun) return null;
    g = card ? 'f' : noun[1];
    const adj = [];
    for (const e of extra) {
      if (TG_ADJ[e]) { let a = TG_ADJ[e]; if (g === 'f') a = a.replace(/o$/, 'a'); adj.push(a); continue; }
      const nm = e.match(/^non-?(\w+)$/);
      if (nm) { const k = nm[1].toLowerCase(); if (TG_COL[k]) adj.push('non ' + TG_COL[k][g === 'f' ? 1 : 0]); else if (TG_N[k]) adj.push('non ' + TG_N[k][0]); else if (/^[A-Z]/.test(nm[1])) adj.push('non ' + nm[1]); else return null; continue; }
      if (TG_COL[e]) { adj.push(TG_COL[e][g === 'f' ? 1 : 0]); continue; }
      if (TG_ADJ[e]) { let a = TG_ADJ[e]; if (g === 'f') a = a.replace(/o$/, 'a'); adj.push(a); continue; }
      if (TG_N[e]) { adj.push(TG_N[e][0]); continue; } // "artifact creature", "creature spell"
      if (/^[A-Z][a-z]+$/.test(e)) { adj.push(e); continue; } // creature types: Goblin, Elf...
      return null;
    }
    out.push({g, noun: noun[0], adj, card});
  }
  if (!out.length) return null;
  if (out[out.length - 1].card) out.forEach(x => { x.card = true; x.g = 'f'; });
  out.forEach(x => { x.s = [x.card ? 'carta ' + x.noun : x.noun, ...x.adj].join(' '); });
  return {g: out.some(x => x.g === 'm') ? 'm' : 'f', items: out};
}
const tgArt = (g, s) => g === 'f' ? (/^[aeiouàèéìòù]/i.test(s) ? "un'" : 'una ') : (/^(s[^aeiou]|z|gn|ps|x|y)/i.test(s) ? 'uno ' : 'un ');
function retIt(x) {
  const x0 = String(x).trim(); const w = /^target\b/.test(x0) ? x0.replace(/ che non controlli\b/g, " you don't control").replace(/ che controlli\b/g, ' you control') : x0; let r = null;
  if (/^(?:an?|one) (land|creature|artifact|enchantment|permanent) you control$/.test(w)) r = ({land: 'una terra', creature: 'una creatura', artifact: 'un artefatto', enchantment: 'un incantesimo', permanent: 'un permanente'})[w.split(' ')[1]] + ' che controlli';
  else if (/^target (Island|Plains|Swamp|Mountain|Forest|Isola|Pianura|Palude|Montagna|Foresta)$/.test(w)) r = ({Island: "un'Isola", Plains: 'una Pianura', Swamp: 'una Palude', Mountain: 'una Montagna', Forest: 'una Foresta', Isola: "un'Isola", Pianura: 'una Pianura', Palude: 'una Palude', Montagna: 'una Montagna', Foresta: 'una Foresta'})[w.split(' ')[1]] + ' bersaglio';
  else if (/^target\b/.test(w)) r = tgtIt(w, true);
  else if (!/\b(?:target|you|control|creatures?|lands?|spells?|permanents?|or|and|an?|the|of)\b/.test(w)) r = w;
  return r && !/\b(?:target|you|control|creatures?|spells?|permanents?|or|the)\b/.test(r) ? r : null;
}
function tgtIt(w0, bers) {
  let w = String(w0).trim().replace(/ o planeswalker\b/g, ' or planeswalker').replace(/\bcarta creatura\b/g, 'creature card');
  if (TGT[w] && !bers) return TGT[w];
  w = w.replace(/^attacking or blocking (\w+)$/, "$1 that's attacking or blocking");
  let pre = '', q = '', g;
  let m;
  w = w.replace(/\s+\([^)]*\)$/, '').replace(/\s+to (?:get|put|move|gain|have|return|prevent|redirect|deal|become|exile|destroy|sacrifice|copy|untap|tap|fight|block|attack)\b.*$/, '');
  if ((m = w.match(/^target (.+)$/))) w = m[1];
  if ((m = w.match(/^(?:another|any other|other) (?:target )?(.+)$/))) { pre = 'altro'; w = m[1]; }
  else if ((m = w.match(/^up to (one|two|three|four|five|\d+|X) (?:other )?(?:target )?(.+)$/))) { pre = 'upto:' + m[1]; w = m[2]; }
  else if ((m = w.match(/^any number of (?:other )?(?:target )?(.+)$/))) { pre = 'any'; w = m[1]; }
  else if ((m = w.match(/^(one or two|two|three|four|five|X|\d+) (?:other )?(?:target )?(.+)$/))) { pre = 'n:' + m[1]; w = m[2]; }
  const qs0 = [];
  for (let k = 0; k < 4; k++) { let hit = false; for (const [re, f] of TG_Q) { const mm = w.match(re); if (mm) { qs0.unshift([f, mm]); w = w.slice(0, mm.index); hit = true; break; } } if (!hit) break; }
  const head = tgHead(w); if (!head) return null;
  g = head.g;
  const qs = qs0.map(([f, mm]) => f(g, mm)).join('');
  const first = head.items[0];
  if (pre.startsWith('upto:') || pre === 'any' || pre.startsWith('n:')) {
    const n = pre === 'any' ? null : pre.replace(/^\w+:/, ''), nn = {one: '1', two: '2', three: '3', four: '4', five: '5', 'one or two': '1 o 2'}[n] || n;
    return (pre === 'any' ? 'un numero qualsiasi di bersagli: ' : pre.startsWith('n:') ? `${nn} bersagli: ` : nn === '1' ? 'fino a un bersaglio: ' : `fino a ${nn} bersagli: `) + head.items.map(x => x.s).join(' o ') + qs;
  }
  const list = head.items.map((x, i) => (i === 0 && pre === 'altro' ? (x.g === 'f' ? "un'altra " : 'un altro ') : tgArt(x.g, x.s)) + x.s).join(' o ');
  return list + (bers ? ' bersaglio' : '') + qs;
}

/* v1.2: tutors */
const TU_W = {creature: 'creatura', land: 'terra', basic: 'base', artifact: 'artefatto', enchantment: 'incantesimo', instant: 'istantaneo', sorcery: 'stregoneria', planeswalker: 'planeswalker', legendary: 'leggendaria', Forest: 'Foresta', Island: 'Isola', Mountain: 'Montagna', Plains: 'Pianura', Swamp: 'Palude', Equipment: 'Equipaggiamento', Aura: 'Aura', or: 'o', and: 'e', snow: 'innevata', nonland: 'non terra', noncreature: 'non creatura'};
function tutorWhat(w) {
  const m = w.match(/^(?:(up to (one|two|three|four|five|\w+) )|an? )?(.*?) ?(cards?)$/); if (!m) return null;
  const words = m[3].replace(/\bbasic land\b/g, 'land basic').replace(/,/g, ' ,').split(' ').filter(Boolean); const it = [];
  for (const x of words) { if (x === ',') it.push(','); else if (TU_W[x]) it.push(TU_W[x]); else if (/^[A-Z]/.test(x)) it.push(x); else return null; }
  const n = {one: 'una', two: 'due', three: 'tre', four: 'quattro', five: 'cinque'}[m[2]] || m[2];
  const j = it.join(' ').replace(/ ,/g, ',');
  return m[1] ? `fino a ${n} carte ${j}`.trim() : ('una carta ' + j).trim();
}
const TUTOR = [/\b(Tu|IA) (?:may )?search(?:es)? their library (and\/or graveyard )?for (.+?), (reveals? (?:it|them), )?puts? (it|them)( into their hand| onto the battlefield(?: tapped)?)?, then shuffles?(?: if they searched their library)?\./g, (m, who, gy, what, rev, pron, dest) => {
  const w = tutorWhat(what); if (!w) return m;
  const you = who === 'Tu', pl = pron === 'them', lo = pl ? 'le' : 'la';
  const where = !dest ? 'in cima al grimorio' : /hand/.test(dest) ? 'in mano' : 'sul campo di battaglia' + (/tapped/.test(dest) ? (pl ? ' TAPpate' : ' TAPpata') : '');
  const may = /\bmay search\b/.test(m) ? (you ? 'Puoi cercare' : "L'IA può cercare") : you ? 'Cerchi' : "L'IA cerca";
  const src = gy ? (you ? 'nel tuo grimorio e/o cimitero' : 'nel suo grimorio e/o cimitero') : (you ? 'nel tuo grimorio' : 'nel suo grimorio');
  const r = rev ? (you ? `, ${lo} riveli` : `, ${lo} rivela`) : '';
  return dest ? `${may} ${src} ${w}${r} e ${lo} ${you ? 'metti' : 'mette'} ${where}, poi ${you ? 'rimescoli' : 'rimescola'}.` : `${may} ${src} ${w}${r}, poi ${you ? 'rimescoli e ' + lo + ' metti' : 'rimescola e ' + lo + ' mette'} ${where}.`;
}];

const TXT = [
  [/\s*\(Targeting: \[((?:\[[^\]]*\](?:,\s*)?){2,})\]\)/g, (m, x) => { const n = (x.match(/\[([^\]]*)\]/g) || []).map(y => y.slice(1, -1).trim()).filter(Boolean); return n.length ? ' → ' + n.join(', ') : ''; }], [/\s*\(Targeting: \[\[([^\]]*?)\s*\]\]\)/g, (m, x) => x.trim() ? ' → ' + x : ''], [/\s*Targeting: \[([^\]]*?)[ ,]*\]\.?/g, (m, x) => x.trim() ? ' → ' + x : ''], [/\s*\(\[[^\]]*\]\)/g, ''],
  [/\bTargeted: (.+?) \((\d+) more can be targeted\)/g, 'Scelto: $1 (puoi sceglierne altri $2)'], [/\bTargeted:\s*/g, 'Scelti: '], [/\((\d+) more can be targeted\)/g, '(puoi sceglierne altri $1)'], [/\bParent Targeted:/g, 'Bersaglio principale:'],
  [/\bThe selected card is not (.+?)\./g, 'Questa carta non è un bersaglio valido.'],
  [/You have multiple legendary permanents named "(.+?)" in play\.?\s*Choose the one to stay on battlefield.*$/s, 'Regola delle leggende: hai più permanenti leggendari chiamati "$1". Scegli quello che resta, gli altri vanno nel cimitero.'],
  [/^(.+?) must attack if able because of (.+?)\s*:.*$/s, '$1 deve attaccare se può (per via di $2).'], [/\bShow legal attacks\b/g, 'Mostra attacchi validi'], [/\bLegal attacks close to the one you declared:/g, 'Attacchi validi simili al tuo:'],
  [/Pay additional cost to declare (.+?) an attacker/g, 'Paga il costo aggiuntivo per far attaccare $1'], [/(.+?) cannot be blocked with (\d+) creatures you've assigned/g, '$1 non può essere bloccata solo da $2 creatura/e'],
  [/\bAlpha Strike\b/g, 'Attacca con tutto'],
  [/· Costo: (.+)$/, (m, c) => '· Costo: ' + c.replace(/\bExile a blue card from your hand\b/, 'esilia una carta blu dalla mano').replace(/^\{0\},\s*/, '').replace(/\bExile an? Card\.(\w+)(?:\+Other)? card from your hand\.?/, (m, k) => 'esilia un\'altra carta ' + ({Blue: 'blu', Red: 'rossa', Black: 'nera', White: 'bianca', Green: 'verde'}[k] || k) + ' dalla mano').replace(/\bPay (\d+) life\b/g, 'paga $1 punti vita').replace(/\bSacrifice two Mountains\b/, 'sacrifica due Montagne').replace(/\bSacrifice (an?|one|two) (\w+)s?\b/g, 'sacrifica $1 $2').replace(/\bDiscard (an?|one|two) (\w+ )?cards?\b/g, 'scarta una carta').replace(/\band\b/g, 'e').replace(/\bTap\b/g, 'TAPpa')],
  [/\bamount of energy to pay\b/gi, 'Quanta energia vuoi pagare?'], [/segnalino Energy/g, 'segnalini energia'], [/Pay \{E\}\?/g, 'Pagare {E}?'],
  [/\bYou may have (.+?) enter as a copy of any creature on the battlefield/g, '$1 può entrare come copia di una creatura sul campo'],
  [/^Tu ha attivato (.+?) - Scegli una modalità$/, '$1: scegli una modalità'], [/\bTu ha attivato\b/g, 'Hai attivato'],
  [/\bTu hai (vinto|perso)s? il lancio/g, 'Hai $1 il lancio'], [/\bIA hai (vinto|perso)s? il lancio/g, "L'IA ha $1 il lancio"], [/\bTu ha ottenuto\b/g, 'Hai ottenuto'],
  [/^Tu rivela:/gm, 'Riveli:'], [/^IA rivela:/gm, "L'IA rivela:"], [/\bTu vince lo scontro/g, 'Vinci lo scontro'], [/\bIA vince lo scontro/g, "L'IA vince lo scontro"], [/\. CMC= (\d+)/g, ' (valore di mana $1)'],
  [/^Tu ha scelto Tu$/, 'Hai scelto te stesso'], [/^Tu ha scelto (.+)$/, (m, x) => 'Hai scelto: ' + (CTYPE[x] || x)], [/^IA ha scelto Tu$/, "L'IA ha scelto te"], [/^IA ha scelto (.+)$/, (m, x) => "L'IA ha scelto: " + (CTYPE[x] || x)],
  [/Voti attuali:\{(.+?)\]\}/g, (m, x) => 'Voti: ' + (x + ']').split(/\],\s*/).map(e => e.replace(/\]$/, '').replace(/^(.+?)=\[/, '$1 ← ')).join(' · ')], [/\bIA vota\b/g, "L'IA vota"], [/\bTu voti?\b/g, 'Voti'],
  [/Scegli un tipo di creature/g, 'Scegli un tipo di creatura'], [/Esuma quante carte\?/g, 'Quante carte vuoi esiliare dal cimitero?'],
  [/Metti %s in cima o in fondo del tuo grimorio\?/g, 'Metti la carta in cima o in fondo al tuo grimorio?'],
  [/\bScegli 1 carte\b/g, 'Scegli 1 carta'], [/Seleziona 1 creature\/i per sacrifica\.?/g, 'Scegli 1 creatura da sacrificare.'], [/\b1 (carta|creatura)\/[ei]\b/g, '1 $1'],
  [/da scarificare/g, 'da sacrificare'], [/da tapapre/g, 'da TAPpare'], [/\b1 punti vita\b/g, '1 punto vita'], [/Paga il costot:/g, 'Paga il costo:'],
  [/\bHa lanciato\b/g, 'Lancia'], [/\bmano tuo\b/g, 'la tua mano'],
  [/^Face-down card \(\w+\)\s*-\s*/g, 'Carta coperta - '],
  [/\s*\((?:You may cast this card face down as a 2\/2 creature for \{3\}\.?|may spend mana as though it were mana of any type to cast it)\)/g, ''],
  [/\s*by paying (\d+) life instead of paying its mana cost/g, ' pagando $1 punti vita invece del costo di mana'], [/\.\s+by (.+?)(\s*\(|$)/g, '. (grazie a $1)$2'],
  [/\bExile (\w+) Card\. ?Other cards from your graveyard\b/g, (m, n) => `Esilia altre ${NUM_IT[n] || n} carte dal tuo cimitero (devi sceglierle tutte, altrimenti l'abilità si annulla)`],
  [/\bExile (\w+) (?:Card|cards?) from your graveyard\b/g, (m, n) => `Esilia ${NUM_IT[n] || n} carte dal tuo cimitero (devi sceglierle tutte, altrimenti si annulla)`],
  [/\bExile (\w+) other cards from your graveyard\b/g, (m, n) => `Esilia altre ${NUM_IT[n] || n} carte dal tuo cimitero (devi sceglierle tutte, altrimenti il lancio si annulla)`],
  [/\bRetrace\b/g, 'Ripercorrere'], [/\bJump-start\b/g, 'Ripartenza'], [/Discard a land card/g, 'Scarta una carta terra'], [/\bDiscard a card\b/g, 'Scarta una carta'],
  [/Choose Amount for Multikicker: /g, 'Quante volte paghi il multipotenziamento: '],
  [/\b(Tu|IA) puts? (.+?) from (?:their|its owner's) hand onto the battlefield( tapped and attacking)?\.?/g, (m, w, x, t) => `${w === 'Tu' ? 'Metti' : "L'IA mette"} ${x} dalla mano sul campo${t ? ' TAPpata e attaccante' : ''}.`],
  [/\b(Tu|IA) gains control of (.+?) until end of turn\.?/g, (m, w, x) => `${w === 'Tu' ? 'Prendi' : "L'IA prende"} il controllo di ${x} fino alla fine del turno.`],
  [/\b(Tu|IA) gains? (\w+) life\b/g, (m, w, n) => `${w === 'Tu' ? 'Guadagni' : "L'IA guadagna"} ${NUM_IT[n] || n} punti vita`],
  [/\b(Tu|IA) loses? (\w+) life\b/g, (m, w, n) => `${w === 'Tu' ? 'Perdi' : "L'IA perde"} ${NUM_IT[n] || n} punti vita`],
  [/\b(Tu|IA) sacrifices? an? (\w+)\.?/g, (m, w, x) => `${w === 'Tu' ? 'Sacrifichi' : "L'IA sacrifica"} ${x === 'creature' ? 'una creatura' : x === 'permanent' ? 'un permanente' : x}.`],
  [/\b(Tu|IA) discards? (a|one|two|three) cards?( at random)?\.?/g, (m, w, n, r) => `${w === 'Tu' ? 'Scarti' : "L'IA scarta"} ${n === 'a' || n === 'one' ? 'una carta' : NUM_IT[n] + ' carte'}${r ? ' a caso' : ''}.`],
  [/\b(Tu|IA) reveals their hand\.?/g, (m, w) => `${w === 'Tu' ? 'Riveli' : "L'IA rivela"} la mano.`],
  [/\b(Tu|IA) chooses a (.+?) from it\.?/g, (m, w, x) => `${w === 'Tu' ? 'Scegli' : "L'IA sceglie"} una ${x.replace(/nonland card/, 'carta non terra')}.`],
  [/\b(Tu|IA) scries (\d+)\.?/g, (m, w, n) => `${w === 'Tu' ? 'Profetizzi' : "L'IA profetizza"} ${n}.`],
  [/\b(Tu|IA) adds? mana\.?/g, (m, w) => `${w === 'Tu' ? 'Aggiungi' : "L'IA aggiunge"} mana.`],
  [/\b(Tu|IA) (?:searches|search) their library\b/g, (m, w) => `${w === 'Tu' ? 'Cerchi' : "L'IA cerca"} nel grimorio`],
  [/\b(Tu|IA) flips a coin\.?/g, (m, w) => `${w === 'Tu' ? 'Lanci' : "L'IA lancia"} una moneta.`],
  [/\b(Tu|IA) gets (\w+) energy counters?\.?/g, (m, w, n) => `${w === 'Tu' ? 'Prendi' : "L'IA prende"} ${NUM_IT[n] || n} segnalini energia.`],
  [/\b(Tu|IA) chooses a number\.?/g, (m, w) => `${w === 'Tu' ? 'Scegli' : "L'IA sceglie"} un numero.`],
  [/\b(Tu|IA) puts? an? ([+-]1\/[+-]1) counter on (.+?)\./g, (m, w, k, x) => `${w === 'Tu' ? 'Metti' : "L'IA mette"} un segnalino ${k} su ${x}.`],
  [/\b(Tu|IA) exiles the top (\w+) cards of their library/g, (m, w, n) => `${w === 'Tu' ? 'Esili' : "L'IA esilia"} le prime ${NUM_IT[n] || n} carte del grimorio`],
  [/\b(Tu|IA) creates? (.+?)\./g, (m, w, x) => `${w === 'Tu' ? 'Crei' : "L'IA crea"} ${x}.`],
  [/\bTu and IA (\w+)/g, 'Tu e IA $1'],
  [/^(.+?) - Destroy (.+?)\s*\.?$/g, '$1 - Distruggi $2.'], [/^(.+?) - Copy (.+?)\s*\.?$/g, '$1 - Copia $2.'], [/^(.+?) - Counter (.+?)'s ability\.?$/g, "$1 - Neutralizza l'abilità di $2."], [/^(.+?) - Counter (.+?)\s*\.?$/g, '$1 - Neutralizza $2.'],
  [/^(.+?) - Return (.+?) to (?:its|their) owner's hand\.?$/g, (m, a, b) => { const r = retIt(b); return r ? a + ' - Fa tornare ' + r + ' in mano al proprietario.' : m; }],
  [/\bReturn (.+?) from the graveyard to their owner's hand\.?/g, 'Riprendi $1 dal cimitero in mano.'],
  [/\bSacrifice (.+?) at the beginning of the next end step\.?/g, "Sacrifica $1 all'inizio della prossima sottofase finale."],
  [/\bAttach (.+?) to (.+?)\./g, 'Assegna $1 a $2.'], [/\bTap target permanent\.?/g, 'TAPpa un permanente bersaglio.'],
  [/\bPlay Madness (\{[^}]+\}(?:\{[^}]+\})*) - /g, 'Gioca con Follia $1 - '],
  [/\bVuoi giocare (.+?) transformata\?/g, 'Vuoi lanciare $1 trasformata?'],
  [/\bCosto di escalation\b/g, 'Costo di escalation'],
  [/\bOpponent's turn\b/g, "Turno dell'avversario"],
  [/\bdi Tu's\b/g, 'tuo'], [/\bdi IA's\b/g, "dell'IA"], [/\bTu's\b/g, 'tuo'], [/\bIA's\b/g, "dell'IA"], [/\bdi dell'IA\b/g, "dell'IA"], [/\bdi tu's\b/gi, 'tuo'],
  [/(\w[\w ,'-]*) deals (\d+|X) damage to (any target|target creature|each opponent|each creature|target player|target opponent|you|it)/g, (m, a, n, t) => `${a} infligge ${n} danni a ${({'any target': 'un bersaglio', 'target creature': 'una creatura bersaglio', 'each opponent': 'ogni avversario', 'each creature': 'ogni creatura', 'target player': 'un giocatore bersaglio', 'target opponent': 'un avversario bersaglio', you: 'te', it: 'essa'})[t]}`],
  [/\bdeals (\d+|X) damage\b/g, 'infligge $1 danni'],
  [/\bdanni to (\S+)/g, 'danni a $1'], [/\bto IA\b/g, "all'IA"], [/\bdivided to\b/g, 'divisi tra'], [/\bdivided evenly, rounded down\b/g, 'divisi in parti uguali, arrotondando per difetto'],
  [/\s+or\s+planeswalker\b/g, ' o planeswalker'], [/\bcreatura card\b/g, 'carta creatura'],
  [/\(Sì: torna nella zona di comando, No: resta dov'è\)/g, '(Sì: torna nella zona di comando, No: resta dov\'è)'], [/\bTu's Commander\b/g, 'Comandante tuo'],
  [/\b(?:Tu )?draws (a|one) card\b/g, 'pesca una carta'], [/\bdraws (\w+) cards\b/g, (m, n) => 'pesca ' + (NUM_IT[n] || n) + ' carte'], [/\bpesca (two|three|four|five|six|seven) carte\b/g, (m, n) => 'pesca ' + NUM_IT[n] + ' carte'], [/\bDraw a card\b/g, 'Pesca una carta'],
  [/\bTu adds? ((?:\{\w\})+)/g, 'Aggiungi $1'], [/\bIA adds? ((?:\{\w\})+)/g, "L'IA aggiunge $1"], [/\badds? ((?:\{\w\})+)/g, 'aggiunge $1'],
  [/\b(Tu|IA) discards? that card\.?/g, (m, w) => `${w === 'Tu' ? 'Scarti' : "L'IA scarta"} quella carta.`], [/\bTu aggiunge\b/g, 'Aggiungi'], [/\bTu pesca\b/g, 'Peschi'], [/\bIA pesca\b/g, "L'IA pesca"],
  [/\bYou gain (\d+) life\b/g, 'Guadagni $1 punti vita'],
  [/\b(WHITE|BLUE|BLACK|RED|GREEN|COLORLESS)\b/g, m => IT_COLORS[m.toLowerCase()]],
  [/^(.+?): If a commander is in a graveyard or in exile and that card was put into that zone since the last time state-based actions were checked, its owner may put it into the command zone\./, 'Vuoi rimettere $1 nella zona di comando? (Sì: torna nella zona di comando, No: resta dov\'è)'],
  [/If a commander would be put into its owner's hand or library from anywhere, its owner may put it into the command zone instead\./, 'Il comandante sta per finire in mano o nel grimorio: puoi rimetterlo invece nella zona di comando.'],
  [/\bSelect any target\b/g, 'Scegli il bersaglio: tocca una creatura, un planeswalker o un giocatore'],
  [/\b(?:Select|Choose) targets? ((?:\w+ )*?\w+?)s?(?=[.\n]|$| -)/g, (m, w) => 'Scegli il bersaglio: ' + (TGT[w] || TGT[w.replace(/ card$/, '')] || w)],
  [/\bdi Tu\b/g, 'tuo'], [/\bdi IA\b/g, "dell'IA"],
];
/* extra rules (round 3 audit) */
// ---- proposed rules (c10). PRE = insert at the very start of TXT; POST = append at the end of TXT.
const COLF = {white: 'bianca', blue: 'blu', black: 'nera', red: 'rossa', green: 'verde', colorless: 'incolore'};
const COLP = {white: 'bianche', blue: 'blu', black: 'nere', red: 'rosse', green: 'verdi', colorless: 'incolori'};
const TOKT = {Beast: 'Bestia', Zombie: 'Zombie', Soldier: 'Soldato', Goblin: 'Goblin', Elemental: 'Elementale', Bird: 'Uccello', Spirit: 'Spirito', Human: 'Umano', Elf: 'Elfo', Warrior: 'Guerriero', Faerie: 'Folletto', Rogue: 'Farabutto', Treasure: 'Tesoro', Clue: 'Indizio', Food: 'Cibo', Thopter: 'Tottero', Saproling: 'Saprolingio', Insect: 'Insetto', Wolf: 'Lupo', Cat: 'Gatto', Knight: 'Cavaliere', Vampire: 'Vampiro', Angel: 'Angelo', Dragon: 'Drago'};
const CNTN = {p1p1: '+1/+1', m1m1: '-1/-1', level: 'livello', quest: 'missione', verse: 'verso', divinity: 'divinità', velocity: 'velocità', fade: 'svanimento', poison: 'veleno', energy: 'energia', experience: 'esperienza', defense: 'difesa', ki: 'ki', fuse: 'miccia', storage: 'deposito', spore: 'spora', blood: 'sangue', brick: 'mattone', depletion: 'esaurimento', ice: 'ghiaccio', page: 'pagina', plague: 'piaga', pressure: 'pressione', slime: 'melma', study: 'studio', wish: 'desiderio', growth: 'crescita', hatchling: 'piccolo', luck: 'fortuna', mining: 'scavo', muster: 'adunata', blaze: 'fiammata', bounty: 'taglia', gem: 'gemma', flood: 'inondazione', fate: 'fato', doom: 'condanna', egg: 'uovo', feather: 'piuma', finality: 'finalità', flying: 'volare', incarnation: 'incarnazione', indestructible: 'indistruttibile', lifelink: 'legame vitale', deathtouch: 'tocco letale', trample: 'travolgere', vigilance: 'cautela', reach: 'raggiungere', hexproof: 'anti-malocchio', menace: 'minacciare', 'first strike': 'attacco improvviso', 'double strike': 'doppio attacco', landmark: 'orientamento', loyalty: 'fedeltà', charge: 'carica', time: 'tempo', age: 'epoca', oil: 'olio', shield: 'scudo', stun: 'stordimento', lore: 'sapere'};
const PRE = [
  [/\s*\[Cambio di zona:[^\]]*\]/g, ''], [/\s*\[Zone ?Change:[^\]]*\]/gi, ''],
  [/\b(Tu|IA) surveils \((\d+)\)\.?/g, (m, w, n) => (w === 'Tu' ? 'Sorvegli ' : "L'IA sorveglia ") + n + '.'],
  // card ids with the preceding space (removes "Orso Grizzly ." / "(Targeting: X )")
  [/\s*\(\d+\)/g, ''],
  [/\bTu draws (?:a|one) card\b/g, 'Peschi una carta'], [/\bIA draws (?:a|one) card\b/g, "L'IA pesca una carta"],
  [/\bParent Targeted:\s*\[?([^\]\n]*)\]?/g, 'Bersaglio principale: $1'],
  [/\bTargeted:\s*([\s\S]+?)\s*\((\d+) more can be targeted\)/g, (m, a, n) => 'Scelti: ' + a.trim().split(/\s*\n\s*/).join(', ') + ' (puoi sceglierne altri ' + n + ')'],
  [/\bSelect any target to distribute damage to\b/g, 'Scegli i bersagli tra cui dividere i danni (creature, planeswalker o giocatori)'],
  [/\(Targeting: ([^()\[\]]+?)\s*\)/g, '→ $1'],
  [/\b(Tu|IA) reveals the top card of (Tu|IA)'s library\./g, (m, w, o) => `${w === 'Tu' ? 'Riveli' : "L'IA rivela"} la prima carta del grimorio ${o === 'Tu' ? 'tuo' : "dell'IA"}.`],
  [/\bTu and IA vote for a nonland permanent you don't control\./g, "Tu e l'IA votate un permanente non terra che non controllate."],
  [/\bReturn target nonland permanent you don't control to its owner's hand\./g, 'Fai tornare in mano al proprietario un permanente non terra bersaglio che non controlli.'],
  [/\bReturn target permanent to its owner's hand\./g, 'Fai tornare in mano al proprietario un permanente bersaglio.'],
  [/ - Return (.+?) to (?:its|their) owner's hand\./g, (m, b) => { const r = retIt(b); return r ? ' - Fa tornare ' + r + ' in mano al proprietario.' : m; }],
  [/ - Counter ([^.\n]+?)\s*\./g, ' - Neutralizza $1.'],
  [/ - Destroy ([^.\n]+?)\s*\./g, ' - Distruggi $1.'],
  [/ - Exile ([^.\n]+?)\s*\./g, ' - Esilia $1.'],
  [/ - (.+?) fights ([^.\n]+?)\s*\./g, ' - $1 lotta con $2.'],
  [/([.!?)])\s*\(\[[^\]]*\]\)/g, '$1'], [/\(\[([^\]]*)\]\)/g, '$1'],
];
const POST = [
  [/\bTap all creatures your opponents control\./g, 'TAPpa tutte le creature controllate dai tuoi avversari.'],
  [/\bamong any number of targets\b/g, 'tra un qualsiasi numero di bersagli'],
  [/\bdivided evenly \(rounded down\) to\b/g, 'divisi in parti uguali (per difetto) tra'],
  [/ and (Tu|IA)\b/g, ' e $1'],
  [/\b(danni|divisi tra|tra) Tu\b/g, '$1 te'], [/(, |\ba )Tu\b(?! e)/g, '$1te'], [/\bTu e IA\b/g, "te e l'IA"],
  [/\((\d+) damage\)/g, '($1 danni)'],
  [/,? then puts (\w+) cards from their hand on top of their library in any order\./g, (m, n) => `, poi metti ${NUM_IT[n] || n} carte dalla mano in cima al grimorio in qualsiasi ordine.`],
  [/\bnel grimorio for a basic land card, puts it onto the battlefield tapped, then shuffles\./g, 'nel grimorio una carta terra base e la metti sul campo TAPpata, poi rimescoli.'],
  [/\bnel grimorio for a card, reveals it, puts it, then shuffles\./g, 'nel grimorio una carta, poi rimescoli e la metti in cima.'],
  [/\bUntap up to (\w+) [Ll]ands\./g, (m, n) => `STAPpa fino a ${NUM_IT[n] || n} terre.`],
  [/\ban? (\d+\/\d+) (white|blue|black|red|green|colorless) (\w+)(?: Token)? creature token\b/g, (m, pt, c, t) => `una pedina creatura ${TOKT[t] || t} ${pt} ${COLF[c]}`],
  [/\bcreate (two|three|four|five|X|\d+) (\d+\/\d+) (white|blue|black|red|green|colorless) (\w+) creature tokens\b/g, (m, n, pt, c, t) => `crea ${NUM_IT[n] || n} pedine creatura ${TOKT[t] || t} ${pt} ${COLP[c]}`],
  [/\bWhenever (.+?) enters or attacks,\s*/g, 'Ogniqualvolta $1 entra o attacca, '],
  [/\bWhenever (.+?) attacks for the first time each turn, untap all creatures you control\. After this phase, there is an additional combat phase\./g, 'Ogniqualvolta $1 attacca per la prima volta in ogni turno, STAPpa tutte le creature che controlli. Dopo questa fase c\'è una fase di combattimento aggiuntiva.'],
  [/\bWhen (.+?) enters,\s*/g, 'Quando $1 entra, '],
  [/\bdraw (two|three|four) cards\b/g, (m, n) => 'pesca ' + NUM_IT[n] + ' carte'], [/\bDraw (two|three|four) cards\b/g, (m, n) => 'Pesca ' + NUM_IT[n] + ' carte'],
  [/\b(Crei|L'IA crea) (\w+) tokens that are copies of ([^.\n]+?)\s*\./g, (m, w, n, x) => `${w} ${NUM_IT[n] || n} pedine copia di ${x}.`],
  [/\bCreate a token that's a copy of target creature\. If this spell was kicked, create five of those tokens instead\./g, 'Crea una pedina copia di una creatura bersaglio. Se la magia è stata potenziata, creane cinque.'],
  [/\bExile target creature\. Its controller gains life equal to its power\./g, 'Esilia una creatura bersaglio. Il suo controllore guadagna punti vita pari alla sua forza.'],
  [/\b(Tu|IA) gains life equal to its power\./g, (m, w) => (w === 'Tu' ? 'Guadagni' : "L'IA guadagna") + ' punti vita pari alla sua forza.'],
  [/\bDestroy target permanent\. Its controller creates a 3\/3 green Beast creature token\./g, 'Distruggi un permanente bersaglio. Il suo controllore crea una pedina creatura Bestia 3/3 verde.'],
  [/\bShuffle (.+?) into its owner's library\./g, 'Fa rimescolare $1 nel grimorio del proprietario.'],
  [/\bThe owner of target permanent shuffles it into their library, then reveals the top card of their library\. If it's a permanent card, they put it onto the battlefield\./g, 'Il proprietario di un permanente bersaglio lo rimescola nel suo grimorio, poi rivela la prima carta del grimorio: se è una carta permanente, la mette sul campo di battaglia.'],
  [/\bTarget player discards (\w+) cards at random\./g, (m, n) => `Un giocatore bersaglio scarta ${NUM_IT[n] || n} carte a caso.`],
  [/\b(Tu|IA) discards? (\w+) cards at random\.?/g, (m, w, n) => `${w === 'Tu' ? 'Scarti' : "L'IA scarta"} ${NUM_IT[n] || n} carte a caso.`],
  [/\bAs an additional cost to cast this spell, sacrifice a creature\./g, 'Come costo addizionale per lanciare questa magia, sacrifica una creatura.'],
  [/\bcarta creature\b/g, 'carta creatura'],
  [/\((\d+) rimasta\/e\)/g, (m, n) => n === '1' ? '(ne manca 1)' : `(ne mancano ${n})`],
  [/\b(\d+) carta\/e\b/g, (m, n) => n === '1' ? '1 carta' : n + ' carte'],
  [/\b(\d+) creatura\/e\b/g, (m, n) => n === '1' ? '1 creatura' : n + ' creature'],
  [/\bAll creatures get ([+-]\w+\/[+-]\w+) until end of turn\./g, 'Tutte le creature prendono $1 fino alla fine del turno.'],
  [/\bTu reveals the top (\w+) cards of their library\. An opponent separates those cards into two piles\. Tu puts one pile into their hand and the other into their graveyard\./g, (m, n) => `Riveli le prime ${NUM_IT[n] || n} carte del grimorio. L'avversario le divide in due pile: una va nella tua mano, l'altra nel cimitero.`],
  [/\b(Tu|IA) puts? an? (\w+) counter on ([^.\n]+?)\s*\./g, (m, w, k, x) => `${w === 'Tu' ? 'Metti' : "L'IA mette"} un segnalino ${CNTN[k] || k} su ${x}.`],
  [/\bReturn (.+?) from the graveyard to the battlefield under your control\./g, 'Metti $1 dal cimitero sul campo di battaglia sotto il tuo controllo.'],
  [/^Overload (\{.+?\}) \(You may cast this spell for its overload cost\. If you do, change its text by replacing all instances of "target" with "each\."\)$/, 'Sovraccarico $1 (ogni "bersaglio" diventa "ogni")'],
  [/^Evoke (\{.+?\}) \(You may cast this spell for its evoke cost\. If you do, it's sacrificed when it enters\.\)$/, 'Evocare $1 (viene sacrificata quando entra)'],
  [/^Cascade - /, 'Cascata - '],
  [/\bLook at the top three cards of your library\. Put one of them into your hand, put one of them on the bottom of your library, and exile one of them\. You may play the exiled card this turn\./g, 'Guarda le prime tre carte del grimorio: una va in mano, una in fondo al grimorio e una in esilio. Puoi giocare la carta esiliata in questo turno.'],
  [/\bda grimorio (tuo|dell'IA)\b/g, (m, w) => w === 'tuo' ? 'dal tuo grimorio' : "dal grimorio dell'IA"],
  [/\bda mano (tuo|dell'IA)\b/g, (m, w) => w === 'tuo' ? 'dalla tua mano' : "dalla mano dell'IA"],
  [/\ble carte in (mano|grimorio) (tuo|dell'IA)\b/g, (m, z, w) => w === 'tuo' ? (z === 'mano' ? 'la tua mano' : 'le carte del tuo grimorio') : (z === 'mano' ? "la mano dell'IA" : "le carte del grimorio dell'IA")],
  [/\b(al|in fondo al|nel) grimorio tuo\b/g, '$1 tuo grimorio'], [/ -\s+grimorio tuo\b/g, ' - il tuo grimorio'], [/\(puoi sceglierne altri 1\)/g, '(puoi sceglierne ancora 1)'],
  [/^Usa l'abilità innescata di (.+?)\s*\?\s*Innescato da: \1\s*$/, "Usare l'abilità innescata di $1?"],
  [/(\S)\((\d+\/\d+)\)\?/g, '$1 ($2)?'],
  [/^Tu, hai (vinto|perso) il lancio della moneta\./, 'Hai $1 il lancio della moneta.'],
  [/^Tu, stai andando per primo!/, 'Inizi tu!'], [/^IA sta andando per primo\. Tu, stai andando 2º\./, "Inizia l'IA, tu giochi per secondo."],
  [/^([^\n]{1,60}[^.)\n\s])\s*\n+\s*Paga il costo in mana/, '$1 · Paga il costo in mana'],
  [/([^\s.]) +([.,;:?!])(?=\s|$)(?! \.)/g, '$1$2'], [/ {2,}/g, ' '],
];
// rule 122 replacement (allow apostrophes) + extra TGT keys
const i122 = TXT.findIndex(r => String(r[0]).startsWith('/\\b(?:Select|Choose) targets?'));
if (i122 >= 0) TXT[i122] = [/\b(?:Select|Choose) ((?:[\w-]+ ){0,4}?)targets? ((?:[\w',\/+-]+ )*?[\w'\/+-]+(?: \([^)\n]*\))?)(?=[.\n:]|$| -)/g, (m, pre, w) => { const ww = pre ? pre + 'target ' + w : w; const t = TGT[ww] || tgtIt(ww); return t ? 'Scegli il bersaglio: ' + t : pre ? 'Scegli i bersagli' : 'Scegli il bersaglio'; }];
TXT.splice(i122, 0, [/\b(?:Select|Choose) any number of (?:target )?(?:creatures|targets)(?: and\/or planeswalkers)? to distribute damage to\b/g, 'Scegli i bersagli tra cui dividere il danno'], [/\b(?:Select|Choose) any (?:other )?target(?: to [^.\n(]*)?(?: \(\d+ (?:damage|danni)\))?/g, 'Scegli il bersaglio: una creatura, un planeswalker o un giocatore']);
TXT.splice(i122 + 1, 0, [/\b(?:Select|Choose) an? ((?:[\w',\/-]+ )*?(?:player|creature|permanent|planeswalker|card|land|artifact|opponent)(?: o planeswalker| or planeswalker)?)(?=[.\n:]|$| -)/g, (m, w) => { const t = tgtIt(w); return t ? 'Scegli ' + t : m; }]);
Object.assign(TGT, {"creature you don't control": 'una creatura che non controlli', "nonland permanent you don't control": 'un permanente non terra che non controlli', 'card you control': 'una carta che controlli', 'creature card in a graveyard': 'una carta creatura in un cimitero', 'card in your graveyard': 'una carta nel tuo cimitero', 'instant or sorcery card in your graveyard': 'una carta istantaneo o stregoneria nel tuo cimitero', "permanent you don't control": 'un permanente che non controlli', 'creature or player': 'una creatura o un giocatore'});
// also: rule 6 (Parent Targeted) is dead because rule 4 runs first -> PRE handles it.
if (i122 < 0) console.warn('rule 122 missing');
TXT.unshift(...PRE); TXT.push(...POST);

/* round 4 rules (d06 audit) */
// d06 proposed rules. D06_PRE: TXT.unshift(...D06_PRE) (must run before the existing PRE " - Destroy/Exile" and "di tu's" rules). D06_POST: TXT.push(...D06_POST).
const D06_KW = {vigilance: 'cautela', haste: 'rapidità', flying: 'volare', trample: 'travolgere', lifelink: 'legame vitale', deathtouch: 'tocco letale', 'first strike': 'attacco improvviso', 'double strike': 'doppio attacco', reach: 'raggiungere', menace: 'minacciare', hexproof: 'anti-malocchio', indestructible: 'indistruttibile', defender: 'difensore', flash: 'lampo'};
const D06_KWRE = '(?:vigilance|haste|flying|trample|lifelink|deathtouch|first strike|double strike|reach|menace|hexproof|indestructible|defender|flash)';
const D06_PRE = [
  // game start (raw has newlines, the existing POST rule expects a single space)
  [/^IA sta andando per primo\.\s*Tu, stai andando 2º\.\s*/, "Inizia l'IA, tu giochi per secondo. "],
  // revealUnsupported: "Rimossa dal mazzo di tu's"
  [/^Rimossa dal mazzo di (tu|IA)'s\s*$/i, (m, w) => 'Carte non riconosciute, rimosse dal ' + (/tu/i.test(w) ? 'tuo mazzo' : "mazzo dell'IA")],
  // lblSearchPlayerZoneConfirm "Cerchi {zone} di {player}?"
  [/^Cerchi (mano|grimorio|cimitero) di (tu|IA)'s\s*\?$/i, (m, z, w) => 'Vuoi cercare ' + ({mano: 'nella ', grimorio: 'nel ', cimitero: 'nel '})[z] + (/tu/i.test(w) ? (z === 'mano' ? 'tua mano' : 'tuo ' + z) : z + " dell'IA") + '?'],
  // Ponder
  [/\bLook at the top (\w+) cards of (Tu|IA)'s library\. Then put them back in any order\. You may have that player shuffle their library\./g, (m, n, w) => `Guarda le prime ${NUM_IT[n] || n} carte del grimorio${w === 'Tu' ? '' : " dell'IA"} e rimettile in cima in qualsiasi ordine. Puoi rimescolare il grimorio.`],
  // Swords to Plowshares / Beast Within (the PRE " - Exile/Destroy X." rules otherwise leave "Esilia target creature. Its controller ...")
  [/\bExile target creature\. Its controller gains life equal to its power\./g, 'Esilia una creatura bersaglio. Il suo controllore guadagna punti vita pari alla sua forza.'],
  [/\bDestroy target permanent\. Its controller creates a 3\/3 green Beast creature token\./g, 'Distruggi un permanente bersaglio. Il suo controllore crea una pedina creatura Bestia 3/3 verde.'],
  // Council's Judgment vote prompt
  [/^(.+?)\s*\n?\s*- Will of the Council — Starting with you, each player votes for a nonland permanent you don't control\. Exile each permanent with the most votes or tied for most votes\.\s*\n?\s*\1 Voto:\s*$/, "$1 - Consiglio: vota un permanente non terra che non controlli (inizi tu). Verranno esiliati i permanenti con più voti."],
];
const D06_POST = [
  [/L'L'IA/g, "L'IA"],                          // "IA draws a card" -> PRE gives "L'IA pesca", then [/\bIA pesca\b/] adds another L'
  [/\b(danni|danno) a IA\b/g, "$1 all'IA"],
  [/\battaccare IA\b/g, "attaccare l'IA"],
  [/\bPeschi una carta\. Pesca una carta\./g, 'Peschi una carta.'],   // Growth Spiral
  [/\b(Distrugge|Distruggi|Esilia) target ([\w ',\/]+?)(?=\.|$)/g, (m, v, w) => { const vb = v !== 'Esilia' ? 'Distruggi ' : 'Esilia ';
    let t = tgtIt(w, true); if (t) return vb + t;
    const k = w.indexOf(','); if (k > 0) { t = tgtIt(w.slice(0, k), true); if (t) return vb + t + w.slice(k); }
    return m; }],
  [/\bIts controller gains life equal to its power\./g, 'Il suo controllore guadagna punti vita pari alla sua forza.'],
  [/\bIts controller creates\b/g, 'Il suo controllore crea'],
  [/\s*It can't be regenerated\./g, ' Non può essere rigenerata.'], [/\s*They can't be regenerated\./g, ' Non possono essere rigenerate.'],
  [/ unless its controller pays ((?:\{[^}]+\})+)\./g, ' a meno che il suo controllore non paghi $1.'],
  // Boros Charm & co. ("X gain(s) <kw> until end of turn.")
  [new RegExp("\\b(Permanents you control|Creatures you control|Target creature|target creature) gains? (" + D06_KWRE + ")(?: and (" + D06_KWRE + "))? until end of turn\\.", 'gi'), (m, s, a, b) => ({'permanents you control': 'I permanenti che controlli hanno', 'creatures you control': 'Le creature che controlli hanno', 'target creature': 'Una creatura bersaglio ha'})[s.toLowerCase()] + ' ' + D06_KW[a.toLowerCase()] + (b ? ' e ' + D06_KW[b.toLowerCase()] : '') + ' fino alla fine del turno.'],
  // keyword-only text (animated lands, tokens): "Vigilance, haste"
  [new RegExp("^(" + D06_KWRE + ")((?:, (?:" + D06_KWRE + "))*)$", 'i'), m => m.split(/, /).map((k, i) => { const t = D06_KW[k.toLowerCase()]; return i ? t : t[0].toUpperCase() + t.slice(1); }).join(', ')],
  // Rampant Growth
  [/\bSearch your library for a basic land card, put that card onto the battlefield tapped, then shuffle\./g, 'Cerca nel tuo grimorio una carta terra base e mettila sul campo di battaglia TAPpata, poi rimescola.'],
  // Krenko, Tin Street Kingpin (sample-deck commander)
  [/\bWhenever (.+?) attacks, put a \+1\/\+1 counter on it, then create a number of 1\/1 red Goblin creature tokens equal to (.+?)'s power\./g, 'Ogniqualvolta $1 attacca, metti un segnalino +1/+1 su di esso, poi crea un numero di pedine creatura Goblin 1/1 rosse pari alla forza di $2.'],
  // Landfall (Tatyova & co.)
  [/\bLandfall — Whenever a land you control enters, /g, 'Approdo — Ogniqualvolta una terra entra nel campo di battaglia sotto il tuo controllo, '],
  [/\byou gain (\w+) life and draw a card\./g, (m, n) => `guadagni ${n === '1' || n === 'one' ? '1 punto vita' : (NUM_IT[n] || n) + ' punti vita'} e peschi una carta.`],
  // The Great Henge
  [/\bWhenever a nontoken creature you control enters, put a \+1\/\+1 counter on it and draw a card\./g, 'Ogniqualvolta una creatura non pedina entra nel campo di battaglia sotto il tuo controllo, metti un segnalino +1/+1 su di essa e pesca una carta.'],
  // Nissa, Who Shakes the World & generic counters/untap
  [/\b(Tu|IA) puts? (two|three|four|five|six|seven|eight|nine|ten|\d+) ([+-]1\/[+-]1) counters on ([^.\n]+?)\./g, (m, w, n, k, x) => `${w === 'Tu' ? 'Metti' : "L'IA mette"} ${NUM_IT[n] || n} segnalini ${k} su ${x}.`], [/\b(Tu|IA) puts? (two|three|four|five|six|seven|eight|nine|ten|\d+) ([a-z]+) counters on ([^.\n]+?)\./g, (m, w, n, k, x) => CNTN[k] ? `${w === 'Tu' ? 'Metti' : "L'IA mette"} ${NUM_IT[n] || n} segnalini ${CNTN[k]} su ${x}.` : m],
  [/\bUntap ([^.\n]+?)\./g, 'STAPpa $1.'],
  [/\b([^.\n]+?) has base power and toughness (\d+)\/(\d+) and becomes a creature (\w+) and gains vigilance and haste\./g, '$1 ha forza e costituzione base $2/$3, diventa una creatura $4 e ha cautela e rapidità.'],
  // commander zoom text (lblCommanderCastCard "{0} volte")
  [/\bLanciato dalla zona di comando 1 volte\b/g, 'Lanciato dalla zona di comando 1 volta'],
  // optional costs sheet title
  [/^Scegli Costi opzionali$/, 'Scegli i costi opzionali'], [/^Kicker – /, 'Potenziamento – '],
  // token names inside stack / prompt text ("Traccia Gettone"): Italian MTG uses "pedina"; Clue = Indizio
  [/\bTraccia Gettone\b/g, 'Indizio'],
  [/ - • /g, ' - '],                            // single-mode modal prompt "Abrasione - • Distruggi ..."
];
Object.assign(TGT, {'player or planeswalker': 'un giocatore o un planeswalker', 'player o planeswalker': 'un giocatore o un planeswalker'});
TXT.unshift(...D06_PRE); TXT.push(...D06_POST);

/* round 4 extra rules (d02-d09 findings) */
const R4_PRE = [
  [/\bFace-down card \(\w+\)/g, 'carta coperta'],
  [/^(Morph|Disguise|Manifest|Cloak|Megamorph) - Creature 2\/2/g, 'Creatura 2/2 a faccia in giù'],
  [/\b(Morph|Disguise|Megamorph) - Creature 2\/2\b/g, 'Creatura 2/2 a faccia in giù'],
  [/^(.+?) leaves the (?:dell'IA |tuo )?Battlefield: (.+)$/, 'Carta coperta lascia il campo di battaglia → $2'],
  [/\s*\((Evoked|Dash|Escaped|Foretold|Plotted|Blitz|Disturbed|Overloaded|Kicked|Bestowed|Warped|Impending|Web-Slinging|Prototyped|Mayhem)\)/g, (m, k) => ' (' + ({Warped: 'distorsione', Impending: 'imminente', 'Web-Slinging': 'lancio di ragnatela', Prototyped: 'prototipo', Mayhem: 'caos', Evoked: 'evocata', Dash: 'accelerata', Escaped: 'fuggita', Foretold: 'predetta', Plotted: 'complottata', Blitz: 'blitz', Disturbed: 'disturbata', Overloaded: 'sovraccarico', Kicked: 'potenziata', Bestowed: 'conferita'})[k] + ')'],
  [/^Bestow - /, 'Conferire - '],
  [/\bEvoke \(You may cast this spell for its evoke cost\. If you do, it's sacrificed when it enters\.\)/g, 'Evocare: viene sacrificata quando entra'],
  [/\bFuse \(You may cast one or both halves of this card from your hand\.\)/g, 'Fusione (puoi lanciare una o entrambe le metà dalla mano)'],
  [/\bForetell \(During your turn, you may pay \{2\} and exile this card from your hand face down\. Cast it on a later turn for its foretell cost\.\)/g, 'Predire (paga {2} ed esilia questa carta a faccia in giù; la lanci in un turno successivo)'],
  [/\bReturn (an|two|three) (Island|Mountain|Forest|Swamp|Plains)s? you control to (?:its|their) owner's hand/g, (m, n, l) => `fai tornare in mano ${({an: l === 'Island' ? "un'" : 'una ', two: 'due ', three: 'tre '})[n]}${({Island: 'Isol', Mountain: 'Montagn', Forest: 'Forest', Swamp: 'Palud', Plains: 'Pianur'})[l]}${n === 'an' ? 'a' : 'e'} che controlli`],
  [/\b[Ee]xile an? (white|blue|black|red|green) card from your hand/g, (m, c) => `esilia una carta ${({white: 'bianca', blue: 'blu', black: 'nera', red: 'rossa', green: 'verde'})[c]} dalla mano`],
  [/\{Discard<(\d+)\/Card>\}/g, (m, n) => n === '1' ? 'scartare una carta' : `scartare ${n} carte`],
  [/\(o: Counter (.+?) unless its controller pays (.+?)\.?\s*\)/g, '(altrimenti $1 viene neutralizzata)'],
  [/\bCounter (.+?) unless its controller pays (\{[^}]+\}(?:\{[^}]+\})*)\./g, 'Neutralizza $1 a meno che il suo controllore non paghi $2.'],
  [/\bCopy ([^\n.·]+?)(?= ·|$|\n)/g, 'Copia di $1'],
  [/\bNeutralizza (.+?)'s ability\b/g, "Neutralizza l'abilità di $1"],
  [/^The colors provided by (.+?) you've chosen cannot be used to pay the manacost of (\S+)/, '$1 non può pagare $2 con i suoi colori: scegline un\'altra, poi OK.'],
  [/\bAdd one mana of any color in your commander's color identity\./g, "Aggiungi un mana di un qualsiasi colore dell'identità di colore del tuo comandante."],
  [/\bAdd one mana of any color\./g, 'Aggiungi un mana di un qualsiasi colore.'],
  [/\bSacrifice this token\b/g, 'Sacrifica questa pedina'], [/\bSacrifice ([^:,.\n]+?):/g, 'Sacrifica $1:'],
  [/\bPut a \+1\/\+1 counter on ([^.\n]+?)\./g, 'Metti un segnalino +1/+1 su $1.'],
  [/\bRemove a \+1\/\+1 counter from ([^:\n]+?):/g, 'Rimuovi un segnalino +1/+1 da $1:'],
  [/\bIt infligge\b/g, 'Infligge'],
  [/\b([^.\n]+?) gets ([+-]\d+\/[+-]\d+) until end of turn\./g, '$1 prende $2 fino alla fine del turno.'],
  [/\bTesoro Gettone\b/g, 'Tesoro'],
  [/\binfligge 1 danni\b/g, 'infligge 1 danno'],
  [/\bwith flying\b/g, 'con volare'],
  [/\bspell with a single target\b/g, 'una magia con un solo bersaglio'],
  [/^(.+?) is not an? (creature|land|artifact|enchantment|planeswalker|permanent)\.?$/, (m, n, t) => `${n} non è ${({creature: 'una creatura', land: 'una terra', artifact: 'un artefatto', enchantment: 'un incantesimo', planeswalker: 'un planeswalker', permanent: 'un permanente'})[t]}.`],
  [/\bTu and L'IA scarta una carta\b/g, "Tu e l'IA scartate una carta"], [/\bTu and IA discard a card\b/g, "Tu e l'IA scartate una carta"],
  [/\bTu looks at the top (\w+) cards of their library\./g, (m, n) => `Guardi le prime ${NUM_IT[n] || n} carte del grimorio.`],
  [/\bL'IA ha scelto: delle carte dal grimorio dell'IA\b/g, "L'IA ha scelto delle carte dal suo grimorio"],
  // block validation (CombatUtil.validateBlocks)
  [/^(.+?) must block an attacker, but has not been assigned to block (?:any|the right ones)\.?/, '$1 deve bloccare un attaccante: assegnalo a un blocco.'],
  [/^(.+?) must still block (.+?)\.?$/, '$1 deve ancora bloccare $2.'],
  [/^(.+?) must block each combat but was not assigned to block any attacker now\.?/, '$1 deve bloccare in ogni combattimento: assegnalo a un attaccante.'],
  [/^(.+?) can't block alone\.?/, '$1 non può bloccare da sola.'],
  [/^(.+?) can't block unless at least two other creatures block\.?/, '$1 può bloccare solo se bloccano anche almeno altre due creature.'],
  [/^(.+?) can't block unless a creature with greater power also blocks\.?/, '$1 può bloccare solo se blocca anche una creatura con forza maggiore.'],
  [/^No more than (\d+) creatures? can block each combat\.?/, 'Al massimo $1 creature possono bloccare in ogni combattimento.'],
  [/\bWard \{(\d+)\} \(Whenever this permanent becomes the target of a spell or ability an opponent controls, counter it unless that player pays \{\d+\}\.\)/g, 'Scudo {$1} (neutralizza la magia o abilità avversaria che lo bersaglia, a meno che non paghi {$1})'],
  [/\.?\s+by ([A-Z][^.\n]+?)\s*$/, '. (concessa da $1)'],
  [/^Scegli Costi opzionali$/, 'Costi aggiuntivi facoltativi'], [/^Buyback – /, 'Riacquisto – '], [/\bmultikicker\b/g, 'multipotenziamento'],
];
TXT.unshift(...R4_PRE);
TXT.push([/\bda scarta\./g, 'da scartare.'], [/(^|[^'\w])IA pesca\b/g, "$1L'IA pesca"], [/L'L'IA/g, "L'IA"], [/ {2,}/g, ' ']);
Object.assign(TGT, {'enchantment, instant or sorcery spell': "un incantesimo, un istantaneo o una stregoneria sulla pila"});

/* round 5 rules (e06 audit) */
// e06 proposed rules (round 5). Apply AFTER all existing TXT setup (end of the "round 4 extra rules" block).
const E06_BY = [/\s+by ((?:(?!\sby\s)[^\n()])+?)\s*\(\d+\)[ \t]*$/gm, ' (concessa da $1)'];
const E06_COPY = [/\bCopy (?!(?:Artifact|Enchantment|Land|Catchers)\b)([A-Za-zÀ-ÿ][^\n.·]*?)(?= ·|$|\n)/g, 'Copia di $1'];
{ const iBy = TXT.findIndex(r => String(r[0]) === String(/\.?\s+by ([A-Z][^.\n]+?)\s*$/)); if (iBy >= 0) TXT[iBy] = E06_BY; else console.warn('e06: by-rule not found');
  const iCp = TXT.findIndex(r => String(r[0]) === String(/\bCopy ([^\n.·]+?)(?= ·|$|\n)/g)); if (iCp >= 0) TXT[iCp] = E06_COPY; else console.warn('e06: Copy rule not found'); }
const E06_PRE = [
  [/\bIf (.+?) was kicked, [Tt]u draws (?:a|one) card\./g, 'Se $1 è stata potenziata, peschi una carta.'],
  [/\b(?:When|Quando) (.+?) (?:enters|entra), you may search your library for a creature card with mana value (\d+) or less, reveal that card, reveal it, put it into your hand, then shuffle\./g, 'Quando $1 entra, puoi cercare nel tuo grimorio una carta creatura con valore di mana $2 o inferiore, rivelarla e aggiungerla alla tua mano, poi rimescola.'],
  [/\btarget instant or sorcery card in your graveyard gains flashback until end of turn\. The flashback cost is equal to its mana cost\. \(You may cast that card from your graveyard for its flashback cost\. Then exile it\.\)/g, 'una carta istantaneo o stregoneria bersaglio nel tuo cimitero ottiene flashback fino alla fine del turno (puoi lanciarla dal cimitero pagando il suo costo di mana, poi viene esiliata).'],
];
const E06_POST = [
  [/\binfligge 1 danni\b/g, 'infligge 1 danno'],                       // R4_PRE copy runs before "deals" is translated: dead
  [/\bIt infligge\b/g, 'Infligge'],                                    // same
  [/\bNeutralizza (.+?)'s ability\b/g, "Neutralizza l'abilità di $1"], // same
  [/\bL'IA ha scelto: delle carte dal grimorio dell'IA\b/g, "L'IA ha scelto delle carte dal suo grimorio"], // same
  [/\b([A-ZÀ-Ý][\wà-ù']*) Gettone\b/g, (m, t, off, s) => (/(^|[.!?:]\s*|-\s*)$/.test(s.slice(0, off)) ? 'Pedina ' : 'pedina ') + t],
  [/\bAdd ((?:\{[WUBRGC0-9]\})+)(?: or ((?:\{[WUBRGC0-9]\})+))?\./g, (m, a, b) => 'Aggiungi ' + a + (b ? ' o ' + b : '') + '.'],
];
TXT.unshift(...E06_PRE); TXT.push(...E06_POST);

/* round 5 extra rules */
const T0 = {creature: ['creatura', 'f'], artifact: ['artefatto', 'm'], land: ['terra', 'f'], enchantment: ['incantesimo', 'm'], permanent: ['permanente', 'm'], token: ['pedina', 'f'], 'artifact, enchantment or token': ['artefatto, un incantesimo o una pedina', 'm'], 'artifact or creature': ['artefatto o una creatura', 'm'], creatura: ['creatura', 'f'], terra: ['terra', 'f'], artefatto: ['artefatto', 'm'], Gate: ['Cancello', 'm'], gate: ['Cancello', 'm']};
const R5_PRE = [
  [/\bFai ritornare (\d+|una?) carta\/e ([\w.]+) in mano\b/g, (m, n, t) => { const k = {'Land.Basic': 'terra base', 'Land': 'terra', 'Creature': 'creatura', 'Island': 'Isola', 'Plains': 'Pianura', 'Swamp': 'Palude', 'Mountain': 'Montagna', 'Forest': 'Foresta', 'Artifact': 'artefatto', 'Enchantment': 'incantesimo', 'Permanent': 'permanente', 'Creature.tapped': 'creatura TAPpata'}[t.replace(/\.YouCtrl$|\.YouOwn$/, '')]; return k ? (n === '1' || /^una?$/.test(n) ? `Fai tornare in mano ${/^(artefatto|incantesimo|permanente)$/.test(k) ? 'un' : 'una'} ${k} che controlli` : `Fai tornare in mano ${n} ${k}`) : m; }],
  [/\bSelect any target to (?:prevent|redirect) damage to\b/g, 'Scegli il bersaglio: tocca una creatura, un planeswalker o un giocatore'],
  [/\bSelect target instant you control or sorcery you control\b/g, 'Scegli il bersaglio: un istantaneo o una stregoneria che controlli'],
  [/\s*\[Aggiunto una volta:[^\]]*\]/g, ''], [/\s*\(Exiled=\d+\)/g, ''], [/^Scegli how many (\w+) cards to exile per .+$/gm, (m, c) => 'Quante carte ' + ({black: 'nere', white: 'bianche', blue: 'blu', red: 'rosse', green: 'verdi'}[c] || c) + ' vuoi esiliare?'],
  [/\bExile an? (creature|artifact|land|instant|sorcery|enchantment)? ?card from your graveyard\b/g, (m, t) => 'Esilia una carta ' + (t ? ({creature: 'creatura ', artifact: 'artefatto ', land: 'terra ', instant: 'istantaneo ', sorcery: 'stregoneria ', enchantment: 'incantesimo '})[t] : '') + 'dal tuo cimitero'],
  [/^Regenerate (.+?)\.(?=\s|$)/gm, 'Rigenera $1.'], [/ (?:Regenerate) ([^.\n]+)\./g, ' Rigenera $1.'],
  [/\ban artifact, a creature, or a land\b/g, "un artefatto, una creatura o una terra"], [/\bper via di ([^:\n]+): Defender\b/g, 'perché $1 ha difensore'],
  [/\bEach player discards (two|three|\w+) cards\./g, (m, n) => 'Ogni giocatore scarta ' + ({two: 'due', three: 'tre'}[n] || n) + ' carte.'], [/\(Splicing (.+?) onto it\)/g, '(con $1 unita)'],
  [/\bsacrifice (two|three) creatures\b/g, (m, n) => 'sacrifica ' + ({two: 'due', three: 'tre'})[n] + ' creature'], [/^\[Esplora\] /gm, ''], [/\bmultikicker\b/g, 'multipotenziamento'],
  [/\(puoi fai /g, '(puoi far '], [/\bfino a un other target creature\b/g, "fino a un'altra creatura bersaglio"], [/\bun other target creature\b/g, "un'altra creatura bersaglio"],
  [/^Cerchi (cimitero|esilio|grimorio|mano) and (cimitero|esilio|grimorio|mano) tuo\?$/gm, (m, a, b) => { const Z = {cimitero: 'nel tuo cimitero', esilio: "nell'esilio", grimorio: 'nel tuo grimorio', mano: 'nella tua mano'}; return 'Vuoi cercare ' + Z[a] + ' e ' + Z[b].replace(/tuo |tua /, '') + '?'; }],
  [/\s*\[Fonte del danno:(?:[^\[\]]|\[[^\]]*\])*\]/g, ''], [/^Revealed cards in /gm, 'Carte rivelate in '],
  [/\bScegli carte a (mano|grimorio|cimitero|esilio|campo di battaglia) (tuo|dell'IA)\b/g, (m, z, w) => z === 'campo di battaglia' ? (w === 'tuo' ? 'Scegli tra i permanenti che controlli' : "Scegli tra i permanenti dell'IA") : 'Scegli le carte ' + ({mano: 'dalla', grimorio: 'dal', cimitero: 'dal', esilio: "dall'"})[z].replace(/^dall'$/, "dall'") + (z === 'esilio' ? 'esilio' : (w === 'tuo' ? (z === 'mano' ? ' tua ' : ' tuo ') : ' ') + z + (w === 'tuo' ? '' : " dell'IA"))],
  [/\b[Tt]ap an untapped creature you control\b/g, 'TAPpa una creatura STAPpata che controlli'], [/ \* (?=[A-ZÀ-Ý])/g, ' • '],
  [/\bTu chooses a basic land type\./g, 'Scegli un tipo di terra base.'], [/\b(\S[^.]*?) becomes type of player's choice until end of turn\./g, '$1 diventa del tipo scelto fino alla fine del turno.'],
  [/\buna carta (\w+)\. ?Other da (?:tapapre|TAPpare)/g, (m, x) => (x === 'Creature' ? "un'altra creatura" : x === 'Artifact' ? 'un altro artefatto' : 'un altro ' + (CTYPE[x] || x)) + ' da TAPpare'],
  [/\b(?:Scegli|Select|Choose) an? (Plains|Island|Swamp|Mountain|Forest|Pianura|Isola|Palude|Montagna|Foresta)\b/g, (m, l) => 'Scegli ' + ({Plains: 'una Pianura', Island: "un'Isola", Swamp: 'una Palude', Mountain: 'una Montagna', Forest: 'una Foresta', Pianura: 'una Pianura', Isola: "un'Isola", Palude: 'una Palude', Montagna: 'una Montagna', Foresta: 'una Foresta'})[l]],
  [/\bSelect a nonland card\b/g, 'Scegli una carta non terra'], [/\bpedina Elementare\b/g, 'pedina Elementale'], [/\bPedina Elementare\b/g, 'Pedina Elementale'],
  [/Ti piacerebbe cercare nella tua libreria con questa capacità\?/g, 'Vuoi cercare nel tuo grimorio con questa abilità?'],
  [/\bTu prevents all combat damage this turn\./g, 'Previeni tutto il danno da combattimento in questo turno.'], [/\bTu puts (?:zero|\w+) \+1\/\+1 counters? on\.\s*/g, ''],
  // round 15 (v2.3)
  [/\b(?:Undercity|Sottocittà)(?: \(\d+\))? - /g, 'Sottocittà - '],
  [/\bReveal the top ten cards of your library\. Put a creature card from among them onto the battlefield with three \+1\/\+1 counters on it\. It gains hexproof until your next turn\. Then shuffle\./g, 'Rivela le prime dieci carte del tuo grimorio. Metti sul campo di battaglia una carta creatura tra esse con tre segnalini +1/+1. Ha anti-malocchio fino al tuo prossimo turno. Poi rimescola.'],
  [/\bYour Ring-bearer is legendary\./gi, "Il tuo Portatore dell'Anello è leggendario."], [/\bYour Ring-bearer can't be blocked by creatures with greater power\./gi, "Il tuo Portatore dell'Anello non può essere bloccato da creature con forza superiore."],
  [/\bWhenever your Ring-bearer attacks, draw a card, (?:then|poi) (?:discard|scarti) a card\./gi, "Ogniqualvolta il tuo Portatore dell'Anello attacca, pesca una carta, poi scarta una carta."],
  [/\bWhenever your Ring-bearer becomes blocked (?:by )?a creature, that creature's controller sacrifices it at (?:the )?end of combat\./gi, "Ogniqualvolta il tuo Portatore dell'Anello viene bloccato da una creatura, il controllore di quella creatura la sacrifica alla fine del combattimento."],
  [/\bWhenever your Ring-bearer deals combat damage to a player, each opponent loses 3 life\./gi, "Ogniqualvolta il tuo Portatore dell'Anello infligge danno da combattimento a un giocatore, ogni avversario perde 3 punti vita."],
  [/\bL'anello\b/g, "L'Anello"],
  [/\bWhenever one or more creatures a player controls deal combat damage to you, that player takes the initiative\./g, "Ogniqualvolta una o più creature controllate da un giocatore ti infliggono danno da combattimento, quel giocatore prende l'iniziativa."],
  [/\bmacinare (one|two|three|four|five|six|seven|eight|nine|ten) cards?\b/g, (m, n) => 'macinare ' + (n === 'one' ? 'una carta' : ({two: 'due', three: 'tre', four: 'quattro', five: 'cinque', six: 'sei', seven: 'sette', eight: 'otto', nine: 'nove', ten: 'dieci'})[n] + ' carte')],
  [/(^| - |\n)Select up to (one|two|three|\d+) (?!(?:other )?target\b)/g, (m, a, n) => a + 'Scegli fino a ' + (({one: 'un', two: 'due', three: 'tre'})[n] || n) + ' '], [/(^| - |\n|\. )Select (?=un|una|uno|il|la|le|i |gli)/g, '$1Scegli '],
  [/\?\s*(?:Attaccante|Attacker|Bloccante|Blocker|Fase|Phase):\s[^\n]*$/g, '?'],
  [/\bTu ha votato\b/g, 'Hai votato'], [/(^|\s)IA ha votato\b/g, "$1L'IA ha votato"], [/\bsegnalin([oi]) dream\b/g, 'segnalin$1 sogno'],
  [/\bTu discards their hand\./g, 'Scarti la tua mano.'], [/(^|\n|\.\s+[^.\n]{1,60} - )Clash with an opponent\.(?=\s*$)/g, '$1Scontrati con un avversario.'],
  [/\bDiscard CARDNAME\b/g, 'scarta questa carta'], [/(^|· |\n)Cycling (\{)/g, '$1Ciclo $2'], [/(^|\n|\d)Sacrifice an artifact$/gm, '$1Sacrifica un artefatto'], [/(^|\n|\d)Sacrifice a creature$/gm, '$1Sacrifica una creatura'],
  [/\bSeleziona (\d+) nontoken creature\/i per sacrifica\.?/g, (m, n) => n === '1' ? 'Scegli una creatura non pedina da sacrificare.' : `Scegli ${n} creature non pedina da sacrificare.`],
  // round 14 (v2.2)
  [/\s*\[(?:Attaccante|Attacker|Numero di bloccanti|Numero di attaccanti|Bloccante|Blocker|Fase|Phase|Giocatore|Player|Room)[^\[\]]*(?:\[[^\]]*\][^\[\]]*)*\]/g, ''],
  [/\b(IA|Tu) mills (one|two|three|four|five|six|seven|eight|nine|ten|\d+) cards\./g, (m, w, n) => `${w === 'Tu' ? 'Macini' : "L'IA macina"} ${({one: 'una', two: 'due', three: 'tre', four: 'quattro', five: 'cinque', six: 'sei', seven: 'sette', eight: 'otto', nine: 'nove', ten: 'dieci'})[n] || n} carte.`],
  [/\bmacina (one|two|three|four|five|six|seven|eight|nine|ten) carte\b/g, (m, n) => 'macina ' + ({one: 'una', two: 'due', three: 'tre', four: 'quattro', five: 'cinque', six: 'sei', seven: 'sette', eight: 'otto', nine: 'nove', ten: 'dieci'})[n] + ' carte'],
  [/\bScry (\d+), then draw a card\./g, 'Profetizza $1, poi pesca una carta.'], [/\bCloned by: /g, 'Copia creata da: '], [/^Regenerate (.+)\.$/gm, 'Rigenera $1.'],
  [/\buna creature card\b/g, 'una carta creatura'], [/\buna card\b/g, 'una carta'], [/\bpedina Pedina\b/g, 'pedina'],
  [/\bsu an? creature you control\b/g, 'su una creatura che controlli'], [/\bsu an? artifact you control\b/g, 'su un artefatto che controlli'], [/\bsu an? permanent you control\b/g, 'su un permanente che controlli'],
  [/\bcarta enchanted creature\b/g, 'creatura incantata'], [/\bcarta Elemental\b/g, 'carta Elementale'],
  [/\bTu chooses a card\./g, 'Scegli una carta.'], [/\bIA chooses a card\./g, "L'IA sceglie una carta."], [/\bTu chooses a colou?r\./g, 'Scegli un colore.'], [/\bIA chooses a colou?r\./g, "L'IA sceglie un colore."],
  [/\bTu reveals a card from their hand\./g, 'Riveli una carta dalla tua mano.'], [/\bIA reveals a card from their hand\./g, "L'IA rivela una carta dalla sua mano."],
  [/\bL'[aA]nello tenta Tu\./g, "L'Anello ti tenta."], [/\bL'[aA]nello tenta (?:IA|L'IA)\./g, "L'Anello tenta l'IA."], [/(L'Anello ti tenta\.)\s*L'Anello ti tenta\./g, '$1'], [/\bScegli il tuo anello\b/gi, "Scegli il tuo Portatore dell'Anello"], [/\bThe Ring tempts you\./g, "L'Anello ti tenta."],
  [/\bSeparate all cards (Tu|IA) controls into two piles\./g, (m, w) => w === 'Tu' ? 'Separa in due pile tutte le carte che controlli.' : "Separa in due pile tutte le carte controllate dall'IA."],
  [/\bSeparate all creature cards (Tu|IA) controls into two piles\./g, (m, w) => w === 'Tu' ? 'Separa in due pile tutte le creature che controlli.' : "Separa in due pile tutte le creature controllate dall'IA."],
  [/\bSTAPpa all valid cards\./g, 'STAPpa tutte le carte valide.'],
  [/\b(Fa tornare|Fai tornare) target nonland permanent\b/g, '$1 un permanente non terra bersaglio'], 
  [/\bExile an? (\w+);(\w+) card from your graveyard\b/g, (m, a, b) => `Esilia una carta ${({Instant: 'istantaneo', Sorcery: 'stregoneria', Creature: 'creatura', Artifact: 'artefatto', Enchantment: 'incantesimo', Land: 'terra'})[a] || a} o ${({Instant: 'istantaneo', Sorcery: 'stregoneria', Creature: 'creatura', Artifact: 'artefatto', Enchantment: 'incantesimo', Land: 'terra'})[b] || b} dal tuo cimitero`],
  [/\battaccare come branco\b/g, 'attaccare in banda'], [/\babilità "branco"/g, 'abilità "banda"'], [/\bbranco\b/g, 'banda'],
  [/\b(?:Undercity|Sottocittà) - /g, 'Sottocittà - '], [/(^|\(Porta a: |, | - )Archive(?= —|,|\)|$)/gm, '$1Archivi'],
  [/You can't enter this dungeon unless you "venture into Undercity\."/g, 'Non puoi entrare in questo dungeon a meno che non ti "avventuri nella Sottocittà".'],
  [/\bDeals X damage to each creature without flying and each player\./g, 'Infligge X danni a ogni creatura senza volare e a ogni giocatore.'], [/\bDeals (\d+) damage to each creature without flying and each player\./g, 'Infligge $1 danni a ogni creatura senza volare e a ogni giocatore.'], [/\bDeals (X|\d+) damage to each creature with flying and each player\./g, 'Infligge $1 danni a ogni creatura con volare e a ogni giocatore.'],
  
  [/\bTu takes an extra turn after this one\./g, 'Effettui un turno extra dopo questo.'], [/\bIA takes an extra turn after this one\./g, "L'IA effettua un turno extra dopo questo."],
  [/\bCrei a token that's a copy of ([^.]+?)\./g, 'Crei una pedina che è una copia di $1.'], [/\bSacrifica (it|them) all'inizio/g, (m, x) => (x === 'it' ? 'Sacrificala' : 'Sacrificale') + " all'inizio"],
  [/\b(Tu|IA) gains control of ([^.]+?)\./g, (m, w, x) => w === 'Tu' ? `Prendi il controllo di ${x}.` : `L'IA prende il controllo di ${x}.`],
  [/\bWhenever a creature deals combat damage to you, its controller becomes the monarch\./g, 'Ogniqualvolta una creatura ti infligge danno da combattimento, il suo controllore diventa il monarca.'], [/\bAt the beginning of your end step, draw a card\./g, 'All\'inizio della tua sottofase finale, pesca una carta.'],
  [/\bWhenever you take the initiative and at the beginning of your upkeep, venture into Undercity\./g, "Ogniqualvolta prendi l'iniziativa e all'inizio del tuo mantenimento, avventurati nella Sottocittà."],
  // round 13 (v2.0)
  [/\bThe selected card is not (?:a|an) player\./g, 'La carta scelta non è un giocatore.'], [/\bThe selected card is not (?:a|an) damage target\./g, 'La carta scelta non può ricevere danni.'], [/\bThe selected card is not [^.\n]+\./g, 'La carta scelta non è un bersaglio valido.'],
  [/\bLa carta scelta is not (?:a|an) player\./g, 'La carta scelta non è un giocatore.'], [/\bLa carta scelta is not (?:a|an) damage target\./g, 'La carta scelta non può ricevere danni.'], [/\bLa carta scelta is not [^.\n]+\./g, 'La carta scelta non è un bersaglio valido.'],
  [/\bWhich dungeon do you want to venture into\?/g, 'In quale dungeon vuoi avventurarti?'],
  [/\b(Lost Mine of Phandelver|Tomb of Annihilation|Dungeon of the Mad Mage)\b/g, m => ({'Lost Mine of Phandelver': 'Miniera Perduta di Phandelver', 'Tomb of Annihilation': "Tomba dell'Annientamento", 'Dungeon of the Mad Mage': 'Dungeon del Mago Folle'})[m]],
  [/(^|\(Porta a: |, |\d\s?|: | - )(Cave Entrance|Goblin Lair|Mine Tunnels|Storeroom|Dark Pool|Fungi Cavern|Temple of Dumathoin|Trapped Entry|Veils of Fear|Oubliette|Sandfall Cell|Cradle of the Death God|Yawning Portal|Dungeon Level|Goblin Bazaar|Twisted Caverns|Lost Level|Runestone Caverns|Muiral's Graveyard|Deep Mines|Mad Wizard's Lair)(?= —|,|\)|$)/gm, (m, a, r) => a + ({'Cave Entrance': 'Ingresso della Caverna', 'Goblin Lair': 'Tana dei Goblin', 'Mine Tunnels': 'Gallerie della Miniera', Storeroom: 'Magazzino', 'Dark Pool': 'Pozza Oscura', 'Fungi Cavern': 'Caverna dei Funghi', 'Temple of Dumathoin': 'Tempio di Dumathoin', 'Trapped Entry': 'Ingresso Trappola', 'Veils of Fear': 'Veli della Paura', Oubliette: 'Segreta', 'Sandfall Cell': 'Cella della Sabbia', 'Cradle of the Death God': 'Culla del Dio della Morte', 'Yawning Portal': 'Portale Spalancato', 'Dungeon Level': 'Livello del Dungeon', 'Goblin Bazaar': 'Bazar dei Goblin', 'Twisted Caverns': 'Caverne Contorte', 'Lost Level': 'Livello Perduto', 'Runestone Caverns': 'Caverne delle Rune', "Muiral's Graveyard": 'Cimitero di Muiral', 'Deep Mines': 'Miniere Profonde', "Mad Wizard's Lair": 'Covo del Mago Folle'})[r]],
  [/\s*\[Room: [^\]]*\]/g, ''], [/\s*\[(?:Giocatore|Player): [^\]]*\]/g, ''],
  [/\bEach opponent loses 1 life and you gain 1 life\./g, 'Ogni avversario perde 1 punto vita e tu guadagni 1 punto vita.'], [/\bTarget creature gets -4\/-0 until your next turn\./g, 'Una creatura bersaglio prende -4/-0 fino al tuo prossimo turno.'], [/\bPut a \+1\/\+1 counter on target creature\./g, 'Metti un segnalino +1/+1 su una creatura bersaglio.'],
  [/\bEach player loses (\d+) life\./g, (m, n) => `Ogni giocatore perde ${n} punt${n === '1' ? 'o' : 'i'} vita.`], [/\bEach player loses 2 life unless they discard a card\./g, 'Ogni giocatore perde 2 punti vita a meno che non scarti una carta.'], [/\bDiscard a card and sacrifice an artifact, a creature, and a land\./g, 'Scarta una carta e sacrifica un artefatto, una creatura e una terra.'], [/\bEach player loses 2 life unless they sacrifice an artifact, a creature, or a land\./g, 'Ogni giocatore perde 2 punti vita a meno che non sacrifichi un artefatto, una creatura o una terra.'], [/\bCreate a 4\/4 black God Horror creature token with deathtouch\./g, 'Crea una pedina creatura Dio Orrore 4/4 nera con tocco letale.'],
  [/\bTarget creature can't attack until your next turn\./g, 'Una creatura bersaglio non può attaccare fino al tuo prossimo turno.'], [/\bExile the top two cards of your library\. You may play them\./g, 'Esilia le prime due carte del tuo grimorio. Puoi giocarle.'], [/\bCreate two 1\/1 black Skeleton creature tokens\./g, 'Crea due pedine creatura Scheletro 1/1 nere.'], [/\bDraw three cards and reveal them\. You may cast one of them without paying its mana cost\./g, 'Pesca tre carte e rivelale. Puoi lanciarne una senza pagare il suo costo di mana.'],
  [/\bSacrifice after ([IVX]+)\./g, 'Sacrifica dopo $1.'],
  [/\bCrew (\d+) \(Tap any number of (?:other )?(?:untapped )?creatures you control with total power \1 or more: [^)]*\)/g, 'Manovrare $1 (TAPpa un qualsiasi numero di creature STAPpate che controlli con forza totale pari o superiore a $1: questo Veicolo diventa una creatura artefatto fino alla fine del turno.)'],
  [/\b(?:Exile|Esilia) them at the beginning of the next cleanup step\./g, "Esiliale all'inizio della prossima sottofase di cancellazione."],
  [/\bUnlock (?=[A-Z])/g, 'Sblocca '],
  [/\bPartner with ([^(\n]+?) \((?:When|Quando) this creature (?:enters|entra), target player may put ([^.\n]+?) into their hand from their library, then shuffle\.\)/g, 'Partner con $1 (Quando questa creatura entra, un giocatore bersaglio può prendere $2 dal proprio grimorio e aggiungerlo alla propria mano, poi rimescola.)'], [/\bPartner with\b/g, 'Partner con'],
  [/\b[Cc]reate a token that's a copy of target nontoken creature\b/g, 'crea una pedina che è una copia di una creatura non pedina bersaglio'], [/\b[Cc]reate a token that's a copy of target creature\b/g, 'crea una pedina che è una copia di una creatura bersaglio'],
  [/\bEquip ((?:\{[^}]+\})+) \(\1: Attach to target creature you control\. Equip only as a sorcery\.\)/g, 'Equipaggiare $1 ($1: Assegna a una creatura bersaglio che controlli. Equipaggiare solo come una stregoneria.)'],
  [/\bWhenever you cast a spell, this emblem\b/g, 'Ogniqualvolta lanci una magia, questo emblema'], [/\bthis emblem\b/g, 'questo emblema'],
  [/\btwo times\b/g, 'due volte'], [/\bthree times\b/g, 'tre volte'], [/\bScegli one o più/g, 'Scegli uno o più'], [/\bIf this spell was kicked, instead that player discards (two|three) cards\./g, (m, n) => `Se è stato pagato il potenziamento, invece quel giocatore scarta ${n === 'two' ? 'due' : 'tre'} carte.`],
  [/\b[Tt]arget player discards (two|three) cards\./g, (m, n) => `Un giocatore bersaglio scarta ${n === 'two' ? 'due' : 'tre'} carte.`], [/\binvece that player discards (two|three) cards\./g, (m, n) => `invece quel giocatore scarta ${n === 'two' ? 'due' : 'tre'} carte.`],
  [/ to deal the damage to\b/g, ' a cui infliggere il danno'],
  [/\bSTAPpa it\./g, 'STAPpa quella creatura.'], [/(^|\. )It prende\b/g, '$1Quella creatura prende'],
  [/\bChoose a creature card in this player's graveyard\b/g, 'Scegli una carta creatura nel cimitero di questo giocatore'],
  [/^Menace$/gm, 'Minacciare'],
  [/(^|\(Porta a: |, |\d\s?| - )(Secret Entrance|Forge|Lost Well|Trap!|Arena|Stash|Archives|Archive|Catacombs|Throne of the Dead Three)(?= —|,|\)|$)/gm, (m, a, r) => a + ({Archive: 'Archivi', 'Secret Entrance': 'Entrata Segreta', Forge: 'Forgia', 'Lost Well': 'Pozzo Perduto', 'Trap!': 'Trappola!', Arena: 'Arena', Stash: 'Nascondiglio', Archives: 'Archivi', Catacombs: 'Catacombe', 'Throne of the Dead Three': 'Trono dei Tre Morti'})[r]],
  [/\bSearch your library for a basic land card, reveal it, put it into your hand, then shuffle\./g, 'Cerca nel tuo grimorio una carta terra base, rivelala, aggiungila alla tua mano, poi rimescola.'], [/\bPut two \+1\/\+1 counters on target creature\./g, 'Metti due segnalini +1/+1 su una creatura bersaglio.'], [/\bTarget player loses 5 life\./g, 'Un giocatore bersaglio perde 5 punti vita.'], [/\bGoad target creature\./g, 'Provoca una creatura bersaglio.'], [/\bCreate a Treasure token\./g, 'Crea una pedina Tesoro.'], [/\bCreate a 4\/1 black Skeleton creature token with menace\./g, 'Crea una pedina creatura Scheletro 4/1 nera con minacciare.'], [/^Scry (\d+)\./gm, 'Profetizza $1.'], [/ — Scry (\d+)\./g, ' — Profetizza $1.'], [/ — Draw a card\./g, ' — Pesca una carta.'],
  // round 12 b
  [/\bWhich room do you want to venture into\?/g, 'In quale stanza vuoi avventurarti?'], [/\(Leads to: ([^)]*)\)/g, (m, x) => '(Porta a: ' + x.split(/, /).map(r => ({Archive: 'Archivi', 'Secret Entrance': 'Entrata Segreta', Forge: 'Forgia', 'Lost Well': 'Pozzo Perduto', 'Trap!': 'Trappola!', Stash: 'Nascondiglio', Archives: 'Archivi', Catacombs: 'Catacombe', 'Throne of the Dead Three': 'Trono dei Tre Morti'})[r] || r).join(', ') + ')'], [/\bUndercityDungeon\b/g, 'Sottocittà'],
  [/\b(?:[^\n]{2,60} - )?Cannot target this card \(must have different controllers\)/g, 'Non puoi scegliere questa carta: i bersagli devono avere controllori diversi'], [/\bCannot target this card \(mana value limit exceeded\)/g, 'Non puoi scegliere questa carta: supereresti il valore di mana massimo'], [/\bCannot target this card \(power limit exceeded\)/g, 'Non puoi scegliere questa carta: supereresti la forza massima'], [/\bCannot target this card \(must have same controller\)/g, 'Non puoi scegliere questa carta: i bersagli devono avere lo stesso controllore'], [/\bCannot target this card \(must have different names\)/g, 'Non puoi scegliere questa carta: i bersagli devono avere nomi diversi'], [/\bCannot target this card \(must have different mana values\)/g, 'Non puoi scegliere questa carta: servono valori di mana diversi'], [/\bCannot target this card[^\n]*/g, 'Non puoi scegliere questa carta come bersaglio'], [/\bCannot target this player[^\n]*/g, 'Non puoi scegliere questo giocatore come bersaglio'], [/\bThe selected card\b/g, 'La carta scelta'],
  [/\bTap an untapped ([A-Z]\w+) you control\b/g, (m, t) => 'TAPpa un ' + ((typeof CTYPE !== 'undefined' && CTYPE[t]) || t) + ' STAPpato che controlli'], [/\bSacrifice a land\b/g, 'Sacrifica una terra'], [/\beach nonland permanent\b/g, 'ogni permanente non terra'], [/\binvece that creature prende\b/g, 'invece quella creatura prende'], [/^Exile ([^.\n]+)\.$/gm, 'Esilia $1.'], [/ Exile ([^.\n]+)\.$/gm, ' Esilia $1.'], [/\bQuante volte paghi il multikicker\b/g, 'Quante volte paghi il multipotenziamento'],
  [/\bDeals (\d+) damage to each creature\./g, 'Infligge $1 danni a ogni creatura.'],
  [/\bon each valid permanent\b/g, 'su ogni creatura che controlli'], [/\bsu each valid permanent\b/g, 'su ogni creatura che controlli'], [/\s*Tu puts a \+1\/\+1 counter on\.\s*/g, ' '],
  [/\buna pedina Pedina /g, 'una pedina '], [/\bpedine Pedina /g, 'pedine '], [/\bcrea a Pedina /g, 'crea una Pedina '], [/\bcrea a ([A-Z])/g, 'crea una $1'],
  [/\bsegnalini arrowhead\b/g, 'segnalini punta di freccia'], [/\bsegnalini brick\b/g, 'segnalini mattone'], [/\b1 segnalini\b/g, '1 segnalino'],
  [/\bwith "\{2\}, Sacrifica this artifact: Pesca una carta\."/g, 'con "{2}, Sacrifica questo artefatto: Pesca una carta."'], [/\bthis artifact\b/g, 'questo artefatto'],
  [/\bTu draws cards equal to that card's mana value\./g, 'Peschi carte pari al valore di mana di quella carta.'], [/\bExile those tokens when ([^\n]+?) leaves the battlefield\./g, 'Esilia quelle pedine quando $1 lascia il campo di battaglia.'],
  [/\bAt the beginning of your upkeep, if this card is suspended, remove a time counter from it\./g, 'All\'inizio del tuo mantenimento, se questa carta è sospesa, rimuovi un segnalino tempo da essa.'], [/\bWhen the last time counter is removed from this card, if it's exiled, you may play it without paying its mana cost if able\. If you don't, it remains exiled\. If you cast a creature spell this way, it gains haste until you lose control of the spell or the permanent it becomes\./g, "Quando l'ultimo segnalino tempo viene rimosso da questa carta, se è esiliata, puoi giocarla senza pagarne il costo di mana. Se lanci così una creatura, ha rapidità."], [/^(.+?) is suspended with (\d+) time counters? in /gm, '$1 è sospesa con $2 segnalini tempo in '],
  [/\bSelect up to X basic land cards\b/g, 'Scegli fino a X carte terra base'], [/\bWaterbend\b/g, "Dominio dell'acqua"], [/\bIA mills a card\./g, "L'IA macina una carta."], [/\bTu mills a card\./g, 'Macini una carta.'], [/\b(IA|Tu) mills (\w+) cards\./g, (m, w, n) => (w === 'Tu' ? 'Macini ' : "L'IA macina ") + n + ' carte.'],
  [/\b(Crei|L'IA crea) a token that's a copy of ([^.\n]+?)\./g, '$1 una pedina copia di $2.'], [/\b([^\n.]+?) phases out\./g, '$1 scompare.'], [/\btipo di land\b/g, 'tipo di terra'],
  [/\bIt gains haste until end of turn\./g, 'Acquisisce rapidità fino alla fine del turno.'], [/\bTu plays without paying their mana cost\./g, 'Le giochi senza pagarne il costo di mana.'], [/\s*\(without paying its mana cost\)/g, ' (senza pagarne il costo di mana)'], [/\s*\(AdditionalCostPayTimes[^)]*\)/g, ''], [/\bhow many times to pay the additional cost per\b/g, 'quante volte pagare il costo aggiuntivo per'], [/\bProliferate\. \(Choose any number of permanents[^)]*\)/g, 'Prolifera.'], [/\bProliferate\./g, 'Prolifera.'], [/ - Transform\.$/gm, ' - Trasforma.'], [/^Scegli uno (?=[A-Z])/gm, ''], [/ - Scegli uno (?=[A-Z])/g, ' - '],
  [/^carta coperta - /gm, 'Carta coperta - '], [/\bTap ([^.\n]+)\. Peschi una carta\./g, 'TAPpa $1. Peschi una carta.'],
  [/\bTu returns a land card you own from their graveyard to their hand\./g, 'Riprendi in mano una carta terra dal tuo cimitero.'], [/\bAt the beginning of your next upkeep, put any of those cards you didn't play into your graveyard\./g, 'All\'inizio del tuo prossimo mantenimento, metti nel cimitero le carte che non hai giocato.'],
  [/\bReturn exiled permanent to the battlefield\./g, 'Rimetti il permanente esiliato sul campo di battaglia.'], [/\bReturn the exiled (?:card|permanent)s? to the battlefield under (?:its|their) owners?'? control\./g, 'Rimetti le carte esiliate sul campo di battaglia sotto il controllo dei proprietari.'],
  // round 12
  [/\bHow many times do you want to pay (\S+) for ([^?\n]+)\?/g, 'Quante volte vuoi pagare $1 per $2?'],
  [/ to deal (\d+) damage to(?= |$)/g, ''],
  [/\b(?:te|Tu) e l'IA each lose (\d+) life\./gi, (m, n) => `Tu e l'IA perdete ${n} ${n === '1' ? 'punto' : 'punti'} vita.`], [/\bTu and L'IA sacrifica land\b/g, "Tu e l'IA sacrificate una terra"], [/\bTu and L'IA sacrifica\b/g, "Tu e l'IA sacrificate"], [/\bTu and L'IA\b/g, "Tu e l'IA"], [/\bsacrifica land\b/g, 'sacrifica una terra'],
  [/\bThey discard all (?:cards with that name|named cards)\./g, 'Scarta tutte le carte con quel nome.'],
  [/\bChoose a card to put into hand\. If it's a land, you may put it onto the battlefield tapped instead\./g, 'Scegli una carta da aggiungere alla mano. Se è una terra, puoi invece metterla sul campo di battaglia TAPpata.'], [/\bdal tuo grimorio a campo di battaglia\b/g, 'dal tuo grimorio sul campo di battaglia'],
  [/\bShuffle ([^\n]+?) into their owners?'? librar(?:y|ies)\b/g, 'Rimescola $1 nel grimorio del proprietario'],
  // round 11
  [/\bCumulative upkeep for ([^\n]+)/g, 'Mantenimento cumulativo di $1'],
  [/\s*\[Carta: [^\]]*\]/g, ''], [/^([^\n]{2,60}?) - \1 - /gm, '$1 - '], [/^([^\n-]{2,60}?) - \1$/gm, '$1'], [/^([^\n]{2,60}?) -[ \t]*$/gm, '$1'],
  [/(^|- |\n)\* /g, '$1'],
  [/\bTransform ([^.\n]+)\./g, 'Trasforma $1.'], [/\bScegli carte a mano di tu's\b/g, 'Scegli le carte dalla tua mano'], [/\bScegli carte a mano tuo\b/g, 'Scegli le carte dalla tua mano'],
  [/\bIf this spell was bargained, instead it ([^.\n]+?) and you scry 1\./g, 'Se questa magia è stata patteggiata, invece $1 e profetizzi 1.'], [/\binfligge (\d+) danni a that permanent\b/g, 'infligge $1 danni a quel permanente'], [/\bdeals (\d+) damage to that permanent\b/g, 'infligge $1 danni a quel permanente'],
  [/\bSacrifice (two|three|four|five) (land|creature|artifact|Mountain|Forest|Island|Swamp|Plain)s\b/g, (m, n, t) => 'Sacrifica ' + ({two: 'due', three: 'tre', four: 'quattro', five: 'cinque'})[n] + ' ' + ({land: 'terre', creature: 'creature', artifact: 'artefatti', Mountain: 'Montagne', Forest: 'Foreste', Island: 'Isole', Swamp: 'Paludi', Plain: 'Pianure'})[t]],
  [/\bDiscard (two|three) cards\b/g, (m, n) => 'Scarta ' + (n === 'two' ? 'due' : 'tre') + ' carte'], [/\bDiscard a card\b/g, 'Scarta una carta'],
  [/(→ [^\n]*?) and /g, '$1 e '], [/\b(Rimetti|Fa tornare|Esilia|Distruggi|Scegli) ([^.\n]+?) and /g, '$1 $2 e '], [/\bda (\w+) and (\w+)/g, 'da $1 e $2'], [/\) and /g, ') e '], [/\bha scelto: ([^\n]+?) and /g, 'ha scelto: $1 e '],
  [/ dal cimitero from the graveyard\b/g, ' dal cimitero'], [/ from the graveyard\b/g, ' dal cimitero'],
  [/\bhow many creatures to tap\b/g, 'quante creature TAPpare'], [/\s*\(Tapped=(\d+)\)/g, ' (creature TAPpate: $1)'],
  [/\bWhenever ([^,\n]+?) attacks or dies, <take no action>/g, 'Ogniqualvolta $1 attacca o muore, scegli uno o più modi.'], [/<take no action>/g, 'nessuna azione'], [/\bWhenever ([^,\n]+?) attacks or dies, (?=[A-ZÈ])/g, ''],
  [/\bSelect an? \w+ to enlist \((\d+) left\)/g, (m, n) => 'Scegli una creatura da arruolare (' + (n === '1' ? 'ne manca 1' : 'ne mancano ' + n) + ')'], [/\bWhen you do, add its power to this creature's until end of turn\./g, 'Quando lo fai, aggiungi la sua forza a quella di questa creatura fino alla fine del turno.'], [/^([^\n:]{2,60}): \1: /gm, '$1: '],
  [/\bSaddling: /g, 'Sellatura: '], [/\b([^\n.]+?) becomes an artifact creature until end of turn\./g, '$1 diventa una creatura artefatto fino alla fine del turno.'],
  [/\bcarta unblocked attacker\b/g, 'creatura attaccante non bloccata'], [/\bunblocked attacker\b/g, 'creatura attaccante non bloccata'],
  [/\bChoose a creature you control to attach (?:an|the) Equipment to\b/g, 'Scegli una creatura che controlli a cui assegnare un Equipaggiamento'],
  [/\bRenown (\d+)(?: \([^)]*\))?/g, (m, n) => `Fama ${n} (quando infligge danno da combattimento a un giocatore, se non è famosa, metti ${n === '1' ? 'un segnalino' : n + ' segnalini'} +1/+1 su di essa e diventa famosa.)`],
  [/\bWhenever this creature attacks, it infligge X d[^\n]*?\bwhere X is the number of cards in their hand\./g, "Ogniqualvolta questa creatura attacca, infligge X danni al giocatore in difesa, dove X è il numero di carte nella sua mano."],
  [/\bYou may have ([^\n]+?) enter as a copy of /g, 'Puoi far entrare $1 come copia di '], [/\byou control, except it enters with an additional \+1\/\+1 counter on it if it's a creature, it enters with an additional loyalty counter on it if it's a planeswalker, and it isn't legendary\./g, "che controlli, tranne che entra con un segnalino +1/+1 aggiuntivo se è una creatura, con un segnalino fedeltà aggiuntivo se è un planeswalker, e non è leggendario."],
  [/\b([A-Z]\w+(?: [A-Z]\w+)?) Token\b/g, (m, x) => { const w = x.split(' '); return w.length === 2 && !CTYPE[w[0]] ? w[0] + ' ' + tokName(w[1] + ' Token') : tokName(m); }],
  [/\bsacrifica a creature or enchantment\b/g, 'sacrifica una creatura o un incantesimo'], [/\buna carta creatura or enchantment\b/g, 'una creatura o un incantesimo'],
  [/\bTap or untap ([^.\n]+)\./g, 'TAPpa o STAPpa $1.'], [/\bTAPpa or untap\b/g, 'TAPpa o STAPpa'], [/\bInvestigate two times\./g, 'Indaga due volte.'], [/\bInvestigate\./g, 'Indaga.'],
  [/\bChoose a creature you control\b/g, 'Scegli una creatura che controlli'],
  [/\bThe next time a source of your choice would deal damage to you this turn, prevent that damage\./g, 'La prossima volta che una fonte a tua scelta sta per infliggerti danno in questo turno, previeni quel danno.'],
  [/\bScegli (one|two|three|four|five) colori/g, (m, n) => 'Scegli ' + ({one: 'un', two: 'due', three: 'tre', four: 'quattro', five: 'cinque'})[n] + ' colori'], [/\s*\(cliccare, quindi CTRL\/CMD \+ clic\)/g, ''],
  [/\bTu chooses a creature type\./g, 'Scegli un tipo di creatura.'], [/\bIA chooses a creature type\./g, "L'IA sceglie un tipo di creatura."],
  [/\bIf ([^\n]+?) was kicked, it infligge (\d+) danni a another target creature\./g, "Se è stato pagato il potenziamento, infligge $2 danni a un'altra creatura bersaglio."], [/\bIf ([^\n]+?) was kicked, ([^\n]+?) instead\./g, 'Se è stato pagato il potenziamento, invece $2.'],
  [/^Transformed cards in /gm, 'Carte trasformate in '],
  [/\bSelect how much damage to deal (?:to )?/g, 'Quanti danni infliggere a '], [/\bSelect how many counters to distribute to /g, 'Quanti segnalini mettere su '], [/\ba all'IA\b/g, "all'IA"],
  [/\bpuoi esilia /g, 'puoi esiliare '], [/\b1 danni\b/g, '1 danno'],
  [/\bsul campo di battaglia tapped\b/g, 'sul campo di battaglia TAPpato'], [/\bsul campo di battaglia under your control\b/g, 'sul campo di battaglia sotto il tuo controllo'], [/ under your control\b/g, ' sotto il tuo controllo'], [/\b(\w[^\n.]*?) gains haste\./g, '$1 acquisisce rapidità.'],

  [/\bExile one of those creatures and put two \+1\/\+1 counters on the other\./g, "Esilia una di quelle creature e metti due segnalini +1/+1 sull'altra."], [/\bChoose one to exile\b/g, 'Scegline una da esiliare'],
  [/\bDestroy target Wall\./g, 'Distruggi un Muro bersaglio.'], [/\bSelect target Wall\b/g, 'Scegli un Muro bersaglio'], [/\bSelect target spell with a single target\b/g, 'Scegli una magia bersaglio con un solo bersaglio'], [/\bSelect target instant or sorcery spell you control\b/g, 'Scegli una magia istantaneo o stregoneria bersaglio che controlli'],
  [/\bYou lose (\d+) life\./g, (m, n) => `Perdi ${n} ${n === '1' ? 'punto vita' : 'punti vita'}.`], [/\bYou gain (\d+) life\./g, (m, n) => `Guadagni ${n} ${n === '1' ? 'punto vita' : 'punti vita'}.`],
  [/\bSeleziona una carta (another |other )?(white |blue |black |red |green |colorless )?([A-Za-z][\w-]*(?:, [a-z]+)*(?: or [a-z]+)?)( that shares a color with ([^]+?))?( that saddled it this turn)? da (sacrificare|scarificare|TAPpare|tapapre|tappare)/gi, (m, an, col, ty, sh, shn, sad, act) => { if (col) col = col.toLowerCase(); if (T0[ty.toLowerCase()]) ty = ty.toLowerCase(); act = /^tap/i.test(act) ? 'TAPpare' : act; const T = T0; void {creature: ['creatura', 'f'], artifact: ['artefatto', 'm'], land: ['terra', 'f'], enchantment: ['incantesimo', 'm'], permanent: ['permanente', 'm'], token: ['pedina', 'f'], 'artifact, enchantment or token': ['artefatto, un incantesimo o una pedina', 'm'], 'artifact or creature': ['artefatto o una creatura', 'm']}; const C = {white: ['bianco', 'bianca'], blue: ['blu', 'blu'], black: ['nero', 'nera'], red: ['rosso', 'rossa'], green: ['verde', 'verde'], colorless: ['incolore', 'incolore']}; T.creatura = ['creatura', 'f']; T.terra = ['terra', 'f']; T.artefatto = ['artefatto', 'm']; const sub = !T[ty]; const t = T[ty] || [(typeof CTYPE !== 'undefined' && CTYPE[ty]) || ty, 'm']; const f = t[1] === 'f'; const art = sub ? (an ? 'un\'altra carta ' : 'una carta ') : an ? (f ? "un'altra " : 'un altro ') : (f ? 'una ' : 'un '); const c = col ? ' ' + C[col.trim()][f ? 1 : 0] : ''; return `Seleziona ${art}${t[0]}${c}${sh ? ' che condivide un colore con ' + shn : ''}${sad ? " che l'ha sellata in questo turno" : ''} da ${act === 'TAPpare' ? 'TAPpare' : 'sacrificare'}`; }],
  [/\bSeleziona una carta una creatura\b/g, 'Seleziona una creatura'],
  [/\bBargain – Sacrifice an artifact, enchantment or token\b/g, 'Patteggiare – Sacrifica un artefatto, un incantesimo o una pedina'], [/\bBargain\b/g, 'Patteggiare'],
  [/\bPromise Gift – Gift (?:something|an? [\w ]+)/g, 'Dono – prometti un dono'],
  [/\bPay for Conspire\? Tap two untapped creature that shares a color with (.+?)s? you control\b/g, 'Pagare Cospirare? TAPpa due creature STAPpate che controlli che condividono un colore con $1'],
  [/\bCopy (.+?) if its conspire cost was paid\b/g, 'Copia $1 se il suo costo di cospirare è stato pagato'],
  [/\bAs an additional cost to cast this spell, sacrifice an artifact, enchantment or token\.?/g, 'Come costo addizionale per lanciare questa magia, sacrifica un artefatto, un incantesimo o una pedina.'],
  [/\bAs an additional cost to cast this spell, return a Creature\.tapped you control to its owner's hand\.?/g, 'Come costo addizionale per lanciare questa magia, fai tornare in mano una creatura TAPpata che controlli.'],
  [/\bAs an additional cost to cast this spell, /g, 'Come costo addizionale per lanciare questa magia, '],
  [/\bFai ritornare 1 carta\/e Creature\.tapped in mano\b/g, 'Fai tornare in mano una creatura TAPpata'],
  [/\b(Intrecciare|Entwine) – Sacrifice (two|three|four) lands\b/g, (m, k, n) => `Intrecciare – Sacrifica ${({two: 'due', three: 'tre', four: 'quattro'})[n]} terre`],
  [/^amount of life to pay$/i, 'Quanti punti vita vuoi pagare?'],
  [/^Choose power of creature to tap$/, 'Scegli la forza della creatura da TAPpare'], [/^Tap creature\?$/, 'TAPpare la creatura?'],
  [/^Mutate - /, 'Mutare - '], [/\bCrewing:/g, 'Equipaggio:'],
  [/\bSaddle (\d+) \(Tap any number of other creatures you control with total power \1 or more: This Mount becomes saddled until end of turn\. Saddle only as a sorcery\.\)/g, 'Sellare $1 (TAPpa un qualsiasi numero di altre creature che controlli con forza totale pari o superiore a $1: questa Cavalcatura diventa sellata fino alla fine del turno. Sellare solo come una stregoneria.)'],
  [/\b(Unmanifest|Uncloak) ((?:\{[^}]+\})+)\s*\(Turn this face up any time for its manacost cost\.\)/g, 'Gira a faccia in su pagando $2'], [/^carta coperta - /, 'Carta coperta - '],
  [/\bCerchi (campo di battaglia|esilio) di tu's\?/g, 'Vuoi scegliere una carta dal tuo $1?'], [/\bCerchi (campo di battaglia|esilio) tuo\?/g, 'Vuoi scegliere una carta dal tuo $1?'], [/\bda (campo di battaglia|esilio) tuo\b/g, 'dal tuo $1'],
  [/\bTu chooses a source\./g, 'Scegli una fonte.'], [/\bIA chooses a source\./g, "L'IA sceglie una fonte."],
  [/\bTu names a card\./g, 'Nomini una carta.'], [/\bIA names a card\./g, "L'IA nomina una carta."],
  [/\bTu looks at dell'IA hand\./g, "Guardi la mano dell'IA."], [/\bTu looks at (?:the )?IA'?s? hand\./g, "Guardi la mano dell'IA."],
  [/^Choose (Quant[aeio])/, '$1'],
  [/\bcarta nonland\b/g, 'carta non terra'],
  [/\bAs (.+?) enters, choose a creature type\.?/g, 'Mentre $1 entra, scegli un tipo di creatura.'], [/\bAs (.+?) enters, choose a colou?r\.?/g, 'Mentre $1 entra, scegli un colore.'], [/\bAs (.+?) enters, choose a card type\.?/g, 'Mentre $1 entra, scegli un tipo di carta.'],
  [/ - Copy ([^.\n]+)\.?$/gm, ' - Copia $1.'], [/^Tap ([^.\n]+)\.$/gm, 'TAPpa $1.'], [/ - Tap ([^.\n]+)\.$/gm, ' - TAPpa $1.'],
  [/\. Destroy ([^.]+)\./g, '. Distruggi $1.'],
  [/\bWhen they do, exile the top card of their library\./g, 'Quando lo fa, esilia la prima carta del suo grimorio.'],
  [/\bPay (\d+) life:/g, 'Paga $1 punti vita:'], [/\bTap an untapped ([A-Z]\w+) you control:/g, 'TAPpa un $1 STAPpato che controlli:'],
  [/^Choose keyword to grant$/, 'Scegli la parola chiave da conferire'], [/^Choose$/, 'Scegli'], [/^Do not discard a card\.?$/, 'Non scartare'],
  [/\b(Tu|IA) assigns:\s*/g, (m, w) => (w === 'Tu' ? 'Assegni: ' : "L'IA assegna: ")], [/\bassigns:/g, 'assegna:'],
  [/^Enlist Attackers\?$/, 'Arruolare con gli attaccanti?'], [/\bPay for Offspring\?\s*/g, 'Pagare Prole? '], [/\bPay for Casualty\?\s*Sacrifice an? /g, 'Pagare Danno collaterale? Sacrifica '], [/\bPay for Casualty\?/g, 'Pagare Danno collaterale?'],
  [/\bReturn an? Creature\.tapped you control to its owner's hand\b/g, 'fai tornare in mano una creatura TAPpata che controlli'],
  [/\bChoose amount for (Squad|Replicate):?\s*((?:\{\w+\})*)/gi, (m, k, c) => `Quante volte paghi ${/squad/i.test(k) ? 'Squadra' : 'Replicare'}${c ? ' ' + c : ''}?`],
  [/\bChoose X for Casualty\b/g, 'Scegli X per Danno collaterale'],
  [/\bwith mana value (\d+) or less\b/g, 'con valore di mana pari o inferiore a $1'], [/\bwith mana value (\d+) or greater\b/g, 'con valore di mana pari o superiore a $1'],
  [/\bcosto di mana convertito\b/g, 'valore di mana'],
  [/\bpuoi fai tornare\b/g, 'puoi far tornare'],
  [/\ba un giocatore bersaglio o planeswalker\b/g, 'a un giocatore o planeswalker bersaglio'], [/\ba una creatura bersaglio o planeswalker\b/g, 'a una creatura o planeswalker bersaglio'],
  [/\bAs ([^.]+?) enters, choose a player\.?/g, 'Mentre $1 entra, scegli un giocatore.'],
  [/\b([^.\n]+?) enters with (\w+) (defense|loyalty|\+1\/\+1|lore) counters on it\.?/g, (m, x, n, k) => `${x} entra con ${(typeof NUM_IT !== 'undefined' && NUM_IT[n]) || n} segnalini ${({defense: 'difesa', loyalty: 'fedeltà', lore: 'sapere'})[k] || k}.`],
  [/^Radiation: (?:Radiation: )?/g, 'Radiazioni: '],
  [/\bAt the beginning of your precombat main phase, if you have any rad counters, mill that many cards\. For each nonland card milled this way, you lose 1 life and a rad counter\./g, "All'inizio della tua prima fase principale, se hai segnalini radiazione, macini altrettante carte. Per ogni carta non terra macinata in questo modo, perdi 1 punto vita e un segnalino radiazione."],
  [/\bcon cui attaccare Tu o\b/g, 'con cui attaccarti o'],
  [/\b(?:Exile|Esilia) target nonland permanent if its mana value is less than or equal to the number of colors of mana spent to cast this spell\./g, 'Esilia un permanente non terra bersaglio con valore di mana pari o inferiore al numero di colori di mana spesi per lanciare questa magia.'],
  [/\bIf this spell was kicked, instead destroy target creature (?:or|o) planeswalker\./g, 'Se questa magia è stata potenziata, distruggi invece una creatura o un planeswalker bersaglio.'],
  [/\bCloaked\s+(Scudo|Ward)\b/g, '$1'],
  [/\b(?:Exile|Esilia) a creature you control:/g, 'Esilia una creatura che controlli:'], [/\b(Sacrifice|Sacrifica) an? (creature|artifact|land|Goblin|permanent):/g, (m, v, w) => 'Sacrifica ' + ({creature: 'una creatura', artifact: 'un artefatto', land: 'una terra', Goblin: 'un Goblin', permanent: 'un permanente'})[w] + ':'],
  [/\b(?:Untap|STAPpa) this artifact\b/g, 'STAPpa questo artefatto'], [/\bAggiungi \{(\w)\} for each (\w+) you control\b/g, 'Aggiungi {$1} per ogni $2 che controlli'], [/\bAdd \{(\w)\} for each (\w+) you control\b/g, 'Aggiungi {$1} per ogni $2 che controlli'],
  [/\b(Tu|IA) reveals the top card of their library\b/g, (m, w) => w === 'Tu' ? 'Riveli la prima carta del tuo grimorio' : "L'IA rivela la prima carta del suo grimorio"],
  [/\b(Tu|IA) shuffles their library\b/g, (m, w) => w === 'Tu' ? 'Rimescoli il tuo grimorio' : "L'IA rimescola il suo grimorio"],
  [/\bcreatura Ape\b/g, 'creatura Scimmia'], [/\bpedina creatura Elephant\b/g, 'pedina creatura Elefante'], [/\bcarta Clue\b/g, 'pedina Indizio'],
  [/\(puoi return (two|an?) (Isol[ae]s?|Islands?) you control to (?:their|its) owner's hand invece di pagare il costo di mana\)/gi, (m, n) => `(puoi far tornare in mano ${n === 'two' ? "due Isole" : "un'Isola"} che controlli invece di pagare il costo di mana)`],
  [/\b[Rr]eturn (two|an?) (?:Isol[ae]s?|Islands?) you control to (?:their|its) owner's hand\b/g, (m, n) => `fai tornare in mano ${n === 'two' ? 'due Isole' : "un'Isola"} che controlli`],
  [/\bNeutralizza target spell\b/g, 'Neutralizza una magia bersaglio'], [/\bCounter target spell\b/g, 'Neutralizza una magia bersaglio'], [/\bCounter target noncreature spell\b/g, 'Neutralizza una magia non creatura bersaglio'],
  [/\bExile Orso Grizzly, then return it to the battlefield under its owner's control\b/g, 'Esilia Orso Grizzly, poi rimettilo sul campo di battaglia sotto il controllo del suo proprietario'],
  [/\bEsilia ([^.,]+?), then return it to the battlefield under its owner's control\b/g, 'Esilia $1, poi rimettila sul campo di battaglia sotto il controllo del suo proprietario'],
  [/\b(?:Return|Fa tornare) ([^.]+?) from the graveyard to the battlefield\b/g, 'Rimetti $1 dal cimitero sul campo di battaglia'],
  [/\band create a Treasure token\b/g, 'e crei una pedina Tesoro'], [/\bCrei a colorless Treasure Token token\b/g, 'Crei una pedina Tesoro incolore'], [/\bcrea two colorless Map Token tokens\b/g, 'crea due pedine Mappa incolori'],
  [/\bthen discard two cards\. Scarti due carte\b/g, 'poi scarti due carte'], [/, then discard (two|a) cards?\b/g, (m, n) => n === 'two' ? ', poi scarti due carte' : ', poi scarti una carta'],
  [/\bdivided as you choose among any number of target creatures(?: and\/or planeswalkers)?\b/g, 'divisi a tua scelta tra un numero qualsiasi di creature bersaglio'],
  [/\bdivided as you choose among one, two, or three targets\b/g, 'divisi a tua scelta tra uno, due o tre bersagli'],
  [/\bAt the beginning of your draw step, you may draw two additional cards\b/g, "All'inizio della tua sottofase di acquisizione, puoi pescare due carte addizionali"],
  [/\bDestroy all (creatures|artifacts|enchantments|nonland permanents|lands|planeswalkers)\b/g, (m, w) => 'Distruggi ' + ({creatures: 'tutte le creature', artifacts: 'tutti gli artefatti', enchantments: 'tutti gli incantesimi', 'nonland permanents': 'tutti i permanenti non terra', lands: 'tutte le terre', planeswalkers: 'tutti i planeswalker'})[w]],
  [/\b([Pp]edin[ae]) Pescare\b/g, '$1 Pesce'], [/\bPescare Gettone\b/g, 'Pedina Pesce'],
  [/\b(?:Cloaked )?Ward[—–-]?\s*\{(\d+)\} \(Whenever this permanent becomes the target of a spell or ability an opponent controls, counter it unless that player pays \{\d+\}\.\)/g, 'Scudo {$1} (neutralizza la magia o abilità avversaria che lo bersaglia, a meno che non paghi {$1})'],
  [/\bWard[—–-]\s*(?:Pay|Paga) (\d+) life\.?/g, 'Scudo: paga $1 punti vita.'], [/\bda grimorio and cimitero tuo\b/g, 'dal tuo grimorio o cimitero'], [/\bin (esilio|cimitero|grimorio) tuo\b/g, 'nel tuo $1'],
  [/^Scegli quale bloccante attaccare con (.+)$/gm, "Scegli chi attaccare con $1: tocca la barra dell'IA o un suo planeswalker/battaglia"],
  [/\bSpend this mana only to cast a creature spell of the chosen type, and that spell can't be countered\./g, 'Spendi questo mana solo per lanciare una magia creatura del tipo scelto; quella magia non può essere neutralizzata.'],
  [/\bSpend this mana only to cast creature spells\./g, 'Spendi questo mana solo per lanciare magie creatura.'],
  [/\bAdd X mana of any one color, where X is 1 plus the exiled creature's mana value\./g, 'Aggiungi X mana di un qualsiasi colore, dove X è 1 più il valore di mana della creatura esiliata.'],
  [/\bEsilia a creature you control:/g, 'Esilia una creatura che controlli:'],
  [/\bScegli il bersaglio: triggered ability you control\b/g, "Scegli il bersaglio: un'abilità innescata che controlli"],
  [/\bpuoi esilia\b/g, 'puoi esiliare'],
  [/\bExile (\w+) cards? from your graveyard\b/g, (m, n) => 'Esilia ' + (NUM_IT && NUM_IT[n] || n) + ' carte dal tuo cimitero'],
  [/\bSelect a card to put onto the battlefield\b/g, 'Scegli la carta da mettere sul campo di battaglia'], [/\bSelect a card to put into your hand\b/g, 'Scegli la carta da mettere in mano'],
  [/\bRepeat something\. Somebody should really write a better StackDescription!\s*/g, ''], [/\bsegnalini wish\b/g, 'segnalini desiderio'], [/\bcarta Clue\b/g, 'pedina Indizio'],
  [/\b(?:Cycling|Ciclo) (\{[^}]+\}(?:\{[^}]+\})*) \(\1, (?:Discard this card|scarta questa carta): (?:Draw a card|Pesca una carta)\.\)/g, 'Ciclo $1 (scarta questa carta: pesca una carta)'],
  TUTOR,
  [/(o un giocatore) to (?:prevent|redirect|deal)[^.\n]*/g, '$1'], [/\b(Tu|IA) controls (Tu|IA|te|l'IA) during their next turn\b/g, (m, a, b) => a === 'Tu' ? "Controlli l'IA durante il suo prossimo turno" : "L'IA ti controlla durante il tuo prossimo turno"],
  [/\bcarta creature da scarificare\b/g, 'creatura da sacrificare'], [/\bscarificare\b/g, 'sacrificare'],
  [/\b(?:Select|Choose) targets? spell or ability with a single target\b/g, 'Scegli il bersaglio: una magia o abilità con un solo bersaglio'],
  [/\b(?:Select|Choose) targets? spell or ability\b/g, 'Scegli il bersaglio: una magia o abilità'],
  [/\b(?:Select|Choose) targets? creature with power (\d+) or greater\b/g, 'Scegli il bersaglio: una creatura con forza $1 o superiore'],
  [/^Face-down card leaves the (?:IA's |Tu's |dell'IA |tuo )?Battlefield:\s*(.+)$/, 'Carta coperta lascia il campo di battaglia → $1'],
  [/^Pick 1 on the top of library$/, 'Scegli le carte da rimettere in cima al grimorio'],
  [/\(o: Perdi (\d+) punti vita\.?\s*\)/g, '(altrimenti perdi $1 punti vita)'],
  [/\bChange the target of target (.+?)\./g, 'Cambia il bersaglio di $1.'],
  [/\(You may (.+?) rather than pay this spell's mana cost\.\)/g, '(puoi $1 invece di pagare il costo di mana)'],
  [/\bspell or ability with a single target\b/g, 'una magia o abilità con un solo bersaglio'],
  [/\bspell or ability\b/g, 'una magia o abilità'],
  [/\bcreature with power (\d+) or greater\b/g, 'una creatura con forza $1 o superiore'],
  [/Commander Ninjutsu ((?:\{[^}]+\})+) \([^)]*\)/g, 'Ninjutsu del comandante $1 (fai tornare in mano un tuo attaccante non bloccato: metti questa carta sul campo dalla mano o dalla zona di comando, TAPpata e attaccante)'],
  [/^Entwine – /, 'Intrecciare – '], [/^Offering – Sacrifice an? (.+)$/, 'Offerta – sacrifica un $1'],
  [/\bScegli carte a grimorio di tu's\b/g, 'Scegli le carte dal tuo grimorio'], [/\bScegli carte a grimorio tuo\b/g, 'Scegli le carte dal tuo grimorio'],
  [/\bvote for (\w+) or (\w+)\b/g, 'votate: $1 o $2'],
  [/\bPay for Casualty\? Sacrifice a creature with power (\d+) or greater/g, 'Pagare Vittima? Sacrifica una creatura con forza $1 o superiore'],
  [/\bwith power (\d+) or greater\b/g, 'con forza $1 o superiore'],
  [/\beach nonland permanent you don't control\b/g, 'ogni permanente non terra che non controlli'],
  [/\(Emerge\)\s*/g, '(Emergere) '], [/\(Offering\)\s*/g, '(Offerta) '],
  [/ - Companion - Put (.+?) in ?to your hand/g, ' - Compagno: metti $1 nella tua mano'],
  [/\bIl valore dell'effetto di (.+?) per (?:IA|Tu) è (?:IA|Tu) sceglie la Pila (\d+):/g, "Per $1 l'IA ha scelto la pila $2:"],
];
const R5_POST = [
  [/\s*\(If you're in a dungeon, advance to the next room\. If not, enter Undercity\. You can take the initiative even if you already have it\.\)/g, " (se sei in un dungeon avanza alla stanza successiva, altrimenti entra nella Sottocittà; puoi prendere l'iniziativa anche se l'hai già)"],
  [/\bAt end of combat, the controller of the creature that blocked ([^.\n]+) sacrifices that creature\./g, (m, x) => /Ring-bearer|Portatore dell'Anello/i.test(x) || !/\S/.test(x) ? "Alla fine del combattimento, il controllore della creatura che ha bloccato il tuo Portatore dell'Anello la sacrifica." : `Alla fine del combattimento, il controllore della creatura che ha bloccato ${x} la sacrifica.`],
  [/^Untap ([^?\n]+)\? \1 is controlling: (.+)$/gm, 'Vuoi STAPpare $1? (tiene sotto controllo: $2)'], [/^Untap ([^?\n]+)\?$/gm, 'Vuoi STAPpare $1?'], [/^Lascia tappato$/gm, 'Lascia TAPpato'], [/^Stappa$/gm, 'STAPpa'],
  [/\bAt the beginning of your upkeep, if this card is suspended, remove a time counter from it\.?/g, "All'inizio del tuo mantenimento, se questa carta è sospesa, rimuovi un segnalino tempo da essa."],
  [/\bWhen the last time counter is removed from this card, if it's exiled, you may (?:play|cast) it without paying its mana cost if able\. If you (?:can't|don't), it remains exiled\.(?: If you cast a creature spell this way, it gains haste until you lose control of the spell or the permanent it becomes\.)?/g, "Quando viene rimosso l'ultimo segnalino tempo, se questa carta è esiliata, puoi lanciarla senza pagarne il costo di mana; se non lo fai resta esiliata (una creatura lanciata così ha rapidità)."],
  [/^Do you want to (.+?)\?$/gm, (m, x0) => { const x = x0.replace(/ with haste\b/, ' con rapidità'); const INF = {crea: 'creare', pesca: 'pescare', cerca: 'cercare', metti: 'mettere', esilia: 'esiliare', sacrifica: 'sacrificare', paga: 'pagare', lancia: 'lanciare', scarta: 'scartare', rivela: 'rivelare', guadagna: 'guadagnare', distruggi: 'distruggere', TAPpa: 'TAPpare', STAPpa: 'STAPpare'}; const w = x.split(' '); if (INF[w[0]]) w[0] = INF[w[0]]; const y = w.join(' '); return /^[a-zà-ù]+(are|ere|ire)\b/i.test(y) && !enIsh(y) ? 'Vuoi ' + y + '?' : m; }], [/\(Original\)/g, ''],
  [/Scegli il bersaglio: fino a (un|\d+) (bersaglio|bersagli): /g, 'Scegli fino a $1 $2: '], [/\bbersaglio you don't control\b/g, 'bersaglio che non controlli'], [/ you don't control\b/g, ' che non controlli'],
  [/(?:^|\S[^.\n]{0,60} - )Clash with an opponent\.(?=\s*(?:\(X=\d+\))?\s*$)/gm, m => m.replace(/Clash with an opponent\./, 'Scontrati con un avversario.')],
  [/\bSeleziona (fino a )?(\d+) (?:other|another) creature\/i per sacrifica\.?/g, (m, u, n) => 'Scegli ' + (u || '') + (n === '1' ? "un'altra creatura" : n + ' altre creature') + ' da sacrificare.'],
  [/^Scegli le carte da Stappare\s*(.*)$/gm, (m, x) => 'Scegli le terre da STAPpare' + (x ? ' (' + x + ')' : '')], [/Pay ((?:\{E\})+)\?/g, 'Pagare $1?'],
  [/\bTu discovers (\d+)\./g, 'Scopri $1.'], [/\bIA discovers (\d+)\./g, "L'IA scopre $1."], [/\b([A-ZÀ-Ý][^.\n]{1,50}?) explores\./g, '$1 esplora.'],
  [/\bCarte scelte (cimitero|esilio|grimorio|mano|campo di battaglia) (tuo|dell'IA)\b/g, (m, z, w) => 'Carte scelte' + (w === 'tuo' ? '' : " dall'IA")],
  [/\b(da|in) (cimitero|esilio|grimorio|campo di battaglia) (tuo|dell'IA)\b/g, (m, p, z, w) => { const art = {cimitero: 'l', esilio: "l'", grimorio: 'l', 'campo di battaglia': 'l'}[z]; const pre = p === 'da' ? (art === "l'" ? "dall'" : 'dal ') : (art === "l'" ? "nell'" : 'nel '); return pre + (w === 'tuo' && z !== 'esilio' ? 'tuo ' : '') + z + (w === 'tuo' ? '' : " dell'IA"); }],
  [/\bogni creatura without flying\b/g, 'ogni creatura senza volare'], [/\bReturn ([^.\n]+?) to its owner's hand\./g, (m, b) => { const r = retIt(b); return r ? 'Fai tornare ' + r + ' in mano al suo proprietario.' : m; }],
  [/\btarget nonland permanent\b/g, 'un permanente non terra bersaglio'],
  [/\bcreature without flying\b/g, 'creatura senza volare'],
  [/\bCreate (una|un|due|tre|quattro|cinque) pedin/g, 'Crea $1 pedin'], [/[ \t]+-[ \t]*$/gm, ''], [/^[ \t]*-[ \t]*$/gm, ''],
  [/([a-zà-ù]) (Profetizzi \d|Peschi una carta\.)/g, '$1. $2'],
  [/\b1 punti vita\b/g, '1 punto vita'], [/(^|[^\d])1 danni\b/g, '$11 danno'],
  [/\bTarget creature prende\b/g, 'Una creatura bersaglio prende'], [/([a-zà-ù)])\.([A-Z])/g, '$1. $2'], [/\b(Sacrifica|Esilia) a creature you control\b/g, '$1 una creatura che controlli'],
  [/\bSeleziona (fino a )?(\d+) (\w+)\/i per sacrifica\.?/g, (m, u, n, t) => { const w = /^creature?$/i.test(t) ? ['creatura', 'creature'] : /^(artifact|artefatt)/i.test(t) ? ['artefatto', 'artefatti'] : /^(land|terr)/i.test(t) ? ['terra', 'terre'] : /^(treasure|tesor)/i.test(t) ? ['Tesoro', 'Tesori'] : ['permanente', 'permanenti']; return `Scegli ${u ? 'fino a ' : ''}${n === '1' ? (u ? '1 ' : 'un') + (u ? w[0] : (w[0] === 'terra' || w[0] === 'creatura' ? 'a ' : ' ') + w[0]) : n + ' ' + w[1]} da sacrificare.`; }],
  [/\bSeleziona altre (\d+) land da scartare/g, (m, n) => `Scegli ${n === '1' ? 'una terra' : n + ' terre'} da scartare`],
  [/\bdal tuo mano\b/g, 'dalla tua mano'], [/\btipo di basic land\b/g, 'tipo di terra base'],
  [/\b(crea|crei|creates?|Crei|Crea|Create) (a|an|one|two|three|four|five|six|\d+) (?:(\d+\/\d+) )?((?:colorless|white|blue|black|red|green)(?:(?:,| and) (?:white|blue|black|red|green))* )?([A-Z]\w+(?: [A-Z]\w+)?) (?:creature |artifact )?(?:Token )?tokens?\b/g, (m, v, n, pt, col, ty) => { const N = {a: 1, an: 1, one: 1, two: 2, three: 3, four: 4, five: 5, six: 6}[n] || +n; const NW = ['', 'una', 'due', 'tre', 'quattro', 'cinque', 'sei'][N] || N; const TY = {Map: 'Mappa', Treasure: 'Tesoro', Food: 'Cibo', Clue: 'Indizio', Blood: 'Sangue', Snake: 'Serpente', Soldier: 'Soldato', Goblin: 'Goblin', Zombie: 'Zombie', Spirit: 'Spirito', Saproling: 'Saprolingio', Elf: 'Elfo', Warrior: 'Guerriero', Human: 'Umano', Thopter: 'Tottero', Construct: 'Costrutto', Insect: 'Insetto', Bird: 'Uccello', Cat: 'Felino', Wolf: 'Lupo', Beast: 'Bestia', Servo: 'Servitore', Germ: 'Germe', Powerstone: 'Pietra del Potere', Incubator: 'Incubatrice', Junk: 'Rottame'}; const t = TY[ty] || (typeof CTYPE !== 'undefined' && CTYPE[ty]) || ty; const vb = /^(crei|Crei)$/.test(v) ? (v === 'Crei' ? 'Crei' : 'crei') : /^C/.test(v) ? 'Crea' : 'crea'; return `${vb} ${NW} pedin${N === 1 ? 'a' : 'e'} ${t}${pt ? ' ' + pt : ''}`; }],
  [/\buna carta artifact or creature\b/g, 'un artefatto o una creatura'], [/\bAs an additional cost to cast this spell, sacrifice an artifact or creature\./g, 'Come costo addizionale per lanciare questa magia, sacrifica un artefatto o una creatura.'],
  [/\b(?:Tu|IA|You) puts? from their all onto the battlefield\./g, 'Poi quelle carte tornano sul campo di battaglia.'],
  [/\bpuoi esilia\b/g, 'puoi esiliare'], [/\(Scavare\)/g, '(Esumare)'], [/\buna card\b/g, 'una carta'],
  [/\b([^.\n]{2,60}?) exchanges controller with ([^.\n]+?)(?:\.|$)/gm, '$1 e $2 si scambiano il controllo.'],
  [/\bReveal an? ([A-Z]\w+) card from your (?:hand|mano)\b/g, (m, t) => 'Rivela una carta ' + (CTYPE[t] || t) + ' dalla tua mano'],
  [/\b(?:deals|infligge) that much damage to that creature\./g, 'infligge altrettanti danni a quella creatura.'],
  [/\bTarget creature you control esplora\./g, 'Una creatura bersaglio che controlli esplora.'], [/\bActivate only as a sorcery\./g, 'Attiva solo come una stregoneria.'],
  [/\(Reveal the top card of your library\. Put that card into your hand if it's a land\. Otherwise,[^)]*\)/g, '(Rivela la prima carta del tuo grimorio. Se è una terra, mettila in mano. Altrimenti metti un segnalino +1/+1 su questa creatura, poi rimetti la carta in cima o mettila nel tuo cimitero.)'],
  [/\bAt the beginning of your upkeep, if this permanent came (?:under your control|sotto il tuo controllo) since the beginning of your last upkeep, sacrifice it unless you pay its echo cost\./g, "All'inizio del tuo mantenimento, se questo permanente è entrato sotto il tuo controllo dall'inizio del tuo ultimo mantenimento, sacrificalo a meno che tu non paghi il suo costo di eco."],
  [/ e Tu(?=[.,;])/g, ' e te'], [/(^|- )(Embalm|Eternalize) - /gm, (m, p0, k) => p0 + (k === 'Embalm' ? 'Imbalsamare' : 'Eternare') + ' - '],
  [/\bManifest dread\.(?:\s*\((?:Look|Guarda)[^)]*\))?/g, "Manifesta angoscia. (Guarda le prime due carte del tuo grimorio, poi mettine una sul campo di battaglia a faccia in giù come una creatura 2/2 e l'altra nel tuo cimitero. Puoi girarla a faccia in su in qualsiasi momento pagando il suo costo di mana, se è una carta creatura.)"],
  [/\b(?:Tu|IA) puts zero \+1\/\+1 counters on ([^.\n]+)\./g, 'Metti su $1 tanti segnalini +1/+1 quanta è la forza della carta esiliata.'],
  [/\binvestigate\./g, 'indaga.'], [/\bManifested\b/g, 'Manifestata'],
  [/\bCrei (X|\d+|a|an|one|two|three) (?:(\d+\/\d+) )?(?:(colorless|white|blue|black|red|green) )?Pedina (\w+)(?: creature| artifact)? tokens?\./g, (m, n, pt, col, k) => { const N = {a: 'una', an: 'una', one: 'una', two: 'due', three: 'tre'}[n] || n, one = N === 'una'; const C1 = {colorless: 'incolore', white: 'bianca', blue: 'blu', black: 'nera', red: 'rossa', green: 'verde'}, C2 = {colorless: 'incolori', white: 'bianche', blue: 'blu', black: 'nere', red: 'rosse', green: 'verdi'}; return 'Crei ' + N + (one ? ' pedina ' : ' pedine ') + k + (pt ? ' ' + pt : '') + (col ? ' ' + (one ? C1 : C2)[col] : '') + '.'; }],
  [/^(.+?) is suspended with (\d+) time counters? in /gm, (m, n, k) => nmIt(n) + ' è sospesa con ' + k + ' segnalini tempo in '],
  [/^(.+?) è sospesa con /gm, (m, n) => nmIt(n) + ' è sospesa con '],
  [/\bPut\s+onto the battlefield (?:under your control|sotto il tuo controllo)\./g, 'Poi quelle carte tornano sul campo di battaglia sotto il tuo controllo.'], [/\bReturn exiled creatures to the battlefield\./g, (m, o, t) => /Rimetti sul campo di battaglia|rimetti quell/i.test(t) ? '' : 'Rimetti le creature esiliate sul campo di battaglia.'], [/\bReturn the exiled card to the battlefield\./g, 'Rimetti la carta esiliata sul campo di battaglia.'],
  [/\bSelect (.+?) to remove (\d+|%d)( \S+)? counter\(s\) from\b/g, (m, w, n, t) => `Tocca la carta col bordo dorato per rimuovere ${n === '1' ? 'un segnalino' : n + ' segnalini'}${t ? ' ' + t.trim() : ''} (ogni tocco ne rimuove uno)`],
  [/\b(Seleziona (?:ancora|altre) \d+ carta) ([A-Z]\w+) da rivelare/g, (m, a, t) => a + ' ' + (CTYPE[t] || t) + ' da rivelare'],
  [/\bsacrifica (a|an|one) (creature|artifact|land|enchantment|permanent)\b/g, (m, a, t) => 'sacrifica ' + ({creature: 'una creatura', artifact: 'un artefatto', land: 'una terra', enchantment: 'un incantesimo', permanent: 'un permanente'})[t]],
  [/\bSelect a card in a graveyard\b/g, 'Scegli una carta in un cimitero'], [/\bWould you like to put the land onto the battlefield tapped\?/g, 'Vuoi mettere la terra sul campo di battaglia TAPpata?'],
  [/\bper tu\b/g, 'per te'], [/\b(Choo?sen creature|Target creature|[A-ZÀ-Ý][^.\n]{1,58}?) must block ([^.\n]+?)(?: this turn)? if able\./g, (m, a, b) => /^(All|Each|Every)\b/.test(a) || /\bit$/.test(b) ? m : (/^Choo?sen creature$/.test(a) ? 'La creatura scelta' : a === 'Target creature' ? 'La creatura bersaglio' : a) + ' deve bloccare ' + b + ' in questo turno, se può farlo.'],
  [/\bMove (\d+) (P1P1|M1M1|CHARGE|LORE|OIL|TIME|LOYALTY|STUN|SHIELD) counters? from ([^.\n]+?) to ([^.\n]+?)\./g, (m, n, k, a, b) => `Sposta ${n === '1' ? 'un segnalino' : n + ' segnalini'} ${({P1P1: '+1/+1', M1M1: '-1/-1', CHARGE: 'carica', LORE: 'sapere', OIL: 'olio', TIME: 'tempo', LOYALTY: 'fedeltà', STUN: 'stordimento', SHIELD: 'scudo'})[k]} da ${a} a ${b}.`],
  [/(STAPpa [^.\n]+\.)\s*STAPpa (?:all valid cards|tutte le carte valide)\./g, '$1'],
  [/\bSuspend (\d+|X)—([^ (\n]+) \(If you could begin to cast this card[^)]*\)/g, 'Sospendere $1—$2 (esilia questa carta dalla mano con $1 segnalini tempo; all\'inizio del tuo mantenimento rimuovine uno; quando rimuovi l\'ultimo, lanciala senza pagarne il costo di mana)'],
  [/\bScegli un tipo di card\b/g, 'Scegli un tipo di carta'],
  [/\bTu looks at tuo hand\./g, 'Guardi la tua mano.'],
  [/\(puoi (fai|paga|sacrifica|esilia|scarta|rivela|TAPpa|metti) /g, (m, v) => '(puoi ' + ({fai: 'far', paga: 'pagare', sacrifica: 'sacrificare', esilia: 'esiliare', scarta: 'scartare', rivela: 'rivelare', TAPpa: 'TAPpare', metti: 'mettere'})[v] + ' '],
  [/^Scegli an? (Artifact|Creature|Enchantment|Planeswalker|Land)\b/gm, (m, t) => 'Scegli ' + ({Artifact: 'un artefatto', Creature: 'una creatura', Enchantment: 'un incantesimo', Planeswalker: 'un planeswalker', Land: 'una terra'})[t]],
  [/\bChoose a creature card to return to the battlefield\b/g, 'Scegli una carta creatura da rimettere sul campo di battaglia'],
  [/\bAt the beginning of your next upkeep, you may cast ([^.\n]+?) without paying its mana cost\./g, "All'inizio del tuo prossimo mantenimento, puoi lanciare $1 senza pagarne il costo di mana."],
  [/\bWhen you cast this spell, ([^\n]*)/g, (m, r) => enIsh(r) ? m : 'Quando lanci questa magia, ' + r], [/\bGift a card(?: to (an opponent|Tu|IA|all'IA|L'IA)\b)?/g, (m, w) => 'Fai un dono (una carta)' + (!w ? '' : w === 'Tu' ? ' a te' : w === 'an opponent' ? ' a un avversario' : " all'IA")], [/\bBehold an? (\w+)/g, (m, t) => 'Ammira ' + (CTYPE[t] ? 'un ' + CTYPE[t] : t)],
  [/\b(te e l'IA|l'IA e te|Tu e l'IA) discard their hands\./g, 'Ogni giocatore scarta la propria mano.'], [/\b(te e l'IA|l'IA e te|Tu e l'IA) each draw (\w+) cards\./g, (m, w, n) => 'Ogni giocatore pesca ' + (NUM_IT && NUM_IT[n] || n) + ' carte.'],
  [/\bfor up to (two|three|\d+) cards, reveals them, puts them into their owner's hand, then shuffles\./g, (m, n) => 'fino a ' + (NUM_IT && NUM_IT[n] || n) + ' carte, le rivela, le aggiunge alla mano, poi rimescola.'],
  [/\b(?:Quando [^,\n]+ entra), you gain (\d+) life\./g, (m, n) => m.replace(/you gain \d+ life\./, 'guadagni ' + n + ' punti vita.')],
  [/\s*\[Fonte: [^\[\]]*(?:\[[^\]]*\][^\[\]]*)*\]/g, ''], [/\s*Effetto: EFFECTSOURCE attacks that player this combat if able\./g, '.'], [/\s*Effetto: EFFECTSOURCE[^.\n]*\./g, '.'], [/(?<!\.)\.\.(?!\.)/g, '.'],
  [/\bScegli il bersaglio: un numero qualsiasi di bersagli: /g, 'Scegli un numero qualsiasi di bersagli: '],
  [/(?<!L')\bIA ha ottenuto\b/g, "L'IA ha ottenuto"], [/(?<!L')\bIA sceglie (\d+)/g, "L'IA sceglie $1"],
  [/\bTAPpa each creature\b/g, 'TAPpa ogni creatura'],
  [/\b([^.\n-]+?) gains flashback until end of turn\./g, (m, x) => enIsh(x) ? m : `${x} guadagna flashback fino alla fine del turno.`],
  [/(^|- |\. )Tap ([^.\n]+)\./gm, (m, p, x) => enIsh(x) || /\b(target|each|all|up to)\b|^(it|them|enchanted|equipped|that)\b/.test(x) ? m : `${p}TAPpa ${x}.`],
  [/\bScegli carte a (mano|grimorio|cimitero|esilio) (?:dell'IA|di IA)/g, (m, z) => 'Scegli carte ' + ({mano: 'dalla mano', grimorio: 'dal grimorio', cimitero: 'dal cimitero', esilio: "dall'esilio"})[z] + " dell'IA"], [/\bScegli carte a (mano|grimorio|cimitero|esilio) di Tu\b/g, (m, z) => 'Scegli carte ' + ({mano: 'dalla tua mano', grimorio: 'dal tuo grimorio', cimitero: 'dal tuo cimitero', esilio: "dall'esilio"})[z]],
  [/\b(il nome di una carta) card other than a basic land\.?/g, '$1 diversa da una terra base'], [/\b(il nome di una carta) (non-?land |nonland )?card\.?$/gm, (m, a, nl) => a + (nl ? ' non terra' : '')],
  [/\b(Tu|IA) levels? up ([^.\n]+)\./g, (m, w, x) => w === 'Tu' ? `Fai salire di livello ${x}.` : `L'IA fa salire di livello ${x}.`],
  [/(^|- )Remove a counter from ([^.\n]+)\./gm, '$1Rimuovi un segnalino da $2.'],
  [/\b(?:Tu|IA) removes? a counter from or puts another of those counters on ([^.\n]+)\./g, 'Rimuovi un segnalino da $1 o mettine un altro dello stesso tipo.'],
  [/\bCosa fare con quel segnalino '([^']+)' a ([^\n?]+)/g, (m, k, x) => `Cosa fare con il segnalino ${CNTN[k.toLowerCase()] || k} su ${x}`],
  [/\bTu reveals any number of cards from their hand\./g, 'Riveli un numero qualsiasi di carte dalla tua mano.'], [/\bIA reveals any number of cards from their hand\./g, "L'IA rivela un numero qualsiasi di carte dalla sua mano."],
  [/, then discards (two|three|a) cards?\./g, (m, n) => `, poi scarti ${n === 'a' ? 'una carta' : (n === 'two' ? 'due' : 'tre') + ' carte'}.`],
  [/(crea (?:una|\w+) pedin[ae] [^.\n]*\.)\s*Crei X pedine[^.\n]*\./g, '$1'], [/(Esilia [^.\n]*\.)\s*Exile [^.\n]*\./g, '$1'],
  [/\bAt the beginning of the next end step, exile those tokens unless you have the city's blessing\./g, "All'inizio della prossima sottofase finale, esilia quelle pedine a meno che tu non abbia la benedizione della città."],
  [/\b(?:Exile|Esilia) ([^.\n]+?) at the end of combat\./g, (m, x) => enIsh(x) ? m : `Esilia ${x} alla fine del combattimento.`], [/(Esilia (?:il |la |lo |l'|i |gli |le )?([^.\n]+)\.)\s*(?:Esilia|Exile) \2\./g, '$1'],
  [/\bBersaglio principale:/g, 'Già scelto:'], [/\)(Quando|Ogni|Se|Alla|All'|Finché|Puoi)\b/g, ') $1'],
  [/^(.+?) - Pay X life, then look at the top X cards of your library\. Put one of those cards into your hand, and exile the rest\.?$/, '$1 - Paga X punti vita, poi guarda le prime X carte del tuo grimorio. Aggiungi una di quelle carte alla tua mano ed esilia le altre.'],
];
TXT.unshift(...R5_PRE); TXT.push(...R5_POST);

function dedupSent(t) {
  // drop a block of two or more sentences repeated right after itself (Forge often doubles the description)
  const ps = String(t).split(/((?<=[.!?)])\s+(?=[A-ZÀ-Ý"(•]))/); if (ps.length < 3) return t;
  const tx = [], sp = []; for (let i = 0; i < ps.length; i += 2) { tx.push(ps[i]); sp.push(i ? ps[i - 1] : ''); }
  const NW = {un: 1, una: 1, uno: 1, due: 2, tre: 3, quattro: 4, cinque: 5, one: 1, two: 2, three: 3};
  const key = x => x.replace(/^[^.]{1,60}? - /, '').replace(/\s+/g, ' ').trim().toLowerCase().replace(/\b(un|una|uno|due|tre|quattro|cinque)\b/g, w => NW[w]);
  let changed = false;
  for (let L = tx.length >> 1; L >= 2; L--) for (let i = 0; i + 2 * L <= tx.length; i++) { let eq = true; for (let k = 0; k < L && eq; k++) eq = key(tx[i + k]) === key(tx[i + L + k]); if (eq && new Set(tx.slice(i, i + L).map(key)).size > 1) { tx.splice(i + L, L); sp.splice(i + L, L); changed = true; i--; } }
  for (let i = 1; i < tx.length; i++) if (tx[i] !== tx[i - 1] && key(tx[i]) === key(tx[i - 1]) && key(tx[i]).length > 12) { tx.splice(i, 1); sp.splice(i, 1); changed = true; i--; }
  return changed ? tx.map((x, i) => sp[i] + x).join('') : t;
}
function cleanText(t) {
  t = String(t || ''); for (const [a, b] of TXT) t = t.replace(a, b);
  t = dedupSent(t).replace(/\bpedina Pedina /g, 'pedina ').replace(/Scegli il bersaglio: fino a (un|\d+) (bersaglio|bersagli): /g, 'Scegli fino a $1 $2: ').replace(/Scegli il bersaglio: (X|\d+) bersagli: /g, 'Scegli $1 bersagli: ').replace(/\bpedine Pedina /g, 'pedine ').replace(/\bGià scelto:\s*(?=[^,\n]{1,60} - )/g, '');
  return t.replace(/\{T\}/g, '⟳').replace(/\bAdd ((?:\{\w\})+)/g, 'Aggiungi $1').replace(/\s*\[[^\]]*\]\s*$/, '').replace(/\s*\(\d{2,}\)/g, '').replace(/ {2,}/g, ' ').trim();
}
const cmdrNames = mine => { const d = deckById(mine ? settings.mine : settings.ai); return d ? d.cards.filter(c => c.cmdr && !c.bad).map(c => (c.tn || c.n).split(',')[0]).join(' + ') : ''; };
function renderBar(el, p, mine) {
  el.classList.toggle('sel', !!p.sel);
  el.classList.toggle('hi', !!p.hi);
  const cmdr = mine ? gameMeta && gameMeta.myCmdr : gameMeta && gameMeta.aiCmdr;
  const mana = Object.entries(p.mana || {}).map(([k, v]) => `<button data-c="${k}" style="background:${MANA_CSS[k]}">${v}${k}</button>`).join('');
  const cd = Object.values(p.cmdDamage || {}).reduce((a, b) => Math.max(a, b), 0);
  const pz0 = el.querySelector('.pz'), sl = pz0 ? pz0.scrollLeft : 0;
  el.innerHTML = `<div class="pav ${cmdr && cmdr.art ? '' : mine ? 'art-r' : 'art-g'}" style="${cmdr && cmdr.art ? `background-image:url('${cmdr.art}')` : ''}"></div>
   <div class="pi"><div class="pn">${p.prio ? '<span class="prio"></span>' : ''}${esc(mine ? 'Tu' : 'IA')} · ${esc(cmdrNames(mine) || p.name)}</div>
   <div class="pz">${mana ? `<span class="mana">${mana}</span>` : ''}${(p.command || []).some(c => /^The Monarch/.test(c.name || '')) ? '<span class="z">👑 Monarca</span>' : ''}${(p.command || []).some(c => /^The Initiative/.test(c.name || '')) ? '<span class="z">🗺 Iniziativa</span>' : ''}${(p.command || []).some(c => /^City's Blessing/.test(c.name || '')) ? '<span class="z">🏙 Benedizione</span>' : ''}${mine ? '' : (p.hand || []).some(c => !c.hidden) ? `<button class="z btnz" data-z="hand">✋ ${p.handN}</button>` : `<span class="z">✋ ${p.handN}</span>`}<span class="z">📚 ${p.lib}</span>${(p.library || []).length ? `<button class="z btnz${zmark(p.library)}" data-z="library">👁 ${p.library.length}</button>` : ''}<button class="z btnz${zmark(p.graveyard)}" data-z="graveyard">🪦 ${p.graveyard.length}</button>${p.exile.length ? `<button class="z btnz${zmark(p.exile)}" data-z="exile">✦ ${p.exile.length}</button>` : ''}${Object.entries(p.counters || {}).map(([k, v]) => `<span class="z" title="${esc(CNT[k.toUpperCase()] || k.toLowerCase())}">${/poison/i.test(k) ? '☠ ' + v + '/10' : PCI[k.toUpperCase()] ? PCI[k.toUpperCase()] + v : v + ' ' + esc(CNT[k.toUpperCase()] || k.toLowerCase())}</span>`).join('')}</div></div>
   <div class="cmdz"></div><div class="life">${p.life}</div>`;
  // command zone (commander castable from there)
  const cz = el.querySelector('.cmdz');
  { const seen = {}; p.command.filter(c => !c.effect && !/'s (Adventure|Effect)$|\bEffect$/.test(c.name || '')).forEach(c => {
    // identical emblems become one card with a ×N badge
    const k = /^Emblem/i.test(c.name || '') && !c.sel && !c.act ? c.name + '|' + (c.text || '') : null;
    if (k && seen[k]) { seen[k].n++; seen[k].el.classList.add('xn'); seen[k].el.dataset.n = '×' + seen[k].n; return; }
    const DN = {'Lost Mine of Phandelver': 'Miniera Perduta di Phandelver', 'Tomb of Annihilation': "Tomba dell'Annientamento", 'Dungeon of the Mad Mage': 'Dungeon del Mago Folle', Undercity: 'Sottocittà'}; if (DN[c.tname || c.name]) c = Object.assign({}, c, {tname: DN[c.tname || c.name]});
    const e = cardEl(c, 30); cz.appendChild(e); if (k) seen[k] = {n: 1, el: e};
    if (!c.sel && !c.act) e.addEventListener('click', ev => { ev.stopPropagation(); ev.stopImmediatePropagation(); if (p.sel) act({a: 'player', id: p.id}); else openZoom(c); }, true); }); }
  if (sl && !(mana && /Paga|Pay/.test((G && G.prompt) || ''))) { const pz1 = el.querySelector('.pz'); if (pz1) pz1.scrollLeft = sl; }
  el.querySelectorAll('[data-z]').forEach(b => b.onclick = e => { e.stopPropagation(); if (p.sel && !(p[b.dataset.z] || []).some(c => c.sel)) { act({a: 'player', id: p.id}); return; } zoneSheet(p, b.dataset.z, mine); });
  el.querySelectorAll('.mana button').forEach(b => b.onclick = e => { e.stopPropagation(); if (p.sel && !/Paga|Pay/.test((G && G.prompt) || '')) { act({a: 'player', id: p.id}); return; } if (!mine) return; act({a: 'mana', color: MANA_BYTE[b.dataset.c]}); });
  el.onclick = () => { if (p.sel) act({a: 'player', id: p.id}); };
}
const zmark = cs => cs.some(c => c.sel) ? ' zsel' : cs.some(c => c.act) ? ' zact' : '';
function zoneSheet(p, z, mine) {
  const cards = p[z] || [];
  openZone = {pid: p.id, z, mine, hadSel: cards.some(c => c.sel)};
  const multi = cards.some(c => c.sel) && (G.selMax || 1) > 1;
  const hint = multi ? 'Tocca le carte col bordo dorato da scegliere (quelle scelte si illuminano), poi premi il pulsante giallo.' : cards.some(c => c.sel) ? 'Tocca una carta col bordo dorato per sceglierla.' : cards.some(c => c.act) ? 'Tocca una carta col bordo verde per giocarla.' : (mine || z === 'exile' ? 'Tocca una carta per provare a giocarla, tieni premuto per leggerla.' : 'Tieni premuto una carta per leggerla.');
  openSheet(`<div class="sh-head"><h2>${z === 'graveyard' ? 'Cimitero' : z === 'library' ? 'Cima del grimorio' : z === 'hand' ? 'Mano' : 'Esilio'} ${mine ? 'tuo' : "dell'IA"}</h2><p>${cards.length === 1 ? '1 carta' : cards.length + ' carte'} · ${hint}</p></div><div class="sh-body"><div class="ocards" id="zc"></div></div><div class="sh-foot"><button class="btn b-ghost" id="zclose">Chiudi</button>${multi ? `<button class="btn b-main" id="zok" ${G.buttons && G.buttons.e1 ? '' : 'disabled'}>${esc((G.buttons && G.buttons.l1) || 'OK')}</button>` : ''}</div>`, {tall: cards.length > 6});
  $('#zclose').onclick = () => { openZone = null; closeSheet(); };
  if ($('#zok')) $('#zok').onclick = () => { openZone = null; closeSheet(); act({a: 'ok'}); };
  const sorted = (z === 'library' ? cards.slice() : cards.slice().reverse()).sort((x, y) => (y.sel - x.sel) || (y.act - x.act));
  sorted.forEach(c => $('#zc').appendChild(cardEl(c, 92, {zone: !mine && (z === 'exile' || z === 'graveyard')})));
  $$('#zc .cd').forEach((e, i) => e.addEventListener('click', () => { const c = sorted[i]; if (c.sel && (G.selMax || 1) > 1) return; if (c.sel || c.act || (!pendingAsk && (mine || z === 'exile'))) { openZone = null; closeSheet(); } }));
}
function refreshZoneSheet() {
  if (!openZone || !$('#sheet').classList.contains('on') || !$('#zc')) { openZone = null; return; }
  const p = G.players.find(x => x.id === openZone.pid);
  if (p && openZone.hadSel && !(p[openZone.z] || []).some(c => c.sel)) { openZone = null; closeSheet(); return; }
  if (p) zoneSheet(p, openZone.z, openZone.mine);
}
function groupKey(c) {
  return [c.name, c.tapped, c.sick, c.token, c.pow, c.tou, c.phased, (attachMap[c.id] || []).join(','), c.facedown, c.att, c.blk, c.attTo, JSON.stringify(c.blocks || []), (c.att && c.sel) || (c.blk) ? c.id : '', c.dmg, JSON.stringify(c.counters), c.attachedTo, c.hi].join('|');
}
function fieldScale(el, built) {
  // available room: the field's own box (it is a flex child that shares the table with the other side)
  const H = el.clientHeight - 8, W = el.clientWidth - 16, gap = 8;
  if (H <= 0 || W <= 0) return 1;
  const fits = k => {
    let h = 0;
    for (const [groups, w0] of built) {
      const w = w0 * k, ch = w * 88 / 63;
      let lines = 1, x = 0, lineH = 0, tot = 0;
      for (const g of groups) {
        const c = g.cards[0], tapped = c.tapped;
        const cw = tapped ? ch : w, hh = tapped ? w : ch;
        if (x > 0 && x + gap + cw > W) { lines++; tot += lineH + gap; x = 0; lineH = 0; }
        x += (x > 0 ? gap : 0) + cw; lineH = Math.max(lineH, hh + 4);
      }
      tot += lineH; h += tot;
      if (lines > 2) return false;
    }
    return h + gap * (built.length - 1) <= H;
  };
  const max = innerWidth >= 600 ? 2.1 : 1.85;
  for (let k = max; k > 1.0; k -= 0.05) if (fits(k)) return k;
  return 1;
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
  // group first, then pick the biggest card size that lets every row fit the space of this side of the table
  const built = rows.filter(r => r[0].length).map(([list, w]) => {
    const groups = [];
    for (const c of list) {
      const k = groupKey(c);
      const g = (c.creature && !c.token) ? null : groups.find(x => x.k === k);
      if (g) g.cards.push(c); else groups.push({k, cards: [c]});
    }
    return [groups, w];
  });
  let k = fieldScale(el, built);
  // short of room: non-creature permanents and lands share one row, so the cards can be bigger
  if (k < 1.45 && built.length === 3) {
    const crI = mine ? 1 : 2, nc = built.filter((r, i) => i !== crI), merged = [[mine ? nc[0][0].concat(nc[1][0]) : nc[1][0].concat(nc[0][0]), 46]];
    const alt = mine ? [built[crI], ...merged] : [...merged, built[crI]];
    const k2 = fieldScale(el, alt);
    if (k2 > k + 0.1) { built.length = 0; built.push(...alt); k = k2; }
  }
  for (const [groups, w0] of built) {
    const w = Math.round(w0 * k);
    const row = document.createElement('div'); row.className = 'bfrow';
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
  pendingAsk = null; closeSheet(); if (modeSeq.k) modeSeq.t = Date.now();
  Bridge.action({a: 'answer', q: q.q, v});
  if (G) renderGame();
}
const CTYPE = {"Creature":"Creatura","Land":"Terra","Artifact":"Artefatto","Enchantment":"Incantesimo","Instant":"Istantaneo","Sorcery":"Stregoneria","Battle":"Battaglia","Desert":"Deserto","Cave":"Grotta","Mine":"Miniera","Tower":"Torre","Town":"Città","Lair":"Covo","Sphere":"Sfera","Planet":"Pianeta","Gate":"Cancello","Locus":"Locus","Bison":"Bisonte","Caribou":"Caribù","Hero":"Eroe","Orb":"Sfera","Alien":"Alieno","Android":"Androide","Army":"Esercito","Attendee":"Partecipante","Robot":"Robot","Detective":"Detective","Time Lord":"Signore del Tempo","Zombie":"Zombie","Griffin":"Grifone","Eye":"Occhio","Demon":"Demone","Treefolk":"Silvantropo","Horror":"Orrore","Lammasu":"Lammasu","Spirit":"Spirito","Specter":"Spettro","Drake":"Draghetto","Assembly-Worker":"Addetto-al-Montaggio","Wall":"Muro","Construct":"Costrutto","Spider":"Ragno","Dragon":"Drago","Ooze":"Melma","Gnome":"Gnomo","Insect":"Insetto","Angel":"Angelo","Illusion":"Illusione","Crocodile":"Coccodrillo","Cat":"Felino","Drone":"Drone","Turtle":"Tartaruga","Avatar":"Avatar","Ouphe":"Ouphe","Serpent":"Serpe","Thopter":"Tottero","Shapeshifter":"Polimorfo","Elemental":"Elementale","Leviathan":"Leviatano","Bird":"Uccello","Whale":"Balena","Lizard":"Lucertola","Dog":"Canide","Beast":"Bestia","Elephant":"Elefante","Dinosaur":"Dinosauro","Fungus":"Fungus","Phoenix":"Fenice","Horse":"Cavallo","Kirin":"Kirin","Monkey":"Scimmia","Sphinx":"Sfinge","Golem":"Golem","Human":"Umano","Myr":"Myr","Siren":"Sirena","Vampire":"Vampiro","Brushwagg":"Burlarbusto","Bear":"Orso","God":"Dio","Nymph":"Ninfa","Elf":"Elfo","Snake":"Serpente","Wolf":"Lupo","Minotaur":"Minotauro","Volver":"Volvero","Demigod":"Semidio","Fish":"Pesce","Crab":"Granchio","Ape":"Scimpanzé","Incarnation":"Incarnazione","Faerie":"Spiritello","Necron":"Necron","Scarecrow":"Spaventapasseri","Harpy":"Arpia","Hydra":"Idra","Toy":"Giocattolo","Giant":"Gigante","Pegasus":"Pegaso","Wizard":"Mago","Soldier":"Soldato","Slith":"Slith","Boar":"Cinghiale","Gorgon":"Gorgone","Archon":"Arconte","Kraken":"Kraken","Wurm":"Wurm","Armadillo":"Armadillo","Mouse":"Topo","Eldrazi":"Eldrazi","Nightmare":"Incubo","Robot":"Robot","Atog":"Atog","Cleric":"Chierico","Aurochs":"Uri","Artificer":"Artefice","Elk":"Alce","Dwarf":"Nano","Scorpion":"Scorpione","Beholder":"Beholder","Leech":"Sanguisuga","Gremlin":"Gremlin","Troll":"Troll","Juggernaut":"Juggernaut","Ox":"Bue","Bat":"Pipistrello","Sliver":"Tramutante","Gargoyle":"Gargoyle","Capybara":"Capibara","Goblin":"Goblin","Centaur":"Centauro","Ogre":"Ogre","Mutant":"Mutante","Hippogriff":"Ippogrifo","Pest":"Peste","Phyrexian":"Phyrexiano","Imp":"Imp","Weird":"Bizzarria","Hellion":"Infernale","Kavu":"Kavu","Wolverine":"Ghiottone","Cyclops":"Ciclope","Dryad":"Driade","Badger":"Tasso","Wraith":"Necrospettro","Homunculus":"Omuncolo","Satyr":"Satiro","Unicorn":"Unicorno","Devil":"Diavolo","Bringer":"Portatore","Sable":"Zibellino","Walrus":"Tricheco","Tyranid":"Tiranide","Orc":"Orco","Rat":"Ratto","Orgg":"Orgg","Octopus":"Piovra","Lhurgoyf":"Lhurgoyf","Goat":"Capra","Efreet":"Efreet","Slug":"Lumaca","Rhino":"Rinoceronte","Shade":"Ombra","Manticore":"Manticora","Skeleton":"Scheletro","Jellyfish":"Medusa","Fox":"Volpe","Chimera":"Chimera","Raccoon":"Procione","Cockatrice":"Coccatrice","Merfolk":"Tritone","Yeti":"Yeti","Vedalken":"Vedalken","Trilobite":"Trilobite","Nautilus":"Nautilo","Coyote":"Coyote","Basilisk":"Basilisco","Shark":"Squalo","Thrull":"Thrull","Hippo":"Ippopotamo","Dreadnought":"Sterminatore","Hag":"Strega","Knight":"Cavaliere","Djinn":"Genio","Mole":"Talpa","Nephilim":"Nephilim","Otter":"Lontra","Antelope":"Antilope","Fractal":"Frattale","Background":"Background","Salamander":"Salamandra","Kithkin":"Kithkin","Frog":"Rana","Sheep":"Pecora","Plant":"Pianta","Oyster":"Ostrica","Gnoll":"Gnoll","Shrine":"Santuario","Scout":"Esploratore","Hyena":"Iena","Jackal":"Segugio","Kobold":"Coboldo","Masticore":"Masticora","Metathran":"Nave","Warrior":"Guerriero","Egg":"Uovo","Mongoose":"Mangusta","Rabbit":"Coniglio","Squirrel":"Scoiattolo","Worm":"Verme","Camel":"Cammello","C'tan":"C'tan","Surrakar":"Surrakar","Saproling":"Saprolingio","Mercenary":"Mercenario","Squid":"Calamaro","Spellshaper":"Mutamagia","Spike":"Pungiglione","Monger":"Commerciante","Shaman":"Sciamano","Synth":"Sintetico","Sponge":"Spugna","Lamia":"Lamia","Varmint":"Pangoratto","Berserker":"Berserker","Rogue":"Farabutto","Druid":"Druido","Monk":"Monaco","Warlock":"Warlock","Assassin":"Assassino","Equipment":"Equipaggiamento","Survivor":"Sopravvissuto","Pirate":"Pirata","Pilot":"Pilota","Archer":"Arciere","Ally":"Alleato","Werewolf":"Mannaro","Detective":"Detective","Advisor":"Consigliere","Kor":"Kor","Samurai":"Samurai","Mount":"Cavalcatura","Aetherborn":"Eteride","Barbarian":"Barbaro","Peasant":"Popolano","Rebel":"Ribelle","Elder":"Antico","Noble":"Nobile","Ranger":"Ranger","Sloth":"Bradipo","Doctor":"Dottore","Halfling":"Halfling","Astartes":"Astartes","Nomad":"Nomade","Citizen":"Cittadino","Ninja":"Ninja","Processor":"Metabolizzatore","Minion":"Servitore","Weasel":"Donnola","Coward":"Vigliacco","Bard":"Bardo","Wombat":"Vombato","Dauthi":"Dauthi","Tiefling":"Tiefling","Homarid":"Homarid","Scientist":"Scienziato","Praetor":"Pretore","Glimmer":"Barlume","Moonfolk":"Lunantropo","Food":"Cibo","Pangolin":"Pangolino","Treasure":"Tesoro","Inquisitor":"Inquisitore","Gith":"Gith","Primarch":"Primarca","Azra":"Azra","Noggle":"Noggle","Clue":"Indizio","Carrier":"Latore","Clown":"Clown","Mite":"Acaro","Snail":"Chiocciola","Soltari":"Soltari","Rigger":"Assemblatore","Custodes":"Custodes","Possum":"Opossum","Skunk":"Puzzola","Beaver":"Castoro","Seal":"Foca","Hamster":"Criceto","Mystic":"Mistico","Porcupine":"Istrice","Plains":"Pianura","Island":"Isola","Swamp":"Palude","Mountain":"Montagna","Forest":"Foresta"};
function oldModes(txt) {
  // old Italian card texts: "Scegli due X; oppure Y; oppure Z" (Forge cannot split them, so its mode labels stay English)
  const m = String(txt || '').match(/Scegli (?:uno|due|tre|una o entrambe|uno o più|uno o entrambi|una delle opzioni seguenti|una delle seguenti opzioni)\s*(?:—|-|:)?\s*([\s\S]+)$/i);
  if (!m || !/;\s*oppure\s/i.test(m[1])) return null;
  return m[1].split(/;\s*oppure\s+/i).map(x => x.split(/\s*•|\n/)[0].trim().replace(/^./, c => c.toUpperCase()).replace(/([^.])$/, '$1.'));
}
function saLabel(o, noPara) {
  if (o.modeIdx !== undefined && o.card) { const om = oldModes(o.card.orac); if (om && om[o.modeIdx]) { const pre = String(o.label || '').match(/^\+ [^—]+ — /); return (pre ? pre[0] : '') + om[o.modeIdx]; } }
  let t = cleanText(o.label || '');
  if (o.card && !noPara && enIsh(t)) { const pi = paraIt(String(o.label || '').replace(/^[^-]{1,60} - /, ''), o.card); if (pi) t = pi; }
  const n = o.card ? (o.card.tname || o.card.name || '') : '';
  if (n && t.startsWith(n + ' - ')) t = t.slice(n.length + 3);
  return t || n;
}
function renderAsk(q) {
  if (q.card && q.card.tname && q.card.name && q.card.tname !== q.card.name) { const sw = t => t ? swName(t, q.card.name, q.card.tname) : t; q.title = sw(q.title); q.message = sw(q.message); }
  const title = cleanText(q.title || q.message || 'Scegli');
  if (q.kind === 'buttons') {
    const card = q.card ? '<div class="ocards" id="acard"></div>' : '';
    const msg = cleanText(q.message || '');
    const longT = !q.title || title.length > 70;
    const h2 = q.title && !longT ? title : q.choices.length === 1 ? (q.card ? (q.card.tname || q.card.name) : 'Avviso') : (q.choices.length === 2 && /^(Sì|Si|Yes)$/i.test(q.choices[0]) ? 'Conferma' : 'Scegli');
    const ptxt = q.title && !longT ? (q.message ? msg : '') : msg || title;
    const many = q.choices.length > 3;
    const btns = q.choices.map((c, i) => many ? `<button class="opt" data-i="${i}"><span style="flex:1">${esc(cleanText(c))}</span></button>` : `<button class="btn ${i === (q.def || 0) ? 'b-main' : 'b-ghost'}" data-i="${i}">${esc(cleanText(c))}</button>`).join('');
    openSheet(`<div class="sh-head"><h2>${esc(h2)}</h2>${ptxt ? `<p class="askp">${esc(ptxt)}</p>` : ''}</div><div class="sh-body">${card}${many ? `<div class="opts">${btns}</div>` : ''}</div>
      ${many ? '' : `<div class="sh-foot" style="flex-direction:column">${btns}</div>`}`, {locked: true});
    if (q.card) $('#acard').appendChild(cardEl(q.card, many ? 110 : 150));
    $$('#sheetBody [data-i]').forEach(b => b.onclick = () => answer(+b.dataset.i));
    return;
  }
  if (q.kind === 'input') {
    if (q.choices) {
      openSheet(`<div class="sh-head"><h2>${esc(title)}</h2><p>${esc(q.message || '')}</p></div><div class="sh-body"><div class="opts">${q.choices.map((c, i) => `<button class="opt" data-i="${i}">${esc(c)}</button>`).join('')}</div></div>`, {locked: true});
      $$('#sheetBody .opt').forEach(b => b.onclick = () => answer(q.choices[+b.dataset.i]));
    } else {
      openSheet(`<div class="sh-head"><h2>${esc(title)}</h2><p>${esc(q.message || '')}</p></div><div class="sh-body"><input class="field" id="ain" ${q.numeric ? 'type="number" inputmode="numeric" min="0" max="999" maxlength="4"' : ''} value="${esc(q.initial)}"></div>
       <div class="sh-foot"><button class="btn b-ghost" id="ano">Annulla</button><button class="btn b-main" id="aok">OK</button></div>`, {locked: true});
      const rg = String(q.message || q.title || '').match(/tra (-?\d+) e (-?\d+)|between (-?\d+) and (-?\d+)/i);
      const lo = rg ? +(rg[1] || rg[3]) : null, hi = rg ? +(rg[2] || rg[4]) : null;
      if (rg && q.numeric) { $('#ain').min = lo; $('#ain').max = hi; }
      $('#aok').onclick = () => { const v = $('#ain').value; if (rg && q.numeric && (v === '' || +v < lo || +v > hi)) { toast(`Scegli un numero da ${lo} a ${hi}`); return; } answer(v); }; $('#ano').onclick = () => answer(null);
    }
    return;
  }
  if (q.kind === 'distribute') {
    const vals = q.targets.map(t => t.value || 0);
    const draw = () => {
      const sum = vals.reduce((a, b) => a + b, 0);
      $('#dist').innerHTML = q.targets.map((t, i) => `<div class="step"><span class="nm">${esc(t.card ? (t.card.tname || t.card.name) : cleanText(t.label))}</span><button data-i="${i}" data-d="-1">−</button><b>${vals[i]}</b><button data-i="${i}" data-d="1">+</button></div>`).join('');
      $('#dleft').textContent = sum === q.amount ? 'Tutto assegnato' : `Mancano ${q.amount - sum}`;
      let bad = '';
      if (q.atLeastOne && vals.some(v => v < 1)) bad = 'Ogni bersaglio deve ricevere almeno 1';
      if (q.trample) { const pi = q.targets.findIndex(t => t.defender || !t.card); if (pi >= 0 && vals[pi] > 0) q.targets.forEach((t, i) => { if (t.lethal != null && vals[i] < t.lethal && !bad) bad = `Per assegnare danno ${(q.targets[pi] && q.targets[pi].card) ? 'a ' + (q.targets[pi].card.tname || q.targets[pi].card.name) : 'al giocatore'} assegna prima danno letale (${t.lethal}) a ${t.card.tname || t.card.name}`; }); }
      if (q.ordered) q.targets.forEach((t, i) => { if (t.lethal != null && vals[i] < t.lethal && vals.slice(i + 1).some(v => v > 0) && !bad) bad = `Prima assegna danno letale (${t.lethal}) a ${t.card ? (t.card.tname || t.card.name) : 'questo bloccante'}`; });
      if (bad) $('#dleft').textContent = bad;
      $('#dok').disabled = sum !== q.amount || !!bad;
      $$('#dist button').forEach(b => b.onclick = () => { const i = +b.dataset.i, d = +b.dataset.d; const s = vals.reduce((a, x) => a + x, 0); if (d > 0 && s >= q.amount) return; vals[i] = Math.max(0, vals[i] + d); draw(); });
    };
    const dtitle = /^Dividi \d+$/.test(title) && q.targets.every(t => /^(WHITE|BLUE|BLACK|RED|GREEN|COLORLESS)$/.test(t.label || '')) ? 'Scegli i colori del mana' : /^Danni di /.test(title) ? title + ': assegna i danni' : title;
    openSheet(`<div class="sh-head"><h2>${esc(dtitle)}</h2><p id="dleft"></p></div><div class="sh-body"><div class="opts" id="dist"></div></div><div class="sh-foot"><button class="btn b-main" id="dok">Conferma</button></div>`, {locked: true});
    $('#dok').onclick = () => answer(vals); draw();
    return;
  }
  // choose / order
  const isOrder = q.kind === 'order';
  const opts = q.options || [];
  // a search that reveals the same cards it offers: show them once, as options
  if (q.reveal && q.reveal.length && opts.some(o => o.card)) { const ids = new Set(opts.filter(o => o.card).map(o => o.card.id)); q.reveal = q.reveal.filter(c => !ids.has(c.id)); }
  const pileHeads = opts.map((o, i) => o.card && /^-- Pile \d/.test(o.card.name || '') ? i : -1).filter(i => i >= 0);
  if (!isOrder && pileHeads.length === 2) { renderPiles(q, title, opts, pileHeads); return; }
  const allCards = opts.length && opts.every(o => o.card && !o.sa);
  // modes of an old one-paragraph modal card run from a trigger carry no index: use the option order when the whole list is shown
  if (/modalit/i.test(title) && !/scelta [2-9]/.test(title) && opts.length > 1 && opts.every(o => o.sa && o.card && o.modeIdx === undefined && o.card.id === opts[0].card.id)) { const om = oldModes(opts[0].card.orac); if (om && om.length === opts.length) opts.forEach((o, i) => { o.modeIdx = i; }); }
  const picked = [];
  const info = !isOrder && q.max < 0;
  const min = isOrder ? opts.length : Math.max(0, q.min), max = isOrder ? opts.length : Math.max(0, q.max);
  const allOrNone = !isOrder && min === 0 && max > 1 && /^(Exile|Esilia) (\w+) (?:other )?(?:cards?|carte) (?:from your graveyard|dal tuo cimitero)/i.test(title);
  const single = !isOrder && max === 1 && min <= 1;
  const isNum = o => /^\s*-?\d+\s*$/.test(o.label || '');
  const numeric = opts.length && opts.every((o, i) => isNum(o) || (i === opts.length - 1 && i > 0 && !o.card));
  const big = !allCards && opts.length > 30;
  const typeAsk = /\btip[oi]\b|\btype\b/i.test(title) && opts.some(o => !o.card && CTYPE[o.label]);
  // two options mapped to the same Italian paragraph say nothing about the difference: keep their own texts
  const paraDup = (() => { const ls = opts.filter(o => o.sa && o.card).map(o => saLabel(o)); return ls.length > 1 && new Set(ls).size < ls.length; })();
  const optText = o => /tipo di segnalin/i.test(title) && !o.card && CNTN[String(o.label || '').toLowerCase()] ? CNTN[String(o.label).toLowerCase()] : typeAsk && !o.card && CTYPE[o.label] ? CTYPE[o.label] + (big ? ' · ' + o.label : '') : big && !o.card && o.player === undefined ? String(o.label || '') : cleanText(o.card ? (o.sa ? (isOrder ? (o.card.tname || o.card.name) + ': ' : '') + saLabel(o, paraDup) : o.label && !/^\w[\w ,'-]* \(\d+\)$/.test(o.label) ? o.label : (o.card.tname || o.card.name)) : o.player !== undefined ? (o.player === myId ? 'Tu' : 'IA') : o.label);
  const optBtn = i => { const o = opts[i]; return `<button class="opt" data-i="${i}">${numeric || big ? '' : o.sa && o.card && o.card.img ? '' : `<span class="n">${i + 1}</span>`}<span style="flex:1">${esc(optText(o))}</span></button>`; };
  const firstBottom = q.bottom || /vicino al fondo|closest to bottom/i.test(q.top || ''), toBottom = /fondo|bottom/i.test(q.title || '');
  let sub = info ? '' : isOrder ? (q.bottom ? 'Queste carte vanno in fondo al grimorio. Tocca le carte nell\'ordine che vuoi: la prima toccata finirà più in fondo, l\'ultima sarà la più vicina alla cima.' : firstBottom ? 'Tocca le carte nell\'ordine che vuoi: la prima toccata sarà la più in fondo.' : toBottom ? 'Tocca le carte nell\'ordine che vuoi: la prima toccata sarà la più vicina alla cima tra quelle messe in fondo.' : 'Tocca le carte nell\'ordine che vuoi: la prima toccata va in cima.') : max === 0 ? '' : numeric && max === 1 ? 'Scegli un valore' : min === max ? (max === 1 ? 'Scegline una' : `Scegline ${max}`) : max === 1 ? (min === 0 ? 'Scegline una (o nessuna)' : 'Scegline una') : `Da ${min} a ${max}`;
  const jumpS = !isOrder && opts.some(o => /Ripartenza|Jump-start/i.test(o.label || ''));
  if (jumpS) sub = 'Dal cimitero la Ripartenza è obbligatoria: sceglila per lanciare la carta.';
  if (allOrNone) sub = `Scegline ${max} (Nessuno annulla l'abilità)`;
  if (/Applica prima/i.test(q.top || '')) sub = max > 1 ? "Tocca gli effetti nell'ordine in cui applicarli: il primo toccato si applica per primo." : "Tocca l'effetto da applicare per primo.";
  openSheet(`<div class="sh-head"><h2>${esc(title)}</h2><p>${esc(sub)}</p></div>
    ${q.reveal && q.reveal.length ? `<div class="sh-body" style="flex:0 1 auto;min-height:60px;max-height:${innerHeight < 600 ? 22 : 30}vh"><div class="ocards" id="rev"></div></div>` : ''}
    ${big ? `<div style="padding:0 16px 6px"><input class="field" id="aq" placeholder="${typeAsk ? 'Cerca tipo…' : 'Cerca per nome (in inglese)…'}" autocomplete="off"></div>` : ''}
    <div class="sh-body">${allCards ? '<div class="ocards" id="oc"></div>' : `<div class="opts" id="olist">${big ? '' : opts.map((_, i) => optBtn(i)).join('')}</div>`}</div>
    <div class="sh-foot">${!isOrder && min === 0 ? `<button class="btn b-ghost" id="anone">${max === 0 ? 'OK' : jumpS ? 'Annulla lancio' : 'Nessuno'}</button>` : ''}${max > 0 && !single ? `<button class="btn b-main" id="aok">${isOrder ? 'Conferma ordine' : 'Conferma'}</button>` : ''}${isOrder ? '<button class="btn b-ghost" id="akeep">Va bene così</button>' : ''}</div>`, {locked: true, tall: (allCards && opts.length > 4) || big});
  if (q.reveal) q.reveal.forEach(c => $('#rev').appendChild(cardEl(c, 70)));
  const refresh = () => {
    $$('#sheetBody [data-i]').forEach(e => { const i = +e.dataset.i, k = picked.indexOf(i); e.classList.toggle('on', k >= 0); const o = e.querySelector('.ord'); if (o) o.remove(); if (isOrder && k >= 0) e.insertAdjacentHTML('afterbegin', `<span class="ord">${k + 1}</span>`); });
    const ok = $('#aok'); if (ok) ok.disabled = picked.length < min || picked.length > max || (allOrNone && picked.length !== max);
  };
  const toggle = i => {
    if (single) { answer([i]); return; }
    const k = picked.indexOf(i);
    if (k >= 0) picked.splice(k, 1); else if (picked.length < max) picked.push(i);
    refresh();
  };
  if (allCards) opts.forEach((o, i) => {
    if (/^--.*--$/.test(String(o.card.name || '').trim())) { const hd = document.createElement('div'); hd.className = 'note'; hd.style.cssText = 'width:100%;margin:6px 0 0'; const k = String(o.card.name).toUpperCase(); hd.textContent = /PERMANENT/.test(k) ? 'Permanenti' : /STACK/.test(k) ? 'Magie sulla pila' : /COMMAND/.test(k) ? 'Zona di comando' : /GRAVE/.test(k) ? 'Cimiteri' : /EXILE/.test(k) ? 'Esilio' : String(o.card.name).replace(/-/g, ''); $('#oc').appendChild(hd); return; }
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
      const seenL = new Set();
      for (let i = 0; i < opts.length && (f || hits.length < 60); i++) if ((!f || lower[i].includes(f) || picked.includes(i)) && !seenL.has(lower[i]) && (picked.includes(i) || !/^a-/.test(lower[i]) || /^a-/.test(f))) { seenL.add(lower[i]); hits.push(i); }
      // exact name first, then names starting with the text, then the rest; cut only after sorting
      if (f) hits.sort((a, b) => ((lower[b] === f) - (lower[a] === f)) || (lower[b].startsWith(f) - lower[a].startsWith(f)) || (lower[a].length - lower[b].length));
      const more = hits.length > 60; hits.length = Math.min(hits.length, 60);
      $('#olist').innerHTML = hits.map(optBtn).join('') + (more || (!f && hits.length >= 60) ? '<div class="note">Scrivi qualche lettera per trovare la carta.</div>' : !hits.length ? '<div class="note">Nessun risultato.</div>' : '');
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
  LS.set('ta_running', null);
  if (gameMeta) { history.unshift({r, ai: gameMeta.ai, turn: m.turn, at: Date.now()}); history = history.slice(0, 50); LS.set('ta_hist_v1', history); gameMeta = null; }
  if (leaving || cur !== 'scrGame') { leaving = false; if (cur === 'scrHome') renderHome(); return; }
  closeSheet(); closeBug();
  const training = trainingGame; trainingGame = false;
  const TA = 'width:100%;box-sizing:border-box;margin:0 0 12px;padding:8px 10px;border-radius:10px;border:1px solid var(--line);background:var(--panel);color:inherit;font:inherit;font-size:13.5px;resize:none';
  const o = document.createElement('div'); o.className = 'over';
  o.innerHTML = `<div class="panel box"><span class="kicker">Turno ${m.turn}</span><h2>${r === 'w' ? 'Hai vinto!' : r === 'l' ? 'Hai perso' : 'Pareggio'}</h2><p class="note" style="padding:0 0 14px">${r === 'w' ? "L'IA è a terra. Un'altra?" : r === 'l' ? "L'IA ha avuto la meglio. Rivincita?" : 'Nessun vincitore. Rivincita?'}</p>
    ${training ? `<div style="text-align:left;max-height:46vh;overflow-y:auto;margin:0 0 12px"><div class="note" style="padding:0 0 8px">Modalità training: racconta la partita. Scorri le domande e rispondi a quelle che vuoi: puoi lasciare vuote le altre.</div>${TRAIN_Q.map((q, i) => `<label style="display:block;font-size:13.5px;font-weight:700;margin:0 0 4px">${i + 1}. ${q[1]}</label>` + (q[2] ? `<div class="chips ovR" data-k="${q[0]}" style="padding:0 0 12px;justify-content:flex-start">${[1, 2, 3, 4, 5].map(v => `<button class="chip" data-v="${v}" style="min-width:42px">${v}</button>`).join('')}</div>` : `<textarea class="ovQ" data-k="${q[0]}" rows="2" style="${TA}"></textarea>`)).join('')}</div>`
      : `<textarea id="ovNote" rows="2" placeholder="Nota per allenare l'IA (facoltativa): cosa ha sbagliato, cosa ha fatto bene" style="${TA}"></textarea>`}
    ${bugs.length ? `<p class="note" style="padding:0 0 12px">🐞 ${bugs.length === 1 ? 'Un bug segnalato, già salvato' : bugs.length + ' bug segnalati, già salvati'} nei dati di questa partita.</p>` : ''}
    <div class="grid2"><button class="btn b-ghost sm" id="ovHome">Home</button><button class="btn b-main sm" id="ovAgain">Rivincita</button></div></div>`;
  document.body.appendChild(o);
  o.querySelectorAll('.ovR .chip').forEach(c => c.onclick = () => { const was = c.classList.contains('on'); c.parentNode.querySelectorAll('.chip').forEach(x => x.classList.remove('on')); if (!was) c.classList.add('on'); });
  let saved = false;
  const saveNote = () => {
    if (saved) return; saved = true;
    if (training) {
      const txt = TRAIN_Q.map(q => { const e = o.querySelector(`.ovQ[data-k="${q[0]}"]`), c = o.querySelector(`.ovR[data-k="${q[0]}"] .chip.on`), v = q[2] ? (c ? c.dataset.v : '') : e ? e.value.trim() : ''; return v ? `D: ${q[1]}\nR: ${v}` : ''; }).filter(Boolean).join('\n\n');
      Bridge.training(`esito=${r === 'w' ? 'vittoria' : r === 'l' ? 'sconfitta' : 'pareggio'} turno=${m.turn}\n` + (txt || '(nessuna risposta)'));
    } else { const t = ($('#ovNote') || {}).value; if (t && t.trim()) Bridge.note(t.trim()); }
  };
  $('#ovHome').onclick = () => { saveNote(); o.remove(); show('scrHome', false); hist.length = 0; renderHome(); };
  $('#ovAgain').onclick = () => { saveNote(); o.remove(); startGame(); };
}

window.addEventListener('resize', () => { if (cur === 'scrGame' && G) renderGame(); });
/* ------------------------------------------------------------------ boot */
renderHome();
setTimeout(sfQueueDecks, 1500);
Bridge.options(settings.deep);
Bridge.prepare();
})();
