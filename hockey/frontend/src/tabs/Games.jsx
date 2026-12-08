import React, { useEffect, useMemo, useState } from 'react'
import { api } from '../api.js'

export default function Games({ league, leagues, setLeague }) {
  const [rows, setRows] = useState([])
  const [error, setError] = useState('')
  const [q, setQ] = useState('')
  const [only, setOnly] = useState('ALL')

  useEffect(() => {
    setError('')
    // Сортировка по дате убыв. + небольшой лимит отсекал бы сыгранные матчи,
    // поэтому просим сразу пару тысяч строк — фильтрация (сыгранные/анонсы) идёт на клиенте.
    api.games(league, { limit: 2500 }).then(setRows).catch((e) => setError(e.message))
  }, [league])

  const filtered = useMemo(() => {
    const needle = q.trim().toLowerCase()
    return rows.filter((g) => {
      if (only === 'FINAL' && g.status !== 'FINAL') return false
      if (only === 'UPCOMING' && g.status === 'FINAL') return false
      if (!needle) return true
      return (g.home + ' ' + g.away).toLowerCase().includes(needle)
    })
  }, [rows, q, only])

  return (
    <>
      {error && <div className="msg err">{error}</div>}

      <div className="panel">
        <h2>Матчи ({filtered.length})</h2>
        <div className="controls">
          <label className="field">Лига
            <select value={league} onChange={(e) => setLeague(e.target.value)}>
              {leagues.map((l) => <option key={l.code} value={l.code}>{l.name}</option>)}
            </select>
          </label>
          <label className="field">Статус
            <select value={only} onChange={(e) => setOnly(e.target.value)}>
              <option value="ALL">все</option>
              <option value="FINAL">сыгранные</option>
              <option value="UPCOMING">запланированные</option>
            </select>
          </label>
          <label className="field">Команда
            <input type="text" value={q} onChange={(e) => setQ(e.target.value)} placeholder="поиск по названию" />
          </label>
        </div>

        <div className="scroll">
          <table>
            <thead>
              <tr>
                <th>Дата</th><th>Хозяева</th><th className="num">Счёт</th><th>Гости</th>
                <th>По периодам</th><th>Окончание</th><th>Источник</th>
              </tr>
            </thead>
            <tbody>
              {filtered.map((g) => (
                <tr key={g.id}>
                  <td className="nowrap">{g.playDate}</td>
                  <td style={{ textAlign: 'right' }}>{g.home}</td>
                  <td className="num nowrap">
                    {g.status === 'FINAL' ? `${g.homeScore} : ${g.awayScore}` : '—'}
                  </td>
                  <td>{g.away}</td>
                  <td className="small muted">
                    {g.periods && g.periods.length
                      ? g.periods.map((p) => `${p.homeGoals}:${p.awayGoals}`).join('  ')
                      : '—'}
                  </td>
                  <td>
                    <span className={'tag ' + (g.status === 'FINAL' ? 'final' : 'scheduled')}>
                      {g.status === 'FINAL' ? (g.periodType || 'REG') : 'анонс'}
                    </span>
                  </td>
                  <td className="small muted">{g.source}</td>
                </tr>
              ))}
              {!filtered.length && <tr><td colSpan="7" className="muted">Ничего не найдено.</td></tr>}
            </tbody>
          </table>
        </div>
      </div>
    </>
  )
}
