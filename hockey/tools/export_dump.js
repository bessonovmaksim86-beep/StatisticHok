#!/usr/bin/env node
/**
 * Выгрузка стартового дампа из MySQL для импорта в приложение.
 *
 *     node tools/export_dump.js [output.json]
 *
 * Отбор данных сделан не «всё подряд», а по тому, что приложению действительно нужно:
 *
 *  - market_stat берётся только из последних прогонов каждого метода (≈15 тыс. строк
 *    вместо 399 тыс.): серия непопаданий не режется сезоном, поэтому более старые
 *    прогоны на результат алертов не влияют;
 *  - odds_line — только по будущим матчам: котировки на уже сыгранные нужны для
 *    исторического ROI, который на телефоне не пересчитывается;
 *  - prediction — только по будущим матчам, по той же причине.
 *
 * Полные исторические таблицы остаются в MySQL: пересчёт статистики выполняет бэкенд.
 */
'use strict';

const { execFileSync } = require('child_process');
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

const MYSQL = process.env.MYSQL_BIN
  || 'C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysql.exe';
const OUT = process.argv[2]
  || path.join(__dirname, '..', 'android', 'app', 'src', 'main', 'assets', 'dump.json.gz');

const DB = {
  host: process.env.DB_HOST || '127.0.0.1',
  port: process.env.DB_PORT || '3306',
  user: process.env.DB_USER || 'root',
  password: process.env.DB_PASSWORD || '12345',
  schema: process.env.DB_SCHEMA || 'hockey_stats'
};

/**
 * Запрос к базе в виде TSV. Пустые значения MySQL отдаёт как NULL — приводим к null,
 * иначе в приложении «нет данных» превратилось бы в строку "NULL".
 */
function query(sql) {
  const args = [
    `-u${DB.user}`, `-p${DB.password}`, `-h${DB.host}`, `-P${DB.port}`,
    DB.schema, '--batch', '--raw', '--skip-column-names',
    '--default-character-set=utf8mb4', '-e', sql
  ];
  const out = execFileSync(MYSQL, args, {
    encoding: 'utf8',
    maxBuffer: 512 * 1024 * 1024,
    env: { ...process.env, MYSQL_PWD: DB.password }
  });
  return out.split('\n').filter((l) => l.length > 0).map((line) => {
    // MySQL в Windows отдаёт строки с CRLF: «\r» оставался бы в последней колонке
    // каждой записи и попадал бы в имя команды прямо в уведомление.
    const cells = line.replace(/\r$/, '').split('\t');
    return cells.map((c) => (c === 'NULL' ? null : c));
  });
}

/** Строки TSV → объекты по списку колонок; числа приводятся к типам. */
function rows(sql, cols, numbers = {}) {
  return query(sql).map((cells) => {
    const o = {};
    cols.forEach((c, i) => {
      let v = cells[i];
      if (v === null) {
        o[c] = null;
        return;
      }
      if (numbers[c] === 'int') o[c] = parseInt(v, 10);
      else if (numbers[c] === 'float') o[c] = parseFloat(v);
      else o[c] = v;
    });
    return o;
  });
}

console.log('Выгрузка из', `${DB.host}:${DB.port}/${DB.schema}`);

// Идентификаторы последних прогонов каждого метода: на них опирается и market_stat,
// и сам calc_run. Один и тот же подзапрос, поэтому считаем его один раз.
const latestRuns = query(`
    select max(id) from calc_run where status = 'DONE' group by league_code, method
`).flat();
console.log('последних прогонов:', latestRuns.length);

const inList = latestRuns.length ? latestRuns.join(',') : '0';

const dump = {
  version: 1,
  exportedAt: new Date().toISOString(),
  source: `${DB.host}:${DB.port}/${DB.schema}`,

  league: rows(
    'select id, code, name, country, source from league order by id',
    ['id', 'code', 'name', 'country', 'source'],
    { id: 'int' }
  ),

  team: rows(
    'select id, league_id, name, short_name, external_id from team order by id',
    ['id', 'leagueId', 'name', 'shortName', 'externalId'],
    { id: 'int', leagueId: 'int' }
  ),

  // leagueCode/homeName/awayName — денормализация: телефонный экран не должен джойнить
  // три таблицы ради названия матча в уведомлении.
  game: rows(
    `select g.id, g.league_id, l.code, g.season, g.play_date, g.kickoff_at,
            g.home_team_id, g.away_team_id, g.home_score, g.away_score,
            g.status, g.period_type, g.source, g.external_id,
            th.name, ta.name
       from game g
       join league l on l.id = g.league_id
       join team th on th.id = g.home_team_id
       join team ta on ta.id = g.away_team_id
      order by g.id`,
    ['id', 'leagueId', 'leagueCode', 'season', 'playDate', 'kickoffAt',
      'homeTeamId', 'awayTeamId', 'homeScore', 'awayScore',
      'status', 'periodType', 'source', 'externalId', 'homeName', 'awayName'],
    { id: 'int', leagueId: 'int', homeTeamId: 'int', awayTeamId: 'int',
      homeScore: 'int', awayScore: 'int' }
  ),

  gamePeriod: rows(
    `select id, game_id, period_no, home_goals, away_goals from game_period order by id`,
    ['id', 'gameId', 'periodNo', 'homeGoals', 'awayGoals'],
    { id: 'int', gameId: 'int', periodNo: 'int', homeGoals: 'int', awayGoals: 'int' }
  ),

  // Прогоны, на которые ссылается market_stat и prediction: без них статистика
  // и прогнозы остались бы без метода и чемпионата. Берём все прогоны, на которые
  // есть ссылки из market_stat или prediction для будущих матчей.
  calcRun: rows(
    `select id, league_code, method, window_size, started_at, finished_at,
            games_total, status, message
       from calc_run
      where id in (${inList})
         or id in (select calc_run_id from market_stat)
         or id in (select calc_run_id from prediction p join game g on g.id = p.game_id where g.status in ('SCHEDULED','LIVE'))
      order by id`,
    ['id', 'leagueCode', 'method', 'windowSize', 'startedAt', 'finishedAt',
      'gamesTotal', 'status', 'message'],
    { id: 'int', windowSize: 'int', gamesTotal: 'int' }
  ),

  marketStat: rows(
    `select id, calc_run_id, league_code, season, method, market, side, line, team_ref,
            wins, losses, pushes, priced, max_streak, current_streak, avg_streak,
            current_drawdown, max_drawdown, roi, avg_coef
       from market_stat where calc_run_id in (${inList}) order by id`,
    ['id', 'calcRunId', 'leagueCode', 'season', 'method', 'market', 'side', 'line', 'teamRef',
      'wins', 'losses', 'pushes', 'priced', 'maxStreak', 'currentStreak', 'avgStreak',
      'currentDrawdown', 'maxDrawdown', 'roi', 'avgCoef'],
    { id: 'int', calcRunId: 'int', line: 'float', wins: 'int', losses: 'int', pushes: 'int',
      priced: 'int', maxStreak: 'int', currentStreak: 'int', avgStreak: 'float',
      currentDrawdown: 'float', maxDrawdown: 'float', roi: 'float', avgCoef: 'float' }
  ),

  // Котировки только на будущие матчи: исторический ROI на телефоне не пересчитывается.
  oddsLine: rows(
    `select o.id, o.game_id, o.bookmaker, o.market, o.side, o.line, o.coef, o.team_ref, o.captured_at
       from odds_line o
       join game g on g.id = o.game_id
      where g.status in ('SCHEDULED','LIVE')
      order by o.id`,
    ['id', 'gameId', 'bookmaker', 'market', 'side', 'line', 'coef', 'teamRef', 'capturedAt'],
    { id: 'int', gameId: 'int', line: 'float', coef: 'float' }
  ),

  prediction: rows(
    `select p.id, p.calc_run_id, p.game_id, p.method, p.market, p.side, p.line,
            p.expected, p.hit_rate, p.roi, p.samples, p.max_streak, p.note, p.created_at
       from prediction p
       join game g on g.id = p.game_id
      where g.status in ('SCHEDULED','LIVE')
      order by p.id`,
    ['id', 'calcRunId', 'gameId', 'method', 'market', 'side', 'line',
      'expected', 'hitRate', 'roi', 'samples', 'maxStreak', 'note', 'createdAt'],
    { id: 'int', calcRunId: 'int', gameId: 'int', line: 'float', expected: 'float',
      hitRate: 'float', roi: 'float', samples: 'int', maxStreak: 'int' }
  ),

  pickSelection: rows(
    `select id, league_code, method, market, side, line, team_ref, created_at
       from pick_selection order by id`,
    ['id', 'leagueCode', 'method', 'market', 'side', 'line', 'teamRef', 'createdAt'],
    { id: 'int', line: 'float' }
  )
};

fs.mkdirSync(path.dirname(OUT), { recursive: true });
// Дамп сжимается: JSON табличного вида даёт ~20×, а APK не должен раздуваться
// ради данных, которые всё равно лежат в локальной базе.
const json = JSON.stringify(dump);
fs.writeFileSync(OUT, zlib.gzipSync(Buffer.from(json, 'utf8'), { level: 9 }));

const bytes = fs.statSync(OUT).size;
console.log('\nГотово:', OUT);
console.log('размер:', (bytes / 1024 / 1024).toFixed(2), 'МБ (без сжатия',
  (json.length / 1024 / 1024).toFixed(2), 'МБ)');
Object.entries(dump).forEach(([k, v]) => {
  if (Array.isArray(v)) console.log('  ' + k.padEnd(14), v.length);
});