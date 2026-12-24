import React, { useEffect, useMemo, useState } from 'react'
import { api, kickoffDate, kickoffTime } from '../api.js'

export default function Predictions({ league }) {
  const [rows, setRows] = useState([])
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [note, setNote] = useState('')
  const [method, setMethod] = useState('')

  const load = () => {
    const from = new Date().toISOString().slice(0, 10)
    const to = new Date(Date.now() + 14 * 86400000).toISOString().slice(0, 10)
    return api.predictions(league, { from, to, limit: 2000 }).then(setRows).catch((e) => setError(e.message))
  }

  useEffect(() => { setError(''); load() }, [league])

  const methods = useMemo(() => [...new Set(rows.map((r) => r.method))], [rows])
  const filtered = method ? rows.filter((r) => r.method === method) : rows

  const run = async () => {
    setBusy(true)
    setNote('')
    try {
      const r = await api.forecast(league)
      setNote(`пересчитано рынков: ${r.calcRunIds.length}, матчей в прогнозе: ${r.upcoming}, ставок: ${r.predictions}`
        + (r.errors?.length ? '; ошибки: ' + r.errors.join('; ') : ''))
      await load()
    } catch (e) {
      setError(e.message)
    } finally {
      setBusy(false)
    }
  }

  const byDate = useMemo(() => {
    const map = new Map()
    for (const r of filtered) {
      // Дату берём в поясе пользователя — тот же пересчёт, что и для времени.
      const day = kickoffDate(r.kickoffAt) || r.playDate
      if (!map.has(day)) map.set(day, [])
      map.get(day).push(r)
    }
    return [...map.entries()].sort((a, b) => a[0].localeCompare(b[0]))
  }, [filtered])

  return (
    <>
      {error && <div className="msg err">{error}</div>}
      {note && <div className="msg ok">{note}</div>}

      <div className="panel">
        <h2>Прогнозы на ближайшие матчи</h2>
        <div className="controls">
          <button className="btn green" onClick={run} disabled={busy}>
            {busy ? 'Пересчёт…' : 'Пересчитать и собрать прогнозы'}
          </button>
          <label className="field">Метод
            <select value={method} onChange={(e) => setMethod(e.target.value)}>
              <option value="">все методы</option>
              {methods.map((m) => <option key={m} value={m}>{m}</option>)}
            </select>
          </label>
          <span className="muted small">
            Пороги отбора: выборка ≥ 20 матчей, выход ≥ 55%, ROI &gt; 0. Ставка берётся
            из предсказанного методам счёта, проходимость — на выборке того же сезона.
            В прогнозы идут только ставки, отмеченные чекбоксом «в подбор» в статистике
            рынков метода; «Просадка» — сколько матчей подряд метод проигрывал на этой ставке.
          </span>
        </div>

        {!byDate.length && (
          <div className="muted">
            Прогнозов нет. Нужно: (1) сыгранные матчи для расчёта статистики,
            (2) хотя бы один матч со статусом «запланирован» — их даёт синхронизация NHL на будущую дату.
          </div>
        )}

        {byDate.map(([date, list]) => (
          <div key={date} style={{ marginBottom: 18 }}>
            <h3 style={{ margin: '0 0 8px', fontSize: 13, color: 'var(--amber)' }}>{date}</h3>
            <table>
              <thead>
                <tr>
                  <th>Время</th><th>Матч</th><th>Метод</th><th>Ставка</th>
                  <th className="num">ROI</th><th className="num">Выход</th><th className="num">Выборка</th>
                  <th className="num">Просадка</th>
                </tr>
              </thead>
              <tbody>
                {list.map((r) => (
                  <tr key={r.id}>
                    <td className="muted">{kickoffTime(r.kickoffAt)}</td>
                    <td>{r.home} — {r.away}</td>
                    <td>{r.method}</td>
                    <td>{r.note}</td>
                    <td className={'num ' + (r.roi >= 0 ? 'pos' : 'neg')}>{(r.roi * 100).toFixed(1)}%</td>
                    <td className="num">{r.hitRate}%</td>
                    <td className="num muted">{r.samples}</td>
                    <td className={'num ' + (r.maxStreak >= 5 ? 'neg' : 'muted')}
                        title="Сколько матчей подряд этот метод проигрывал на этой ставке">
                      {r.maxStreak || 0}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ))}
      </div>
    </>
  )
}
