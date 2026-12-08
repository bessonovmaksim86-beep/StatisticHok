import React, { useEffect, useMemo, useState } from 'react'
import { api, kickoffDate, kickoffTime } from '../api.js'

// Стратегии отличаются от методов прогноза: они играют только форy +1,5 по сериям.
const STRATEGIES = ['Март', 'Заслон', 'Качели', 'Трендовая']

export default function Picks({ league, leagues, setLeague }) {
  const [sources, setSources] = useState([])
  // Пустой выбор = все источники; включаем все по умолчанию.
  const [chosen, setChosen] = useState([])
  const [from, setFrom] = useState(new Date().toISOString().slice(0, 10))
  const [to, setTo] = useState(new Date(Date.now() + 14 * 86400000).toISOString().slice(0, 10))
  const [minCoef, setMinCoef] = useState('1.5')
  const [maxCoef, setMaxCoef] = useState('3.0')
  const [minRoi, setMinRoi] = useState('0')
  const [minHit, setMinHit] = useState('0')
  const [seasons, setSeasons] = useState('2')
  const [rows, setRows] = useState([])
  const [agree, setAgree] = useState([])
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    api.sources().then((ss) => {
      setSources(ss)
      setChosen(ss)
    }).catch(() => {})
  }, [])

  const load = () => {
    setError('')
    setBusy(true)
    const params = {
      league, from, to,
      minCoef, maxCoef: maxCoef || '5.0',
      // Если выбраны все источники — шлём пустой список (бэкенд сам возьмёт все).
      source: chosen.length === sources.length ? [] : chosen,
      minRoi, minHit, seasons, limit: 400
    }
    Promise.all([
      api.picks(params),
      api.agreement(league, chosen.length === sources.length ? [] : chosen, seasons)
        .catch(() => [])
    ])
      .then(([p, a]) => { setRows(p); setAgree(a) })
      .catch((e) => setError(e.message))
      .finally(() => setBusy(false))
  }

  useEffect(() => { if (sources.length) load() },
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [league, from, to, minCoef, maxCoef, minRoi, minHit, seasons, chosen])

  const toggle = (m) => {
    setChosen((prev) => prev.includes(m) ? prev.filter((x) => x !== m) : [...prev, m])
  }

  const summary = useMemo(() => {
    if (!rows.length) return null
    const avg = (f) => (rows.reduce((s, r) => s + f(r), 0) / rows.length)
    return {
      total: rows.length,
      multi: rows.filter((r) => r.agree > 1).length,
      avgCoef: avg((r) => Number(r.coef)).toFixed(2),
      avgHit: avg((r) => r.hitRate).toFixed(1),
      avgRoi: (avg((r) => Number(r.roi)) * 100).toFixed(1)
    }
  }, [rows])

  // Вероятность прохода для строки: эмпирическая (по истории совпадений), иначе средняя по методам.
  const agreeOf = (r) => agree.find((a) => a.matches === r.agree)
  const hitOf = (r) => {
    const a = agreeOf(r)
    if (a && a.stat && a.stat.bets >= 10) return { hit: a.stat.hitRate, roi: a.stat.roi * 100, src: 'совпадения' }
    return { hit: r.hitRate, roi: Number(r.roi) * 100, src: 'методы' }
  }

  const methods = sources.filter((s) => !STRATEGIES.includes(s))
  const strategies = sources.filter((s) => STRATEGIES.includes(s))

  return (
    <>
      {error && <div className="msg err">{error}</div>}

      <div className="panel">
        <h2>Подбор ставок под диапазон коэффициентов</h2>
        <p className="muted small">
          Метод предсказывает точный счёт матча — из счёта выводятся конкретные ставки;
          стратегии дают ставку на форy +1,5 по сериям результатов. <b>Одна ставка = одна строка</b>:
          если в неё попали несколько методов, это не повторяющиеся матчи, а одна ставка с
          несколькими совпадениями. В колонке «Совпадений» — их число, а «Проход%» — доля проходов
          ставок ровно с таким числом совпадений на истории лиги (не перемножение вероятностей).
          Если у букмекера целая линия (тотал 2.0, фора +1.0), коэффициент берётся по ней,
          а проходимость и ROI — по нашей половинной линии (2.5, +1.5); такая строка
          помечена «по 2.0» под коэффициентом.
        </p>
        <div className="controls">
          <label className="field">Лига
            <select value={league} onChange={(e) => setLeague(e.target.value)}>
              {leagues.map((l) => <option key={l.code} value={l.code}>{l.name}</option>)}
            </select>
          </label>
          <label className="field">Дата с
            <input type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
          </label>
          <label className="field">Дата по
            <input type="date" value={to} onChange={(e) => setTo(e.target.value)} />
          </label>
          <label className="field">Коэф от
            <input type="number" step="0.05" value={minCoef} onChange={(e) => setMinCoef(e.target.value)} />
          </label>
          <label className="field">Коэф до
            <input type="number" step="0.05" value={maxCoef} onChange={(e) => setMaxCoef(e.target.value)} />
          </label>
          <label className="field">ROI от, %
            <input type="number" step="1" value={minRoi} onChange={(e) => setMinRoi(e.target.value)} />
          </label>
          <label className="field">Проход от, %
            <input type="number" step="1" value={minHit} onChange={(e) => setMinHit(e.target.value)} />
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
            {busy ? 'Поиск…' : 'Подобрать'}
          </button>
        </div>

        <div className="controls" style={{ marginTop: 8, alignItems: 'center' }}>
          <span className="muted small">Методы:</span>
          <button className="btn ghost small" onClick={() => setChosen(sources)}>все</button>
          <button className="btn ghost small" onClick={() => setChosen([])}>снять</button>
          {methods.map((m) => (
            <label key={m} className="check small">
              <input type="checkbox" checked={chosen.includes(m)} onChange={() => toggle(m)} />
              {m}
            </label>
          ))}
        </div>
        <div className="controls" style={{ marginTop: 4, alignItems: 'center' }}>
          <span className="muted small">Стратегии:</span>
          {strategies.map((m) => (
            <label key={m} className="check small">
              <input type="checkbox" checked={chosen.includes(m)} onChange={() => toggle(m)} />
              {m}
            </label>
          ))}
        </div>

        {summary && (
          <div className="small muted" style={{ marginTop: 10 }}>
            Ставок: {summary.total} (с совпадениями: {summary.multi}) · среднее коэф {summary.avgCoef} ·
            средняя проходимость {summary.avgHit}% · средний ROI {summary.avgRoi}%
          </div>
        )}

        {agree.length > 0 && (
          <div className="small muted" style={{ marginTop: 6 }}>
            Проходимость по числу совпадений на истории:
            {agree.map((a) => (
              <span key={a.matches}> {a.matches} → {a.stat.hitRate}% ({a.stat.bets} ставок,
                ROI {(a.stat.roi * 100).toFixed(1)}%)</span>
            ))}.
          </div>
        )}

        {rows.length === 0 && !error && !busy && (
          <div className="muted">Нет ставок под эти условия. Расширьте даты, диапазон коэффициентов
            или снизьте требования к ROI и проходимости. При включённых фильтрах ROI и проходимости
            строки без исторической выборки отсеиваются — на свежих лигах статистики ещё нет.
            Коэффициенты по умолчанию могут быть синтетическими (реальной линии Marathon нет
            в бесплатном архиве); строки с реальной котировкой помечены «по …» под коэффициентом.</div>
        )}

        <div className="scroll">
          <table>
            <thead>
              <tr>
                <th>Дата</th><th>Время</th><th>Матч</th><th>Ставка</th>
                <th className="num">Коэф</th><th className="num">Совпадений</th>
                <th className="num">Проход%</th><th className="num">ROI</th>
                <th className="num">Выборка</th><th>Кто дал ставку</th><th>Сезон</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((r) => {
                const h = hitOf(r)
                return (
                  <tr key={r.gameId + r.market + r.side + r.line + (r.teamRef || '')}>
                    <td>{kickoffDate(r.kickoffAt) || r.playDate}</td>
                    <td>{kickoffTime(r.kickoffAt)}</td>
                    <td>{r.home} — {r.away}</td>
                    <td>{r.label}</td>
                    <td className="num">
                      {Number(r.coef).toFixed(2)}
                      {r.oddsLine != null && (
                        <div className="small muted" title={`Ставка ${r.label}, коэффициент по линии букмекера ${r.oddsLine}`}>
                          по {Number(r.oddsLine).toFixed(1)}
                        </div>
                      )}
                    </td>
                    <td className={r.agree > 1 ? 'num pos' : 'num'}>
                      {r.agree}
                      {r.agreeSamples ? (
                        <div className="small muted">выборка {r.agreeSamples}</div>
                      ) : null}
                    </td>
                    <td className="num" title={`Источник оценки: ${h.src}`}>{h.hit.toFixed(1)}%</td>
                    <td className={'num ' + (h.roi >= 0 ? 'pos' : 'neg')}>{h.roi.toFixed(1)}%</td>
                    <td className="num muted">{r.samples}</td>
                    <td className="small">
                      {r.methods.map((m) => {
                        const isStrategy = STRATEGIES.includes(m.method)
                        return (
                          <div key={m.method} className="muted" title={m.reason}>
                            {m.method}
                            {isStrategy
                              ? ` · ${m.reason}`
                              : (m.predictedHome > 0 || m.predictedAway > 0)
                                  ? ` ${m.predictedHome}:${m.predictedAway}`
                                  : ''
                            }
                            {m.samples > 0 && (
                              <span className="small muted" style={{ marginLeft: 4 }}>
                                ROI {(Number(m.roi) * 100).toFixed(1)}% · {Number(m.hitRate).toFixed(1)}%
                              </span>
                            )}
                          </div>
                        )
                      })}
                    </td>
                    <td className="small muted">{r.season}</td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      </div>
    </>
  )
}
