import React, { useEffect, useMemo, useState } from 'react'
import { Bar, Line, Doughnut } from 'react-chartjs-2'
import { api } from '../api.js'
import { COLORS, alpha, baseOptions } from '../charts.js'

// Те же рынки/стороны/линии, что и во вкладке «Статистика рынков» — «система такая же».
const MARKETS = [
  { value: 'TOTAL', label: 'Тотал матча' },
  { value: 'TEAM_TOTAL', label: 'Тотал команды' },
  { value: 'HANDICAP', label: 'Фора (гандикап)' },
  { value: 'BOTH_SCORE', label: 'Обе забьют' },
  { value: 'MATCH_RESULT', label: 'Исход матча' },
  { value: 'DOUBLE_CHANCE', label: 'Команда не проиграет' }
]
const SIDES_BY_MARKET = {
  TOTAL: [{ value: 'OVER', label: 'Больше' }, { value: 'UNDER', label: 'Меньше' }],
  TEAM_TOTAL: [{ value: 'OVER', label: 'Больше' }, { value: 'UNDER', label: 'Меньше' }],
  HANDICAP: [{ value: 'HOME', label: 'Хозяева' }, { value: 'AWAY', label: 'Гости' }],
  BOTH_SCORE: [{ value: 'OVER', label: 'Да' }, { value: 'UNDER', label: 'Нет' }],
  MATCH_RESULT: [
    { value: 'HOME_WIN', label: 'П1' }, { value: 'DRAW', label: 'Х' }, { value: 'AWAY_WIN', label: 'П2' }
  ],
  DOUBLE_CHANCE: [
    { value: 'HOME', label: '1X' }, { value: 'AWAY', label: '2X' }
  ]
}
const LINES_BY_MARKET = {
  TOTAL: ['4.50', '5.50', '6.50'],
  TEAM_TOTAL: ['1.50', '2.50', '3.50', '4.50'],
  HANDICAP: ['-1.50', '-0.50', '0.50', '1.50'],
  BOTH_SCORE: ['0.50'],
  MATCH_RESULT: ['0.50'],
  DOUBLE_CHANCE: ['0.50']
}

/** Гистограмма фактических тоталов матчей: наглядно видно, где «сидит» линия 5.5. */
function totalHistogram(games) {
  const buckets = new Map()
  for (const g of games) {
    if (g.status !== 'FINAL') continue
    const total = (g.homeScore ?? 0) + (g.awayScore ?? 0)
    buckets.set(total, (buckets.get(total) || 0) + 1)
  }
  const keys = [...buckets.keys()].sort((a, b) => a - b)
  return { labels: keys.map(String), values: keys.map((k) => buckets.get(k)) }
}

/** Средний тотал по скользящему окну из 10 матчей — тренд результативности лиги. */
function rollingAvgTotal(games, window = 10) {
  const finished = games
    .filter((g) => g.status === 'FINAL')
    .sort((a, b) => a.playDate.localeCompare(b.playDate))
  const labels = []
  const values = []
  for (let i = window - 1; i < finished.length; i++) {
    let sum = 0
    for (let j = i - window + 1; j <= i; j++) {
      sum += (finished[j].homeScore ?? 0) + (finished[j].awayScore ?? 0)
    }
    labels.push(finished[i].playDate)
    values.push(+(sum / window).toFixed(2))
  }
  return { labels, values }
}

export default function Dashboard({ league, summary }) {
  const [seasons, setSeasons] = useState([])
  const [season, setSeason] = useState('')
  const [market, setMarket] = useState('TOTAL')
  const [side, setSide] = useState('OVER')
  const [line, setLine] = useState('5.50')
  // Для индивидуального тотала: 1-я команда (хозяева) или 2-я (гости).
  const [teamRef, setTeamRef] = useState('HOME')
  const [compare, setCompare] = useState([])
  const [games, setGames] = useState([])
  const [error, setError] = useState('')

  const sides = SIDES_BY_MARKET[market] || SIDES_BY_MARKET.TOTAL
  const lines = LINES_BY_MARKET[market] || LINES_BY_MARKET.TOTAL
  const isTeam = market === 'TEAM_TOTAL'

  const changeMarket = (next) => {
    setMarket(next)
    const ns = SIDES_BY_MARKET[next] || SIDES_BY_MARKET.TOTAL
    const nl = LINES_BY_MARKET[next] || LINES_BY_MARKET.TOTAL
    if (!ns.some((s) => s.value === side)) setSide(ns[0].value)
    if (!nl.includes(line)) setLine(nl[0])
  }

  useEffect(() => {
    api.seasons(league, 'Метод1').then((ss) => {
      setSeasons(ss)
      if (ss.length && !ss.includes(season)) setSeason(ss[0])
    }).catch(() => setSeasons([]))
  }, [league])

  useEffect(() => {
    setError('')
    const tr = isTeam ? teamRef : null
    api.roiCompare(league, market, side, line, season, tr).then(setCompare).catch((e) => setError(e.message))
    // Графики строятся по сыгранным матчам: без status=FINAL в выборку попали бы будущие игры.
    api.games(league, { status: 'FINAL', periods: false, limit: 3000 }).then(setGames).catch(() => {})
  }, [league, market, side, line, season, teamRef, isTeam])

  const hist = useMemo(() => totalHistogram(games), [games])
  const trend = useMemo(() => rollingAvgTotal(games), [games])

  const outcomes = useMemo(() => {
    const counts = { REG: 0, OT: 0, SO: 0 }
    games.filter((g) => g.status === 'FINAL').forEach((g) => {
      if (counts[g.periodType] !== undefined) counts[g.periodType]++
    })
    return counts
  }, [games])

  const marketLabel = MARKETS.find((m) => m.value === market)?.label || market
  const sideLabel = sides.find((s) => s.value === side)?.label || side

  const cards = [
    { label: 'Матчей в базе', value: summary?.games ?? '—', hint: `${summary?.finished ?? 0} со счётом` },
    { label: 'Команд', value: summary?.teams ?? '—', hint: `${summary?.leagues ?? 0} лиг` },
    { label: 'Активных прогнозов', value: summary?.predictions ?? '—', hint: 'на ближайшие матчи' },
    {
      label: `Лучший ROI: ${marketLabel}`,
      value: compare.length ? (Math.max(...compare.map((c) => c.roi)) * 100).toFixed(1) + '%' : '—',
      hint: compare.length ? compare.reduce((a, b) => (a.roi > b.roi ? a : b)).method : 'нет расчёта'
    }
  ]

  return (
    <>
      {error && <div className="msg err">{error}</div>}

      <div className="grid cols-4" style={{ marginBottom: 16 }}>
        {cards.map((c) => (
          <div className="card" key={c.label}>
            <h3>{c.label}</h3>
            <div className="value">{c.value}</div>
            <div className="hint">{c.hint}</div>
          </div>
        ))}
      </div>

      <div className="panel">
        <h2>ROI по методам</h2>
        <div className="controls">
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
          {isTeam && (
            <label className="field">Команда
              <select value={teamRef} onChange={(e) => setTeamRef(e.target.value)}>
                <option value="HOME">1-я (хозяева)</option>
                <option value="AWAY">2-я (гости)</option>
              </select>
            </label>
          )}
          {lines.length > 1 && (
            <label className="field">Линия
              <select value={line} onChange={(e) => setLine(e.target.value)}>
                {lines.map((l) => <option key={l} value={l}>{l.replace('.', ',')}</option>)}
              </select>
            </label>
          )}
          {seasons.length > 0 && (
            <label className="field">Сезон
              <select value={season} onChange={(e) => setSeason(e.target.value)}>
                {seasons.map((s) => <option key={s} value={s}>{s}</option>)}
              </select>
            </label>
          )}
        </div>
        <p className="muted small">
          {marketLabel}, {sideLabel}{lines.length > 1 ? `, линия ${line.replace('.', ',')}` : ''}
          {isTeam ? `, ${teamRef === 'HOME' ? '1-я команда' : '2-я команда'}` : ''}.
          ROI на синтетических коэффициентах, если в базе нет реальных котировок —
          это метрика качества сигнала, а не ожидаемая доходность.
        </p>
        <div className="chart-wrap">
          {compare.length ? (
            <Bar
              data={{
                labels: compare.map((c) => c.method),
                datasets: [{
                  label: 'ROI, доля на ставку',
                  data: compare.map((c) => +(c.roi * 100).toFixed(2)),
                  backgroundColor: compare.map((c) => (c.roi >= 0 ? alpha(COLORS.green, .75) : alpha(COLORS.red, .75))),
                  borderColor: compare.map((c) => (c.roi >= 0 ? COLORS.green : COLORS.red)),
                  borderWidth: 1,
                  borderRadius: 5
                }]
              }}
              options={baseOptions({
                plugins: {
                  legend: { display: false },
                  tooltip: {
                    callbacks: {
                      afterLabel: (ctx) => {
                        const c = compare[ctx.dataIndex]
                        return `прошло ${c.wins} / не прошло ${c.losses} / возврат ${c.pushes}\nвыборка: ${c.samples} матчей`
                      }
                    }
                  }
                },
                scales: { x: { grid: { display: false } }, y: { title: { display: true, text: 'ROI, %' } } }
              })}
            />
          ) : (
            <div className="muted">Нет данных по этой комбинации. Нажмите «Обновить» вверху для расчёта.</div>
          )}
        </div>
      </div>

      <div className="grid cols-2">
        <div className="panel">
          <h2>Распределение тоталов матчей</h2>
          <div className="chart-wrap">
            <Bar
              data={{
                labels: hist.labels,
                datasets: [{
                  label: 'матчей',
                  data: hist.values,
                  backgroundColor: alpha(COLORS.blue, .65),
                  borderColor: COLORS.blue,
                  borderWidth: 1,
                  borderRadius: 4
                }]
              }}
              options={baseOptions({ plugins: { legend: { display: false } },
                scales: { x: { title: { display: true, text: 'шайб в матче' } }, y: { title: { display: true, text: 'матчей' } } } })}
            />
          </div>
        </div>

        <div className="panel">
          <h2>Скользящий средний тотал (10 матчей)</h2>
          <div className="chart-wrap">
            {trend.values.length ? (
              <Line
                data={{
                  labels: trend.labels,
                  datasets: [{
                    label: 'средний тотал',
                    data: trend.values,
                    borderColor: COLORS.amber,
                    backgroundColor: alpha(COLORS.amber, .15),
                    fill: true,
                    tension: .3,
                    pointRadius: 2
                  }]
                }}
                options={baseOptions({ plugins: { legend: { display: false } },
                  scales: { x: { grid: { display: false }, ticks: { maxTicksLimit: 8 } }, y: { beginAtZero: false } } })}
              />
            ) : (
              <div className="muted">Нужно не менее 10 сыгранных матчей.</div>
            )}
          </div>
        </div>
      </div>

      <div className="panel">
        <h2>Как заканчивались матчи</h2>
        <div className="chart-wrap" style={{ height: 220, maxWidth: 460 }}>
          <Doughnut
            data={{
              labels: ['основное время', 'овертайм', 'буллиты'],
              datasets: [{
                data: [outcomes.REG, outcomes.OT, outcomes.SO],
                backgroundColor: [alpha(COLORS.blue, .8), alpha(COLORS.amber, .8), alpha(COLORS.violet, .8)],
                borderColor: '#17202f',
                borderWidth: 2
              }]
            }}
            options={baseOptions({ scales: {}, plugins: { legend: { position: 'right' } } })}
          />
        </div>
      </div>
    </>
  )
}
