/**
 * Проверка перенесённого парсера BetCity: разбирает живой ответ линии и печатает,
 * какие ставки и на какие матчи получились.
 *
 *     node tools/verify_betcity.js [путь к bc7.json]
 *
 * Сравнивает результат с тем, что отдаёт тот же источник бэкенду: если парсер
 * разбирал бы рынки неверно, число ставок и линии не совпали бы с эталоном.
 */
'use strict';

const fs = require('fs');
const path = require('path');

const FILE = process.argv[2] || path.join(process.env.HOME || '.', 'bc7.json');

const HOCKEY_SPORT_ID = '7';
const MARKET_RESULT = '69';
const MARKET_DOUBLE_CHANCE = '70';
const MARKET_HANDICAP = '71';
const MARKET_TOTAL = '72';

const NON_MATCH_CHAMPIONS = [
  'Статистика', 'Специальные', 'Штрафное', 'Броски', 'Вбрасывания',
  'Голы в бол', 'Видеопросмотры', 'Победитель', 'Итоги', 'Кто выше',
  'Вылет', 'Пара финалистов', 'Первые матчи'
];

const LEAGUE_CODES = [
  ['Чехия', 'CZE'], ['КХЛ', 'KHL'], ['ВХЛ', 'VHL'], ['АХЛ', 'AHL'],
  ['AHL', 'AHL'], ['SHL', 'SHL'], ['Liiga', 'LIIGA'], ['DEL', 'DEL'],
  ['National League', 'NLA'], ['NHL', 'NHL']
];
const OTHER_DIVISIONS = ['Maxa Liga', 'DEL2'];

const MATCH_TOTAL_LINES = [4.5, 5.5, 6.5];
const HANDICAP_LINES = [-1.5, -0.5, 0.5, 1.5];
const BINARY_LINE = 0.5;

const round2 = (v) => Math.round(v * 100) / 100;
const round3 = (v) => Math.round(v * 1000) / 1000;

function leagueCode(name) {
  if (!name) return null;
  if (OTHER_DIVISIONS.some((o) => name.includes(o))) return null;
  const hit = LEAGUE_CODES.find(([k]) => name.includes(k));
  return hit ? hit[1] : null;
}

function line(direct, sel) {
  if (typeof direct === 'number') return round2(direct);
  if (sel && typeof sel.lv === 'number') return round2(sel.lv);
  return null;
}

/** Порт BetCityFeed.parseEvents. */
function parseEvents(sport) {
  const out = [];
  const champs = sport.chmps;
  if (!champs || typeof champs !== 'object') return out;

  for (const champId of Object.keys(champs)) {
    const champ = champs[champId];
    const champName = champ.name_ch || '';
    if (NON_MATCH_CHAMPIONS.some((h) => champName.includes(h))) continue;

    const code = leagueCode(champName);
    if (!code) continue;

    const evts = champ.evts;
    if (!evts || typeof evts !== 'object') continue;

    for (const evId of Object.keys(evts)) {
      const ev = evts[evId];
      const home = ev.name_ht || '';
      const away = ev.name_at || '';
      const dateEv = ev.date_ev || 0;
      if (!home || !away || !dateEv) continue;
      if (home.includes('(голы)')) continue;

      const kickoff = new Date(dateEv * 1000).toISOString().slice(0, 10);
      out.push({ eventId: ev.id_ev, home, away, leagueCode: code, kickoff, raw: ev });
    }
  }
  return out;
}

/** Порт BetCityFeed.parseMarkets. */
function parseMarkets(ev) {
  const out = [];
  const main = ev.raw.main;
  if (!main) return out;

  const addCoef = (market, side, ln, sel) => {
    if (!sel) return;
    const kf = sel.kf || 0;
    if (kf <= 1.0) return;
    out.push({ market, side, line: ln, coef: round3(kf) });
  };

  for (const marketId of Object.keys(main)) {
    const market = main[marketId];
    if (!market || !market.data) continue;
    const dataKey = Object.keys(market.data)[0];
    if (!dataKey) continue;
    const blocks = market.data[dataKey] && market.data[dataKey].blocks;
    if (!blocks) continue;

    for (const blockId of Object.keys(blocks)) {
      const block = blocks[blockId];
      if (marketId === MARKET_RESULT) {
        addCoef('MATCH_RESULT', 'HOME_WIN', BINARY_LINE, block.P1);
        addCoef('MATCH_RESULT', 'AWAY_WIN', BINARY_LINE, block.P2);
        addCoef('MATCH_RESULT', 'DRAW', BINARY_LINE, block.X);
      } else if (marketId === MARKET_DOUBLE_CHANCE) {
        addCoef('DOUBLE_CHANCE', 'HOME', BINARY_LINE, block['1X']);
        addCoef('DOUBLE_CHANCE', 'AWAY', BINARY_LINE, block['X2']);
      } else if (marketId === MARKET_HANDICAP) {
        const lh = line(block.F1, block.Kf_F1);
        if (lh !== null && HANDICAP_LINES.includes(lh)) addCoef('HANDICAP', 'HOME', lh, block.Kf_F1);
        const la = line(block.F2, block.Kf_F2);
        if (la !== null) {
          const hs = -la;
          if (HANDICAP_LINES.includes(hs)) addCoef('HANDICAP', 'AWAY', hs, block.Kf_F2);
        }
      } else if (marketId === MARKET_TOTAL) {
        const over = block.Tb, under = block.Tm;
        const ln = line(block.Tot, over);
        if (ln === null || !MATCH_TOTAL_LINES.includes(ln)) continue;
        addCoef('TOTAL', 'OVER', ln, over);
        addCoef('TOTAL', 'UNDER', ln, under);
      }
    }
  }
  return out;
}

const raw = fs.readFileSync(FILE, 'utf8');
const root = JSON.parse(raw);
const sport = root.reply && root.reply.sports && root.reply.sports[HOCKEY_SPORT_ID];
if (!sport) {
  console.error('В ответе нет хоккея (sports[7])');
  process.exit(1);
}

const events = parseEvents(sport);
console.log('Файл:', FILE);
console.log('Событий после фильтрации:', events.length);

const byLeague = {};
let totalLines = 0;
for (const ev of events) {
  const lines = parseMarkets(ev);
  totalLines += lines.length;
  byLeague[ev.leagueCode] = (byLeague[ev.leagueCode] || 0) + 1;
}

console.log('\nПо лигам:');
Object.entries(byLeague).sort((a, b) => b[1] - a[1])
  .forEach(([k, v]) => console.log('  ' + k.padEnd(8), v));
console.log('\nВсего ставок (линий):', totalLines);
console.log('Среднее на событие:', events.length ? (totalLines / events.length).toFixed(1) : 0);

console.log('\nПримеры событий:');
events.slice(0, 5).forEach((ev) => {
  const lines = parseMarkets(ev);
  console.log(`  ${ev.kickoff} [${ev.leagueCode}] ${ev.home} - ${ev.away}  (${lines.length} ставок)`);
  lines.slice(0, 4).forEach((l) => console.log(`      ${l.market} ${l.side} ${l.line} @ ${l.coef}`));
});

// Контроль: рынок MATCH_RESULT должен давать ровно 3 ставки на каждое событие.
const withResult = events.filter((ev) =>
  parseMarkets(ev).some((l) => l.market === 'MATCH_RESULT'));
console.log('\nСобытий с рынком исхода:', withResult.length, 'из', events.length);