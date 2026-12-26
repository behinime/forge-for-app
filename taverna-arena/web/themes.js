/* Taverna Arena: race themes (colours, display font, shapes, table texture, icons). Data in themes-data.js. */
(function () {
  const TH = window.TA_THEMES || [], GL = window.TA_GLYPHS || {};
  const hex = h => { h = h.replace('#', ''); return [0, 2, 4].map(i => parseInt(h.slice(i, i + 2), 16)); };
  const toHex = a => '#' + a.map(x => Math.max(0, Math.min(255, Math.round(x))).toString(16).padStart(2, '0')).join('');
  const mix = (a, b, t) => { const A = hex(a), B = hex(b); return toHex(A.map((x, i) => x * (1 - t) + B[i] * t)); };
  const rgba = (h, a) => { const [r, g, b] = hex(h); return `rgba(${r},${g},${b},${a})`; };
  const lum = h => { const [r, g, b] = hex(h).map(x => x / 255); return 0.2126 * r + 0.7152 * g + 0.0722 * b; };
  const svg = (name, color) => `<svg viewBox="0 0 24 24" fill="${color || 'currentColor'}" color="${color || 'currentColor'}" aria-hidden="true">${GL[name] || ''}</svg>`;
  const svgUrl = (name, color) => 'url("data:image/svg+xml,' + encodeURIComponent(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="${color}" color="${color}">${GL[name] || ''}</svg>`) + '")';

  function texture(t, acc) {
    const a = (x) => rgba(acc, x);
    switch (t) {
      case 'wood': return `repeating-linear-gradient(90deg,rgba(255,255,255,.014) 0 2px,transparent 2px 11px),repeating-linear-gradient(90deg,rgba(0,0,0,.16) 0 1px,transparent 1px 58px)`;
      case 'stone': return `repeating-linear-gradient(0deg,rgba(0,0,0,.22) 0 1px,transparent 1px 52px),repeating-linear-gradient(90deg,rgba(0,0,0,.12) 0 1px,transparent 1px 104px),radial-gradient(circle at 30% 20%,rgba(255,255,255,.03),transparent 40%)`;
      case 'leaf': return `radial-gradient(40% 22% at 12% 28%,${a(.08)},transparent 70%),radial-gradient(36% 20% at 88% 62%,${a(.07)},transparent 70%),radial-gradient(30% 16% at 40% 86%,${a(.06)},transparent 70%)`;
      case 'arcane': return `repeating-radial-gradient(circle at 50% 50%,${a(.05)} 0 1px,transparent 1px 34px),radial-gradient(60% 40% at 50% 50%,${a(.08)},transparent 70%)`;
      case 'metal': return `repeating-linear-gradient(135deg,rgba(255,255,255,.022) 0 1px,transparent 1px 7px),linear-gradient(180deg,rgba(255,255,255,.03),transparent 40%)`;
      case 'ember': return `radial-gradient(110% 45% at 50% 105%,${a(.2)},transparent 70%),radial-gradient(70% 30% at 50% -5%,${a(.12)},transparent 70%)`;
      case 'fog': return `radial-gradient(60% 26% at 25% 38%,rgba(255,255,255,.045),transparent 70%),radial-gradient(55% 24% at 75% 66%,rgba(255,255,255,.035),transparent 70%)`;
      case 'light': return `radial-gradient(90% 40% at 50% -6%,rgba(255,240,200,.16),transparent 72%),repeating-conic-gradient(from 0deg at 50% -10%,rgba(255,240,200,.025) 0 4deg,transparent 4deg 12deg)`;
      case 'wave': return `repeating-radial-gradient(circle at 50% 130%,${a(.06)} 0 2px,transparent 2px 26px)`;
      case 'hive': return `radial-gradient(circle,${a(.09)} 1.4px,transparent 1.8px)`;
    }
    return 'none';
  }

  let current = null;

  /* v2.15: generated image layers per theme (skins/<id>.js, base64 webp -> blob urls) */
  const SK = {}, SKL = {}, KEYS = ['bg', 'hero', 'mat', 'panel', 'btn', 'btn2', 'medal', 'crest'];
  const toUrl = b64 => { try { const bin = atob(b64), u = new Uint8Array(bin.length); for (let i = 0; i < bin.length; i++) u[i] = bin.charCodeAt(i); return URL.createObjectURL(new Blob([u], {type: 'image/webp'})); } catch (e) { return 'data:image/webp;base64,' + b64; } };
  window.TA_SKIN_LOAD = function (id, imgs, L) { const u = {}; for (const k of KEYS) if (imgs[k]) u[k] = toUrl(imgs[k]); SK[id] = {u, L: L || {}}; if (current && current.id === id) applySkin(id); };
  function applySkin(id) {
    const R = document.documentElement.style, s = SK[id];
    if (!s) { if (!SKL[id]) { SKL[id] = 1; const sc = document.createElement('script'); sc.src = 'skins/' + id + '.js'; sc.onerror = () => { delete document.documentElement.dataset.skin; }; document.head.appendChild(sc); } return; }
    for (const k of KEYS) R.setProperty('--i-' + k, s.u[k] ? `url("${s.u[k]}")` : 'none');
    const ink = l => l > 0.42 ? '#1c130a' : '#fff6e6', sh = l => l > 0.42 ? '0 1px 0 rgba(255,255,255,.55)' : '0 1px 3px rgba(0,0,0,.9)';
    R.setProperty('--btnInk', ink(s.L.btn || 0)); R.setProperty('--btnSh', sh(s.L.btn || 0));
    R.setProperty('--medInk', ink(s.L.medal || 0)); R.setProperty('--medSh', (s.L.medal || 0) > 0.5 ? '0 0 6px rgba(255,255,255,.9),0 0 2px #fff' : '0 0 6px #000,0 2px 3px #000');
    R.setProperty('--panDim', String(Math.min(0.78, Math.max(0.32, 0.3 + (s.L.panel || 0) * 0.75))));
    R.setProperty('--b2Dim', String(Math.min(0.7, Math.max(0.18, 0.15 + (s.L.btn2 || 0) * 0.75))));
    R.setProperty('--bgDim', String(Math.min(0.8, Math.max(0.35, 0.3 + (s.L.bg || 0) * 0.8))));
    R.setProperty('--matDim', String(Math.min(0.55, Math.max(0.24, (s.L.mat || 0) * 0.6 - 0.04))));
    document.documentElement.dataset.skin = id;
  }
  function applyTheme(id) {
    const t = TH.find(x => x.id === id) || TH[0];
    if (!t) return;
    current = t;
    const R = document.documentElement.style, b = t.base, acc = t.acc;
    const cool = lum(b) < 0.06 && hex(b)[2] > hex(b)[0];
    const ink = cool ? '#e9edf2' : '#f2eadf';
    const vars = {
      '--bg': b, '--bg2': mix(b, acc, 0.22), '--panel': mix(b, '#ffffff', 0.055), '--panel2': mix(b, '#ffffff', 0.085),
      '--line': mix(mix(b, '#ffffff', 0.12), acc, 0.18), '--chip': mix(b, '#ffffff', 0.11), '--ink': ink, '--muted': mix(ink, b, 0.36),
      '--acc': acc, '--accL': mix(b, acc, 0.2), '--accInk': lum(acc) > 0.55 ? '#1a130c' : '#ffffff',
      '--m1': t.metal[0], '--m2': t.metal[1], '--mInk': lum(t.metal[1]) > 0.42 ? '#1d150b' : '#ffffff',
      '--display': `'${t.font}',Georgia,serif`, '--r': t.r + 'px', '--tex': texture(t.tex, acc),
      '--glyph': svgUrl(t.icons[1] || t.icons[0], '#000'), '--accSoft': rgba(acc, 0.45),
    };
    for (const k in vars) R.setProperty(k, vars[k]);
    document.documentElement.dataset.theme = t.id;
    document.documentElement.dataset.tex = t.tex;
    const meta = document.querySelector('meta[name="theme-color"]'); if (meta) meta.content = b;
    const wm = document.getElementById('wm'); if (wm) wm.innerHTML = svg(t.icons[0], acc);
    const set = (sel, i) => { const el = document.querySelector(sel); if (el) el.innerHTML = svg(t.icons[i]); };
    set('#btnPlay .bi', 0); set('#goDecks .bi', 3); set('#goRules .bi', 4); set('#goSettings', 5);
    const av = document.querySelector('#scrHome .top .av'); if (av) { av.className = 'av glyphav'; av.innerHTML = svg(t.icons[1] || t.icons[0]); }
    const ttl = document.querySelector('#heroArt .ttl'); if (ttl) ttl.textContent = t.id === 'taverna' ? 'La sfida' : t.title;
    applySkin(t.id);
    try { localStorage.setItem('ta_theme_v1', JSON.stringify(t.id)); } catch (e) { }
  }
  function themeGrid(onPick) {
    const cur = current ? current.id : 'taverna';
    return `<div class="tgrid">${TH.map(t => `<button class="ttile${t.id === cur ? ' on' : ''}" data-t="${t.id}" style="--tacc:${t.acc};--tbase:${t.base};--tfont:'${t.font}',serif;${(window.TA_SKIN_THUMBS || {})[t.id] ? `background:linear-gradient(rgba(0,0,0,.35),rgba(0,0,0,.78)),url(data:image/webp;base64,${TA_SKIN_THUMBS[t.id].h}) center/cover` : ''}"><span class="tav">${(window.TA_SKIN_THUMBS || {})[t.id] ? `<img src="data:image/webp;base64,${TA_SKIN_THUMBS[t.id].c}" alt="">` : svg(t.icons[0], t.acc)}</span><b>${t.label}</b><small>${t.title}</small></button>`).join('')}</div>`;
  }
  window.TaTheme = {apply: applyTheme, grid: themeGrid, current: () => current, glyph: svg};
  window.__setTheme = applyTheme;
  let saved = 'taverna';
  try { saved = JSON.parse(localStorage.getItem('ta_theme_v1')) || 'taverna'; } catch (e) { }
  const go = () => applyTheme(saved);
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', go); else go();
})();
