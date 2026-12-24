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
  HOME: 'П1 (хозяева)', AWAY: 'П2 (гости)',
  OVER: 'больше', UNDER: 'меньше',
  HOME_WIN: 'П1', DRAW: 'Х', AWAY_WIN: 'П2'
}

/**
 * Описание стратегий: суть и источник. Ситуационные стратегии (отдых, летдаун, выездные
 * серии) перенесены из публичной аналитики НБА — там они проверены на многолетних
 * выборках и считаются «классическими» спотами.
 */
const STRATEGY_INFO = {
  'Отдых': {
    essence: 'Сторона с преимуществом не менее 2 дней в отдыхе. Каждый день отдыха в НБА стоит около половины очка: усталость влияет и на защиту, и на бросок.',
    source: 'Исследования rest days (NBA Stuffer, SportBot AI): команды на отсутствии сна выигрывают реже, хуже бросают и чаще теряют мяч.'
  },
  'Back-to-back': {
    essence: 'Ставка на отдохнувшего соперника команды, играющей вторую игру за два дня. Самый частый сигнал в НБА.',
    source: 'Классический ситуационный спот: B2B-команды исторически недобирают против линии.'
  },
  'Три за четыре': {
    essence: 'Команда отыграла 3+ игр за последние 4 дня при отдыхе соперника — накопленная усталость плотного отрезка.',
    source: 'Развитие B2B-спота: усталость накапливается за серию, а не за один матч.'
  },
  'Выездная серия': {
    essence: 'Гости в третьей и следующей игре подряд выездной серии — ставка на хозяев. Усталость от дорог накапливается: чем дальше серия, тем ниже защита и бросок.',
    source: 'Исследования road trips (Maddux Sports, NBA Stuffer): домашние команды против длинных выездных серий — один из стабильных edge НБА.'
  },
  'Горячая рука': {
    essence: 'Три победы подряд — ставка на продолжение серии.',
    source: 'Эффект «горячей руки» (hot hand): серия побед как признак формы. Гипотеза спорная — рядом есть пара-детектор «Против серии».'
  },
  'Против серии': {
    essence: 'Три победы подряд — ставка против серии, на соперника. Контр-гипотеза: рынок переоценивает серии, и фаворит после трёх побед переоценён.',
    source: 'Контр-стратегия к «Горячей руке»: если она приносит больше, серии работают против поставщиков линий, а не на них.'
  },
  'Отскок': {
    essence: 'Три поражения подряд — ставка на команду, которая серии не прекращалась.',
    source: 'Зеркало «Горячей руки»: перепроданная после серии поражений команда.'
  },
  'Летдаун': {
    essence: 'Команда недавно разгромила соперника (15+ очков) и играет следующую игру — ставка против неё: эмоциональный пик выдыхается.',
    source: 'Situational spots (BestNBABetsSystems, Betus): letdown после разгрома — спад концентрации, который рынок учитывает не полностью.'
  },
  'Ответ после разгрома': {
    essence: 'Команда недавно проиграла с разгромом (15+ очков) — ставка на неё: разбитая сторона мобилизована и в следующей игре играет собраннее.',
    source: 'Зеркало «Летдауна» (bounceback spot): ответная реакция на разгромное поражение.'
  },
  'Реванш': {
    essence: 'Ставка на сторону, проигравшую последнюю очную встречу: мотивация реванша.',
    source: 'Классический спот аналитики НБА: проигравшая сторона мотивирована сильнее, рынок фактор недооценивает.'
  },
  'Дом': {
    essence: 'Базовая точка отсчёта: всегда на хозяев. Показывает, сколько даёт само домашнее преимущество.',
    source: 'Эмпирика: домашние команды выигрывают 55–58% матчей (Statz.ai), но рынок это учитывает в линии.'
  },
  'Тотал': {
    essence: 'Ожидаемый суммарный тотал по форме обеих команд (окно 10 матчей) против линии букмекера: выше линии — больше, ниже — меньше.',
    source: 'Тотальный анализ формы: средний тотал матчей команды — грубая, но измеримая оценка pace.'
  },
  'Командный тотал': {
    essence: 'Среднее личное очко команды в последних матчах против её индивидуальной линии у букмекера. Берётся сторона с наибольшим отклонением (порог 3 очка).',
    source: 'Индивидуальные тоталы (team totals) в архиве line4bet: форма атаки команды против её же линии на конкретный матч.'
  },
  'Аутсайдер дома': {
    essence: 'Домашняя команда в серии поражений против гостя в серии побед — контр-интуитивная ставка на хозяев.',
    source: 'Рынок недооценивает мотивацию проигрывающей команды на своей площадке.'
  }
}

/** Год старта текущего сезона НБА: с октября по июнь идёт сезон прошлого года. */
function currentSeasonYear() {
  const now = new Date()
  return now.getMonth() >= 6 ? now.getFullYear() : now.getFullYear() - 1
}

const iso = (d) => d.toISOString().slice(0, 10)

/** Минимальная выборка, чтобы строке статистики можно было доверять. */
const SOLID_SAMPLE = 30

/** Лиги по умолчанию: НБА есть всегда, остальные приходят из App. */
const NBA_LEAGUES = [{ code: 'NBA', name: 'НБА' }]

/**
 * Баскетбольный раздел. Внутри одного раздела — несколько вкладок, поэтому компонент
 * умеет показывать только запрошенную часть: `overview` (данные и загрузка),
 * `strategies` (итоги, анализ и описание), `seasons` (статистика по сезонам),
 * `signals` (сигналы на ближайшие матчи).
 */
export default function Nba({ section = 'all', league: leagueProp, onLeague, leagues: leaguesProp }) {
  const show = (name) => section === 'all' || section === name
  const [seasons, setSeasons] = useState('2')
  // Баскетбольная лига: НБА идёт из ESPN, остальные (Бундеслига, ACB, Евролига…)
  // заводятся из линии Marathon, потому что других источников расписания у них нет.
  // Лигу держит App, чтобы вкладка «Матчи» показывала ту же лигу.
  const [leagueState, setLeagueState] = useState('NBA')
  const league = leagueProp || leagueState
  const setLeague = onLeague || setLeagueState
  const leagueOptions = leaguesProp && leaguesProp.length ? leaguesProp : NBA_LEAGUES
  const [rows, setRows] = useState([])
  const [bySeason, setBySeason] = useState([])
  const [signals, setSignals] = useState([])
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  // Загрузка данных: отдельная от пересчёта, потому что качает минуты.
  const [loading, setLoading] = useState(false)
  const [loadMsg, setLoadMsg] = useState('')
  const [from, setFrom] = useState(() => iso(new Date(Date.now() - 30 * 864e5)))
  const [to, setTo] = useState(() => iso(new Date()))

  // Список лиг приходит из App (НБА + баскетбольные лиги Marathon).
  const load = () => {
    setError('')
    setBusy(true)
    Promise.all([
      api.nbaStats(seasons, league),
      api.nbaStatsBySeason(seasons, league),
      api.nbaSignals({ limit: 80, league })
    ])
      .then(([ranked, detail, sig]) => {
        setRows(ranked || [])
        setBySeason(detail || [])
        setSignals(sig || [])
      })
      .catch((e) => setError(e.message))
      .finally(() => setBusy(false))
  }

  useEffect(load, [seasons, league])

  /** Загрузка линий и расписания баскетбольных лиг Marathon (Бундеслига, ACB, Евролига…). */
  const syncBasketball = async () => {
    setLoading(true)
    setError('')
    setLoadMsg('')
    try {
      const r = await api.nbaBasketballSync()
      setLoadMsg(r)
      load()
    } catch (e) {
      setError(e.message)
    } finally {
      setLoading(false)
    }
  }

  /** Загрузка матчей сезона из ESPN. */
  const syncSeason = async (year, endDate) => {
    setLoading(true)
    setError('')
    setLoadMsg('')
    try {
      const r = await api.nbaSync({ seasonYear: year, to: endDate, recalc: false })
      setLoadMsg(`Сезон ${year}: ${r}`)
      load()
    } catch (e) {
      setError(e.message)
    } finally {
      setLoading(false)
    }
  }

  /** Загрузка реальных коэффициентов из архива line4bet за период. */
  const syncOdds = async () => {
    setLoading(true)
    setError('')
    setLoadMsg('')
    try {
      const r = await api.nbaOdds(from, to)
      setLoadMsg(`Линии ${from} … ${to}: ${r}`)
      load()
    } catch (e) {
      setError(e.message)
    } finally {
      setLoading(false)
    }
  }

  const chart = useMemo(
    () => rows.map((r) => ({ label: r.strategy, roi: +Number(r.roi).toFixed(2) })),
    [rows]
  )

  // Стратегия → { сезон: строка }: видно, держится ли эффект год к году.
  const detail = useMemo(() => {
    const map = new Map()
    bySeason.forEach((r) => {
      if (!map.has(r.strategy)) map.set(r.strategy, {})
      map.get(r.strategy)[r.season] = r
    })
    return map
  }, [bySeason])

  const seasonList = useMemo(() => {
    const set = new Set(bySeason.map((r) => r.season))
    return [...set].sort().reverse()
  }, [bySeason])

  /**
   * Статистика по сезонам одной плоской таблицей: сезон, затем стратегия по убыванию ROI.
   * У стратегий НБА один режим (флэт), поэтому делить строки по режимам не нужно.
   */
  const seasonRows = useMemo(() => {
    return bySeason
      .slice()
      .sort((a, b) => (a.season === b.season
        ? b.roi - a.roi
        : String(b.season).localeCompare(String(a.season))))
  }, [bySeason])

  const totalBets = rows.reduce((s, r) => s + r.bets, 0)

  /**
   * Автоматический анализ: какие стратегии работают, какие нет и где мало данных.
   * «Работающей» считается стратегия с выборкой не меньше SOLID_SAMPLE ставок;
   * «устойчивой» — та, у которой знак ROI совпадает во всех сезонах с выборкой 10+.
   */
  const analysis = useMemo(() => {
    const solid = rows.filter((r) => r.bets >= SOLID_SAMPLE)
    const thin = rows.filter((r) => r.bets > 0 && r.bets < SOLID_SAMPLE)
    const profitable = solid.filter((r) => r.roi > 0).sort((a, b) => b.roi - a.roi)
    const losers = solid.filter((r) => r.roi <= 0).sort((a, b) => a.roi - b.roi)
    const stableIds = new Set()
    solid.forEach((r) => {
      const perSeason = Object.values(detail.get(r.strategy) || {}).filter((s) => s.bets >= 10)
      if (perSeason.length >= 2) {
        const signs = new Set(perSeason.map((s) => (s.roi >= 0 ? '+' : '-')))
        if (signs.size === 1) stableIds.add(r.strategy)
      }
    })
    return { solid, thin, profitable, losers, stableIds }
  }, [rows, detail])

  return (
    <>
      {error && <div className="msg err">{error}</div>}

      {show('overview') && (
      <div className="panel">
        <h2>Данные: {leagueOptions.find((l) => l.code === league)?.name || league}</h2>
        <p className="muted small">
          <b>НБА</b>: матчи из публичного API <b>ESPN</b> (без ключа), коэффициенты — из архива
          <b> line4bet</b> (вид спорта «basketball»). <b>Остальные лиги</b> (Германия, Испания,
          Евролига, Еврокубок, ВТБ, NBL, NCAA и др.) заводятся из линии <b>Marathon</b>: у ESPN
          их нет, а архив хранит только котировки без расписания. Счёт и завершение таких матчей
          добираются из live-линии Marathon. ROI считается только по матчам с котировкой —
          ставка разыгрывается по той цене, что реально была до старта.
        </p>
        <div className="controls">
          <label className="field">Лига
            <select className="wide" value={league} onChange={(e) => setLeague(e.target.value)}>
              {leagueOptions.map((l) => <option key={l.code} value={l.code}>{l.name}</option>)}
            </select>
          </label>
          {league === 'NBA' && (
            <>
              <button className="btn green" disabled={loading}
                onClick={() => syncSeason(currentSeasonYear())}>
                {loading ? 'Загрузка…' : `Матчи сезона ${currentSeasonYear()}/${currentSeasonYear() + 1}`}
              </button>
              <button className="btn" disabled={loading}
                onClick={() => syncSeason(currentSeasonYear() - 1, `${currentSeasonYear()}-06-30`)}>
                Матчи сезона {currentSeasonYear() - 1}/{currentSeasonYear()}
              </button>
              <label className="field">Линии с
                <input type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
              </label>
              <label className="field">по
                <input type="date" value={to} onChange={(e) => setTo(e.target.value)} />
              </label>
              <button className="btn" disabled={loading} onClick={syncOdds}>
                {loading ? 'Загрузка…' : 'Загрузить коэффициенты'}
              </button>
            </>
          )}
          {league !== 'NBA' && (
            <button className="btn green" disabled={loading} onClick={syncBasketball}>
              {loading ? 'Загрузка…' : 'Загрузить матчи и линии (Marathon)'}
            </button>
          )}
        </div>
        {loadMsg && <div className="msg ok" style={{ whiteSpace: 'pre-line' }}>{loadMsg}</div>}
        {!totalBets && !busy && (
          <div className="msg info">
            {league === 'NBA'
              ? 'Статистики ещё нет. Сначала загрузите матчи сезонов, затем коэффициенты за тот же период — без котировок ROI посчитать не по чему.'
              : 'Статистики ещё нет: нажмите «Загрузить матчи и линии». Для расчёта стратегий нужно минимум 20 сыгранных матчей лиги, поэтому первые недели таблица будет пустой.'}
          </div>
        )}
      </div>
      )}

      {show('strategies') && (
      <div className="panel">
        <h2>Стратегии: итог по выбранным сезонам</h2>
        <p className="muted small">
          Четырнадцать стратегий: ситуационные споты НБА (<b>Отдых</b>, <b>Back-to-back</b>,
          <b> Три за четыре</b>, <b>Выездная серия</b>, <b>Летдаун</b>, <b>Ответ после разгрома</b>,
          <b> Реванш</b>), серии (<b>Горячая рука</b> и её детектор <b>Против серии</b>,
          <b> Отскок</b>, <b>Аутсайдер дома</b>), базовые рынки (<b>Дом</b>, <b>Тотал</b>,
          <b> Командный тотал</b>). Сигнал считается по данным <b>строго до</b> даты матча,
          состояние команд обнуляется на границе сезонов, поэтому расчёт не подглядывает
          в результат того матча, на который ставится, и не тянет серии прошлого сезона
          в новый.
        </p>
        <div className="controls">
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

        {chart.length > 0 && (
          <div className="chart-wrap">
            <Bar
              data={{
                labels: chart.map((c) => c.label),
                datasets: [{
                  label: 'ROI, %',
                  data: chart.map((c) => c.roi),
                  backgroundColor: chart.map((c) =>
                    c.roi >= 0 ? alpha(COLORS.green, .75) : alpha(COLORS.red, .75)),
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
                <th>Стратегия</th>
                <th className="num">Ставок</th>
                <th className="num">Прошло</th>
                <th className="num">Проход, %</th>
                <th className="num">Ср. коэф</th>
                <th className="num">Оборот</th>
                <th className="num">Прибыль</th>
                <th className="num">ROI</th>
                <th className="num">Просадка</th>
                <th className="num">Банк</th>
                {seasonList.map((s) => <th key={s} className="num">{s}</th>)}
              </tr>
            </thead>
            <tbody>
              {rows.map((r) => {
                const d = detail.get(r.strategy) || {}
                return (
                  <tr key={r.strategy}>
                    <td><b>{r.strategy}</b>{analysis.stableIds.has(r.strategy) && r.roi > 0
                      ? <span className="badge" style={{ marginLeft: 6 }}>устойчива</span> : null}</td>
                    <td className="num">{r.bets}</td>
                    <td className="num pos">{r.wins}</td>
                    <td className="num">{Number(r.hitRate).toFixed(1)}%</td>
                    <td className="num muted">{Number(r.avgCoef).toFixed(3)}</td>
                    <td className="num muted">{r.turnover}</td>
                    <td className={'num ' + (r.profit >= 0 ? 'pos' : 'neg')}>{r.profit}</td>
                    <td className={'num ' + (r.roi >= 0 ? 'pos' : 'neg')}>
                      {Number(r.roi).toFixed(1)}%
                    </td>
                    <td className="num neg">{r.drawdown}</td>
                    <td className="num muted">{r.neededBank}</td>
                    {seasonList.map((s) => (
                      <td key={s} className={'num ' + (d[s] ? (d[s].roi >= 0 ? 'pos' : 'neg') : 'muted')}>
                        {d[s] ? `${Number(d[s].roi).toFixed(0)}%` : '—'}
                      </td>
                    ))}
                  </tr>
                )
              })}
              {!rows.length && !busy && (
                <tr><td colSpan={10 + seasonList.length} className="muted">
                  ставок пока нет: нужны сыгранные матчи НБА и реальные коэффициенты за эти же даты.
                </td></tr>
              )}
            </tbody>
          </table>
        </div>
        <p className="muted small">
          <b>Оборот</b> — число ставок по 1.unit, <b>Прибыль</b> — результат в единицах,
          <b> Просадка</b> — максимальная просадка серии, <b>Банк</b> — сколько единиц нужно,
          чтобы пережить эту просадку. Колонки сезонов показывают, держится ли знак ROI год к году:
          стратегия с плюсом только в одном сезоне — случайность, а не край.
        </p>
      </div>
      )}

      {show('strategies') && (
      <div className="panel">
        <h2>Анализ стратегий</h2>
        {!rows.length && !busy && (
          <div className="msg info">
            Данных пока нет — загрузите матчи и коэффициенты, затем нажмите «Пересчитать».
          </div>
        )}
        {rows.length > 0 && (
          <>
            <p className="muted small">
              Выводы сделаны по выборке не меньше <b>{SOLID_SAMPLE}</b> ставок на стратегию:
              на меньшем объёме ROI ещё шум. «Устойчивой» стратегия считается, если знак ROI
              совпадает во всех сезонах, где набралось хотя бы 10 ставок.
            </p>

            <h3>Прибыльные (ROI &gt; 0)</h3>
            {analysis.profitable.length === 0 && (
              <p className="muted">Ни одна стратегия с достаточной выборкой в плюсе нет.</p>
            )}
            {analysis.profitable.map((r) => (
              <p key={r.strategy} style={{ margin: '4px 0' }}>
                <b className="pos">{r.strategy}</b> — ROI <b className="pos">{Number(r.roi).toFixed(1)}%</b>,
                {r.bets} ставок, проход {Number(r.hitRate).toFixed(1)}%,
                прибыль {r.profit} ед.
                {analysis.stableIds.has(r.strategy) ? ' — знак держится во всех сезонах' : ''}.
              </p>
            ))}

            <h3>Убыточные (ROI ≤ 0)</h3>
            {analysis.losers.length === 0 && (
              <p className="muted">Все стратегии с достаточной выборкой в плюсе.</p>
            )}
            {analysis.losers.map((r) => (
              <p key={r.strategy} style={{ margin: '4px 0' }}>
                <b className="neg">{r.strategy}</b> — ROI <b className="neg">{Number(r.roi).toFixed(1)}%</b>,
                {r.bets} ставок, проход {Number(r.hitRate).toFixed(1)}% —
                на дистанции линия букмекера сильнее.
              </p>
            ))}

            {analysis.thin.length > 0 && (
              <>
                <h3>Мало данных</h3>
                <p className="muted small">
                  {analysis.thin.map((r) => `${r.strategy} (${r.bets})`).join(', ')} —
                  выборка меньше {SOLID_SAMPLE} ставок, вывод делать рано.
                </p>
              </>
            )}

            <div className="msg info" style={{ marginTop: 10 }}>
              Пары-детекторы: «Горячая рука» против «Против серии» и «Летдаун» против
              «Ответ после разгрома» — это гипотезы об одном и том же явлении в разные стороны.
              Если в плюсе оказывается обе стороны пары, край в рынке есть, но он не в направлении;
              если минус у обеих — явлением рынок торгует efficiently, и ставить на него нельзя.
            </div>
          </>
        )}
      </div>
      )}

      {show('strategies') && (
      <div className="panel">
        <h2>Описание стратегий</h2>
        <div className="scroll">
          <table>
            <thead>
              <tr><th style={{ width: '18%' }}>Стратегия</th><th style={{ width: '44%' }}>Суть</th><th>Откуда</th></tr>
            </thead>
            <tbody>
              {Object.entries(STRATEGY_INFO).map(([name, info]) => (
                <tr key={name}>
                  <td><b>{name}</b></td>
                  <td className="small">{info.essence}</td>
                  <td className="small muted">{info.source}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
      )}

      {show('seasons') && (
      <div className="panel">
        <h2>Статистика по сезонам</h2>
        <p className="muted small">
          Одна строка — стратегия за конкретный сезон. Так видно, держится ли знак ROI год
          к году: стратегия с плюсом только в одном сезоне — случайность, а не край.
        </p>
        <div className="scroll">
          <table>
            <thead>
              <tr>
                <th>Сезон</th><th>Стратегия</th>
                <th className="num">Ставок</th>
                <th className="num">Прошло</th>
                <th className="num">Проход, %</th>
                <th className="num">Ср. коэф</th>
                <th className="num">Прибыль</th>
                <th className="num">ROI</th>
              </tr>
            </thead>
            <tbody>
              {seasonRows.map((r) => (
                <tr key={`${r.season}-${r.strategy}`}>
                  <td className="nowrap">{r.season}</td>
                  <td><b>{r.strategy}</b></td>
                  <td className="num">{r.bets}</td>
                  <td className="num pos">{r.wins}</td>
                  <td className="num">{Number(r.hitRate).toFixed(1)}%</td>
                  <td className="num muted">{Number(r.avgCoef).toFixed(3)}</td>
                  <td className={'num ' + (r.profit >= 0 ? 'pos' : 'neg')}>{r.profit}</td>
                  <td className={'num ' + (r.roi >= 0 ? 'pos' : 'neg')}>
                    {Number(r.roi).toFixed(1)}%
                  </td>
                </tr>
              ))}
              {!seasonRows.length && !busy && (
                <tr><td colSpan="8" className="muted">
                  Данных по сезонам пока нет: загрузите матчи и коэффициенты на вкладке «Дашборд».
                </td></tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
      )}

      {show('signals') && (
      <div className="panel">
        <h2>Сигналы на ближайшие матчи</h2>
        <p className="muted small">
          Состояние команд досчитано по матчам, завершившимся строго до даты матча.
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
                  <td className="num">
                    {s.market === 'MATCH_RESULT' ? '—' : Number(s.line).toFixed(1).replace('.', ',')}
                  </td>
                  <td className="small muted">{s.reason}</td>
                </tr>
              )))}
              {!signals.length && !busy && (
                <tr><td colSpan="6" className="muted">
                  Сейчас сигналов нет: ни у одной команды ближайших матчей нет нужного условия.
                </td></tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
      )}
    </>
  )
}