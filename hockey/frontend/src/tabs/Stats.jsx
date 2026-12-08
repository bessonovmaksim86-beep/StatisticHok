import React, { useEffect, useMemo, useState } from 'react'
import { Bar, Line } from 'react-chartjs-2'
import { api } from '../api.js'
import { COLORS, alpha, baseOptions } from '../charts.js'

// Каждый рынок имеет свои стороны и линии: у тоталов это «больше/меньше»,
// у форы — хозяева/гости, у «обе забьют» — да/нет, у исхода — П1/Х/П2.
const MARKETS = [
  { value: 'TOTAL', label: 'Тотал матча' },
  { value: 'TEAM_TOTAL', label: 'Тотал команды' },
  { value: 'HANDICAP', label: 'Фора (гандикап)' },
  { value: 'BOTH_SCORE', label: 'Обе забьют' },
  { value: 'MATCH_RESULT', label: 'Исход матча' }
]

const SIDES_BY_MARKET = {
  TOTAL: [
    { value: 'OVER', label: 'Больше' },
    { value: 'UNDER', label: 'Меньше' }
  ],
  TEAM_TOTAL: [
    { value: 'OVER', label: 'Больше' },
    { value: 'UNDER', label: 'Меньше' }
  ],
  HANDICAP: [
    { value: 'HOME', label: 'Хозяева' },
    { value: 'AWAY', label: 'Гости' }
  ],
  BOTH_SCORE: [
    { value: 'OVER', label: 'Да' },
    { value: 'UNDER', label: 'Нет' }
  ],
  MATCH_RESULT: [
    { value: 'HOME_WIN', label: 'П1 — победа хозяев' },
    { value: 'DRAW', label: 'Х — ничья' },
    { value: 'AWAY_WIN', label: 'П2 — победа гостей' }
  ]
}

const LINES_BY_MARKET = {
  TOTAL: ['4.50', '5.50', '6.50'],
  TEAM_TOTAL: ['1.50', '2.50', '3.50', '4.50'],
  HANDICAP: ['-1.50', '-0.50', '0.50', '1.50'],
  BOTH_SCORE: ['0.50'],
  // Служебная линия: у исхода её нет, но в БД рынок хранится с линией 0,50.
  MATCH_RESULT: ['0.50']
}

const SIDE_LABEL = {
  OVER: 'больше', UNDER: 'меньше',
  HOME: 'хозяева', AWAY: 'гости',
  HOME_WIN: 'П1', DRAW: 'Х', AWAY_WIN: 'П2'
}

// У бинарных рынков линия в БД служебная (0,50) — в таблице показываем её смысл.
// Исход играется по основным трём периодам: в хоккее после ОТ ничьих не бывает.
const LINE_LABEL = {
  BOTH_SCORE: 'линия 0,5',
  MATCH_RESULT: 'основное время'
}

function lineText(r) {
  const label = LINE_LABEL[r.market]
  return label ? `${label} (${String(r.line).replace('.', ',')})` : String(r.line).replace('.', ',')
}

export default function Stats({ league, leagues, setLeague }) {
  const [methods, setMethods] = useState([])
  const [method, setMethod] = useState('')
  const [market, setMarket] = useState('TOTAL')
  const [side, setSide] = useState('OVER')
  const [line, setLine] = useState('5.50')
  const [season, setSeason] = useState('')
  // Для индивидуальных тоталов статистика своя у каждой из команд матча.
  const [teamRef, setTeamRef] = useState('HOME')
  const [rows, setRows] = useState([])
  const [error, setError] = useState('')
  const [seasons, setSeasons] = useState([])

  useEffect(() => {
    api.methods().then((ms) => {
      setMethods(ms)
      if (!method && ms.length) setMethod(ms[0])
    }).catch(() => {})
  }, [])

  useEffect(() => {
    if (!method) return
    setError('')
    // Сначала получаем список сезонов, затем данные по выбранному.
    api.seasons(league, method).then((ss) => {
      setSeasons(ss)
      // Если текущий сезон исчез (сменили метод) — берём самый свежий.
      if (ss.length && !ss.includes(season)) setSeason(ss[0])
    }).catch(() => setSeasons([]))

    api.roi(league, method, season).then(setRows).catch((e) => setError(e.message))
  }, [league, method, season])

  // Команда значима только для индивидуальных тоталов: на остальных рынках
  // в статистике стоит пустой teamRef, и фильтр по нему обнулил бы выдачу.
  const tr = market === 'TEAM_TOTAL' ? teamRef : null

  // Для выбранного рынка собираем сравнение по всем методам.
  const [compare, setCompare] = useState([])
  useEffect(() => {
    if (!methods.length) return
    api.roiCompare(league, market, side, line, season, tr).then(setCompare).catch(() => setCompare([]))
  }, [league, market, side, line, season, tr, methods])

  // Динамика одного рынка по сезонам — видно смещение закономерности.
  const [trend, setTrend] = useState([])
  useEffect(() => {
    if (!method || !seasons.length) return
    api.roiBySeason(league, method, market, side, line, tr)
      .then(setTrend).catch(() => setTrend([]))
  }, [league, method, market, side, line, tr, seasons])

  const filtered = useMemo(
    () => rows.filter((r) => r.market === market && r.side === side && String(r.line) === line
      && (tr ? r.teamRef === tr : !r.teamRef)),
    [rows, market, side, line, tr]
  )

  const sides = SIDES_BY_MARKET[market] || SIDES_BY_MARKET.TOTAL
  const linesForMarket = LINES_BY_MARKET[market] || LINES_BY_MARKET.TOTAL

  // При смене рынка стороны и линия могли стать недопустимыми — сбрасываем к первым доступным.
  const changeMarket = (next) => {
    setMarket(next)
    const nextSides = SIDES_BY_MARKET[next] || SIDES_BY_MARKET.TOTAL
    const nextLines = LINES_BY_MARKET[next] || LINES_BY_MARKET.TOTAL
    if (!nextSides.some((s) => s.value === side)) setSide(nextSides[0].value)
    if (!nextLines.includes(line)) setLine(nextLines[0])
  }

  // Бинарные рынки (обе забьют, исход) не имеют линии в привычном смысле —
  // прятать селектор линии там, где она одна и служебная.
  const showLineSelect = linesForMarket.length > 1
  // Индивидуальный тотал считается отдельно для 1-й и 2-й команды матча.
  const showTeamSelect = market === 'TEAM_TOTAL'

  return (
    <>
      {error && <div className="msg err">{error}</div>}

      <div className="panel">
        <h2>Сравнение методов</h2>
        <div className="controls">
          <label className="field">Лига
            <select value={league} onChange={(e) => setLeague(e.target.value)}>
              {leagues.map((l) => <option key={l.code} value={l.code}>{l.name}</option>)}
            </select>
          </label>
          {seasons.length > 0 && (
            <label className="field">Сезон
              <select value={season} onChange={(e) => setSeason(e.target.value)}>
                {seasons.map((s) => <option key={s} value={s}>{s}</option>)}
              </select>
            </label>
          )}
          <label className="field">Рынок
            <select value={market} onChange={(e) => changeMarket(e.target.value)}>
              {MARKETS.map((m) => <option key={m.value} value={m.value}>{m.label}</option>)}
            </select>
          </label>
          <label className="field">Сторона
            <select value={side} onChange={(e) => setSide(e.target.value)}>
              {sides.map((s) => <option key={s.value} value={s.value}>{s.label}</option>)}
            </select>
          </label>
          {showTeamSelect && (
            <label className="field">Команда
              <select value={teamRef} onChange={(e) => setTeamRef(e.target.value)}>
                <option value="HOME">1-я команда (хозяева)</option>
                <option value="AWAY">2-я команда (гости)</option>
              </select>
            </label>
          )}
          {showLineSelect && (
            <label className="field">Линия
              <select value={line} onChange={(e) => setLine(e.target.value)}>
                {linesForMarket.map((l) => <option key={l} value={l}>{l.replace('.', ',')}</option>)}
              </select>
            </label>
          )}
        </div>
        <div className="chart-wrap">
          {compare.length ? (
            <Bar
              data={{
                labels: compare.map((c) => c.method),
                datasets: [
                  {
                    label: 'ROI, %',
                    data: compare.map((c) => +(c.roi * 100).toFixed(2)),
                    backgroundColor: compare.map((c) => (c.roi >= 0 ? alpha(COLORS.green, .75) : alpha(COLORS.red, .75))),
                    borderColor: compare.map((c) => (c.roi >= 0 ? COLORS.green : COLORS.red)),
                    borderWidth: 1,
                    borderRadius: 5,
                    yAxisID: 'y'
                  },
                  {
                    label: 'выборка, матчей',
                    type: 'line',
                    data: compare.map((c) => c.samples),
                    borderColor: COLORS.violet,
                    backgroundColor: COLORS.violet,
                    pointRadius: 3,
                    yAxisID: 'y1'
                  }
                ]
              }}
              options={baseOptions({
                scales: {
                  x: { grid: { display: false } },
                  y: { title: { display: true, text: 'ROI, %' } },
                  y1: { position: 'right', beginAtZero: true, grid: { display: false },
                        title: { display: true, text: 'матчей' } }
                }
              })}
            />
          ) : (
            <div className="muted">По этой комбинации расчёта нет.</div>
          )}
        </div>
      </div>

      {trend.length > 1 && (
        <div className="panel">
          <h2>Динамика по сезонам</h2>
          <p className="muted small">
            {MARKETS.find((m) => m.value === market)?.label}, {SIDE_LABEL[side] || side}
            {showLineSelect ? `, линия ${line.replace('.', ',')}` : ''} — ROI по каждому сезону.
          </p>
          <div className="chart-wrap">
            <Line
              data={{
                labels: [...trend].reverse().map((t) => t.season),
                datasets: [{
                  label: 'ROI, %',
                  data: [...trend].reverse().map((t) => +(t.roi * 100).toFixed(2)),
                  borderColor: COLORS.violet,
                  backgroundColor: alpha(COLORS.violet, .2),
                  fill: true,
                  tension: 0.3,
                  pointRadius: 4
                }]
              }}
              options={baseOptions({
                scales: {
                  x: { grid: { display: false } },
                  y: { title: { display: true, text: 'ROI, %' } }
                }
              })}
            />
          </div>
          <div className="small muted">
            {trend.map((t, i) => (
              <div key={i}>{t.season}: прошло {t.wins}, не прошло {t.losses},
                ROI {(t.roi * 100).toFixed(2)}%</div>
            ))}
          </div>
        </div>
      )}

      <div className="panel">
        <h2>Рынки метода {method || ''}</h2>
        <div className="controls">
          <label className="field">Метод
            <select value={method} onChange={(e) => setMethod(e.target.value)}>
              {methods.map((m) => <option key={m} value={m}>{m}</option>)}
            </select>
          </label>
        </div>
        <div className="scroll">
          <table>
            <thead>
              <tr>
                <th>Рынок</th><th>Команда</th><th>Сторона</th><th className="num">Линия</th>
                <th className="num">Прошло</th><th className="num">Не прошло</th><th className="num">Возврат</th>
                <th className="num">Выход</th><th className="num">ROI</th><th className="num">Выборка</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((r, i) => (
                <tr key={i}>
                  <td>{MARKETS.find((m) => m.value === r.market)?.label || r.market}</td>
                  <td>{r.teamRef === 'HOME' ? 'хозяева' : r.teamRef === 'AWAY' ? 'гости' : '—'}</td>
                  <td>{SIDE_LABEL[r.side] || r.side}</td>
                  <td className="num">{lineText(r)}</td>
                  <td className="num pos">{r.wins}</td>
                  <td className="num neg">{r.losses}</td>
                  <td className="num muted">{r.pushes}</td>
                  <td className="num">{r.hitRate}%</td>
                  <td className={'num ' + (r.roi >= 0 ? 'pos' : 'neg')}>{(r.roi * 100).toFixed(1)}%</td>
                  <td className="num muted">{r.samples}</td>
                </tr>
              ))}
              {!rows.length && <tr><td colSpan="10" className="muted">Нет расчёта по этому методу.</td></tr>}
            </tbody>
          </table>
        </div>
      </div>

      {filtered.length > 0 && (
        <div className="panel">
          <h2>Детали выбранного рынка</h2>
          {filtered.map((r, i) => (
            <div key={i} className="small muted">
              {r.method}: прошло {r.wins}, не прошло {r.losses}, возврат {r.pushes},
              ROI {(r.roi * 100).toFixed(2)}% на выборке {r.samples}
            </div>
          ))}
        </div>
      )}
    </>
  )
}
