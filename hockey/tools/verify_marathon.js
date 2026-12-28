/**
 * Проверка перенесённого парсера Marathon: разбирает живой ответ линии и печатает,
 * какие ставки получились по каждой модели рынка.
 *
 *     node tools/verify_marathon.js <tournaments.json> <events.json>
 *
 * Смысл проверки — именно разбор выборок: у Marathon нет поля «хозяева/гости»,
 * сторона вшита в название, и ошибка здесь означала бы ставку на не ту команду.
 */
'use strict';

const fs = require('fs');

const [, , tourFile, evFile] = process.argv;
if (!tourFile || !evFile) {
  console.error('Использование: node verify_marathon.js <tournaments.json> <events.json>');
  process.exit(1);
}

const HANDICAP_LINES = [-1.5, -0.5, 0.5, 1.5];
const MATCH_TOTAL_LINES = [4.5, 5.5, 6.5];
const TEAM_TOTAL_LINES = [1.5, 2.5, 3.5, 4.5];
const BINARY_LINE = 0.5;

const round3 = (v) => Math.round(v * 1000) / 1000;
const firstToken = (n) => (n || '').trim().toLowerCase().split(/\s+/)[0] || '';

/** Порт MarathonFeed.asList: поле приходит и массивом, и словарём. */
function asList(v) {
  if (Array.isArray(v)) return v.filter(Boolean);
  if (v && typeof v === 'object') return Object.values(v).filter(Boolean);
  return [];
}

/** Порт MarathonFeed.coefOf: десятичное значение равно n/d + 1. */
function coefOf(sel) {
  const price = sel.coeff && sel.coeff.price;
  if (!price) return null;
  const n = price.n, d = price.d;
  if (typeof n !== 'number' || typeof d !== 'number' || d === 0) return null;
  const coef = n / d + 1;
  return coef > 1 ? round3(coef) : null;
}

function sideOfTeam(name, home, away) {
  // Сначала полное имя, затем первое слово: у пар «Вестерн Мичиган Бронкос» /
  // «Мичиган Тех Хаскис» общее слово «Мичиган» есть в обеих строках.
  const hf = (home || '').trim().toLowerCase();
  const af = (away || '').trim().toLowerCase();
  const hFull = hf && name.includes(hf);
  const aFull = af && name.includes(af);
  if (!!hFull !== !!aFull) return !!hFull;

  const ht = firstToken(home), at = firstToken(away);
  if (!ht && !at) return null;
  const hasHome = ht && name.includes(ht);
  const hasAway = at && name.includes(at);
  if (hasHome && !hasAway) return true;
  if (hasAway && !hasHome) return false;
  return null;
}

function parseNumber(name) {
  const m = name.replace(/,/g, '.').match(/-?\d+\.?\d*/);
  return m ? parseFloat(m[0]) : null;
}

function parseLineInBrackets(name) {
  // Знак обязателен в учёте: без `+` положительная фора («Норильск (+1)») терялась.
  const m = name.replace(/,/g, '.').match(/\(([+-]?\d+\.?\d*)\)/);
  return m ? parseFloat(m[1]) : null;
}

/** Порт MarathonFeed.toLine. */
function toLine(out, model, rawName, coef, home, away) {
  const name = rawName.trim().toLowerCase();
  if (model === 'MTCH_R') {
    if (name.includes('ничь')) { out.push({ market: 'MATCH_RESULT', side: 'DRAW', line: BINARY_LINE, coef }); return; }
    const s = sideOfTeam(name, home, away);
    if (s === true) out.push({ market: 'MATCH_RESULT', side: 'HOME_WIN', line: BINARY_LINE, coef });
    else if (s === false) out.push({ market: 'MATCH_RESULT', side: 'AWAY_WIN', line: BINARY_LINE, coef });
    return;
  }
  if (model === 'MTCH_DC') {
    const ht = firstToken(home), at = firstToken(away);
    const hi = ht ? name.indexOf(ht) : -1;
    const ai = at ? name.indexOf(at) : -1;
    if (hi < 0 && ai < 0) return;
    if (hi === 0 && ai < 0) { out.push({ market: 'DOUBLE_CHANCE', side: 'HOME', line: BINARY_LINE, coef }); return; }
    if (ai >= 0 && hi < 0) { out.push({ market: 'DOUBLE_CHANCE', side: 'AWAY', line: BINARY_LINE, coef }); }
    return;
  }
  if (model === 'MTCH_HB') {
    const line = parseLineInBrackets(name);
    if (line === null) return;
    const isHome = sideOfTeam(name, home, away);
    if (isHome === null) return;
    const stored = isHome ? line : -line;
    if (!HANDICAP_LINES.includes(stored)) return;
    out.push({ market: 'HANDICAP', side: isHome ? 'HOME' : 'AWAY', line: stored, coef });
    return;
  }
  if (model === 'MTCH_TTLG' || model === 'MTCH_T1TTLG' || model === 'MTCH_T2TTLG') {
    const line = parseNumber(name);
    if (line === null) return;
    const allowed = model === 'MTCH_TTLG' ? MATCH_TOTAL_LINES : TEAM_TOTAL_LINES;
    if (!allowed.includes(line)) return;
    let side = null;
    if (name.includes('больше')) side = 'OVER';
    else if (name.includes('меньше')) side = 'UNDER';
    if (!side) return;
    const teamRef = model === 'MTCH_T1TTLG' ? 'HOME' : model === 'MTCH_T2TTLG' ? 'AWAY' : null;
    out.push({
      market: model === 'MTCH_TTLG' ? 'TOTAL' : 'TEAM_TOTAL',
      side, line, coef, teamRef
    });
  }
}

// --- Разбор файлов ---

const tour = JSON.parse(fs.readFileSync(tourFile, 'utf8'));
const evRoot = JSON.parse(fs.readFileSync(evFile, 'utf8'));

const events = [];
const itemMap = tour.itemMap || {};
for (const k of Object.keys(itemMap)) {
  const t = itemMap[k] && itemMap[k].tournament;
  if (!t) continue;
  for (const ev of (t.prematchEvents || [])) {
    const home = ev.homeTeam && ev.homeTeam.members && ev.homeTeam.members[0] && ev.homeTeam.members[0].name;
    const away = ev.awayTeam && ev.awayTeam.members && ev.awayTeam.members[0] && ev.awayTeam.members[0].name;
    if (!ev.treeId || !home || !away) continue;
    events.push({
      treeId: ev.treeId, home, away,
      league: t.name,
      kickoff: new Date(ev.displayTime).toISOString().slice(0, 10)
    });
  }
}

console.log('Событий в списке турниров:', events.length);
console.log('Событий в ответе рынков:', Object.keys(evRoot.events || {}).length);

const byModel = {};
const byMarket = {};
let totalLines = 0;
const samples = [];

for (const k of Object.keys(evRoot.events || {})) {
  const e = evRoot.events[k];
  const home = e.homeTeam && e.homeTeam.members && e.homeTeam.members[0] && e.homeTeam.members[0].name;
  const away = e.awayTeam && e.awayTeam.members && e.awayTeam.members[0] && e.awayTeam.members[0].name;
  if (!home || !away) continue;

  const out = [];
  for (const m of asList(e.markets)) {
    byModel[m.model] = (byModel[m.model] || 0) + 1;
    for (const sel of asList(m.selections)) {
      const coef = coefOf(sel);
      if (coef === null) continue;
      toLine(out, m.model, sel.name || '', coef, home, away);
    }
  }
  totalLines += out.length;
  out.forEach((l) => { byMarket[l.market] = (byMarket[l.market] || 0) + 1; });

  if (samples.length < 3 && out.length) {
    samples.push({ home, away, out });
  }
}

console.log('\nМодели рынков:', JSON.stringify(byModel));
console.log('\nСтавки по рынкам:', JSON.stringify(byMarket));
console.log('Всего ставок:', totalLines);

console.log('\nПримеры событий:');
samples.forEach((s) => {
  console.log(`  ${s.home} - ${s.away}  (${s.out.length} ставок)`);
  s.out.slice(0, 6).forEach((l) =>
    console.log(`      ${l.market.padEnd(14)} ${String(l.side).padEnd(9)} ${l.line} @ ${l.coef}` +
      (l.teamRef ? ` [${l.teamRef}]` : '')));
});

// Контроль: у форы сторона обязана быть определена — иначе ставка ушла бы на не ту команду.
let hbTotal = 0, hbResolved = 0;
for (const k of Object.keys(evRoot.events || {})) {
  const e = evRoot.events[k];
  const home = e.homeTeam?.members?.[0]?.name, away = e.awayTeam?.members?.[0]?.name;
  for (const m of asList(e.markets)) {
    if (m.model !== 'MTCH_HB') continue;
    for (const sel of asList(m.selections)) {
      hbTotal++;
      const line = parseLineInBrackets((sel.name || '').toLowerCase());
      const s = sideOfTeam((sel.name || '').toLowerCase(), home, away);
      if (line !== null && s !== null) hbResolved++;
    }
  }
}
console.log('\nФора: выборок', hbTotal, '| разобрано (сторона+линия):', hbResolved);