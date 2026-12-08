// Pantalla «Convertir PDF a EPUB» de Book Room. Va como capa HTML sobre la app (la app es un
// canvas): elegir PDF → análisis → revisión de capítulos, estilo y datos con vista previa → EPUB.
import { analyzePdf } from './engine.js';
import { defaultPlan, summarize, buildEpub, cssFor, sentenceCase, DEFAULT_STYLE } from './epub.js';

const BASE = new URL('.', import.meta.url).href;
const VENDOR = new URL('../vendor/', import.meta.url).href;

const FONTS = [
  { key: 'none', label: 'La del lector', note: 'Respeta la que elijas al leer', css: 'inherit' },
  { key: 'literata', label: 'Literata', note: 'Serif de lectura, cálida', family: 'Literata', css: '"Literata", serif' },
  { key: 'source_serif', label: 'Source Serif', note: 'Serif clásica, nítida', family: 'Source Serif', css: '"Source Serif", serif' },
  { key: 'atkinson', label: 'Atkinson', note: 'Sans de máxima legibilidad', family: 'Atkinson', css: '"Atkinson", sans-serif' },
  { key: 'inter', label: 'Inter', note: 'Sans neutra y moderna', family: 'Inter', css: '"Inter", sans-serif' },
  { key: 'serif', label: 'Serif del sistema', note: 'Georgia / Times', css: 'Georgia, serif' },
  { key: 'sans', label: 'Sans del sistema', note: 'Helvetica / Arial', css: '"Helvetica Neue", Arial, sans-serif' },
];
const LANGS = [['es', 'Español'], ['en', 'English'], ['ca', 'Català'], ['gl', 'Galego'], ['fr', 'Français'], ['de', 'Deutsch'], ['it', 'Italiano'], ['pt', 'Português']];

const PALETTES = {
  dark: { bg: '#0E1F1B', surface: '#15302A', fg: '#F4EEE3', muted: '#9DB5AC', line: '#2A4A42', accent: '#D9A441', onAccent: '#1A1405', danger: '#E58A7B' },
  light: { bg: '#F4EEE3', surface: '#FBF7EF', fg: '#12302A', muted: '#5F766E', line: '#D9D0BF', accent: '#9A6B12', onAccent: '#FFFFFF', danger: '#A33A2A' },
};

const esc = s => String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
const fmt = n => Math.round(n).toLocaleString('es-ES');
const el = (tag, attrs = {}, ...kids) => {
  const e = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) {
    if (k === 'class') e.className = v; else if (k === 'html') e.innerHTML = v;
    else if (k.startsWith('on')) e.addEventListener(k.slice(2), v);
    else if (v === true) e.setAttribute(k, ''); else if (v !== false && v != null) e.setAttribute(k, v);
  }
  for (const c of kids.flat()) if (c != null) e.append(c.nodeType ? c : document.createTextNode(c));
  return e;
};

const CSS = `
.brc{position:fixed;inset:0;z-index:60;display:flex;flex-direction:column;background:var(--bg);color:var(--fg);font:15px/1.45 -apple-system,"Segoe UI",system-ui,sans-serif;-webkit-font-smoothing:antialiased;padding-top:env(safe-area-inset-top,0)}
.brc *{box-sizing:border-box}
.brc button,.brc select,.brc input,.brc textarea{font:inherit;color:inherit}
.brc button{cursor:pointer;-webkit-tap-highlight-color:transparent}
.brc :focus-visible{outline:2px solid var(--accent);outline-offset:2px}
.brc-head{display:flex;align-items:center;gap:12px;padding:14px 18px;border-bottom:1px solid var(--line);flex:none}
.brc-head h1{margin:0;font:600 20px/1.2 Georgia,"Times New Roman",serif;letter-spacing:.01em;flex:1;min-width:0;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.brc-x{border:0;background:transparent;width:40px;height:40px;border-radius:12px;font-size:22px;line-height:1;color:var(--muted)}
.brc-x:hover{background:var(--surface);color:var(--fg)}
.brc-main{flex:1;min-height:0;display:flex}
.brc-col{display:flex;flex-direction:column;min-width:0;min-height:0}
.brc-scroll{overflow:auto;-webkit-overflow-scrolling:touch;overscroll-behavior:contain}
.brc-pane{flex:1 1 56%;border-right:1px solid var(--line)}
.brc-prev{flex:1 1 44%;display:flex;align-items:center;justify-content:center;padding:20px;background:var(--surface);min-width:0}
.brc-tabs{display:flex;gap:4px;padding:10px 14px 0;border-bottom:1px solid var(--line);flex:none;overflow-x:auto}
.brc-tab{border:0;background:transparent;padding:10px 14px;border-radius:10px 10px 0 0;color:var(--muted);font-weight:600;white-space:nowrap;border-bottom:2px solid transparent}
.brc-tab[aria-selected=true]{color:var(--fg);border-bottom-color:var(--accent)}
.brc-body{padding:16px 18px 24px;display:flex;flex-direction:column;gap:18px}
.brc-foot{flex:none;display:flex;align-items:center;gap:12px;flex-wrap:wrap;padding:12px 18px calc(12px + env(safe-area-inset-bottom,0));border-top:1px solid var(--line);background:var(--bg)}
.brc-sum{flex:1 1 200px;color:var(--muted);font-size:13px}
.brc-sum b{color:var(--fg)}
.brc-btn{border:1px solid var(--line);background:transparent;border-radius:12px;padding:11px 16px;font-weight:600}
.brc-btn:hover{background:var(--surface)}
.brc-btn.pri{background:var(--accent);border-color:var(--accent);color:var(--onAccent)}
.brc-btn.pri:hover{filter:brightness(1.06)}
.brc-btn[disabled]{opacity:.5;pointer-events:none}
.brc-sec{display:flex;flex-direction:column;gap:12px}
.brc-sec>h3{margin:0;font:700 11px/1 -apple-system,system-ui,sans-serif;letter-spacing:.12em;text-transform:uppercase;color:var(--muted)}
.brc-row{display:flex;align-items:center;gap:12px;justify-content:space-between}
.brc-row>label{flex:1;min-width:0}
.brc-row small,.brc small{display:block;color:var(--muted);font-size:12.5px;line-height:1.35}
.brc input[type=text],.brc select,.brc textarea{width:100%;background:var(--surface);border:1px solid var(--line);border-radius:10px;padding:9px 11px}
.brc select{width:auto;max-width:100%}
.brc input[type=range]{width:100%;accent-color:var(--accent)}
.brc-sl{display:flex;flex-direction:column;gap:2px}
.brc-sl>div{display:flex;justify-content:space-between;gap:8px}
.brc-sl output{color:var(--muted);font-variant-numeric:tabular-nums}
.brc-seg{display:inline-flex;border:1px solid var(--line);border-radius:10px;overflow:hidden;flex:none}
.brc-seg button{border:0;background:transparent;padding:8px 12px;color:var(--muted);font-weight:600;border-right:1px solid var(--line)}
.brc-seg button:last-child{border-right:0}
.brc-seg button[aria-pressed=true]{background:var(--accent);color:var(--onAccent)}
.brc-sw{position:relative;width:46px;height:28px;flex:none}
.brc-sw input{position:absolute;inset:0;opacity:0;margin:0;cursor:pointer;z-index:1}
.brc-sw i{position:absolute;inset:0;border-radius:14px;background:var(--line);transition:background .2s}
.brc-sw i::after{content:"";position:absolute;top:3px;left:3px;width:22px;height:22px;border-radius:50%;background:var(--fg);transition:transform .2s}
.brc-sw input:checked+i{background:var(--accent)}
.brc-sw input:checked+i::after{transform:translateX(18px);background:var(--onAccent)}
.brc-sw input:focus-visible+i{outline:2px solid var(--accent);outline-offset:2px}
.brc-fonts{display:grid;grid-template-columns:repeat(auto-fill,minmax(150px,1fr));gap:8px}
.brc-font{text-align:left;border:1px solid var(--line);background:transparent;border-radius:12px;padding:10px 12px;display:flex;flex-direction:column;gap:2px}
.brc-font[aria-pressed=true]{border-color:var(--accent);box-shadow:0 0 0 1px var(--accent) inset;background:var(--surface)}
.brc-font b{font-size:20px;font-weight:600;line-height:1.2}
.brc-font span{font:12px/1.3 -apple-system,system-ui,sans-serif;color:var(--muted)}
.brc-ch{display:grid;grid-template-columns:132px 1fr auto;gap:8px 10px;align-items:center;padding:8px 10px;border:1px solid var(--line);border-radius:12px}
.brc-ch.skip{opacity:.55}
.brc-ch.chapter{background:var(--surface)}
.brc-ch select{width:100%}
.brc-ch .m{color:var(--muted);font-size:12px;text-align:right;white-space:nowrap;font-variant-numeric:tabular-nums}
.brc-ch input[type=text]{padding:8px 10px}
.brc-start{margin:auto;max-width:520px;padding:32px 24px;text-align:center;display:flex;flex-direction:column;gap:18px;align-items:center}
.brc-start h2{margin:0;font:600 30px/1.15 Georgia,serif}
.brc-start p{margin:0;color:var(--muted)}
.brc-drop{width:100%;border:1.5px dashed var(--line);border-radius:20px;padding:34px 20px;background:var(--surface);display:flex;flex-direction:column;gap:14px;align-items:center}
.brc-drop.on{border-color:var(--accent)}
.brc-bar{width:min(320px,80%);height:4px;border-radius:2px;background:var(--line);overflow:hidden}
.brc-bar i{display:block;height:100%;width:0;background:var(--accent);transition:width .15s}
.brc-warn{border:1px solid var(--line);border-left:3px solid var(--accent);background:var(--surface);border-radius:10px;padding:10px 12px;font-size:13.5px}
.brc-err{border-left-color:var(--danger);color:var(--danger)}
.brc-phone{width:min(340px,100%);aspect-ratio:9/15;max-height:100%;border:1px solid var(--line);border-radius:22px;overflow:hidden;background:#fff;box-shadow:0 18px 50px rgba(0,0,0,.28)}
.brc-phone iframe{width:100%;height:100%;border:0;display:block}
.brc-pt{display:flex;gap:6px;margin-bottom:12px;justify-content:center}
.brc-note{font-size:12.5px;color:var(--muted)}
@media (max-width:860px){
 .brc-main{flex-direction:column}
 .brc-pane{border-right:0;flex:1 1 auto}
 .brc-prev{display:none;flex:1 1 auto}
 .brc.showprev .brc-pane{display:none}
 .brc.showprev .brc-prev{display:flex}
 .brc-ch{grid-template-columns:1fr auto}
 .brc-ch select{grid-column:1}
 .brc-ch input[type=text]{grid-column:1 / -1;grid-row:1}
 .brc-ch .m{grid-column:2;grid-row:2}
}
@media (min-width:861px){.brc-tab.prev{display:none}}
@media (prefers-reduced-motion:reduce){.brc *{transition:none!important}}
`;

let styleEl = null;
function ensureStyle() {
  if (styleEl) return;
  styleEl = document.createElement('style');
  styleEl.textContent = CSS;
  document.head.append(styleEl);
}

let pdfjsP = null;
function loadPdfjs() {
  if (!pdfjsP) {
    pdfjsP = import(VENDOR + 'pdf.min.mjs').then(m => {
      m.GlobalWorkerOptions.workerSrc = VENDOR + 'pdf.worker.min.mjs';
      return m;
    });
    pdfjsP.catch(() => { pdfjsP = null; });
  }
  return pdfjsP;
}

const fontCache = new Map();
async function loadFont(key) {
  const f = FONTS.find(x => x.key === key);
  if (!f || !f.family) return [];
  if (fontCache.has(key)) return fontCache.get(key);
  const get = async file => new Uint8Array(await (await fetch(BASE + 'fonts/' + file)).arrayBuffer());
  const out = [
    { key, family: f.family, weight: 400, style: 'normal', file: key + '-regular.ttf', bytes: await get(key + '_regular.ttf') },
    { key, family: f.family, weight: 700, style: 'normal', file: key + '-bold.ttf', bytes: await get(key + '_bold.ttf') },
  ];
  fontCache.set(key, out);
  return out;
}

async function renderCover(doc) {
  try {
    const page = await doc.getPage(1);
    const v0 = page.getViewport({ scale: 1 });
    const scale = Math.min(2.2, 1100 / v0.width);
    const vp = page.getViewport({ scale });
    const cv = document.createElement('canvas');
    cv.width = Math.round(vp.width); cv.height = Math.round(vp.height);
    const ctx = cv.getContext('2d');
    ctx.fillStyle = '#fff'; ctx.fillRect(0, 0, cv.width, cv.height);
    await page.render({ canvasContext: ctx, viewport: vp }).promise;
    const blob = await new Promise(r => cv.toBlob(r, 'image/jpeg', 0.86));
    return blob ? new Uint8Array(await blob.arrayBuffer()) : null;
  } catch (e) { return null; }
}

function previewDoc(plan, info, fontFaces) {
  const s = plan.style;
  const sample = info.sample.length ? info.sample.map(x => x.runs) : [[{ t: 'Aquí aparecerá el texto de tu libro con la tipografía y los márgenes que elijas.' }]];
  const runHtml = runs => runs.map(r => { let h = esc(r.t); if (r.i) h = `<em>${h}</em>`; if (r.b) h = `<strong>${h}</strong>`; return h; }).join('');
  const css = cssFor(s, plan.lang, fontFaces).replace(/url\("\.\.\/fonts\/([^"]+)"\)/g, (m, f) => { const ff = fontFaces.find(x => x.file === f); return ff ? `url("${ff.url}")` : m; });
  const title = plan.heads.find(h => h.kind === 'chapter')?.title || plan.title || 'Capítulo uno';
  const head = plan.normalizeCaps ? sentenceCase(title, plan.lang) : title;
  return `<!doctype html><html lang="${plan.lang}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width"><style>
html{font-size:17px;background:#fff;color:#1a1a1a}${css}
body{margin-top:${s.marginTop}%;margin-bottom:${s.marginBottom}%}
</style></head><body><h1 style="${s.headBreak ? 'page-break-before:auto;break-before:auto;' : ''}">${esc(head)}</h1>
<p class="first">${runHtml(sample[0])}</p>
${sample[1] ? `<p>${runHtml(sample[1])}</p>` : ''}
<p>—Un diálogo de ejemplo —dijo ella—. Así se ve una raya.</p>
<hr class="sb">
${sample[2] ? `<p>${runHtml(sample[2])}</p>` : ''}</body></html>`;
}

export function open(opts = {}) {
  ensureStyle();
  const pal = { ...(opts.dark === false ? PALETTES.light : PALETTES.dark), ...(opts.colors || {}) };
  const root = el('div', { class: 'brc', role: 'dialog', 'aria-modal': 'true', 'aria-label': 'Convertir PDF a EPUB' });
  for (const [k, v] of Object.entries(pal)) root.style.setProperty('--' + k, v);
  document.body.append(root);

  const state = { a: null, plan: null, info: null, fileName: '', cover: null, tab: 'caps', busy: false, cancelled: false, previewUrls: [] };
  const close = (added) => { state.cancelled = true; state.previewUrls.forEach(u => URL.revokeObjectURL(u)); root.remove(); if (opts.onClose) opts.onClose(added); };
  const header = (title) => el('div', { class: 'brc-head' }, el('h1', {}, title), el('button', { class: 'brc-x', 'aria-label': 'Cerrar', onclick: () => close(false) }, '✕'));

  // ---------------------------------------------------------------- Inicio
  function showStart(message) {
    root.replaceChildren(header('Convertir PDF a EPUB'));
    const input = el('input', { type: 'file', accept: 'application/pdf,.pdf', hidden: true, onchange: () => { if (input.files[0]) handle(input.files[0]); } });
    const drop = el('div', { class: 'brc-drop' },
      el('button', { class: 'brc-btn pri', onclick: () => input.click() }, 'Elegir PDF'),
      el('small', {}, 'o suéltalo aquí'));
    ['dragenter', 'dragover'].forEach(t => drop.addEventListener(t, e => { e.preventDefault(); drop.classList.add('on'); }));
    ['dragleave', 'drop'].forEach(t => drop.addEventListener(t, e => { e.preventDefault(); drop.classList.remove('on'); }));
    drop.addEventListener('drop', e => { const f = e.dataTransfer.files[0]; if (f) handle(f); });
    const box = el('div', { class: 'brc-start' },
      el('h2', {}, 'De PDF a un EPUB de verdad'),
      el('p', {}, 'Detecta los capítulos, quita cabeceras y números de página, recompone los párrafos y te deja revisar capítulos, tipografía y márgenes antes de crear el libro.'),
      drop, input,
      message ? el('div', { class: 'brc-warn brc-err', role: 'alert' }, message) : null,
      el('p', { class: 'brc-note' }, 'Todo ocurre en tu dispositivo; el PDF no se sube a ningún sitio. Funciona con PDFs con texto (no con escaneos).'));
    root.append(box);
    root.querySelector('.brc-btn.pri').focus();
  }

  // ---------------------------------------------------------------- Análisis
  async function handle(file) {
    state.fileName = file.name.replace(/\.pdf$/i, '');
    root.replaceChildren(header('Analizando…'));
    const bar = el('i'); const label = el('p', {}, 'Abriendo el PDF…');
    root.append(el('div', { class: 'brc-start' }, el('h2', {}, file.name), el('div', { class: 'brc-bar' }, bar), label, el('button', { class: 'brc-btn', onclick: () => { state.cancelled = true; showStart(); state.cancelled = false; } }, 'Cancelar')));
    try {
      const pdfjs = await loadPdfjs();
      const data = new Uint8Array(await file.arrayBuffer());
      let myRun = (state.run = (state.run || 0) + 1);
      state.cancelled = false;
      const a = await analyzePdf(pdfjs, data, (done, total, phase) => {
        bar.style.width = Math.round((total ? done / total : 0) * 100) + '%';
        label.textContent = phase === 'layout' ? 'Detectando capítulos…' : `Leyendo página ${done} de ${total}`;
      }, () => state.cancelled || state.run !== myRun);
      if (state.cancelled || state.run !== myRun) return;
      if (a.empty) { showStart('Este PDF no tiene texto que se pueda leer (parece un escaneo o solo imágenes). Para convertirlo haría falta reconocimiento de texto (OCR).'); return; }
      state.a = a;
      state.plan = defaultPlan(a);
      if (!state.plan.title) state.plan.title = state.fileName;
      state.info = summarize(a, state.plan);
      state.cover = null;
      state.coverP = renderCover(a.doc).then(c => { state.cover = c; });
      showReview();
    } catch (e) {
      if (state.cancelled || /Cancelado/.test(String(e && e.message))) return;
      console.error(e);
      showStart('No se pudo leer el PDF: ' + (e && e.message ? e.message : e));
    }
  }

  // ---------------------------------------------------------------- Revisión
  let prevTimer = 0, prevFrame = null;
  async function refreshPreview() {
    if (!prevFrame) return;
    const s = state.plan.style;
    const fontFaces = (await loadFont(s.font).catch(() => [])).map(f => {
      if (!f.url) f.url = URL.createObjectURL(new Blob([f.bytes], { type: 'font/ttf' }));
      return f;
    });
    prevFrame.srcdoc = previewDoc(state.plan, state.info, fontFaces);
  }
  const schedulePreview = () => { clearTimeout(prevTimer); prevTimer = setTimeout(refreshPreview, 120); };

  const counts = () => {
    const p = state.plan;
    const caps = p.heads.filter(h => h.kind === 'chapter').length + (p.keepFront ? 1 : 0);
    const secs = p.heads.filter(h => h.kind === 'section').length;
    return { caps, secs };
  };
  let sumEl = null;
  function updateSummary() {
    if (!sumEl) return;
    const c = counts();
    sumEl.innerHTML = `<b>${c.caps}</b> capítulo${c.caps === 1 ? '' : 's'}${c.secs ? ` · <b>${c.secs}</b> secciones` : ''} · ${fmt(state.a.totalWords)} palabras · ${state.a.numPages} páginas`;
  }

  // Controles reutilizables
  const sw = (checked, on) => { const i = el('input', { type: 'checkbox', role: 'switch' }); i.checked = !!checked; i.addEventListener('change', () => on(i.checked)); return el('span', { class: 'brc-sw' }, i, el('i')); };
  const toggleRow = (title, sub, checked, on) => el('div', { class: 'brc-row' }, el('label', {}, title, sub ? el('small', {}, sub) : null), sw(checked, on));
  const seg = (opts, cur, on) => {
    const wrap = el('div', { class: 'brc-seg', role: 'group' });
    const btns = opts.map(([v, l]) => el('button', { type: 'button', 'aria-pressed': String(cur === v), onclick: () => { cur = v; btns.forEach((b, i) => b.setAttribute('aria-pressed', String(opts[i][0] === v))); on(v); } }, l));
    wrap.append(...btns); return wrap;
  };
  const slider = (label, min, max, step, val, show, on) => {
    const out = el('output', {}, show(val));
    const r = el('input', { type: 'range', min, max, step, value: val, 'aria-label': label });
    r.addEventListener('input', () => { out.textContent = show(+r.value); on(+r.value); });
    return el('div', { class: 'brc-sl' }, el('div', {}, el('span', {}, label), out), r);
  };
  const section = (title, ...kids) => el('div', { class: 'brc-sec' }, el('h3', {}, title), ...kids);

  function capsTab() {
    const p = state.plan, a = state.a;
    const levels = [1, 2, 3].filter(L => p.heads.some(h => h.level === L));
    const body = el('div', { class: 'brc-body' });
    const list = el('div', { class: 'brc-sec' });
    const redraw = () => {
      list.replaceChildren(...p.heads.map(h => {
        const sel = el('select', { 'aria-label': 'Tipo de entrada' },
          ...[['chapter', 'Capítulo'], ['section', 'Sección'], ['text', 'Solo texto'], ['skip', 'Quitar']].map(([v, l]) => el('option', { value: v, selected: h.kind === v }, l)));
        const ti = el('input', { type: 'text', value: h.title, 'aria-label': 'Título', style: `padding-left:${10 + (h.level - 1) * 12}px` });
        const row = el('div', { class: 'brc-ch ' + h.kind }, sel, ti, el('span', { class: 'm' }, `p. ${h.page + 1} · ${fmt(h.words || 0)} pal.`));
        sel.addEventListener('change', () => { h.kind = sel.value; row.className = 'brc-ch ' + h.kind; updateSummary(); schedulePreview(); });
        ti.addEventListener('input', () => { h.title = ti.value; schedulePreview(); });
        return row;
      }));
    };
    redraw();
    const kids = [];
    if (a.source === 'none' || !p.heads.length) {
      kids.push(el('div', { class: 'brc-warn' }, 'No he encontrado títulos de capítulo en este PDF. Se creará un único capítulo; puedes dividirlo por páginas más abajo.'));
    }
    kids.push(section('Estructura',
      el('div', { class: 'brc-row' }, el('label', {}, 'Qué cuenta como capítulo', el('small', {}, `Detectado por ${({ outline: 'los marcadores del PDF', layout: 'el aspecto de los títulos', toc: 'el índice impreso', pages: 'bloques de páginas', none: '—' })[a.source] || '—'}`)),
        levels.length > 1 ? seg(levels.map(L => [L, 'Nivel ' + L]), p.chapterLevel, v => { p.chapterLevel = v; p.heads.forEach(h => { if (h.kind === 'chapter' || h.kind === 'section') h.kind = h.level <= v ? 'chapter' : 'section'; }); redraw(); updateSummary(); schedulePreview(); }) : null),
      toggleRow('Índice con secciones', 'Las secciones aparecen dentro de cada capítulo en el índice', p.navSections, v => { p.navSections = v; }),
      toggleRow('Título en MAYÚSCULAS → normal', 'Pasa «CAPÍTULO PRIMERO» a «Capítulo primero»', p.normalizeCaps, v => { p.normalizeCaps = v; schedulePreview(); }),
      info('frontWords') ? toggleRow('Conservar lo anterior al primer capítulo', `${fmt(a.frontWords)} palabras (dedicatoria, prólogo…)`, p.keepFront, v => { p.keepFront = v; updateSummary(); }) : null,
      info('frontWords') ? el('input', { type: 'text', value: p.frontTitle, 'aria-label': 'Título del inicio', oninput: e => { p.frontTitle = e.target.value; } }) : null,
      el('div', { class: 'brc-row' }, el('label', {}, 'Notas a pie de página'), el('select', { 'aria-label': 'Notas', onchange: e => { p.notes = e.target.value; } },
        ...[['end', 'Al final de cada capítulo'], ['inline', 'Dentro del texto'], ['drop', 'Quitarlas']].map(([v, l]) => el('option', { value: v, selected: p.notes === v }, l))))));
    if (a.warnings && a.warnings.length) kids.push(...a.warnings.map(w => el('div', { class: 'brc-warn' }, w)));
    kids.push(section(`Entradas detectadas (${p.heads.length})`, el('small', {}, 'Cambia el tipo, corrige un título o quita lo que no sea un capítulo de verdad.'), list));
    body.append(...kids.filter(Boolean));
    return body;
    function info(k) { return a[k] >= 60; }
  }

  function styleTab() {
    const p = state.plan, s = p.style;
    const upd = (k, v) => { s[k] = v; schedulePreview(); };
    const body = el('div', { class: 'brc-body' });
    const fontBtns = FONTS.map(f => el('button', { type: 'button', class: 'brc-font', 'aria-pressed': String(s.font === f.key), onclick: () => { s.font = f.key; fontBtns.forEach((b, i) => b.setAttribute('aria-pressed', String(FONTS[i].key === f.key))); schedulePreview(); } },
      el('b', { style: `font-family:${f.css}` }, f.label), el('span', {}, f.note)));
    body.append(
      section('Tipografía', el('div', { class: 'brc-fonts' }, ...fontBtns),
        el('small', {}, 'Las cuatro primeras se incrustan en el EPUB (regular y negrita), así que se ven igual en cualquier lector. «La del lector» deja que elijas la fuente al leer.'),
        slider('Tamaño', 80, 140, 5, s.fontScale, v => v + ' %', v => upd('fontScale', v)),
        slider('Interlineado', 1.1, 2.1, 0.05, s.lineHeight, v => v.toFixed(2), v => upd('lineHeight', v)),
        el('div', { class: 'brc-row' }, el('label', {}, 'Alineación'), seg([['justify', 'Justificado'], ['left', 'Izquierda']], s.align, v => upd('align', v))),
        toggleRow('Partir palabras con guiones', 'Evita huecos grandes al justificar', s.hyphens, v => upd('hyphens', v))),
      section('Párrafos',
        el('div', { class: 'brc-row' }, el('label', {}, 'Separación'), seg([['indent', 'Sangría'], ['spaced', 'Espacio']], s.paraMode, v => { s.paraMode = v; schedulePreview(); })),
        slider('Sangría', 0.5, 3, 0.1, s.indentEm, v => v.toFixed(1) + ' em', v => upd('indentEm', v)),
        slider('Espacio entre párrafos', 0.2, 2, 0.1, s.spaceEm, v => v.toFixed(1) + ' em', v => upd('spaceEm', v)),
        el('div', { class: 'brc-row' }, el('label', {}, 'Cambio de escena'), el('select', { 'aria-label': 'Cambio de escena', onchange: e => upd('scene', e.target.value) },
          ...[['stars', '∗ ∗ ∗'], ['rule', 'Línea'], ['blank', 'Espacio en blanco']].map(([v, l]) => el('option', { value: v, selected: s.scene === v }, l)))),
        toggleRow('Letra capital', 'Primera letra grande al empezar el capítulo', s.dropCap, v => upd('dropCap', v))),
      section('Márgenes',
        slider('Laterales', 0, 14, 1, s.marginSide, v => v + ' %', v => upd('marginSide', v)),
        slider('Superior', 0, 12, 1, s.marginTop, v => v + ' %', v => upd('marginTop', v)),
        slider('Inferior', 0, 12, 1, s.marginBottom, v => v + ' %', v => upd('marginBottom', v))),
      section('Títulos de capítulo',
        el('div', { class: 'brc-row' }, el('label', {}, 'Alineación'), seg([['center', 'Centrado'], ['left', 'Izquierda']], s.headAlign, v => upd('headAlign', v))),
        el('div', { class: 'brc-row' }, el('label', {}, 'Grosor'), seg([['bold', 'Negrita'], ['normal', 'Normal']], s.headWeight, v => upd('headWeight', v))),
        slider('Tamaño', 100, 260, 10, s.headScale, v => v + ' %', v => upd('headScale', v)),
        slider('Aire encima del título', 0, 40, 2, s.headSpace, v => v + ' %', v => upd('headSpace', v)),
        toggleRow('Todo en mayúsculas', null, s.headUpper, v => upd('headUpper', v)),
        toggleRow('Cada capítulo en página nueva', null, s.headBreak, v => upd('headBreak', v))),
      el('button', { class: 'brc-btn', onclick: () => { Object.assign(s, DEFAULT_STYLE); renderTab(); schedulePreview(); } }, 'Restablecer estilo'));
    return body;
  }

  function bookTab() {
    const p = state.plan;
    const body = el('div', { class: 'brc-body' });
    body.append(section('Datos del libro',
      el('label', {}, 'Título', el('input', { type: 'text', value: p.title, oninput: e => { p.title = e.target.value; } })),
      el('label', {}, 'Autor', el('input', { type: 'text', value: p.author, placeholder: 'Sin autor', oninput: e => { p.author = e.target.value; } })),
      el('div', { class: 'brc-row' }, el('label', {}, 'Idioma', el('small', {}, 'Afecta a guiones, separación de palabras y al índice'),),
        el('select', { 'aria-label': 'Idioma', onchange: e => { p.lang = e.target.value; schedulePreview(); } }, ...LANGS.map(([v, l]) => el('option', { value: v, selected: p.lang === v }, l))))),
      section('Portada',
        toggleRow('Usar la primera página como portada', 'Se genera una imagen con la página 1 del PDF', p.useCover, v => { p.useCover = v; }),
        toggleRow('Quitar el texto de esa página', 'Evita que el título salga dos veces', p.dropCoverText, v => { p.dropCoverText = v; })),
      section('Qué se ha limpiado',
        el('small', {}, `${state.a.removedHF || 0} cabeceras y pies de página · ${state.a.tocPages.length} páginas de índice impreso · ${state.a.numPages} páginas leídas`),
        el('small', {}, 'Las imágenes del PDF no se incluyen: el EPUB es solo texto con su estructura.')));
    return body;
  }

  let tabBody = null, tabsBar = null;
  function renderTab() {
    tabBody.replaceChildren(state.tab === 'caps' ? capsTab() : state.tab === 'style' ? styleTab() : bookTab());
    [...tabsBar.children].forEach(b => b.setAttribute('aria-selected', String(b.dataset.t === state.tab)));
    root.classList.toggle('showprev', state.tab === 'prev');
  }

  async function create() {
    const s = state.plan.style;
    await state.coverP;
    const fonts = await loadFont(s.font).catch(() => []);
    const cover = state.plan.useCover ? state.cover : null;
    const out = buildEpub(state.a, state.plan, window.fflate, { fonts, cover });
    const base = (state.plan.title || state.fileName || 'libro').replace(/[^\p{L}\p{N} ._-]+/gu, '').trim() || 'libro';
    return { name: base + '.epub', bytes: out.bytes, chapters: out.chapters, words: out.words };
  }

  function showReview() {
    root.className = 'brc'; root.replaceChildren(header(state.fileName));
    tabsBar = el('div', { class: 'brc-tabs', role: 'tablist' },
      ...[['caps', 'Capítulos'], ['style', 'Estilo'], ['book', 'Libro'], ['prev', 'Vista previa']].map(([t, l]) => el('button', { class: 'brc-tab' + (t === 'prev' ? ' prev' : ''), role: 'tab', 'data-t': t, onclick: () => { state.tab = t; renderTab(); if (t === 'prev') schedulePreview(); } }, l)));
    tabBody = el('div', { class: 'brc-scroll', style: 'flex:1;min-height:0' });
    const pane = el('div', { class: 'brc-col brc-pane' }, tabBody);
    prevFrame = el('iframe', { title: 'Vista previa', sandbox: '' });
    const prev = el('div', { class: 'brc-col brc-prev' }, el('div', { class: 'brc-phone' }, prevFrame));
    sumEl = el('div', { class: 'brc-sum' });
    const msg = el('div', { class: 'brc-sum', role: 'status', style: 'display:none' });
    const mk = (label, pri, fn) => { const b = el('button', { class: 'brc-btn' + (pri ? ' pri' : '') }, label); b.addEventListener('click', async () => { if (state.busy) return; state.busy = true; [...root.querySelectorAll('.brc-foot .brc-btn')].forEach(x => x.disabled = true); sumEl.style.display = 'none'; msg.style.display = ''; msg.textContent = 'Creando el EPUB…'; try { await new Promise(r => setTimeout(r, 30)); await fn(); } catch (e) { console.error(e); msg.textContent = 'No se pudo crear el EPUB: ' + (e && e.message ? e.message : e); state.busy = false; [...root.querySelectorAll('.brc-foot .brc-btn')].forEach(x => x.disabled = false); return; } state.busy = false; [...root.querySelectorAll('.brc-foot .brc-btn')].forEach(x => x.disabled = false); sumEl.style.display = ''; msg.style.display = 'none'; }); return b; };
    const foot = el('div', { class: 'brc-foot' }, sumEl, msg,
      mk('Descargar EPUB', false, async () => {
        const r = await create();
        const url = URL.createObjectURL(new Blob([r.bytes], { type: 'application/epub+zip' }));
        const a = el('a', { href: url, download: r.name }); document.body.append(a); a.click(); a.remove(); setTimeout(() => URL.revokeObjectURL(url), 4000);
      }),
      opts.onAdd ? mk('Añadir a la biblioteca', true, async () => { const r = await create(); await opts.onAdd(r.name, r.bytes); close(true); }) : null,
      el('button', { class: 'brc-btn', onclick: () => showStart() }, 'Otro PDF'));
    root.append(tabsBar, el('div', { class: 'brc-main' }, pane, prev), foot);
    state.tab = 'caps';
    renderTab(); updateSummary(); schedulePreview();
    window.__brcState = state;
  }

  showStart();
  const onKey = e => { if (e.key === 'Escape') { document.removeEventListener('keydown', onKey); close(false); } };
  document.addEventListener('keydown', onKey);
  return { close, root, state };
}

// Puente para la app (lo llama bridge.js): open(optsJson, cb). cb(1) = hay un EPUB para añadir
// (nombre y bytes en window.__brConvRes, como texto latin1); cb(0) = se cerró sin añadir.
export function bridge() {
  return {
    open(optsJson, cb) {
      const o = JSON.parse(optsJson || '{}');
      return open({
        dark: o.dark !== false, colors: o.colors,
        onAdd: async (name, bytes) => {
          let s = '';
          for (let i = 0; i < bytes.length; i += 0x8000) s += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
          window.__brConvRes = { name, data: s };
          cb(1);
        },
        onClose: added => { if (!added) cb(0); },
      });
    },
  };
}
