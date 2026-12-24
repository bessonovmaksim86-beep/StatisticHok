import React, { useEffect, useMemo, useState } from 'react'
import { Bar } from 'react-chartjs-2'
import { api } from '../api.js'
import { COLORS, alpha, baseOptions } from '../charts.js'

const MARKET_LABEL = {
  HANDICAP: 'Фора',
  TOTAL: 'Тотал',
  TEAM_TOTAL: 'Тотал команды',
  BOTH_SCORE: 'обе забьют',
  MATCH_RESULT: 'Исход',
  DOUBLE_CHANCE: 'не проиграет'
}

const SIDE_LABEL = {
  HOME: 'хозяева', AWAY: 'гости',
  OVER: 'больше', UNDER: 'меньше',
  YES: 'да', NO: 'нет',
  HOME_WIN: 'П1', DRAW: 'Х', AWAY_WIN: 'П2'
}

export default function Strategies({ league, leagues, setLeague }) {
  const [seasons, setSeasons] = useState('2')
  const [rows, setRows] = useState([])
  const [bySeason, setBySeason] = useState([])
  const [signals, setSignals] = useState([])
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  const load = () => {
    setError('')
    setBusy(true)
    Promise.all([
      api.strategies(league, seasons),
      api.strategiesBySeason(league, seasons),
      api.strategySignals(league, null, null, 60)
    ])
      .then(([ranked, detail, sig]) => {
        setRows(ranked)
        setBySeason(detail)
        setSignals(sig)
      })
      .catch((e) => setError(e.message))
      .finally(() => setBusy(false))
  }

  useEffect(load, [league, seasons])

  const chart = useMemo(() => {
    if (!rows.length) return null
    return rows.map((r) => ({ label: `${r.strategy} (${r.mode})`, roi: +(r.roi).toFixed(2) }))
  }, [rows])

  // Разбивка по сезонам: стратегия|режим → { сезон: строка }
  const detail = useMemo(() => {
    const map = new Map()
    bySeason.forEach((r) => {
      const key = `${r.strategy}|${r.mode}`
      if (!map.has(key)) map.set(key, {})
      map.get(key)[r.season] = r
    })
    return map
  }, [bySeason])

  const seasonList = useMemo(() => {
    const set = new Set(bySeason.map((r) => r.season))
    return [...set].sort().reverse()
  }, [bySeason])

  return (
    <>
      {error && <div className="msg err">{error}</div>}

      <div className="panel">
        <h2>Стратегии на сериях результатов</h2>
        <p className="muted small">
          Четыре стратегии перенесены из десктопной версии: <b>Март</b> (3 победы подряд — на команду,
          3 поражения — на соперника), <b>Заслон</b> (3 поражения — ждём непроигрыша),
          <b> Качели</b> (3 победы — играем против) и <b>Трендовая</b> (4 результата из 5).
          Ставка играется на форy +1,5; серия считается по последним матчам команды строго
          до даты матча, поэтому расчёт не подглядывает в будущее. Каждый режим показан
          дважды: <i>флэт</i> (постоянная ставка) и <i>мартингейл</i> (удвоение до выигрыша).
        </p>
        <div className="controls">
          <label className="field">Лига
            <select value={league} onChange={(e) => setLeague(e.target.value)}>
              {leagues.map((l) => <option key={l.code} value={l.code}>{l.name}</option>)}
            </select>
          </label>
          <label className="field">Сезонов
            <select value={seasons} onChange={(e) => setSeasons(e.target.value)}>
              <option value="1">последний</option>
              <option value="2">два последних</option>
              <option value="3">три последних</option>
              <option value="0">все</option>
            </select>
          </label>
          <button className="btn green" onClick={load} disabled={busy}>
            {busy ? 'Расчёт…' : 'Пересчитать'}
          </button>
        </div>

        {chart && (
          <div className="chart-wrap">
            <Bar
              data={{
                labels: chart.map((c) => c.label),
                datasets: [{
                  label: 'ROI, %',
                  data: chart.map((c) => c.roi),
                  backgroundColor: chart.map((c) => (c.roi >= 0 ? alpha(COLORS.green, .75) : alpha(COLORS.red, .75))),
                  borderColor: chart.map((c) => (c.roi >= 0 ? COLORS.green : COLORS.red)),
                  borderWidth: 1,
                  borderRadius: 5
                }]
              }}
              options={baseOptions({
                indexAxis: 'y',
                plugins: { legend: { display: false } },
                scales: {
                  x: { title: { display: true, text: 'ROI, %' } },
                  y: { grid: { display: false } }
                }
              })}
            />
          </div>
        )}

        <div className="scroll">
          <table>
            <thead>
              <tr>
                <th>Стратегия</th><th>Режим</th>
                <th className="num">Ставок</th><th className="num">Прошло</th>
                <th className="num">Проход, %</th><th className="num">Оборот</th>
                <th className="num">Прибыль</th><th className="num">ROI</th>
                <th className="num">Макс. ставка</th><th className="num">Шаг</th>
                <th className="num">Просадка</th>
                {seasonList.map((s) => <th key={s} className="num">{s}</th>)}
              </tr>
            </thead>
            <tbody>
              {rows.map((r, i) => {
                const d = detail.get(`${r.strategy}|${r.mode}`) || {}
                return (
                  <tr key={i}>
                    <td><b>{r.strategy}</b></td>
                    <td>{r.mode}</td>
                    <td className="num">{r.bets}</td>
                    <td className="num pos">{r.wins}</td>
                    <td className="num">{r.bets ? (r.wins * 100 / r.bets).toFixed(1) : '0.0'}%</td>
                    <td className="num muted">{r.turnover}</td>
                    <td className={'num ' + (r.profit >= 0 ? 'pos' : 'neg')}>{r.profit}</td>
                    <td className={'num ' + (r.roi >= 0 ? 'pos' : 'neg')}>{r.roi.toFixed(1)}%</td>
                    <td className="num">{r.maxStake}</td>
                    <td className="num muted">{r.maxStep}</td>
                    <td className="num neg">{r.drawdown}</td>
                    {seasonList.map((s) => (
                      <td key={s} className={'num ' + (d[s] ? (d[s].roi >= 0 ? 'pos' : 'neg') : 'muted')}>
                        {d[s] ? `${d[s].roi.toFixed(0)}%` : '—'}
                      </td>
                    ))}
                  </tr>
                )
              })}
              {!rows.length && !busy && (
                <tr><td colSpan={11 + seasonList.length} className="muted">
                  По этой лиге стратегий пока нет — нужно не менее 20 сыгранных матчей.
                </td></tr>
              )}
            </tbody>
          </table>
        </div>
      </div>

      <div className="panel">
        <h2>Сигналы стратегий на ближайшие матчи</h2>
        <p className="muted small">
          Серии считаются по матчам, завершившимся <b>строго до</b> даты матча: ставка
          никогда не использует результат того матча, на который ставится.
        </p>
        <div className="scroll">
          <table>
            <thead>
              <tr>
                <th>Дата</th><th>Матч</th><th>Стратегия</th><th>Ставка</th>
                <th className="num">Линия</th><th>Основание</th>
              </tr>
            </thead>
            <tbody>
              {signals.flatMap((g) => g.signals.map((s, i) => (
                <tr key={`${g.gameId}-${s.strategy}-${i}`}>
                  <td>{i === 0 ? g.date : ''}</td>
                  <td>{i === 0 ? `${g.home} — ${g.away}` : ''}</td>
                  <td>{s.strategy}</td>
                  <td>{s.team} · {MARKET_LABEL[s.market] || s.market} {SIDE_LABEL[s.side] || s.side}</td>
                  <td className="num">{Number(s.line).toFixed(1).replace('.', ',')}</td>
                  <td className="small muted">{s.reason}</td>
                </tr>
              )))}
              {!signals.length && !busy && (
                <tr><td colSpan="6" className="muted">
                  Сейчас сигналов нет: ни у одной команды ближайших матчей нет нужной серии.
                </td></tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
    </>
  )
}
