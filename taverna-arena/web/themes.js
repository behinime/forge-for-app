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
    try { localStorage.setItem('ta_theme_v1', JSON.stringify(t.id)); } catch (e) { }
  }
  function themeGrid(onPick) {
    const cur = current ? current.id : 'taverna';
    return `<div class="tgrid">${TH.map(t => `<button class="ttile${t.id === cur ? ' on' : ''}" data-t="${t.id}" style="--tacc:${t.acc};--tbase:${t.base};--tfont:'${t.font}',serif"><span class="tav">${svg(t.icons[0], t.acc)}</span><b>${t.label}</b><small>${t.title}</small></button>`).join('')}</div>`;
  }
  window.TaTheme = {apply: applyTheme, grid: themeGrid, current: () => current, glyph: svg};
  window.__setTheme = applyTheme;
  let saved = 'taverna';
  try { saved = JSON.parse(localStorage.getItem('ta_theme_v1')) || 'taverna'; } catch (e) { }
  const go = () => applyTheme(saved);
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', go); else go();
})();
