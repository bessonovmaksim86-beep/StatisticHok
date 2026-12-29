import React, { useEffect, useState } from 'react'
import { api } from '../api.js'

/**
 * Справочник методов прогноза счёта.
 *
 * Здесь видно, что именно считает каждый источник и на каких рынках он даёт ставки.
 * Отдельно вынесено правило страховки: «Метод1_1» и «Метод1_2» — это прибавление одной
 * и двух шайб к суммарному счёту базового метода, поэтому живут только на общем тотале
 * матча. На остальных рынках такие ставки не считаются вовсе.
 */

/** Порядок групп: сначала базовые, потом их страховки, потом обратные расчёты. */
const GROUP_ORDER = ['Базовый метод', 'Страховка — только общий тотал', 'Обратный расчёт']

/** Что происходит с данными, пока их нет: короткая строка вместо заглушки на весь экран. */
function note(text) {
  return <div className="msg info">{text}</div>
}

export default function Methods() {
  const [items, setItems] = useState(null)
  const [group, setGroup] = useState('')
  const [query, setQuery] = useState('')
  const [error, setError] = useState('')

  useEffect(() => {
    api.methodsInfo()
      .then(setItems)
      .catch((e) => setError(e.message))
  }, [])

  if (error) return <div className="msg err">{error}</div>
  if (!items) return note('Загрузка справочника…')

  const groups = GROUP_ORDER.filter((g) => items.some((m) => m.group === g))

  const shown = items.filter((m) => {
    if (group && m.group !== group) return false
    if (!query) return true
    const q = query.toLowerCase()
    return (
      m.name.toLowerCase().includes(q)
      || m.title.toLowerCase().includes(q)
      || m.description.toLowerCase().includes(q)
      || m.markets.toLowerCase().includes(q)
    )
  })

  return (
    <>
      <div className="panel">
        <h2>Как читать этот список</h2>
        <div className="muted small" style={{ lineHeight: 1.6 }}>
          Каждый метод предсказывает <b>счёт</b> матча (например, 2:3), а ставки выводятся из этого
          счёта: суммарное количество шайб — на общий тотал, счёт каждой команды — на её индивидуальный
          тотал, разница — на фору.
          <br /><br />
          <b>Страховка</b> («_1», «_2») — это прибавление одной и двух шайб к суммарному счёту метода:
          «Метод1» насчитал 2:3 (пять шайб), значит «Метод1_1» — шесть, «Метод1_2» — семь. Именно поэтому
          она работает <b>только на общем тотале матча</b>: индивидуальный тотал, фора и исход задаются
          самим счётом, а не его суммой, и на них такие ставки не считаются.
          <br /><br />
          <b>ROI</b> считается по коэффициентам из архива ставок; если котировки на линию нет, ставка
          в денежной части не участвует. <b>Просадка и серия</b> ведутся по всем матчам метода
          независимо от наличия коэффициента.
        </div>
      </div>

      <div className="controls">
        <label className="field">
          Группа
          <select value={group} onChange={(e) => setGroup(e.target.value)}>
            <option value="">Все группы</option>
            {groups.map((g) => <option key={g} value={g}>{g}</option>)}
          </select>
        </label>
        <label className="field">
          Поиск
          <input
            type="text"
            placeholder="Название или описание"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
          />
        </label>
        <span className="tag">найдено: {shown.length}</span>
      </div>

      {shown.length === 0 && note('Ничего не найдено. Измените фильтр или поиск.')}

      {shown.map((m) => (
        <div className="panel" key={m.name}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
            <b style={{ fontSize: 15 }}>{m.name}</b>
            <span className="tag">{m.title}</span>
            <span className="tag">{m.group}</span>
          </div>
          <div className="hint muted small" style={{ marginTop: 8, lineHeight: 1.6 }}>{m.description}</div>
          <div className="muted small" style={{ marginTop: 6 }}>
            <b>Рынки:</b> {m.markets}
          </div>
        </div>
      ))}
    </>
  )
}