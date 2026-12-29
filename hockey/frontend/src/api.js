const BASE = '/api'

/**
 * Время матча. В базе оно хранится в UTC (NHL API отдаёт время в UTC), а агрегаторы
 * вроде flashscore показывают его в поясе пользователя. Строка приходит без смещения,
 * поэтому явно дописываем «Z» и переводим в местный пояс браузера.
 */
export function kickoffTime(value) {
  if (!value) return '—'
  const raw = String(value)
  const iso = /Z$|[+-]\d{2}:?\d{2}$/.test(raw) ? raw : raw.replace(' ', 'T') + 'Z'
  const d = new Date(iso)
  if (isNaN(d.getTime())) return raw.slice(11, 16)
  return d.toLocaleTimeString('ru-RU', { hour: '2-digit', minute: '2-digit' })
}

/**
 * Дата матча в том же поясе, что и kickoffTime: матч NHL в 23:30 UTC — это уже
 * следующие сутки по Москве, иначе колонки «Дата» и «Время» противоречили бы друг другу.
 */
export function kickoffDate(value) {
  if (!value) return ''
  const raw = String(value)
  const iso = /Z$|[+-]\d{2}:?\d{2}$/.test(raw) ? raw : raw.replace(' ', 'T') + 'Z'
  const d = new Date(iso)
  if (isNaN(d.getTime())) return ''
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

async function request(path, options = {}) {
  const res = await fetch(BASE + path, {
    headers: { 'Content-Type': 'application/json' },
    ...options
  })
  const text = await res.text()
  let data = null
  try {
    data = text ? JSON.parse(text) : null
  } catch {
    data = { message: text }
  }
  if (!res.ok) {
    throw new Error((data && data.message) || `HTTP ${res.status}`)
  }
  return data
}

export const api = {
  summary: () => request('/summary'),
  leagues: () => request('/leagues'),
  methods: () => request('/methods'),
  methodsInfo: () => request('/methods/info'),
  games: (league, params = {}) => {
    const q = new URLSearchParams()
    if (league) q.set('league', league)
    if (params.status) q.set('status', params.status)
    if (params.from) q.set('from', params.from)
    if (params.to) q.set('to', params.to)
    if (params.limit) q.set('limit', params.limit)
    if (params.periods === false) q.set('periods', 'false')
    const qs = q.toString()
    return request('/games' + (qs ? `?${qs}` : ''))
  },
  teams: (league) => request('/teams?league=' + encodeURIComponent(league)),
  roi: (league, method, season) =>
    request(`/stats/roi?league=${encodeURIComponent(league)}&method=${encodeURIComponent(method)}`
      + (season ? `&season=${encodeURIComponent(season)}` : '')),
  seasons: (league, method) =>
    request(`/stats/seasons?league=${encodeURIComponent(league)}&method=${encodeURIComponent(method)}`),
  roiBySeason: (league, method, market, side, line, teamRef) => {
    const q = new URLSearchParams({ league, method, market, side, line })
    if (teamRef) q.set('teamRef', teamRef)
    return request('/stats/roi/by-season?' + q.toString())
  },
  roiCompare: (league, market, side, line, season, teamRef) => {
    const q = new URLSearchParams({ league, market, side, line })
    if (season) q.set('season', season)
    if (teamRef) q.set('teamRef', teamRef)
    return request('/stats/roi/compare?' + q.toString())
  },
  picks: (params) => {
    const q = new URLSearchParams()
    if (params.league) q.set('league', params.league)
    if (params.from) q.set('from', params.from)
    if (params.to) q.set('to', params.to)
    if (params.minCoef) q.set('minCoef', params.minCoef)
    if (params.maxCoef) q.set('maxCoef', params.maxCoef)
    // source — методы и стратегии; пустой список означает «все источники» на бэкенде.
    if (Array.isArray(params.source)) {
      params.source.forEach((m) => q.append('source', m))
    } else if (params.source) {
      q.set('source', params.source)
    }
    if (params.minRoi) q.set('minRoiPct', params.minRoi)
    if (params.minHit) q.set('minHit', params.minHit)
    if (params.seasons) q.set('seasons', params.seasons)
    if (params.limit) q.set('limit', params.limit)
    // betType — типы ставок; пустой список означает «все типы» на бэкенде.
    if (Array.isArray(params.betTypes)) {
      params.betTypes.forEach((t) => q.append('betType', t))
    }
    if (params.sort) q.set('sort', params.sort)
    if (params.realOnly) q.set('realOnly', 'true')
    return request('/picks?' + q.toString())
  },
  predictions: (league, params = {}) => {
    const q = new URLSearchParams()
    if (league) q.set('league', league)
    if (params.from) q.set('from', params.from)
    if (params.to) q.set('to', params.to)
    if (params.limit) q.set('limit', params.limit)
    const qs = q.toString()
    return request('/predictions' + (qs ? `?${qs}` : ''))
  },
  runs: () => request('/runs'),

  // ==================== стратегии на сериях ====================
  strategies: (league, seasons) =>
    request(`/strategies?league=${encodeURIComponent(league)}&seasons=${encodeURIComponent(seasons)}`),
  strategiesBySeason: (league, seasons) =>
    request(`/strategies/by-season?league=${encodeURIComponent(league)}&seasons=${encodeURIComponent(seasons)}`),
  strategySignals: (league, from, to, limit) => {
    const q = new URLSearchParams({ league })
    if (from) q.set('from', from)
    if (to) q.set('to', to)
    if (limit) q.set('limit', limit)
    return request('/strategies/signals?' + q.toString())
  },
  agreement: (league, sources, seasons) => {
    const q = new URLSearchParams({ league })
    if (seasons) q.set('seasons', seasons)
    if (Array.isArray(sources)) {
      sources.forEach((s) => q.append('source', s))
    } else if (sources) {
      q.set('source', sources)
    }
    return request('/agreement?' + q.toString())
  },
  sources: () => request('/sources'),

  // ==================== отметки «в подбор» ====================
  // Ключ ставки: метод + рынок + сторона + линия + команда. Совпадение по нормализованной
  // строке, иначе линия 5.5 из статистики не сравнялась бы с 5.50 из ответа.
  selectionKey: (it) => [it.method, it.market, it.side,
    Number(it.line).toFixed(2), it.teamRef || ''].join('|'),
  selection: (league) =>
    request('/selection?league=' + encodeURIComponent(league)),
  toggleSelection: (item, selected) =>
    request('/selection', {
      method: 'POST',
      body: JSON.stringify({
        league: item.league, method: item.method, market: item.market,
        side: item.side, line: Number(item.line), teamRef: item.teamRef || null,
        selected
      })
    }),
  clearSelection: (league) =>
    request('/selection?league=' + encodeURIComponent(league), { method: 'DELETE' }),

  // Одна кнопка «Обновить»: NHL API + старая БД + пересчёт ROI по всем лигам.
  sync: (opts = {}) => {
    const q = new URLSearchParams()
    if (opts.weekDate) q.set('weekDate', opts.weekDate)
    if (opts.seasonYear) q.set('seasonYear', opts.seasonYear)
    if (opts.importOld === false) q.set('importOld', 'false')
    if (opts.calcAll === false) q.set('calcAll', 'false')
    const qs = q.toString()
    return request('/admin/sync' + (qs ? `?${qs}` : ''), { method: 'POST' })
  },

  previewImport: (text) =>
    request('/admin/import/preview', { method: 'POST', body: JSON.stringify({ text }) }),
  commitImport: (payload) =>
    request('/admin/import/text', { method: 'POST', body: JSON.stringify(payload) }),
  syncWeek: (date) =>
    request('/admin/feed/nhl/week?date=' + encodeURIComponent(date), { method: 'POST' }),
  syncSeason: (year) =>
    request('/admin/feed/nhl/season?seasonStartYear=' + encodeURIComponent(year), { method: 'POST' }),
  calc: (league) =>
    request('/admin/calc?league=' + encodeURIComponent(league), { method: 'POST' }),
  importOldDb: () =>
    request('/admin/import/old-db?recalc=true', { method: 'POST' }),
  forecast: (league) =>
    request('/admin/forecast?league=' + encodeURIComponent(league), { method: 'POST' }),
  createLeague: (code, name, country) =>
    request(`/admin/leagues?code=${encodeURIComponent(code)}&name=${encodeURIComponent(name)}&country=${encodeURIComponent(country || '')}`,
      { method: 'POST' }),

  // ==================== Баскетбол ====================
  // league — код баскетбольной лиги (NBA, BBL, ACB, EUROLEAGUE…). Без него бэкенд
  // считает НБА, чтобы старые вызовы не сломались.
  nbaStrategies: () => request('/nba/strategies'),
  nbaStats: (seasons, league) =>
    request('/nba/stats?seasons=' + encodeURIComponent(seasons)
      + (league ? '&league=' + encodeURIComponent(league) : '')),
  nbaStatsBySeason: (seasons, league) =>
    request('/nba/stats/by-season?seasons=' + encodeURIComponent(seasons)
      + (league ? '&league=' + encodeURIComponent(league) : '')),
  nbaSeasons: (league) =>
    request('/nba/seasons' + (league ? '?league=' + encodeURIComponent(league) : '')),
  nbaSignals: (params = {}) => {
    const q = new URLSearchParams()
    if (params.league) q.set('league', params.league)
    if (params.from) q.set('from', params.from)
    if (params.to) q.set('to', params.to)
    if (params.limit) q.set('limit', params.limit)
    return request('/nba/signals?' + q.toString())
  },
  /** Баскетбольные лиги Marathon (Бундеслига, ACB, Евролига, …) — для выпадающего списка. */
  nbaBasketballLeagues: () => request('/nba/basketball/leagues'),
  /** Загрузка линий и расписания баскетбольных лиг Marathon. */
  nbaBasketballSync: () => request('/nba/basketball/sync', { method: 'POST' }),
  // Матчи: seasonYear — год старта сезона (2026 → 2026/2027), to — конец периода загрузки.
  nbaSync: (opts = {}) => {
    const q = new URLSearchParams()
    if (opts.seasonYear) q.set('seasonYear', opts.seasonYear)
    if (opts.date) q.set('date', opts.date)
    if (opts.to) q.set('to', opts.to)
    if (opts.recalc === false) q.set('recalc', 'false')
    return request('/nba/sync?' + q.toString(), { method: 'POST' })
  },
  nbaOdds: (from, to) =>
    request(`/nba/odds?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`, { method: 'POST' })
}
