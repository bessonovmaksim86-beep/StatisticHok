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
  { value: 'MATCH_RESULT', label: 'Исход матча' },
  // Страховка исхода: «команда не проиграет» (1X/2X). Возникает у МетодN_1.
  { value: 'DOUBLE_CHANCE', label: 'Команда не проиграет' }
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
  ],
  DOUBLE_CHANCE: [
    { value: 'HOME', label: '1X — хозяева не проиграют' },
    { value: 'AWAY', label: '2X — гости не проиграют' }
  ]
}

const LINES_BY_MARKET = {
  TOTAL: ['4.50', '5.50', '6.50'],
  TEAM_TOTAL: ['1.50', '2.50', '3.50', '4.50'],
  HANDICAP: ['-1.50', '-0.50', '0.50', '1.50'],
  BOTH_SCORE: ['0.50'],
  // Служебная линия: у исхода её нет, но в БД рынок хранится с линией 0,50.
  MATCH_RESULT: ['0.50'],
  DOUBLE_CHANCE: ['0.50']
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
  MATCH_RESULT: 'основное время',
  DOUBLE_CHANCE: 'основное время'
}

function lineText(r) {
  const label = LINE_LABEL[r.market]
  return label ? `${label} (${String(r.line).replace('.', ',')})` : String(r.line).replace('.', ',')
}

export default function Stats({ league, leagues, setLeague }) {
  const [methods, setMethods] = useState([])
  // Отметки «в подбор» для текущего чемпионата: ключи ставок, попавшие сюда,
  // идут в подбор ставок, в прогнозы и в сравнение методов.
  const [picked, setPicked] = useState(() => new Set())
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
  // Пересчёт выбранного чемпионата по кнопке: серия, просадка и ROI хранятся в
  // market_stat и обновляются только прогоном расчёта, поэтому кнопка нужна, чтобы
  // увидеть свежие цифры, не запуская полное «Обновить» со всеми фид-загрузками.
  const [recalcing, setRecalcing] = useState(false)

  // Фильтры таблицы «Рынки метода». Пустая строка в каждом — «без ограничения»:
  // так можно смотреть и все рынки чемпионата, и все методы, и сужать выдачу по типу
  // ставки, значению линии и глубине максимальной просадки.
  const [fMarket, setFMarket] = useState('')
  const [fLine, setFLine] = useState('')
  const [fStreakMin, setFStreakMin] = useState('')
  const [fStreakMax, setFStreakMax] = useState('')

  const recalc = () => {
    setRecalcing(true)
    setError('')
    api.calc(league)
      .then(() => reloadRows())
      .catch((e) => setError(e.message))
      .finally(() => setRecalcing(false))
  }

  useEffect(() => {
    // Метод по умолчанию не выбран — открыта выдача «Все методы»: рынок один и тот же,
    // а различаются источники, поэтому сравнивать их удобнее сразу всем списком.
    api.methods().then(setMethods).catch(() => {})
  }, [])

  // Отметки живут на сервере: переживают перезапуск и общие для всех вкладок.
  useEffect(() => {
    api.selection(league)
      .then((items) => setPicked(new Set(items.map(api.selectionKey))))
      .catch(() => setPicked(new Set()))
  }, [league])

  const togglePick = async (row) => {
    const key = api.selectionKey(row)
    const selected = !picked.has(key)
    // Оптимистично ставим галочку, а при ошибке возвращаем как было.
    setPicked((prev) => {
      const next = new Set(prev)
      if (selected) next.add(key)
      else next.delete(key)
      return next
    })
    try {
      await api.toggleSelection({ ...row, league }, selected)
    } catch (e) {
      setError(e.message)
      api.selection(league)
        .then((items) => setPicked(new Set(items.map(api.selectionKey))))
        .catch(() => {})
    }
  }

  // Загрузка рынков метода и списка сезонов. Вынесена в функцию, потому что вызывается
  // и при смене лиги/метода, и после ручного пересчёта — те же самые запросы.
  // Пустой method означает «все методы»: бэкенд отдаёт рынки всех источников чемпионата.
  const reloadRows = () => {
    if (!league) return
    setError('')
    // Сначала получаем список сезонов, затем данные по выбранному.
    api.seasons(league, method).then((ss) => {
      setSeasons(ss)
      // Если текущий сезон исчез (сменили метод) — берём самый свежий.
      if (ss.length && !ss.includes(season)) setSeason(ss[0])
    }).catch(() => setSeasons([]))

    api.roi(league, method, season).then(setRows).catch((e) => setError(e.message))
  }

  useEffect(() => {
    reloadRows()
    // eslint-disable-next-line react-hooks/exhaustive-deps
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
  // Считается только для одного метода: у «всех методов» сезонной разбивки нет.
  const [trend, setTrend] = useState([])
  useEffect(() => {
    if (!method || !seasons.length) {
      setTrend([])
      return
    }
    api.roiBySeason(league, method, market, side, line, tr)
      .then(setTrend).catch(() => setTrend([]))
  }, [league, method, market, side, line, tr, seasons])

  const filtered = useMemo(
    () => rows.filter((r) => r.market === market && r.side === side && String(r.line) === line
      && (tr ? r.teamRef === tr : !r.teamRef)),
    [rows, market, side, line, tr]
  )

  // Значения линий, которые реально встречаются в выдаче: список фильтра строится
  // по данным, иначе у метода без нужной линии селект показывал бы недостижимые варианты.
  const lineOptions = useMemo(() => {
    const set = new Set(rows.map((r) => Number(r.line)))
    return [...set].sort((a, b) => a - b)
  }, [rows])

  // Выдача таблицы с учётом фильтров: тип ставки, значение линии и диапазон
  // максимальной просадки (включая обе границы).
  const shown = useMemo(() => rows.filter((r) => {
    if (fMarket && r.market !== fMarket) return false
    if (fLine !== '' && Number(r.line).toFixed(2) !== fLine) return false
    const worst = r.maxStreak || 0
    if (fStreakMin !== '' && worst < Number(fStreakMin)) return false
    if (fStreakMax !== '' && worst > Number(fStreakMax)) return false
    return true
  }), [rows, fMarket, fLine, fStreakMin, fStreakMax])

  // Выбранная линия могла исчезнуть вместе с методом — снимаем фильтр, а не показываем пустоту.
  useEffect(() => {
    if (fLine !== '' && !lineOptions.some((l) => l.toFixed(2) === fLine)) setFLine('')
  }, [lineOptions, fLine])

  const resetFilters = () => {
    setFMarket('')
    setFLine('')
    setFStreakMin('')
    setFStreakMax('')
  }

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
        <h2>Рынки метода {method || '— все методы'}</h2>
        <p className="muted small">
          Чекбокс «в подбор» добавляет метод с этой ставкой в подбор ставок и в прогнозы
          по чемпионату {league}; не отмеченные строки в подбор, в прогнозы и в сравнение
          методов не попадают. Если отметок нет вовсе, работают все источники.
          «Просадка» — сколько ставок подряд не зашло до последней победы, «Макс. просадка» —
          худшая такая серия за всю историю метода, «Ср. просадка» — средняя длина такой полосы.
          Проходимость считается по всем сыгранным матчам рынка, а ROI — только по тем ставкам,
          где была реальная линия букмекера: у чемпионатов без линии (SM-liiga, SHL, DEL,
          Чешская экстралига) в колонке ROI стоит 0, а проходимость по заходам настоящая.
          Данные обновляются при каждом «Обновить» вверху и по расписанию; кнопка ниже
          пересчитывает этот чемпионат сразу.
          В «Метод» можно выбрать «Все методы» — тогда в таблице появляется колонка источника,
          и все источники чемпионата видны сразу; фильтры под заголовком сужают выдачу
          по типу ставки, значению линии и диапазону максимальной просадки.
        </p>
        <div className="controls">
          <label className="field">Метод
            <select value={method} onChange={(e) => setMethod(e.target.value)}>
              <option value="">Все методы</option>
              {methods.map((m) => <option key={m} value={m}>{m}</option>)}
            </select>
          </label>
          <button className="btn ghost small" onClick={recalc} disabled={recalcing}>
            {recalcing ? 'Пересчёт…' : 'Пересчитать этот чемпионат'}
          </button>
          {picked.size > 0 && (
            <button className="btn ghost small" onClick={() => api.clearSelection(league)
              .then(() => setPicked(new Set())).catch((e) => setError(e.message))}>
              снять все отметки
            </button>
          )}
        </div>

        {/* Фильтры выдачи: тип ставки, значение линии и диапазон максимальной просадки.
            Пустой выбор = без ограничения, поэтому фильтры можно включать по одному. */}
        <div className="controls">
          <label className="field">Тип ставки
            <select value={fMarket} onChange={(e) => setFMarket(e.target.value)}>
              <option value="">все</option>
              {MARKETS.map((m) => <option key={m.value} value={m.value}>{m.label}</option>)}
            </select>
          </label>
          <label className="field">Значение ставки
            <select value={fLine} onChange={(e) => setFLine(e.target.value)}>
              <option value="">все</option>
              {lineOptions.map((l) => (
                <option key={l} value={l.toFixed(2)}>{l.toFixed(2).replace('.', ',')}</option>
              ))}
            </select>
          </label>
          <label className="field">Макс. просадка от
            <input type="number" min="0" value={fStreakMin} placeholder="0"
                   onChange={(e) => setFStreakMin(e.target.value)} />
          </label>
          <label className="field">Макс. просадка до
            <input type="number" min="0" value={fStreakMax} placeholder="без предела"
                   onChange={(e) => setFStreakMax(e.target.value)} />
          </label>
          <button className="btn ghost small" onClick={resetFilters}>сбросить фильтры</button>
          <span className="small muted">
            показано {shown.length} из {rows.length}
          </span>
        </div>
        <div className="scroll">
          <table>
            <thead>
              <tr>
                <th className="num">В подбор</th>
                {/* Колонка нужна только когда выбраны все методы: у одного метода она
                    одинакова для всех строк и лишь шумит. */}
                {!method && <th>Метод</th>}
                <th>Рынок</th><th>Команда</th><th>Сторона</th><th className="num">Линия</th>
                <th className="num">Прошло</th><th className="num">Не прошло</th><th className="num">Возврат</th>
                <th className="num">Выход</th><th className="num">ROI</th><th className="num">Выборка</th>
                <th className="num">Просадка</th><th className="num">Макс. просадка</th>
                <th className="num">Ср. просадка</th>
              </tr>
            </thead>
            <tbody>
              {shown.map((r, i) => {
                const key = api.selectionKey(r)
                return (
                  <tr key={i}>
                    <td className="num">
                      <input type="checkbox" checked={picked.has(key)}
                             onChange={() => togglePick(r)}
                             title="Добавить эту ставку в подбор и прогнозы чемпионата" />
                    </td>
                    {!method && <td><b>{r.method}</b></td>}
                    <td>{MARKETS.find((m) => m.value === r.market)?.label || r.market}</td>
                    <td>{r.teamRef === 'HOME' ? 'хозяева' : r.teamRef === 'AWAY' ? 'гости' : '—'}</td>
                    <td>{SIDE_LABEL[r.side] || r.side}</td>
                    <td className="num">{lineText(r)}</td>
                    <td className="num pos">{r.wins}</td>
                    <td className="num neg">{r.losses}</td>
                    <td className="num muted">{r.pushes}</td>
                    <td className="num">{r.hitRate}%</td>
                    <td className={'num ' + (r.priced > 0 ? (r.roi >= 0 ? 'pos' : 'neg') : 'muted')}
                        title={r.priced > 0
                          ? `ROI по ${r.priced} ставкам с реальной линией букмекера`
                          : 'Нет ни одной ставки с реальной линией: ROI по выдуманному коэффициенту не считается'}>
                      {r.priced > 0 ? `${(r.roi * 100).toFixed(1)}%` : '—'}
                    </td>
                    <td className="num muted">{r.samples}</td>
                    <td className={'num ' + (r.currentStreak >= 3 ? 'neg' : 'muted')}
                        title="Просадка сейчас: сколько ставок подряд не зашло до последней победы">
                      {r.currentStreak || 0}
                    </td>
                    <td className={'num ' + (r.maxStreak >= 5 ? 'neg' : 'muted')}
                        title="Худшая серия непопаданий за всю историю метода">
                      {r.maxStreak || 0}
                    </td>
                    <td className="num muted"
                        title="Средняя длина полосы непопаданий: обычная глубина провала, а не её пик">
                      {Number(r.avgStreak || 0).toFixed(2)}
                    </td>
                  </tr>
                )
              })}
              {!shown.length && (
                <tr>
                  <td colSpan={method ? 14 : 15} className="muted">
                    {rows.length
                      ? 'Под эти фильтры ничего не подошло — ослабьте диапазон просадки или выберите другую линию.'
                      : 'Нет расчёта по этому методу.'}
                  </td>
                </tr>
              )}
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
