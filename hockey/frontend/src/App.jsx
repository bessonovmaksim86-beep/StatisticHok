import React, { useEffect, useState } from 'react'
import { api } from './api.js'
import Dashboard from './tabs/Dashboard.jsx'
import Games from './tabs/Games.jsx'
import Stats from './tabs/Stats.jsx'
import Predictions from './tabs/Predictions.jsx'
import Picks from './tabs/Picks.jsx'
import Strategies from './tabs/Strategies.jsx'

const TABS = [
  { id: 'dashboard', title: 'Дашборд' },
  { id: 'stats', title: 'Статистика рынков' },
  { id: 'strategies', title: 'Стратегии' },
  { id: 'picks', title: 'Подбор ставок' },
  { id: 'predictions', title: 'Прогнозы' },
  { id: 'games', title: 'Матчи' }
]

// Сезон NHL стартует осенью: до июля включительно ещё идёт предыдущий.
function currentSeasonYear() {
  const now = new Date()
  return now.getMonth() >= 6 ? now.getFullYear() : now.getFullYear() - 1
}

export default function App() {
  const [tab, setTab] = useState('dashboard')
  const [leagues, setLeagues] = useState([])
  const [league, setLeague] = useState('')
  const [summary, setSummary] = useState(null)
  const [error, setError] = useState('')
  const [syncing, setSyncing] = useState(false)
  const [syncMsg, setSyncMsg] = useState('')

  useEffect(() => {
    api.leagues()
      .then((ls) => {
        setLeagues(ls || [])
        if (ls && ls.length) setLeague(ls[0].code)
      })
      .catch((e) => setError(e.message))
  }, [])

  useEffect(() => {
    api.summary().then(setSummary).catch(() => {})
  }, [tab, league])

  const refreshLeagues = () => {
    api.leagues().then((ls) => {
      setLeagues(ls || [])
      if (!league && ls && ls.length) setLeague(ls[0].code)
    }).catch(() => {})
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

  return (
    <div className="app">
      <header className="top">
        <h1>Хоккейная статистика</h1>
        <span className="badge">
          {summary ? `${summary.games} матчей · ${summary.finished} сыграно · ${summary.teams} команд` : 'загрузка…'}
        </span>
        {summary && summary.lastCalcAt && (
          <span className="badge">пересчёт: {summary.lastCalcAt.replace('T', ' ').slice(0, 16)}</span>
        )}
        <button className="btn green" onClick={sync} disabled={syncing}
          style={{ marginLeft: 'auto' }}>
          {syncing ? 'Обновление…' : '↻ Обновить'}
        </button>
      </header>

      {syncMsg && <div className="msg ok" style={{ whiteSpace: 'pre-line' }}>{syncMsg}</div>}

      <nav className="tabs">
        {TABS.map((t) => (
          <button key={t.id} className={tab === t.id ? 'active' : ''} onClick={() => setTab(t.id)}>
            {t.title}
          </button>
        ))}
      </nav>

      {error && <div className="msg err">{error}</div>}

      {leagues.length === 0 && (
        <div className="msg info">
          В базе нет ни одной лиги. Нажмите «Обновить» вверху — программа загрузит NHL
          и перенесёт данные из старой базы (если она настроена).
        </div>
      )}

      {tab === 'dashboard' && league && <Dashboard league={league} summary={summary} />}
      {tab === 'stats' && league && <Stats league={league} leagues={leagues} setLeague={setLeague} />}
      {tab === 'strategies' && league && <Strategies league={league} leagues={leagues} setLeague={setLeague} />}
      {tab === 'picks' && league && <Picks league={league} leagues={leagues} setLeague={setLeague} />}
      {tab === 'predictions' && league && <Predictions league={league} />}
      {tab === 'games' && league && <Games league={league} leagues={leagues} setLeague={setLeague} />}
    </div>
  )
}
