// Escritor de EPUB 3 del conversor de Book Room: toma el análisis de engine.js y el «plan»
// (capítulos elegidos, títulos, tipografía, márgenes…) y produce el libro con índice anidado
// (nav + NCX), CSS configurable, portada opcional y tipografía incrustada opcional.
import { titleCaseIfCaps } from './engine.js';

const median = a => { if (!a.length) return 0; const s = [...a].sort((x, y) => x - y); const m = s.length >> 1; return s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2; };
const words = s => (s.match(/\S+/g) || []).length;

export const DEFAULT_STYLE = {
  font: 'none',          // 'none' = la que ponga el lector; 'serif' | 'sans' | clave de una fuente incrustada
  fontScale: 100,        // % del tamaño del lector
  lineHeight: 1.45,
  align: 'justify',      // 'justify' | 'left'
  paraMode: 'indent',    // 'indent' (sangría) | 'spaced' (espacio entre párrafos)
  indentEm: 1.3,
  spaceEm: 0.8,
  marginSide: 4,         // % a cada lado
  marginTop: 3,          // %
  marginBottom: 3,       // %
  hyphens: true,
  headAlign: 'center',   // 'center' | 'left'
  headScale: 160,        // % del texto
  headUpper: false,
  headBreak: true,       // cada capítulo empieza en página nueva
  headSpace: 18,         // % de alto libre encima del título
  headWeight: 'bold',    // 'bold' | 'normal'
  dropCap: false,
  scene: 'stars',        // 'stars' | 'rule' | 'blank'
  notesTitle: 'Notas',
};

export function chooseChapterLevel(heads, numPages) {
  const lv = h => h.level;
  const levels = [1, 2, 3].filter(L => heads.some(h => lv(h) === L));
  if (!levels.length) return 1;
  const limit = Math.max(35, numPages * 0.12);
  for (const L of levels) {
    const exact = heads.filter(h => lv(h) === L);
    if (exact.length < 3) continue;
    const set = heads.filter(h => lv(h) <= L);
    const spans = [];
    for (let i = 0; i < set.length; i++) {
      const next = set[i + 1];
      spans.push((next ? next.page : numPages) - set[i].page + (next ? 0 : 1));
    }
    if (median(spans) <= limit) return L;
  }
  // Ningún nivel encaja del todo: el más profundo con al menos dos entradas, si no el primero.
  const deep = [...levels].reverse().find(L => heads.filter(h => lv(h) === L).length >= 2);
  return deep || levels[0];
}

export function defaultPlan(a) {
  const heads = a.heads.map(h => ({ id: h.id, level: h.level, title: h.title, page: h.page, words: h.words, source: h.source, kind: 'chapter' }));
  const L = chooseChapterLevel(heads, a.numPages);
  heads.forEach((h, i) => {
    h.kind = h.level <= L ? 'chapter' : 'section';
    // El título del libro suelto en la primera página no es un capítulo.
    const next = heads[i + 1];
    if (h.page === 0 && h.words < 40 && next && (next.level > h.level || next.page <= 1) && h.level < L) h.kind = 'skip';
  });
  const frontWords = a.frontWords || 0;
  return {
    title: a.meta.title || '', author: a.meta.author || '', lang: a.lang,
    chapterLevel: L, source: a.source,
    heads,
    frontTitle: 'Inicio', keepFront: frontWords >= 60,
    useCover: !!a.coverLikely, dropCoverText: !!a.coverLikely,
    notes: 'end', normalizeCaps: true, navSections: false,
    style: { ...DEFAULT_STYLE },
  };
}

/** Datos para la pantalla de revisión. */
export function summarize(a, plan) {
  const sample = [];
  let first = null;
  for (const n of a.nodes) {
    if (n.k === 'h' && !first) first = n.h.title;
    if (n.k === 'p' && !n.note && n.text.length >= 80 && sample.length < 3) sample.push({ text: n.text, runs: n.runs.map(r => ({ t: r.t, b: !!r.b, i: !!r.i })) });
    if (sample.length >= 3) break;
  }
  return {
    numPages: a.numPages, totalWords: a.totalWords, frontWords: a.frontWords, lang: a.lang, source: a.source,
    outlineCount: a.outlineCount, coverLikely: a.coverLikely, tocRemoved: a.tocPages.length, headerLinesRemoved: a.removedHF,
    justified: a.justified, warnings: a.warnings, sample, firstHeading: first,
    plan,
  };
}

// ----------------------------------------------------------------------------------------------

const esc = s => String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
const sanitize = s => String(s).replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F￾￿]/g, '').replace(/[\uD800-\uDBFF](?![\uDC00-\uDFFF])|(?<![\uD800-\uDBFF])[\uDC00-\uDFFF]/g, '');

export function sentenceCase(t, lang) {
  const alpha = t.replace(/[^A-Za-zÁÉÍÓÚÜÑáéíóúüñ]/g, '');
  if (alpha.length < 4 || alpha !== alpha.toUpperCase()) return t;
  if (lang === 'en') return titleCaseIfCaps(t);
  const lower = t.toLowerCase();
  let out = '', cap = true;
  for (const tok of lower.split(/(\s+|(?<=[.:])\s*)/)) {
    if (!tok) continue;
    if (/^\s+$/.test(tok)) { out += tok; continue; }
    const isRoman = /^[ivxlcdm]{2,7}[.:)]?$/.test(tok) && !/[aeou]/.test(tok.replace(/[ivxlcdm.:)]/g, '')) && !['mi', 'di', 'li', 'mil', 'dim', 'mix', 'civil'].includes(tok.replace(/[.:)]/g, ''));
    const single = /^[ivxlc][.:)]?$/.test(tok) && out.length > 0 && /(cap[ií]tulo|parte|part|libro|book|chapter|tomo)\s*$/i.test(out);
    if (isRoman || single) { out += tok.toUpperCase(); cap = false; continue; }
    if (cap && /[a-záéíóúüñ]/.test(tok)) { const i = tok.search(/[a-záéíóúüñ]/); out += tok.slice(0, i) + tok.charAt(i).toUpperCase() + tok.slice(i + 1); cap = false; continue; }
    out += tok;
    if (/[.:]$/.test(tok)) cap = true;
  }
  return out;
}

function inlineHtml(runs) {
  let out = '';
  for (const r of runs) {
    let t = sanitize(r.t);
    if (!t) continue;
    const lead = (t.match(/^\s+/) || [''])[0], trail = (t.match(/\s+$/) || [''])[0];
    const core = t.slice(lead.length, t.length - trail.length);
    if (!core) { out += ' '; continue; }
    let h = esc(core);
    if (r.mono) h = `<code>${h}</code>`;
    if (r.sup) h = `<sup>${h}</sup>`;
    if (r.i) h = `<em>${h}</em>`;
    if (r.b) h = `<strong>${h}</strong>`;
    out += (lead ? ' ' : '') + h + (trail ? ' ' : '');
  }
  return out.replace(/ {2,}/g, ' ').trim();
}

/** Quita negritas/cursivas que cubren todo el párrafo cuando es casi todo el libro (evita «todo en cursiva»). */
function simplifyRuns(runs) {
  const total = runs.reduce((a, r) => a + r.t.trim().length, 0) || 1;
  const bold = runs.filter(r => r.b).reduce((a, r) => a + r.t.trim().length, 0);
  const ital = runs.filter(r => r.i).reduce((a, r) => a + r.t.trim().length, 0);
  return { runs, allBold: bold / total > 0.97, allItal: ital / total > 0.97 };
}

export function cssFor(style, lang, fonts) {
  const s = { ...DEFAULT_STYLE, ...style };
  const fam = s.font === 'none' ? null : s.font === 'serif' ? 'Georgia, "Times New Roman", serif' : s.font === 'sans' ? '"Helvetica Neue", Arial, sans-serif'
    : (fonts.find(f => f.key === s.font) ? `"${fonts.find(f => f.key === s.font).family}", serif` : null);
  const faces = fonts.filter(f => f.key === s.font).map(f => `@font-face { font-family: "${f.family}"; font-weight: ${f.weight}; font-style: ${f.style}; src: url("../fonts/${f.file}"); }`).join('\n');
  const hy = s.hyphens ? 'auto' : 'manual';
  const sceneRule = s.scene === 'rule' ? 'hr.sb { border: 0; border-top: 1px solid currentColor; width: 25%; margin: 1.6em auto; opacity: .55; }'
    : s.scene === 'blank' ? 'hr.sb { border: 0; height: 1.6em; margin: 0; visibility: hidden; }'
    : 'hr.sb { border: 0; margin: 1.3em 0; text-align: center; height: 1em; } hr.sb::after { content: "\\2217\\00a0\\00a0\\2217\\00a0\\00a0\\2217"; display: block; letter-spacing: .1em; }';
  const para = s.paraMode === 'indent'
    ? `p { margin: 0; text-indent: ${s.indentEm}em; }\nh1 + p, h2 + p, h3 + p, hr + p, p.first { text-indent: 0; }`
    : `p { margin: 0 0 ${s.spaceEm}em 0; text-indent: 0; }`;
  const drop = s.dropCap ? `h1 + p::first-letter, p.first::first-letter { float: left; font-size: 3.1em; line-height: .82; padding: .05em .08em 0 0; font-weight: bold; }` : '';
  return `${faces}
@charset "utf-8";
html { ${fam ? `font-family: ${fam};` : ''} }
body { margin: ${s.marginTop}% ${s.marginSide}% ${s.marginBottom}% ${s.marginSide}%; padding: 0; ${s.fontScale !== 100 ? `font-size: ${s.fontScale}%;` : ''} line-height: ${s.lineHeight}; text-align: ${s.align}; -epub-hyphens: ${hy}; -webkit-hyphens: ${hy}; hyphens: ${hy}; orphans: 2; widows: 2; }
${para}
${drop}
h1, h2, h3 { font-weight: ${s.headWeight}; line-height: 1.25; text-align: ${s.headAlign}; text-indent: 0; hyphens: manual; -epub-hyphens: manual; -webkit-hyphens: manual; page-break-after: avoid; break-after: avoid; ${s.headUpper ? 'text-transform: uppercase; letter-spacing: .04em;' : ''} }
h1 { font-size: ${(s.headScale / 100).toFixed(2)}em; margin: ${s.headSpace}% 0 1.4em 0; ${s.headBreak ? 'page-break-before: always; break-before: page;' : 'margin-top: 2.2em;'} }
h2 { font-size: ${(1 + (s.headScale / 100 - 1) * 0.45).toFixed(2)}em; margin: 1.8em 0 .7em 0; }
h3 { font-size: 1.08em; margin: 1.5em 0 .5em 0; }
${sceneRule}
sup { font-size: .72em; line-height: 0; vertical-align: super; }
code { font-family: monospace; font-size: .92em; }
.notas { margin-top: 2.4em; padding-top: .6em; border-top: 1px solid rgba(128,128,128,.45); font-size: .86em; }
.notas p { text-indent: 0; margin: 0 0 .4em 0; text-align: left; }
.notas h2 { font-size: 1em; text-align: left; margin: 0 0 .6em 0; }
.portada { margin: 0; padding: 0; text-align: center; }
.portada img { max-width: 100%; max-height: 100%; }
`;
}

export function buildEpub(a, plan, fflate, extras = {}) {
  const style = { ...DEFAULT_STYLE, ...(plan.style || {}) };
  const lang = plan.lang || 'es';
  const kindOf = new Map(plan.heads.map(h => [h.id, h]));
  const fixTitle = t => { let o = sanitize(t).replace(/\s+/g, ' ').trim(); if (plan.normalizeCaps) o = sentenceCase(o, lang); return o; };

  // 1. Repartir los nodos en capítulos
  const chapters = [];
  const startChapter = (title, level, isFront) => { const c = { title, level, front: !!isFront, body: [], notes: [], words: 0, id: 'c' + String(chapters.length + 1).padStart(3, '0'), file: `text/ch${String(chapters.length + 1).padStart(3, '0')}.xhtml`, secs: [] }; chapters.push(c); return c; };
  let cur = startChapter(plan.frontTitle || 'Inicio', 1, true);
  let secN = 0;
  let afterHeading = false;
  for (const n of a.nodes) {
    if (n.k === 'h') {
      const ph = kindOf.get(n.h.id);
      if (!ph) continue;
      const kind = ph.kind;
      const title = fixTitle(ph.title);
      if (kind === 'chapter') { cur = startChapter(title, ph.level, false); afterHeading = true; }
      else if (kind === 'section') { const id = `s${++secN}`; cur.body.push({ t: 'h2', id, text: title }); cur.secs.push({ id, title, level: ph.level }); afterHeading = true; }
      else if (kind === 'text') { cur.body.push({ t: 'p', html: esc(title), first: false }); }
      continue;
    }
    if (n.k === 'sb') { cur.body.push({ t: 'sb' }); afterHeading = false; continue; }
    if (n.k === 'p') {
      if (n.note) {
        if (plan.notes === 'drop') continue;
        if (plan.notes === 'end') { cur.notes.push(inlineHtml(n.runs)); continue; }
      }
      if (cur.front && plan.useCover && plan.dropCoverText && n.page === 0) continue;
      const sr = simplifyRuns(n.runs);
      let runs = sr.runs;
      if (sr.allBold || sr.allItal) runs = runs.map(r => ({ ...r, b: sr.allBold ? false : r.b, i: sr.allItal ? false : r.i }));
      const html = inlineHtml(runs);
      if (!html) continue;
      cur.body.push({ t: 'p', html: sr.allBold ? `<strong>${html}</strong>` : sr.allItal ? `<em>${html}</em>` : html, first: afterHeading });
      cur.words += words(n.text);
      afterHeading = false;
    }
  }
  // Quitar el «Inicio» si casi no tiene texto y el usuario no lo quiere.
  const keep = chapters.filter(c => !c.front || (plan.keepFront && c.body.length) );
  if (!keep.length) keep.push(chapters[0]);
  // Renumerar ficheros tras filtrar
  keep.forEach((c, i) => { c.id = 'c' + String(i + 1).padStart(3, '0'); c.file = `text/ch${String(i + 1).padStart(3, '0')}.xhtml`; });

  const title = sanitize(plan.title || 'Documento convertido').trim() || 'Documento convertido';
  const author = sanitize(plan.author || '').trim();
  const uid = 'urn:uuid:' + (globalThis.crypto && crypto.randomUUID ? crypto.randomUUID() : 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, c => { const r = Math.random() * 16 | 0; return (c === 'x' ? r : (r & 3 | 8)).toString(16); }));
  const fonts = extras.fonts || [];
  const usedFonts = fonts.filter(f => f.key === style.font);
  const cover = extras.cover || null;
  const head = t => `<?xml version="1.0" encoding="utf-8"?>\n<!DOCTYPE html>\n<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" lang="${lang}" xml:lang="${lang}">\n<head>\n<meta charset="utf-8"/>\n<title>${esc(t)}</title>\n<link rel="stylesheet" type="text/css" href="../style.css"/>\n</head>\n`;

  const files = {};
  const enc = new TextEncoder();
  const put = (name, text) => { files[name] = enc.encode(text); };

  // 2. Capítulos
  for (const c of keep) {
    let h = head(c.title);
    h += `<body>\n<section epub:type="${c.front ? 'frontmatter' : 'chapter'}" id="${c.id}">\n`;
    if (!c.front) h += `<h1 id="${c.id}-t">${esc(c.title)}</h1>\n`;
    for (const b of c.body) {
      if (b.t === 'p') h += `<p${b.first ? ' class="first"' : ''}>${b.html}</p>\n`;
      else if (b.t === 'h2') h += `<h2 id="${b.id}">${esc(b.text)}</h2>\n`;
      else if (b.t === 'sb') h += `<hr class="sb"/>\n`;
    }
    if (c.notes.length) h += `<div class="notas">\n<h2>${esc(style.notesTitle || 'Notas')}</h2>\n${c.notes.map(x => `<p>${x}</p>`).join('\n')}\n</div>\n`;
    if (!c.body.length && !c.notes.length && c.front) h += '<p></p>\n';
    h += `</section>\n</body>\n</html>\n`;
    put('OEBPS/' + c.file, h);
  }

  // 3. Índice
  const navEntries = [];
  for (const c of keep) {
    if (c.front) { navEntries.push({ title: c.title, href: c.file, level: 1 }); continue; }
    navEntries.push({ title: c.title, href: `${c.file}#${c.id}-t`, level: Math.max(1, c.level) });
    if (plan.navSections) for (const s of c.secs) navEntries.push({ title: s.title, href: `${c.file}#${s.id}`, level: Math.max(c.level + 1, s.level) });
  }
  // Normalizar niveles: ninguno puede saltarse un nivel respecto al anterior.
  let prevL = 0;
  const base = Math.min(...navEntries.map(e => e.level));
  for (const e of navEntries) { e.level = Math.max(1, e.level - base + 1); if (e.level > prevL + 1) e.level = prevL + 1; prevL = e.level; }
  const navTree = [];
  const stack = [{ children: navTree, level: 0 }];
  for (const e of navEntries) {
    while (stack.length > 1 && stack[stack.length - 1].level >= e.level) stack.pop();
    const node = { ...e, children: [] };
    stack[stack.length - 1].children.push(node);
    stack.push(node);
  }
  const navOl = (nodes, ind) => `${ind}<ol>\n${nodes.map(n => `${ind}  <li><a href="${esc(n.href)}">${esc(n.title)}</a>${n.children.length ? '\n' + navOl(n.children, ind + '    ') + `${ind}  ` : ''}</li>\n`).join('')}${ind}</ol>\n`;
  const firstBody = keep.find(c => !c.front) || keep[0];
  put('OEBPS/nav.xhtml', `<?xml version="1.0" encoding="utf-8"?>\n<!DOCTYPE html>\n<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" lang="${lang}" xml:lang="${lang}">\n<head><meta charset="utf-8"/><title>${esc(title)}</title></head>\n<body>\n<nav epub:type="toc" id="toc">\n<h1>${lang === 'en' ? 'Contents' : 'Índice'}</h1>\n${navOl(navTree, '')}</nav>\n<nav epub:type="landmarks" hidden="hidden">\n<ol>\n${cover ? '  <li><a epub:type="cover" href="text/cover.xhtml">Portada</a></li>\n' : ''}  <li><a epub:type="bodymatter" href="${firstBody.file}">${lang === 'en' ? 'Start' : 'Comienzo'}</a></li>\n</ol>\n</nav>\n</body>\n</html>\n`);
  let play = 0;
  const ncxPoints = (nodes, ind) => nodes.map(n => { const id = ++play; return `${ind}<navPoint id="np${id}" playOrder="${id}">\n${ind}  <navLabel><text>${esc(n.title)}</text></navLabel>\n${ind}  <content src="${esc(n.href)}"/>\n${n.children.length ? ncxPoints(n.children, ind + '  ') : ''}${ind}</navPoint>\n`; }).join('');
  const depth = (nodes) => nodes.reduce((m, n) => Math.max(m, 1 + depth(n.children)), 0);
  put('OEBPS/toc.ncx', `<?xml version="1.0" encoding="utf-8"?>\n<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">\n<head>\n  <meta name="dtb:uid" content="${uid}"/>\n  <meta name="dtb:depth" content="${Math.max(1, depth(navTree))}"/>\n  <meta name="dtb:totalPageCount" content="0"/>\n  <meta name="dtb:maxPageNumber" content="0"/>\n</head>\n<docTitle><text>${esc(title)}</text></docTitle>\n<navMap>\n${ncxPoints(navTree, '  ')}</navMap>\n</ncx>\n`);

  // 4. Hoja de estilo, fuentes, portada
  put('OEBPS/style.css', cssFor(style, lang, fonts));
  for (const f of usedFonts) files['OEBPS/fonts/' + f.file] = f.bytes;
  if (cover) {
    files['OEBPS/images/cover.jpg'] = cover;
    put('OEBPS/text/cover.xhtml', `<?xml version="1.0" encoding="utf-8"?>\n<!DOCTYPE html>\n<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" lang="${lang}" xml:lang="${lang}">\n<head><meta charset="utf-8"/><title>Portada</title><link rel="stylesheet" type="text/css" href="../style.css"/></head>\n<body class="portada"><section epub:type="cover"><img src="../images/cover.jpg" alt="Portada"/></section></body>\n</html>\n`);
  }

  // 5. Paquete
  const mime = { ttf: 'font/ttf', otf: 'font/otf', woff: 'font/woff', woff2: 'font/woff2' };
  const manifest = [
    `<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>`,
    `<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>`,
    `<item id="css" href="style.css" media-type="text/css"/>`,
    ...(cover ? [`<item id="cover-img" href="images/cover.jpg" media-type="image/jpeg" properties="cover-image"/>`, `<item id="cover" href="text/cover.xhtml" media-type="application/xhtml+xml"/>`] : []),
    ...usedFonts.map((f, i) => `<item id="font${i + 1}" href="fonts/${f.file}" media-type="${mime[f.file.split('.').pop()] || 'font/ttf'}"/>`),
    ...keep.map(c => `<item id="${c.id}" href="${c.file}" media-type="application/xhtml+xml"/>`),
  ];
  const spine = [...(cover ? ['<itemref idref="cover"/>'] : []), ...keep.map(c => `<itemref idref="${c.id}"/>`)];
  const modified = new Date().toISOString().replace(/\.\d+Z$/, 'Z');
  put('OEBPS/content.opf', `<?xml version="1.0" encoding="utf-8"?>\n<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="bookid" xml:lang="${lang}">\n<metadata xmlns:dc="http://purl.org/dc/elements/1.1/">\n  <dc:identifier id="bookid">${uid}</dc:identifier>\n  <dc:title>${esc(title)}</dc:title>\n  ${author ? `<dc:creator>${esc(author)}</dc:creator>` : ''}\n  <dc:language>${lang}</dc:language>\n  <meta property="dcterms:modified">${modified}</meta>\n  ${cover ? '<meta name="cover" content="cover-img"/>' : ''}\n</metadata>\n<manifest>\n  ${manifest.join('\n  ')}\n</manifest>\n<spine toc="ncx">\n  ${spine.join('\n  ')}\n</spine>\n</package>\n`);
  put('META-INF/container.xml', `<?xml version="1.0" encoding="UTF-8"?>\n<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">\n  <rootfiles>\n    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>\n  </rootfiles>\n</container>\n`);

  const zipInput = { mimetype: [enc.encode('application/epub+zip'), { level: 0 }], 'META-INF/container.xml': files['META-INF/container.xml'] };
  for (const [k, v] of Object.entries(files)) if (k !== 'META-INF/container.xml') zipInput[k] = (k.endsWith('.jpg') || k.startsWith('OEBPS/fonts/')) ? [v, { level: 0 }] : v;
  const bytes = fflate.zipSync(zipInput, { level: 6 });
  return { bytes, chapters: keep.length, words: keep.reduce((s, c) => s + c.words, 0), name: (title.replace(/[\\/:*?"<>|]+/g, ' ').replace(/\s+/g, ' ').trim() || 'libro') + '.epub' };
}
