/**
 * Проверка перенесённой логики алертов: считает их из дампа и сравнивает с ответом
 * бэкенда /api/alerts/drawdown.
 *
 *     node tools/verify_alerts.js
 *
 * Дамп и бэкенд читают одну базу, поэтому расхождения означают ошибку в порте,
 * а не разницу данных.
 */
'use strict';

const fs = require('fs');
const path = require('path');
const http = require('http');

const DUMP = path.join(__dirname, '..', 'android', 'app', 'src', 'main', 'assets', 'dump.json');
const PORT = Number(process.env.PORT || 8099);

// Параметры из DrawdownAlerts.kt
const NEAR_MAX_GAP = 1;
const MIN_HISTORY = 2;
const HORIZON_DAYS = 7;
const MAX_PICKS_PER_GAME = 5;

function label(market, side, line, teamRef) {
  const l = (v) => (v == null ? '' : String(Number(v.toFixed(2))).replace(/0+$/, '').replace(/\.$/, '')).replace('.', ',');
  switch (market) {
    case 'TEAM_TOTAL':
      return `тотал ${teamRef === 'AWAY' ? 'гостей' : 'хозяев'} ${side === 'OVER' ? 'больше' : 'меньше'} (${l(line)})`;
    case 'TOTAL':
      return `тотал матча ${side === 'OVER' ? 'больше' : 'меньше'} (${l(line)})`;
    case 'HANDICAP':
      return `фора ${side === 'AWAY' ? 'гостей' : 'хозяев'} (${l(line)})`;
    case 'BOTH_SCORE':
      return `обе забьют ${side === 'OVER' ? 'да' : 'нет'}`;
    case 'MATCH_RESULT':
      return side === 'HOME_WIN' ? 'победа хозяев (П1, осн. время)'
        : side === 'DRAW' ? 'ничья (Х, осн. время)'
        : side === 'AWAY_WIN' ? 'победа гостей (П2, осн. время)' : `исход ${side}`;
    case 'DOUBLE_CHANCE':
      return side === 'AWAY' ? 'гости не проиграют (2X, осн. время)' : 'хозяева не проиграют (1X, осн. время)';
    default:
      return `${market} ${side} (${l(line)})`;
  }
}

/** Порт DrawdownAlerts.forMethod. */
function alertsFromDump(dump, league, method) {
  const run = dump.calcRun
    .filter((r) => r.leagueCode === league && r.method === method && r.status === 'DONE')
    .sort((a, b) => b.id - a.id)[0];
  if (!run) return [];

  const byMarket = new Map();
  for (const s of dump.marketStat) {
    if (s.calcRunId !== run.id) continue;
    const key = `${s.market}|${s.side}|${s.line}|${s.teamRef || ''}`;
    if (!byMarket.has(key)) byMarket.set(key, s);
  }

  const today = new Date();
  const iso = (d) => d.toISOString().slice(0, 10);
  const from = iso(new Date(today.getTime() - 86400000));
  const to = iso(new Date(today.getTime() + HORIZON_DAYS * 86400000));

  const upcoming = dump.game
    .filter((g) => g.leagueCode === league && (g.status === 'SCHEDULED' || g.status === 'LIVE'))
    .filter((g) => g.playDate >= from && g.playDate <= to)
    .sort((a, b) => a.playDate.localeCompare(b.playDate) || a.id - b.id);

  const out = [];
  for (const s of byMarket.values()) {
    if (s.maxStreak < MIN_HISTORY) continue;
    if (s.currentStreak < s.maxStreak - NEAR_MAX_GAP) continue;

    const matches = upcoming.filter((g) => {
      const t = s.teamRef;
      if (t == null) return true;
      if (t === 'HOME' || t === 'AWAY') return true;
      return g.homeName.toLowerCase() === t.toLowerCase() || g.awayName.toLowerCase() === t.toLowerCase();
    }).slice(0, MAX_PICKS_PER_GAME);

    out.push({
      bet: label(s.market, s.side, s.line, s.teamRef),
      currentStreak: s.currentStreak,
      maxStreak: s.maxStreak,
      status: s.currentStreak === s.maxStreak ? 'MAX' : 'NEAR_MAX',
      matches: matches.map((m) => ({ home: m.homeName, away: m.awayName, playDate: m.playDate }))
    });
  }
  return out.sort((a, b) => b.currentStreak - a.currentStreak);
}

function fetchBackend(league, method) {
  return new Promise((resolve, reject) => {
    const url = `/api/alerts/drawdown?league=${encodeURIComponent(league)}&method=${encodeURIComponent(method)}`;
    http.get({ host: '127.0.0.1', port: PORT, path: url }, (res) => {
      let b = '';
      res.on('data', (c) => (b += c));
      res.on('end', () => {
        try { resolve(JSON.parse(b)); } catch (e) { reject(e); }
      });
    }).on('error', reject);
  });
}

(async () => {
  const dump = JSON.parse(fs.readFileSync(DUMP, 'utf8'));
  console.log('Дамп:', DUMP);
  console.log('Прогонов в дампе:', dump.calcRun.length, '| market_stat:', dump.marketStat.length);

  // Методы, по которым в дампе есть завершённые прогоны.
  const methods = [...new Set(dump.calcRun.filter((r) => r.status === 'DONE').map((r) => r.method))];
  const leagues = [...new Set(dump.calcRun.filter((r) => r.status === 'DONE').map((r) => r.leagueCode))];
  console.log('Лиг:', leagues.length, '| методов:', methods.length);

  let total = 0, maxCnt = 0, nearCnt = 0, noMatch = 0;
  const samples = [];
  for (const lg of leagues) {
    for (const m of methods) {
      const a = alertsFromDump(dump, lg, m);
      if (!a.length) continue;
      total += a.length;
      a.forEach((x) => {
        if (x.status === 'MAX') maxCnt++; else nearCnt++;
        if (x.matches.length === 0) noMatch++;
      });
      if (samples.length < 3) samples.push({ league: lg, method: m, alerts: a.slice(0, 2) });
    }
  }

  console.log('\n--- Результат по дампу ---');
  console.log('алертов всего:', total);
  console.log('  MAX (текущая = рекорд):', maxCnt);
  console.log('  NEAR_MAX (на 1 меньше):', nearCnt);
  console.log('  без матчей:', noMatch);

  samples.forEach((s) => {
    console.log(`\nПример ${s.league}/${s.method}:`);
    s.alerts.forEach((a) => {
      console.log('  ', a.bet, `| cur ${a.currentStreak} max ${a.maxStreak} | ${a.status} | матчей`, a.matches.length);
      a.matches.slice(0, 2).forEach((m) => console.log('      ', m.playDate, m.home, '-', m.away));
    });
  });

  // Сверка с бэкендом, если он запущен.
  try {
    console.log('\n--- Сверка с бэкендом ---');
    let mismatches = 0, checked = 0;
    for (const lg of leagues) {
      for (const m of methods) {
        let remote;
        try { remote = await fetchBackend(lg, m); } catch (e) { break; }
        const local = alertsFromDump(dump, lg, m);
        checked++;
        const key = (x) => `${x.bet}|${x.currentStreak}|${x.maxStreak}|${x.status}`;
        const a = local.map(key).sort();
        const b = (remote || []).map(key).sort();
        if (a.join('\n') !== b.join('\n')) {
          mismatches++;
          if (mismatches <= 3) {
            console.log(`  РАСХОЖДЕНИЕ ${lg}/${m}: дампом ${a.length}, бэкендом ${b.length}`);
          }
        }
      }
    }
    console.log(`проверено комбинаций: ${checked}, расхождений: ${mismatches}`);
  } catch (e) {
    console.log('\nБэкенд недоступен — сверка пропущена:', e.message);
  }
})();