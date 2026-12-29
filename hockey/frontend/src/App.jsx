import React, { useEffect, useMemo, useState } from 'react'
import { api } from './api.js'
import Dashboard from './tabs/Dashboard.jsx'
import Games from './tabs/Games.jsx'
import Stats from './tabs/Stats.jsx'
import Predictions from './tabs/Predictions.jsx'
import Picks from './tabs/Picks.jsx'
import Strategies from './tabs/Strategies.jsx'
import Methods from './tabs/Methods.jsx'
import Nba from './tabs/Nba.jsx'

const HOCKEY_TABS = [
  { id: 'dashboard', title: 'Дашборд' },
  { id: 'stats', title: 'Статистика рынков' },
  { id: 'strategies', title: 'Стратегии' },
  { id: 'picks', title: 'Подбор ставок' },
  { id: 'predictions', title: 'Прогнозы' },
  { id: 'games', title: 'Матчи' },
  { id: 'methods', title: 'Методы' }
]

/**
 * Баскетбол живёт отдельным разделом со своим набором вкладок: у него другая лига,
 * другой фид (ESPN) и другие стратегии. «Статистика рынков» здесь — та же статистика
 * стратегий, но разложенная по сезонам, а «Подбор ставок» — сигналы на ближайшие матчи.
 */
const BASKET_TABS = [
  { id: 'dashboard', title: 'Дашборд' },
  { id: 'stats', title: 'Статистика сезонов' },
  { id: 'strategies', title: 'Стратегии' },
  { id: 'picks', title: 'Подбор ставок' },
  { id: 'games', title: 'Матчи' }
]

/**
 * Лиги баскетбола. НБА всегда есть; остальные (Бундеслига, ACB, Евролига…) подтягиваются
 * из баскетбольного фида Marathon — у ESPN этих лиг нет.
 */
const NBA_LEAGUES = [{ code: 'NBA', name: 'НБА' }]

// Сезон NHL стартует осенью: до июля включительно ещё идёт предыдущий.
function currentSeasonYear() {
  const now = new Date()
  return now.getMonth() >= 6 ? now.getFullYear() : now.getFullYear() - 1
}

export default function App() {
  // Вид спорта: у каждого свой заголовок, свой набор вкладок и своё состояние лиги.
  const [sport, setSport] = useState('hockey')
  const [tab, setTab] = useState('dashboard')
  const [leagues, setLeagues] = useState([])
  const [league, setLeague] = useState('')
  // Баскетбол: своя лига и свой список лиг. НБА есть всегда, остальные приходят
  // из баскетбольного фида Marathon.
  const [basketLeagues, setBasketLeagues] = useState(NBA_LEAGUES)
  const [basketLeague, setBasketLeague] = useState('NBA')
  const [summary, setSummary] = useState(null)
  const [error, setError] = useState('')
  const [syncing, setSyncing] = useState(false)
  const [syncMsg, setSyncMsg] = useState('')

  const tabs = sport === 'hockey' ? HOCKEY_TABS : BASKET_TABS

  useEffect(() => {
    api.leagues()
      .then((ls) => {
        const all = ls || []
        setLeagues(all)
        // Разделы открываются на своей лиге: хоккей — первая не-NBA, баскетбол — НБА.
        const hockey = all.filter((l) => l.code !== 'NBA')
        setLeague(hockey.length ? hockey[0].code : all.length ? all[0].code : '')
      })
      .catch((e) => setError(e.message))
  }, [])

  useEffect(() => {
    api.summary().then(setSummary).catch(() => {})
  }, [tab, league, sport])

  // Список баскетбольных лиг: НБА + всё, что заводит фид Marathon.
  const refreshBasketLeagues = () => {
    api.nbaBasketballLeagues()
      .then((ls) => {
        const extra = (ls || []).filter((l) => l.code !== 'NBA')
        setBasketLeagues([...NBA_LEAGUES, ...extra])
      })
      .catch(() => {})
  }

  useEffect(refreshBasketLeagues, [])

  const refreshLeagues = () => {
    api.leagues().then((ls) => {
      setLeagues(ls || [])
      if (!league && ls && ls.length) setLeague(ls[0].code)
    }).catch(() => {})
  }

  // Переключение вида спорта всегда возвращает на первую вкладку: у разделов
  // разные наборы вкладок, и «прогнозы» хоккея в баскетболе не существует.
  // Лига тоже своя: хоккей берёт первую не-NBA лигу, баскетбол — НБА.
  const switchSport = (next) => {
    if (next === sport) return
    setSport(next)
    setTab('dashboard')
    setError('')
    setSyncMsg('')
    if (next === 'basketball') {
      setBasketLeague('NBA')
      if (leagues.some((l) => l.code === 'NBA')) setLeague('NBA')
      return
    }
    const hockey = leagues.filter((l) => l.code !== 'NBA')
    if (hockey.length) setLeague(hockey[0].code)
  }

  // Одна кнопка «Обновить»: подтягивает NHL и старую базу, пересчитывает ROI,
  // сохраняет всё в hockey_stats. Повторный запуск докачивает только новое.
  const sync = async () => {
    setSyncing(true)
    setError('')
    setSyncMsg('')
    try {
      const today = new Date().toISOString().slice(0, 10)
      const r = await api.sync({ weekDate: today, seasonYear: String(currentSeasonYear()) })
      setSyncMsg(r.message)
      refreshLeagues()
      api.summary().then(setSummary).catch(() => {})
    } catch (e) {
      setError(e.message)
    } finally {
      setSyncing(false)
    }
  }

  const hockeyLeagues = useMemo(
    () => leagues.filter((l) => l.code !== 'NBA'),
    [leagues]
  )

  return (
    <div className="app">
      <header className="top">
        <div className="sport-switch">
          <button
            className={sport === 'hockey' ? 'active' : ''}
            onClick={() => switchSport('hockey')}
          >
            🏒 Хоккей
          </button>
          <button
            className={sport === 'basketball' ? 'active' : ''}
            onClick={() => switchSport('basketball')}
          >
            🏀 Баскетбол
          </button>
        </div>

        <h1>{sport === 'hockey' ? 'Хоккейная статистика' : 'Баскетбольная статистика'}</h1>

        {sport === 'hockey' && (
          <span className="badge">
            {summary ? `${summary.games} матчей · ${summary.finished} сыграно · ${summary.teams} команд` : 'загрузка…'}
          </span>
        )}
        {sport === 'hockey' && summary && summary.lastCalcAt && (
          <span className="badge">пересчёт: {summary.lastCalcAt.replace('T', ' ').slice(0, 16)}</span>
        )}

        {sport === 'hockey' && (
          <button className="btn green" onClick={sync} disabled={syncing}
            style={{ marginLeft: 'auto' }}>
            {syncing ? 'Обновление…' : '↻ Обновить'}
          </button>
        )}
      </header>

      {syncMsg && <div className="msg ok" style={{ whiteSpace: 'pre-line' }}>{syncMsg}</div>}

      <nav className="tabs">
        {tabs.map((t) => (
          <button key={t.id} className={tab === t.id ? 'active' : ''} onClick={() => setTab(t.id)}>
            {t.title}
          </button>
        ))}
      </nav>

      {error && <div className="msg err">{error}</div>}

      {sport === 'hockey' && leagues.length === 0 && (
        <div className="msg info">
          В базе нет ни одной лиги. Нажмите «Обновить» вверху — программа загрузит NHL
          и перенесёт данные из старой базы (если она настроена).
        </div>
      )}

      {sport === 'hockey' && (
        <>
          {tab === 'dashboard' && league && <Dashboard league={league} summary={summary} />}
          {tab === 'stats' && league && (
            <Stats league={league} leagues={hockeyLeagues} setLeague={setLeague} />
          )}
          {tab === 'strategies' && league && (
            <Strategies league={league} leagues={hockeyLeagues} setLeague={setLeague} />
          )}
          {tab === 'picks' && league && (
            <Picks league={league} leagues={hockeyLeagues} setLeague={setLeague} />
          )}
          {tab === 'predictions' && league && <Predictions league={league} />}
          {tab === 'games' && league && (
            <Games league={league} leagues={hockeyLeagues} setLeague={setLeague} />
          )}
          {/* Справочник методов не зависит от лиги: описания одинаковы для всех чемпионатов. */}
          {tab === 'methods' && <Methods />}
        </>
      )}

      {sport === 'basketball' && (
        <>
          {tab === 'dashboard' && (
            <Nba section="overview" league={basketLeague} onLeague={setBasketLeague}
              leagues={basketLeagues} />
          )}
          {tab === 'stats' && (
            <Nba section="seasons" league={basketLeague} onLeague={setBasketLeague}
              leagues={basketLeagues} />
          )}
          {tab === 'strategies' && (
            <Nba section="strategies" league={basketLeague} onLeague={setBasketLeague}
              leagues={basketLeagues} />
          )}
          {tab === 'picks' && (
            <Nba section="signals" league={basketLeague} onLeague={setBasketLeague}
              leagues={basketLeagues} />
          )}
          {tab === 'games' && (
            <Games league={basketLeague} leagues={basketLeagues} setLeague={setBasketLeague} />
          )}
        </>
      )}
    </div>
  )
}
