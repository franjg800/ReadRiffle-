// Motor de análisis del conversor PDF → EPUB de Book Room.
//
// Un PDF no guarda capítulos ni párrafos: solo trozos de texto colocados por coordenadas. Este
// módulo reconstruye la estructura a partir de la geometría y de las fuentes:
//   1. Lee cada página con pdf.js (texto, posición, tamaño, negrita/cursiva).
//   2. Detecta columnas, agrupa el texto en líneas y quita cabeceras, pies y números de página.
//   3. Junta las líneas en párrafos (sangría, huecos, guiones de partir palabra, diálogos…).
//   4. Encuentra los capítulos: primero los marcadores del PDF, si no por el aspecto de los
//      encabezados (tamaño, negrita, "Capítulo N"…) y si no por el índice impreso.
// El resultado (`Analysis`) lo consume epub.js para escribir el libro con las opciones elegidas.

const LIGATURES = { 'ﬁ': 'fi', 'ﬂ': 'fl', 'ﬀ': 'ff', 'ﬃ': 'ffi', 'ﬄ': 'ffl', 'ﬅ': 'st', 'ﬆ': 'st' };
const SOFT = /[­]/g;
const KW_CHAPTER = /^(cap[ií]tulo|cap\.|chapter)\s+([0-9]+|[ivxlcdm]+|uno|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|once|doce|trece|catorce|quince|one|two|three|four|five|six|seven|eight|nine|ten)\b/i;
const KW_PART = /^(parte|part|libro|book|tomo|volumen|volume|acto|act)\s+([0-9]+|[ivxlcdm]+|uno|dos|tres|cuatro|cinco|primero|segundo|tercero|one|two|three|four|five|first|second|third)\b/i;
const KW_SPECIAL = /^(pr[oó]logo|prologue|prefacio|preface|pr[eé]face|ep[ií]logo|epilogue|introducci[oó]n|introduction|conclusi[oó]n|conclusions?|agradecimientos|acknowledg(e)?ments|dedicatoria|ap[eé]ndices?|appendix|anexos?|bibliograf[ií]a|bibliography|glosario|glossary|nota del autor|nota del traductor|nota preliminar|sobre el autor|about the author|pr[oó]logo a la edici[oó]n)\s*$/i;
const KW_TOC = /^(([ií]ndice|contenidos?|tabla de contenidos?|sumario|table of contents|contents)\s*)$/i;
const PAGE_RE = /^\s*[-–—‒·•]?\s*(\d{1,4}|[ivxlcdm]{1,7})\s*[-–—‒·•]?\s*$|^\s*(p[aá]gina|page|p[aá]g\.?|pp?\.)\s*\d+(\s*(de|of|\/)\s*\d+)?\s*$|^\s*\d+\s*(\/|de|of)\s*\d+\s*$/i;
const SCENE_RE = /^\s*([*·•∗✱◦_~–—=#-]\s*){2,}$/;
const BULLET_RE = /^[•◦▪●■□·‣⁃]\s*/;
const TERMINAL = /[.!?…:;»”"’')\]]\s*$/;
const SENT_END = /[.!?…»”"’')\]]\s*$/;
const DASH_START = /^[—–―]\s?[^\s—–―]/;

const STOP = {
  es: 'el la los las un una unos unas de del y que en es se no por con para su al lo como más pero sus le ya o este sí porque esta entre cuando muy sin sobre también me hasta hay donde quien desde todo nos durante todos uno les ni contra otros ese eso ante ellos e esto mí antes algunos qué unos yo otro otras otra él tanto esa estos mucho quienes nada muchos cual poco ella estar estas algunas algo nosotros mi mis tú te ti tu tus ellas'.split(' '),
  en: 'the of and to a in is that it was for on are as with his they at be this from have or by one had not but what all were when we there can an your which their said if do will each about how up out them then she many some so these would other into has more her two like him see time could no make than first been its who now people my made over did down only way find use may water long little very after words called just where most know'.split(' '),
  fr: 'le la les un une des du de et est en que qui dans pour pas sur au avec ce il elle ne se son sa ses plus par mais ou nous vous ils elles je tu on été être avoir fait comme tout cette aux leur ont sont très aussi bien sans'.split(' '),
  pt: 'o a os as um uma uns umas de do da dos das e que em é se não por com para seu sua ao como mais mas seus suas foi já ou este esta entre quando muito sem sobre também até onde quem desde todo nos durante todos'.split(' '),
  de: 'der die das ein eine und ist in zu den von mit sich des auf für nicht als auch es an dem werden aus er hat dass sie nach wird bei einer um am sind noch wie einem über einen so zum war haben nur oder aber vor zur bis mehr durch man sein wurde sei'.split(' '),
  it: 'il lo la i gli le un una e di che in è per con non si da come più ma ha sono del della dei delle al alla ai alle anche se questo questa nel nella tra fra quando molto suo sua sui sulle'.split(' '),
};

const median = a => { if (!a.length) return 0; const s = [...a].sort((x, y) => x - y); const m = s.length >> 1; return s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2; };
const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
const norm = s => s.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/[^a-z0-9ñ ]+/g, ' ').replace(/\s+/g, ' ').trim();
const words = s => (s.match(/\S+/g) || []).length;
/** «C A P Í T U L O» (interletraje ancho) → «CAPÍTULO». Los huecos dobles separan palabras. */
function collapseLetterSpacing(s) {
  const t = s.trim();
  if (t.length < 5) return s;
  const parts = t.split(/ {2,}/);
  const ok = p => { const tk = p.split(' '); return tk.length >= 3 && tk.filter(x => x.length === 1).length >= tk.length * 0.8; };
  if (!parts.every(p => p.length <= 1 || ok(p) || /^\S{1,3}$/.test(p))) return s;
  if (!parts.some(ok)) return s;
  return parts.map(p => (ok(p) ? p.replace(/ /g, '') : p)).join(' ');
}
const cleanText = s => s.replace(/[ﬁﬂﬀﬃﬄﬅﬆ]/g, c => LIGATURES[c]).replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F​﻿]/g, '').replace(/ /g, ' ');

function titleSimilarity(a, b) {
  const x = norm(a), y = norm(b);
  if (!x || !y) return 0;
  if (x === y) return 1;
  if ((x.length >= 4 && y.includes(x)) || (y.length >= 4 && x.includes(y))) return 0.95;
  const A = new Set(x.split(' ')), B = new Set(y.split(' '));
  let inter = 0; for (const w of A) if (B.has(w)) inter++;
  return inter / Math.max(A.size, B.size);
}

// --------------------------------------------------------------------------------------------
// 1. Lectura de páginas
// --------------------------------------------------------------------------------------------

function fontInfo(page, fontName, style) {
  let name = '';
  try { const f = page.commonObjs.get(fontName); name = (f && (f.name || f.fallbackName)) || ''; if (f && f.bold) name += ' bold'; if (f && f.italic) name += ' italic'; } catch (e) { /* aún no cargada */ }
  const nm = name.replace(/^[A-Z]{6}\+/, '');
  const bold = /bold|black|heavy|semibold|demi|negrita|\bbd\b|-bd|extrabold/i.test(nm);
  const italic = /italic|oblique|kursiv|cursiva|slanted|-it\b|\bit\b|-ital/i.test(nm);
  const mono = /mono|courier|consolas|typewriter|menlo/i.test(nm) || (style && /monospace/i.test(style.fontFamily || ''));
  return { name: nm, bold, italic, mono };
}

async function readPages(pdfjs, doc, onProgress, isCancelled) {
  const n = doc.numPages;
  const fonts = new Map();
  const pages = [];
  for (let p = 1; p <= n; p++) {
    if (isCancelled && isCancelled()) throw new Error('Cancelado');
    const page = await doc.getPage(p);
    const vp = page.getViewport({ scale: 1 });
    const tc = await page.getTextContent();
    const need = Object.keys(tc.styles).filter(f => !fonts.has(f));
    if (need.length) {
      try { await page.getOperatorList(); } catch (e) { /* seguimos sin nombres */ }
      for (const f of need) fonts.set(f, fontInfo(page, f, tc.styles[f]));
    }
    const items = [];
    let rotated = 0;
    for (const it of tc.items) {
      if (typeof it.str !== 'string' || !it.str.length) continue;
      const tr = pdfjs.Util.transform(vp.transform, it.transform);
      const size = Math.hypot(tr[2], tr[3]);
      if (size < 1) continue;
      if (Math.abs(tr[1]) > 0.35 * Math.abs(tr[0]) + 0.001) { if (it.str.trim()) rotated++; continue; }
      const sx = Math.hypot(it.transform[0], it.transform[1]) || 1;
      const w = it.width * (Math.hypot(tr[0], tr[1]) / sx);
      const f = fonts.get(it.fontName) || { bold: false, italic: false, mono: false, name: '' };
      items.push({ s: collapseLetterSpacing(cleanText(it.str)), x: tr[4], y: tr[5], w, size, b: f.bold, i: f.italic, mono: f.mono, font: f.name });
    }
    pages.push({ index: p - 1, w: vp.width, h: vp.height, vt: vp.transform, items, rotated });
    page.cleanup();
    onProgress(p, n);
    if (p % 8 === 0) await new Promise(r => setTimeout(r, 0));
  }
  return pages;
}

// --------------------------------------------------------------------------------------------
// 2. Columnas, líneas
// --------------------------------------------------------------------------------------------

function detectGutter(page) {
  const its = page.items.filter(i => i.s.trim());
  if (its.length < 24) return null;
  let xMin = Infinity, xMax = -Infinity;
  for (const i of its) { xMin = Math.min(xMin, i.x); xMax = Math.max(xMax, i.x + i.w); }
  const W = xMax - xMin;
  if (W < page.w * 0.5) return null;
  const narrow = its.filter(i => i.w < W * 0.58 && i.size < 40);
  if (narrow.length < 16) return null;
  const bins = new Int32Array(Math.ceil(W) + 2);
  for (const i of narrow) {
    const a = Math.max(0, Math.floor(i.x - xMin)), b = Math.min(bins.length - 1, Math.ceil(i.x + i.w - xMin));
    for (let k = a; k <= b; k++) bins[k]++;
  }
  const gutThr = Math.max(1, Math.round(narrow.length * 0.025));
  const lo = Math.floor(W * 0.3), hi = Math.ceil(W * 0.7);
  let best = null, runStart = -1;
  for (let k = lo; k <= hi + 1; k++) {
    const empty = k <= hi && bins[k] <= gutThr;
    if (empty && runStart < 0) runStart = k;
    if (!empty && runStart >= 0) { const len = k - runStart; if (len >= Math.max(8, page.w * 0.014) && (!best || len > best.len)) best = { a: runStart, len }; runStart = -1; }
  }
  if (!best) return null;
  const g0 = xMin + best.a, g1 = g0 + best.len, gc = (g0 + g1) / 2;
  let left = 0, right = 0;
  for (const i of narrow) { if (i.x + i.w / 2 < gc) left += i.s.length; else right += i.s.length; }
  const tot = left + right;
  if (left < tot * 0.25 || right < tot * 0.25) return null;
  return { g0, g1, gc };
}

function groupLines(items, pageIndex, col) {
  const sorted = [...items].sort((a, b) => a.y - b.y || a.x - b.x);
  const groups = [];
  for (const it of sorted) {
    let g = groups.length ? groups[groups.length - 1] : null;
    if (g) {
      const tol = 0.42 * Math.max(it.size, g.size);
      if (Math.abs(it.y - g.y) <= tol) { g.items.push(it); if (it.size > g.size * 1.15 && it.s.trim().length > 1) { /* conservar la base del texto principal */ } continue; }
    }
    groups.push({ y: it.y, size: it.size, items: [it] });
  }
  const lines = [];
  for (const g of groups) {
    // Tamaño y base dominantes: los del texto con más caracteres.
    const bySize = new Map();
    for (const it of g.items) { const k = Math.round(it.size * 2) / 2; bySize.set(k, (bySize.get(k) || 0) + it.s.trim().length); }
    let size = g.size, bestN = -1;
    for (const [k, c] of bySize) if (c > bestN) { bestN = c; size = k; }
    const main = g.items.filter(i => Math.abs(i.size - size) < 1.2);
    const yb = main.length ? median(main.map(i => i.y)) : g.y;
    g.items.sort((a, b) => a.x - b.x);
    const runs = [];
    let prevEnd = null, prevSize = size, text = '';
    // Texto con letras separadas (interletraje ancho en títulos): los huecos entre letras no son espacios.
    const nonEmpty = g.items.filter(i => i.s.trim());
    const letterSpaced = nonEmpty.length >= 4 && nonEmpty.filter(i => i.s.trim().length <= 1).length >= nonEmpty.length * 0.6;
    let spaceGap = 0.16 * size;
    if (letterSpaced) {
      const gaps = [];
      for (let k = 1; k < nonEmpty.length; k++) gaps.push(nonEmpty[k].x - (nonEmpty[k - 1].x + nonEmpty[k - 1].w));
      spaceGap = Math.max(median(gaps.filter(x => x > -1)) * 2.2, 0.55 * size);
    }
    const push = (t, b, i, sup, mono) => {
      if (!t) return;
      const last = runs[runs.length - 1];
      if (last && last.b === b && last.i === i && last.sup === sup && last.mono === mono) last.t += t; else runs.push({ t, b, i, sup, mono });
    };
    for (const it of g.items) {
      const sup = it.size < size * 0.78 && it.y < yb - size * 0.12 && it.s.trim().length <= 4;
      let s = it.s;
      if (prevEnd !== null) {
        const gap = it.x - prevEnd;
        const dashEdge = /[—–]$/.test(text) || /^[—–]/.test(s);
        const needs = gap > (letterSpaced ? spaceGap : (dashEdge ? 0.4 : 0.16) * Math.min(it.size, prevSize)) && !/\s$/.test(text) && !/^\s/.test(s);
        if (needs) { push(' ', false, false, false, false); text += ' '; }
      }
      push(s, it.b, it.i, sup, it.mono);
      text += s;
      prevEnd = it.x + it.w; prevSize = it.size;
    }
    // Compactar espacios dentro y en los bordes de las partes.
    for (const r of runs) r.t = r.t.replace(/[ \t]+/g, ' ');
    while (runs.length && !runs[0].t.trim()) runs.shift();
    while (runs.length && !runs[runs.length - 1].t.trim()) runs.pop();
    if (!runs.length) continue;
    runs[0].t = runs[0].t.replace(/^\s+/, ''); runs[runs.length - 1].t = runs[runs.length - 1].t.replace(/\s+$/, '');
    const plain = runs.map(r => r.t).join('').replace(/\s+/g, ' ').trim();
    if (!plain) continue;
    let chars = 0, bold = 0, ital = 0, mono = 0;
    for (const r of runs) { const l = r.t.trim().length; chars += l; if (r.b) bold += l; if (r.i) ital += l; if (r.mono) mono += l; }
    const first = g.items.find(i => i.s.trim()) || g.items[0];
    const lastIt = g.items[g.items.length - 1];
    lines.push({
      page: pageIndex, col, yb, size, x0: first.x, x1: lastIt.x + lastIt.w, runs, text: plain,
      bold: chars ? bold / chars : 0, ital: chars ? ital / chars : 0, mono: chars ? mono / chars : 0, chars,
    });
  }
  return lines;
}

/** Líneas de una página en orden de lectura (con columnas). */
function pageLines(page) {
  const its = page.items.filter(i => i.s.length);
  const gut = detectGutter(page);
  if (!gut) { const ls = groupLines(its, page.index, 0); ls.sort((a, b) => a.yb - b.yb || a.x0 - b.x0); return { lines: ls, cols: 1, gutter: null }; }
  const span = [], left = [], right = [];
  for (const i of its) {
    if (i.x < gut.g0 - 2 && i.x + i.w > gut.g1 + 2 && i.s.trim().length > 0) span.push(i);
    else if (i.x + i.w / 2 < gut.gc) left.push(i); else right.push(i);
  }
  const spanLines = groupLines(span, page.index, 0).sort((a, b) => a.yb - b.yb);
  const L = groupLines(left, page.index, 1), R = groupLines(right, page.index, 2);
  const out = [];
  const edges = [-Infinity, ...spanLines.map(l => l.yb), Infinity];
  for (let k = 0; k < edges.length - 1; k++) {
    const lo = edges[k], hi = edges[k + 1];
    const inSlice = ls => ls.filter(l => l.yb > lo + 0.01 && l.yb < hi - 0.01).sort((a, b) => a.yb - b.yb);
    out.push(...inSlice(L), ...inSlice(R));
    if (k < spanLines.length) out.push(spanLines[k]);
  }
  return { lines: out, cols: 2, gutter: gut };
}

// --------------------------------------------------------------------------------------------
// 3. Estadísticas del cuerpo, cabeceras y pies, índice impreso
// --------------------------------------------------------------------------------------------

function bodyStats(pages) {
  const bySize = new Map();
  const bySizeFont = new Map();
  for (const p of pages) for (const l of p.lines) {
    const k = Math.round(l.size * 2) / 2;
    bySize.set(k, (bySize.get(k) || 0) + l.chars);
  }
  let body = 10, best = -1;
  for (const [k, c] of bySize) if (c > best) { best = c; body = k; }
  const deltas = [];
  for (const p of pages) {
    let prev = null;
    for (const l of p.lines) {
      if (prev && prev.col === l.col && Math.abs(l.size - body) < 1 && Math.abs(prev.size - body) < 1) {
        const d = l.yb - prev.yb;
        if (d > 0 && d < body * 2.4) deltas.push(d);
      }
      prev = l;
    }
  }
  const pitch = median(deltas) || body * 1.3;
  return { body, pitch };
}

function removeHeadersFooters(pages, st) {
  const n = pages.length;
  const topKeys = new Map(), botKeys = new Map();
  const key = t => norm(t.replace(/\d+/g, '#')).replace(/#+/g, '#');
  const zone = (p) => {
    const byY = [...p.lines].sort((a, b) => a.yb - b.yb);
    const top = byY.filter(l => l.yb < p.h * 0.15).slice(0, 2);
    const bot = byY.filter(l => l.yb > p.h * 0.86).slice(-2);
    return { top, bot };
  };
  for (const p of pages) {
    const { top, bot } = zone(p);
    for (const l of top) { const k = key(l.text); if (k) topKeys.set(k, (topKeys.get(k) || 0) + 1); }
    for (const l of bot) { const k = key(l.text); if (k) botKeys.set(k, (botKeys.get(k) || 0) + 1); }
  }
  const thr = n <= 8 ? 2 : Math.max(3, Math.ceil(n * 0.12));
  // Cabeceras que cambian con el capítulo o alternan entre páginas pares e impares («2 CAPÍTULO 1»,
  // «Título del libro 3»): no se repiten lo bastante en todo el libro, pero sí en páginas cercanas y
  // a la misma altura.
  const zones = pages.map(zone);
  const near = (idx, k, y, which) => {
    for (let d = -3; d <= 3; d++) {
      if (!d || idx + d < 0 || idx + d >= n) continue;
      if (zones[idx + d][which].some(l => key(l.text) === k && Math.abs(l.yb - y) <= 2.5)) return true;
    }
    return false;
  };
  let removed = 0;
  for (const [pi, p] of pages.entries()) {
    const { top, bot } = zones[pi];
    const drop = new Set();
    for (const l of top) {
      const k = key(l.text);
      if (PAGE_RE.test(l.text) || (k && topKeys.get(k) >= thr) || (k && l.chars < 90 && near(pi, k, l.yb, 'top')) || (l.size < st.body * 0.9 && l.chars < 90 && l.yb < p.h * 0.1)) drop.add(l);
    }
    for (const l of bot) {
      const k = key(l.text);
      if (PAGE_RE.test(l.text) || (k && botKeys.get(k) >= thr) || (k && l.chars < 90 && near(pi, k, l.yb, 'bot')) || (l.size < st.body * 0.9 && l.chars < 90 && l.yb > p.h * 0.92)) drop.add(l);
    }
    if (drop.size) { p.lines = p.lines.filter(l => !drop.has(l)); removed += drop.size; }
  }
  return removed;
}

/** Marca como índice impreso las páginas cuyas líneas acaban casi todas en un número de página. */
function findPrintedToc(pages) {
  const TRAIL = /(?:\.{2,}|·{2,}|…+|\s{2,}|\s)\s*(\d{1,4}|[ivxlc]{1,6})\s*$/i;
  const entries = [];
  const tocPages = [];
  for (const p of pages) {
    const ls = p.lines;
    if (ls.length < 4) continue;
    const withNum = ls.filter(l => TRAIL.test(l.text) && l.text.length > 4 && !PAGE_RE.test(l.text) && l.chars < 140);
    const hasTitle = ls.slice(0, 4).some(l => KW_TOC.test(l.text.trim()));
    const ratio = withNum.length / ls.length;
    if ((ratio >= 0.6 && withNum.length >= 5) || (hasTitle && withNum.length >= 4 && ratio >= 0.4)) {
      tocPages.push(p.index);
      for (const l of withNum) {
        const m = l.text.match(TRAIL);
        let title = l.text.slice(0, m.index).replace(/[.·…\s]+$/, '').trim();
        if (title.length >= 2) entries.push({ title, page: m[1], pdfPage: p.index });
      }
    }
  }
  return { tocPages, entries };
}

// --------------------------------------------------------------------------------------------
// 4. Encabezados
// --------------------------------------------------------------------------------------------

function isCentered(l, ref) {
  const c = (l.x0 + l.x1) / 2, rc = (ref.left + ref.right) / 2;
  return Math.abs(c - rc) <= 0.035 * (ref.right - ref.left) && l.x0 - ref.left > 0.06 * (ref.right - ref.left);
}

function refFor(page, line, doc) {
  return page.refs[line.col] || page.refs[0] || doc.ref;
}

function computeRefs(pages, st) {
  // Margen izquierdo y derecho del cuerpo, por página y columna.
  const docL = [], docR = [];
  for (const p of pages) {
    p.refs = {};
    for (const col of [0, 1, 2]) {
      const ls = p.lines.filter(l => l.col === col && Math.abs(l.size - st.body) < 1 && l.chars > 20);
      if (ls.length < 4) continue;
      const cnt = new Map();
      for (const l of ls) { const k = Math.round(l.x0); cnt.set(k, (cnt.get(k) || 0) + 1); }
      let left = ls[0].x0, bc = -1;
      for (const [k, c] of cnt) if (c > bc || (c === bc && k < left)) { bc = c; left = k; }
      const xs = ls.map(l => l.x1).sort((a, b) => a - b);
      const right = xs[Math.floor(xs.length * 0.92)];
      p.refs[col] = { left, right };
      if (col === 0) { docL.push(left); docR.push(right); }
    }
  }
  let dl = median(docL), dr = median(docR);
  if (!docL.length) {
    const all = pages.flatMap(p => p.lines.filter(l => Math.abs(l.size - st.body) < 1));
    dl = all.length ? median(all.map(l => l.x0)) : 40; dr = all.length ? median(all.map(l => l.x1)) : 500;
  }
  return { left: dl, right: dr };
}

function classifyHeadings(pages, st, docRef) {
  const body = st.body, pitch = st.pitch;
  const cands = [];
  for (const p of pages) {
    const ls = p.lines;
    for (let i = 0; i < ls.length; i++) {
      const l = ls[i];
      if (l.toc) continue;
      const prev = ls[i - 1], next = ls[i + 1];
      const gapA = prev && prev.col === l.col ? (l.yb - prev.yb) / pitch : 3;
      const gapB = next && next.col === l.col ? (next.yb - l.yb) / pitch : 3;
      const ref = p.refs[l.col] || p.refs[0] || docRef;
      const w = words(l.text);
      const ratio = l.size / body;
      if (l.chars > 140 || w > 18 || l.mono > 0.5) continue;
      const alpha = l.text.replace(/[^A-Za-zÁÉÍÓÚÜÑáéíóúüñ]/g, '');
      const caps = alpha.length >= 4 && alpha === alpha.toUpperCase();
      const centered = isCentered(l, ref);
      const isolated = gapA >= 1.35 || gapB >= 1.35 || !prev || !next;
      const endsPunct = /[,;:]$/.test(l.text) || (/[.!?…]$/.test(l.text) && !/^\s*(\d+(\.\d+)*|[IVXLC]+)[.)]\s/.test(l.text) && !KW_CHAPTER.test(l.text));
      let score = 0, kind = '';
      const kwCh = KW_CHAPTER.test(l.text) && w <= 12;
      const kwPart = KW_PART.test(l.text) && w <= 10;
      const kwSp = KW_SPECIAL.test(l.text.trim());
      if (kwCh && (ratio >= 1.04 || l.bold > 0.7 || centered || isolated)) { score = 3; kind = 'cap'; }
      else if (kwPart && (ratio >= 1.04 || l.bold > 0.7 || centered || isolated)) { score = 3; kind = 'part'; }
      else if (kwSp && (ratio >= 1.0 || l.bold > 0.7 || centered || isolated)) { score = 2.5; kind = 'special'; }
      else if (ratio >= 1.18 && !endsPunct && w <= 14 && l.text.length >= 2) { score = 2; kind = 'size'; }
      else if (l.bold > 0.8 && ratio >= 0.95 && w <= 12 && !endsPunct && isolated && l.text.length >= 3) { score = 1.4; kind = 'bold'; }
      else if (/^\s*(\d{1,2}(\.\d{1,2}){0,2}[.)]?|[IVXLC]{1,6}[.)])\s+\S/.test(l.text) && (l.bold > 0.6 || ratio >= 1.04) && w <= 12 && !endsPunct && isolated) { score = 1.6; kind = 'num'; }
      else if (/^(?:[IVXLCDM]{1,8}|\d{1,3})[.)]?$/.test(l.text.trim()) && (ratio >= 1.25 || (centered && l.bold > 0.5 && isolated))) { score = 1.5; kind = 'numonly'; }
      else if (caps && w <= 10 && (centered || (isolated && ratio >= 1.0)) && !endsPunct && l.text.length >= 4) { score = 1.3; kind = 'caps'; }
      else if (centered && isolated && ratio >= 1.08 && l.ital < 0.5 && !endsPunct && w <= 10 && l.text.length >= 3) { score = 1.2; kind = 'center'; }
      if (score > 0) cands.push({ line: l, page: p, score, kind, caps, centered, isolated, ratio });
    }
  }
  return cands;
}

/** Une candidatos que son partes del mismo título (p. ej. «CAPÍTULO 1» y «El regreso» debajo). */
function groupCandidates(cands, st, pages) {
  const groups = [];
  const byLine = new Map(cands.map(c => [c.line, c]));
  const used = new Set();
  for (const p of pages) {
    const ls = p.lines;
    for (let i = 0; i < ls.length; i++) {
      const c = byLine.get(ls[i]);
      if (!c || used.has(ls[i])) continue;
      const grp = [c]; used.add(ls[i]);
      let j = i + 1;
      while (j < ls.length) {
        const n = byLine.get(ls[j]);
        const prev = grp[grp.length - 1].line;
        if (!n || used.has(ls[j]) || ls[j].col !== prev.col) break;
        const gap = (ls[j].yb - prev.yb);
        if (gap > Math.max(prev.size, ls[j].size) * 2.6) break;
        // Dos líneas del mismo título: tamaños parecidos, o una es «Capítulo N»/número y la otra el nombre.
        const similar = Math.abs(ls[j].size - prev.size) <= prev.size * 0.2;
        const pairKw = ['cap', 'part', 'numonly'].includes(grp[0].kind) || ['cap', 'part', 'numonly'].includes(n.kind);
        if (!similar && !pairKw) break;
        grp.push(n); used.add(ls[j]); j++;
      }
      // El título «Capítulo 1» sin nombre debajo puede tener el nombre en una línea normal justo después.
      const last = grp[grp.length - 1];
      if (['cap', 'part', 'numonly'].includes(grp[0].kind) && grp.length === 1) {
        const nx = ls[i + 1];
        if (nx && nx.col === last.line.col && (nx.yb - last.line.yb) < last.line.size * 2.4 && nx.chars < 90 && !TERMINAL.test(nx.text) && (nx.size >= st.body * 0.98) && (nx.bold > 0.6 || nx.size > st.body * 1.1 || nx.text === nx.text.toUpperCase()) && !byLine.has(nx)) {
          grp.push({ line: nx, page: last.page, score: 1, kind: 'sub', caps: false, centered: false, isolated: true, ratio: nx.size / st.body });
          used.add(nx);
        }
      }
      groups.push(grp);
    }
  }
  return groups;
}

function groupTitle(grp) {
  const fixDigits = t => { let o = t; for (let i = 0; i < 3; i++) o = o.replace(/(^|\s)(\d) (?=\d(\s|$))/g, '$1$2'); return o; };
  const parts = grp.map(c => fixDigits(c.line.text.replace(/\s+/g, ' ').trim()));
  if (parts.length === 1) return parts[0];
  const first = parts[0];
  const numish = /^(?:(cap[ií]tulo|cap\.|chapter|parte|part|libro|book)\s+)?(\d{1,3}|[IVXLCDM]{1,8}|uno|dos|tres|cuatro|cinco|one|two|three|four|five)[.:)]?$/i.test(first);
  if (numish) return `${first.replace(/[.:]$/, '')}. ${parts.slice(1).join(' ')}`;
  // Título largo partido en varias líneas.
  return parts.join(' ');
}

function titleCaseIfCaps(t) {
  const alpha = t.replace(/[^A-Za-zÁÉÍÓÚÜÑáéíóúüñ]/g, '');
  if (alpha.length < 4 || alpha !== alpha.toUpperCase()) return t;
  const small = new Set(['de', 'del', 'la', 'las', 'el', 'los', 'y', 'e', 'o', 'u', 'a', 'en', 'con', 'por', 'para', 'al', 'un', 'una', 'the', 'of', 'and', 'in', 'on', 'to', 'for']);
  const w = t.toLowerCase().split(/(\s+)/);
  let first = true;
  return w.map(x => {
    if (/^\s+$/.test(x) || !x) return x;
    const isRoman = /^[ivxlcdm]+[.:)]?$/i.test(x) && x.length <= 6 && !small.has(x);
    const out = (!first && small.has(x)) ? x : (isRoman && /^[IVXLCDM]+/.test(x.toUpperCase()) && x.length > 1 && !/[aeiou]/i.test(x.replace(/[ivxlcdm]/gi, '')) && !['mi', 'di', 'li', 'mil'].includes(x) ? x.toUpperCase() : x.charAt(0).toUpperCase() + x.slice(1));
    first = false; return out;
  }).join('');
}

// --------------------------------------------------------------------------------------------
// 5. Párrafos
// --------------------------------------------------------------------------------------------

function joinRuns(prevRuns, nextRuns) {
  const a = prevRuns, b = nextRuns.map(r => ({ ...r }));
  const last = a[a.length - 1];
  const lt = last.t;
  const firstChar = (b[0].t.match(/\S/) || [''])[0];
  const hy = lt.match(/([A-Za-zÁÉÍÓÚÜÑáéíóúüñ]{1,})([‐‑­-])$/);
  if (hy && /[a-záéíóúüñ]/.test(firstChar)) {
    // Palabra partida por el final de línea: se une sin guion.
    last.t = lt.slice(0, -1);
    b[0].t = b[0].t.replace(/^\s+/, '');
  } else if (/[‐‑­-]$/.test(lt) && /[A-Za-z0-9ÁÉÍÓÚÜÑ]/.test(firstChar) && hy) {
    b[0].t = b[0].t.replace(/^\s+/, '');
  } else if (/(^|\s)[—–]$/.test(lt) && /\S/.test(firstChar)) {
    // Raya de apertura de diálogo al final de línea: no lleva espacio detrás.
    b[0].t = b[0].t.replace(/^\s+/, '');
  } else if (/^[—–][\s.,;:!?)»”"']/.test(b[0].t) && !/\s$/.test(lt)) {
    // Raya de cierre al principio de línea, pegada a la palabra anterior.
    last.t = lt;
    b[0].t = b[0].t.replace(/^\s+/, '');
  } else if (!/\s$/.test(lt) && !/^\s/.test(b[0].t)) {
    last.t = lt + ' ';
  }
  for (const r of b) {
    const l = a[a.length - 1];
    if (l.b === r.b && l.i === r.i && l.sup === r.sup && l.mono === r.mono) l.t += r.t; else a.push(r);
  }
  return a;
}

function runsText(runs) { return runs.map(r => r.t).join('').replace(/\s+/g, ' ').trim(); }

function buildNodes(pages, st, docRef, headingByLine, before) {
  const nodes = [];
  const body = st.body, pitch = st.pitch;
  // ¿El texto está justificado? (muchas líneas llegan al borde derecho)
  let near = 0, tot = 0;
  for (const p of pages) for (const l of p.lines) {
    if (Math.abs(l.size - body) > 1 || l.chars < 40) continue;
    const ref = p.refs[l.col] || p.refs[0] || docRef;
    tot++; if (l.x1 >= ref.right - (ref.right - ref.left) * 0.025) near++;
  }
  const justified = tot > 0 && near / tot > 0.4;
  let cur = null, prev = null, prevHeading = false;
  const flush = () => {
    if (!cur) return;
    const runs = cur.runs.filter(r => r.t.length);
    const text = runsText(runs);
    if (text) nodes.push({ k: 'p', runs, page: cur.page, note: cur.note, text });
    cur = null;
  };
  const doneHeading = new Set();
  for (const p of pages) {
    for (const l of p.lines) {
      if (l.drop) continue;
      if (l.toc) { flush(); prev = null; continue; }
      const bh = before && before.get(l);
      if (bh) { flush(); for (const sh of bh) nodes.push({ k: 'h', h: sh }); prev = null; prevHeading = true; }
      const h = headingByLine.get(l);
      if (h) {
        if (!doneHeading.has(h)) { flush(); nodes.push({ k: 'h', h }); doneHeading.add(h); }
        prev = null; prevHeading = true;
        continue;
      }
      if (SCENE_RE.test(l.text) && l.chars <= 24) { flush(); nodes.push({ k: 'sb' }); prev = null; prevHeading = false; continue; }
      const ref = p.refs[l.col] || p.refs[0] || docRef;
      const width = Math.max(1, ref.right - ref.left);
      const note = !!l.note;
      let start = false;
      if (!cur || prevHeading || (cur.note !== note)) start = true;
      else {
        const sameFlow = prev && prev.page === l.page && prev.col === l.col;
        const gap = sameFlow ? (l.yb - prev.yb) / pitch : 1;
        const indent = l.x0 - ref.left;
        const prevShortLimit = justified ? 0.06 : 0.3;
        const prevRef = prev ? (pages[prev.page].refs[prev.col] || pages[prev.page].refs[0] || docRef) : ref;
        const prevShort = prev ? (prevRef.right - prev.x1) > (prevRef.right - prevRef.left) * prevShortLimit : false;
        if (sameFlow && gap > 1.5) start = true;
        else if (indent >= body * 0.7 && indent <= body * 5 && !note) start = true;
        else if (prev && prevShort && SENT_END.test(prev.text)) start = true;
        else if (prev && DASH_START.test(l.text) && SENT_END.test(prev.text)) start = true;
        else if (prev && BULLET_RE.test(l.text)) start = true;
        else if (prev && /^\d{1,2}[.)]\s+\S/.test(l.text) && (prevShort || SENT_END.test(prev.text))) start = true;
        else if (prev && note && /^(\d{1,3}|[*†‡§])\s/.test(l.text)) start = true;
      }
      if (start) { flush(); cur = { runs: l.runs.map(r => ({ ...r })), page: l.page, note }; }
      else cur.runs = joinRuns(cur.runs, l.runs);
      prev = l; prevHeading = false;
    }
  }
  flush();
  return nodes;
}

// --------------------------------------------------------------------------------------------
// 6. Marcadores del PDF
// --------------------------------------------------------------------------------------------

async function readOutline(doc) {
  let outline = null;
  try { outline = await doc.getOutline(); } catch (e) { return []; }
  if (!outline || !outline.length) return [];
  const flat = [];
  const walk = async (items, depth) => {
    for (const it of items) {
      let dest = it.dest;
      try {
        if (typeof dest === 'string') dest = await doc.getDestination(dest);
        let pageIndex = null, y = null;
        if (Array.isArray(dest) && dest.length) {
          const ref = dest[0];
          pageIndex = (typeof ref === 'object' && ref !== null) ? await doc.getPageIndex(ref) : (Number.isInteger(ref) ? ref : null);
          const kind = dest[1] && dest[1].name;
          if (kind === 'XYZ' && typeof dest[3] === 'number') y = dest[3];
          else if (kind === 'FitH' || kind === 'FitBH') y = typeof dest[2] === 'number' ? dest[2] : null;
        }
        const title = cleanText(it.title || '').replace(/\s+/g, ' ').trim();
        if (title && pageIndex !== null) flat.push({ title, depth, pageIndex, y });
      } catch (e) { /* marcador roto: se ignora */ }
      if (it.items && it.items.length) await walk(it.items, depth + 1);
    }
  };
  await walk(outline, 1);
  return flat;
}

function applyOutline(flat, pages, st) {
  const heads = [];
  const used = new Set();
  for (const e of flat) {
    const p = pages[e.pageIndex];
    if (!p) continue;
    const ls = p.lines;
    let yTop = null;
    if (e.y !== null) { const pt = [p.vt[0] * 0 + p.vt[2] * e.y + p.vt[4], p.vt[1] * 0 + p.vt[3] * e.y + p.vt[5]]; yTop = pt[1]; }
    let bestI = -1, bestS = 0;
    for (let i = 0; i < ls.length; i++) {
      if (used.has(ls[i]) || ls[i].chars > 160) continue;
      let s = titleSimilarity(ls[i].text, e.title);
      if (i + 1 < ls.length && ls[i + 1].col === ls[i].col) s = Math.max(s, titleSimilarity(ls[i].text + ' ' + ls[i + 1].text, e.title) * 0.98);
      if (yTop !== null) { const dy = ls[i].yb - yTop; if (dy < -st.body * 2.5) s *= 0.85; if (dy > st.body * 40) s *= 0.8; }
      if (s > bestS) { bestS = s; bestI = i; }
    }
    const h = { title: e.title, level: Math.min(e.depth, 3), depth: e.depth, page: e.pageIndex, lines: [], source: 'outline', synthetic: false };
    if (bestI >= 0 && bestS >= 0.6) {
      // Ampliar al resto de líneas que forman el mismo encabezado (p. ej. «Capítulo 1» encima).
      let a = bestI, b = bestI;
      const looksHead = l => l.size >= st.body * 1.04 || l.bold > 0.7 || (l.text === l.text.toUpperCase() && /[A-ZÁÉÍÓÚÑ]{3}/.test(l.text)) || KW_CHAPTER.test(l.text) || KW_PART.test(l.text);
      while (a > 0 && ls[a - 1].col === ls[a].col && ls[a].yb - ls[a - 1].yb < ls[a].size * 2.6 && ls[a - 1].chars < 80 && looksHead(ls[a - 1]) && !used.has(ls[a - 1]) && (KW_CHAPTER.test(ls[a - 1].text) || KW_PART.test(ls[a - 1].text) || /^(?:[IVXLCDM]{1,8}|\d{1,3})[.)]?$/.test(ls[a - 1].text.trim()))) a--;
      while (b + 1 < ls.length && ls[b + 1].col === ls[b].col && ls[b + 1].yb - ls[b].yb < ls[b].size * 2.2 && ls[b + 1].chars < 80 && looksHead(ls[b + 1]) && titleSimilarity(ls[b + 1].text, e.title) < 0.1 === false) b++;
      const grp = ls.slice(a, b + 1);
      grp.forEach(l => used.add(l));
      h.lines = grp;
      const composed = grp.map(l => l.text).join(' ');
      // Si el título del marcador es solo parte de lo impreso («Capítulo 1» delante), se usa lo impreso.
      if (grp.length > 1 && norm(composed).includes(norm(e.title)) && composed.length - e.title.length <= 30) h.title = groupTitle(grp.map(l => ({ line: l })));
      if (grp.length > 1 && !(norm(composed).includes(norm(e.title)))) h.title = e.title;
    } else {
      // Sin línea que coincida: se coloca un encabezado sintético antes de la primera línea a su altura.
      h.synthetic = true;
      let idx = ls.findIndex(l => yTop === null || l.yb >= yTop - st.body * 0.5);
      if (idx < 0) idx = ls.length;
      h.anchorPage = p.index; h.anchorIndex = idx;
    }
    heads.push(h);
  }
  return heads;
}

// --------------------------------------------------------------------------------------------
// 7. Análisis completo
// --------------------------------------------------------------------------------------------

function detectLanguage(text) {
  const sample = text.slice(0, 60000).toLowerCase().match(/[a-záéíóúüñàèìòùâêîôûçãõäöß]+/g) || [];
  const score = {};
  for (const [lang, list] of Object.entries(STOP)) { const set = new Set(list); let c = 0; for (const w of sample) if (set.has(w)) c++; score[lang] = c; }
  let best = 'es', bc = -1;
  for (const [l, c] of Object.entries(score)) if (c > bc) { bc = c; best = l; }
  return bc > 20 ? best : 'es';
}

function guessMeta(info, pages, st) {
  const bad = t => !t || /^(microsoft word|untitled|sin t[ií]tulo|document|documento|slide|presentaci[oó]n|\S+\.(docx?|indd|tex|odt|pdf|qxd|pub))\b/i.test(t.trim()) || /^[\w-]+\.(docx?|pdf|indd)$/i.test(t.trim());
  let title = (info.Title || '').trim(), author = (info.Author || '').trim();
  if (bad(title)) title = '';
  if (/^(unknown|desconocido|admin|user|usuario|microsoft|word|owner|pc)$/i.test(author) || author.length > 120) author = '';
  let guessedTitle = false;
  if (!title && pages[0]) {
    const ls = pages.slice(0, 2).flatMap(p => p.lines).filter(l => l.size >= st.body * 1.3 && l.chars <= 100);
    if (ls.length) {
      const maxSize = Math.max(...ls.map(l => l.size));
      const top = ls.filter(l => l.size >= maxSize * 0.9);
      title = top.slice(0, 3).map(l => l.text).join(' ').trim();
      guessedTitle = true;
    }
  }
  return { title, author, guessedTitle };
}

export async function analyzePdf(pdfjs, data, onProgress = () => {}, isCancelled = null) {
  const doc = await pdfjs.getDocument({ data, fontExtraProperties: true, verbosity: 0, isEvalSupported: false, disableFontFace: false }).promise;
  const numPages = doc.numPages;
  const pages = await readPages(pdfjs, doc, onProgress, isCancelled);
  let info = {};
  try { const m = await doc.getMetadata(); info = m.info || {}; } catch (e) { /* sin metadatos */ }
  const outlineFlat = await readOutline(doc);

  let rotatedTotal = 0, textChars = 0;
  for (const p of pages) {
    rotatedTotal += p.rotated;
    const pl = pageLines(p);
    p.lines = pl.lines; p.cols = pl.cols;
    for (const l of p.lines) textChars += l.chars;
  }
  const warnings = [];
  if (textChars < Math.max(80, numPages * 15)) {
    return { empty: true, numPages, warnings: ['Este PDF no tiene texto que se pueda leer (parece escaneado, solo imágenes). Hace falta un PDF con texto seleccionable.'], doc };
  }

  let st = bodyStats(pages);
  const removedHF = removeHeadersFooters(pages, st);
  st = bodyStats(pages);
  const docRef = computeRefs(pages, st);

  // Portada: si la primera página tiene muy poco texto, se ofrece como imagen.
  const firstWords = pages[0].lines.reduce((a, l) => a + words(l.text), 0);
  const coverLikely = firstWords <= 60;

  // Índice impreso del PDF
  const toc = findPrintedToc(pages);
  const tocSet = new Set(toc.tocPages);
  for (const p of pages) if (tocSet.has(p.index)) for (const l of p.lines) l.toc = true;

  // Pies de página con letra más pequeña y notas al pie
  for (const p of pages) {
    const bodyLines = p.lines;
    for (let i = 0; i < bodyLines.length; i++) {
      const l = bodyLines[i];
      if (l.size <= st.body * 0.88 && l.yb > p.h * 0.55 && l.chars > 0) {
        const prev = bodyLines[i - 1];
        const isFirstSmall = !prev || prev.size > st.body * 0.88 || prev.page !== l.page;
        if (isFirstSmall || (prev && prev.note)) l.note = true;
      }
    }
  }

  // --- Encabezados ---
  let heads = [];
  let source = 'none';
  const outlineHeads = outlineFlat.length >= 2 ? applyOutline(outlineFlat, pages, st) : [];
  const usableOutline = outlineHeads.filter(h => !tocSet.has(h.page));
  if (usableOutline.length >= 2 && new Set(usableOutline.map(h => h.depth)).size >= 1) {
    heads = usableOutline; source = 'outline';
  } else {
    const cands = classifyHeadings(pages, st, docRef);
    const groups = groupCandidates(cands, st, pages);
    // Firma de cada encabezado: tamaño del título + si lleva palabra clave.
    const entries = groups.map(grp => {
      const top = grp.reduce((a, c) => (c.line.size > a.line.size ? c : a), grp[0]);
      const kinds = new Set(grp.map(c => c.kind));
      const kind = kinds.has('part') ? 'part' : kinds.has('cap') ? 'cap' : kinds.has('special') ? 'special' : top.kind;
      const pg = pages[top.line.page];
      const firstOnPage = pg.lines.findIndex(l => l === grp[0].line) <= 1;
      return { grp, kind, size: Math.round(top.line.size * 2) / 2, bold: top.line.bold > 0.6, caps: top.caps, firstOnPage, page: top.line.page, score: Math.max(...grp.map(c => c.score)) };
    });
    const sigOf = e => `${e.kind === 'cap' || e.kind === 'part' || e.kind === 'special' ? e.kind : 'g'}|${e.size}|${e.bold ? 1 : 0}`;
    const sigs = new Map();
    for (const e of entries) { const s = sigOf(e); if (!sigs.has(s)) sigs.set(s, []); sigs.get(s).push(e); }
    const maxCount = Math.max(60, numPages * 0.8);
    const eligible = [];
    for (const [s, es] of sigs) {
      const kind = es[0].kind;
      const count = es.length;
      const pagesSet = new Set(es.map(e => e.page));
      const topFrac = es.filter(e => e.firstOnPage).length / count;
      const kw = kind === 'cap' || kind === 'part' || kind === 'special';
      const ok = kw ? true : (count >= 2 && count <= maxCount && (topFrac >= 0.3 || es[0].size >= st.body * 1.2) && pagesSet.size >= 2);
      if (ok) eligible.push({ sig: s, es, kind: kw ? kind : 'g', size: es[0].size, count });
    }
    // Niveles: Parte (si coexiste con Capítulo) > Capítulo > resto por tamaño decreciente.
    const levelOf = new Map();
    const hasCap = eligible.some(g => g.kind === 'cap');
    const hasPart = eligible.some(g => g.kind === 'part');
    const generic = eligible.filter(g => g.kind === 'g').sort((a, b) => b.size - a.size);
    let lvl = 1;
    if (hasPart && hasCap) { eligible.filter(g => g.kind === 'part').forEach(g => levelOf.set(g.sig, 1)); eligible.filter(g => g.kind === 'cap').forEach(g => levelOf.set(g.sig, 2)); lvl = 3; }
    else if (hasCap) { eligible.filter(g => g.kind === 'cap').forEach(g => levelOf.set(g.sig, 1)); lvl = 2; }
    else if (hasPart) { eligible.filter(g => g.kind === 'part').forEach(g => levelOf.set(g.sig, 1)); lvl = 2; }
    // Los genéricos: si ya hay Capítulo, los que sean menores que él van por debajo.
    const chapterLevel = hasCap ? levelOf.get(eligible.find(g => g.kind === 'cap').sig) : (hasPart ? 1 : null);
    let gl = (hasCap || hasPart) ? lvl : 1;
    for (const g of generic) { if (gl > 3) break; levelOf.set(g.sig, gl); gl++; }
    const specialLevel = chapterLevel || 1;
    for (const g of eligible.filter(g => g.kind === 'special')) levelOf.set(g.sig, specialLevel);
    for (const e of entries) {
      const lv = levelOf.get(sigOf(e));
      if (!lv) continue;
      const lines = e.grp.map(c => c.line);
      heads.push({ title: groupTitle(e.grp), level: Math.min(lv, 3), depth: lv, page: e.page, lines, source: 'layout', synthetic: false });
    }
    source = heads.length ? 'layout' : 'none';
  }

  // Índice impreso como último recurso si no se encontró nada utilizable.
  if (heads.length < 2 && toc.entries.length >= 3) {
    const found = [];
    let startPage = Math.max(...toc.tocPages, -1) + 1;
    for (const en of toc.entries) {
      let hit = null;
      for (let pi = startPage; pi < pages.length && !hit; pi++) {
        const ls = pages[pi].lines;
        for (let i = 0; i < ls.length; i++) {
          if (ls[i].chars > 140) continue;
          const s = titleSimilarity(ls[i].text, en.title);
          if (s >= 0.85) { hit = { l: ls[i], pi }; break; }
        }
      }
      if (hit) { found.push({ title: en.title, level: 1, depth: 1, page: hit.pi, lines: [hit.l], source: 'toc', synthetic: false }); startPage = hit.pi; }
    }
    if (found.length >= 2) { heads = found; source = 'toc'; }
  }

  // Alternativa sin encabezados: partes por número de páginas.
  if (!heads.length) {
    source = 'pages';
    const per = numPages > 60 ? 20 : numPages > 24 ? 12 : numPages;
    if (per < numPages) {
      for (let pi = 0, k = 1; pi < numPages; pi += per, k++) {
        const pg = pages[pi];
        heads.push({ title: `Parte ${k}`, level: 1, depth: 1, page: pi, lines: [], source: 'pages', synthetic: true, anchorPage: pi, anchorIndex: 0 });
      }
    }
  }

  // Las líneas de encabezado del índice impreso o de la portada no cuentan.
  heads = heads.filter(h => !tocSet.has(h.page) || h.source === 'toc');
  heads.forEach((h, i) => { h.id = 'h' + i; h.title = h.title.replace(/\s+/g, ' ').trim(); });

  // Orden de lectura de los encabezados (por página y posición de su primera línea).
  const lineOrder = new Map();
  let ord = 0;
  for (const p of pages) for (const l of p.lines) lineOrder.set(l, ord++);
  const orderOf = h => h.lines.length ? lineOrder.get(h.lines[0]) : (() => {
    const p = pages[h.anchorPage]; const l = p.lines[Math.min(h.anchorIndex, p.lines.length - 1)];
    const o = l ? lineOrder.get(l) : (ord - 1);
    return o - 0.5;
  })();
  heads.forEach(h => { h.ord = orderOf(h); });
  heads.sort((a, b) => a.ord - b.ord);
  heads.forEach((h, i) => { h.id = 'h' + i; });

  // Marcar líneas y construir los nodos
  const headingByLine = new Map();
  for (const h of heads) {
    if (h.lines.length) for (const l of h.lines) headingByLine.set(l, h);
    else {
      // Sintético: se marca la línea de anclaje como «punto de inserción».
      const p = pages[h.anchorPage]; const l = p.lines[Math.min(h.anchorIndex, p.lines.length - 1)];
      if (l) { h.insertBefore = l; }
    }
  }
  const nodesBase = buildNodesWithSynthetic(pages, st, docRef, headingByLine, heads);

  // Idioma, metadatos y estadísticas
  const sampleText = nodesBase.filter(n => n.k === 'p').slice(0, 400).map(n => n.text).join(' ');
  const lang = detectLanguage(sampleText);
  const meta = guessMeta(info, pages, st);

  // Palabras por encabezado (hasta el siguiente encabezado)
  const nodes = nodesBase;
  let curH = null; const wordsTo = new Map();
  let frontWords = 0;
  for (const nd of nodes) {
    if (nd.k === 'h') { curH = nd.h; wordsTo.set(curH, 0); }
    else if (nd.k === 'p' && !nd.note) { if (curH) wordsTo.set(curH, wordsTo.get(curH) + words(nd.text)); else frontWords += words(nd.text); }
  }
  heads.forEach(h => { h.words = wordsTo.get(h) || 0; });
  const totalWords = nodes.reduce((a, n) => a + (n.k === 'p' && !n.note ? words(n.text) : 0), 0);

  return {
    doc, numPages, pages, nodes, heads, source, st, lang, meta, info, coverLikely, tocEntries: toc.entries, tocPages: toc.tocPages,
    frontWords, totalWords, removedHF, justified: null, warnings, outlineCount: outlineFlat.length, textChars,
  };
}

function buildNodesWithSynthetic(pages, st, docRef, headingByLine, heads) {
  const before = new Map();
  for (const h of heads) if (h.insertBefore) { if (!before.has(h.insertBefore)) before.set(h.insertBefore, []); before.get(h.insertBefore).push(h); }
  const nodes = buildNodes(pages, st, docRef, headingByLine, before);
  // Encabezados sintéticos cuya línea de anclaje no existe (página vacía): van al final.
  const present = new Set(nodes.filter(n => n.k === 'h').map(n => n.h));
  for (const h of heads) if (!present.has(h)) nodes.push({ k: 'h', h });
  return nodes;
}

export { titleCaseIfCaps, detectLanguage, words };
