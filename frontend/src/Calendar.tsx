import { useLayoutEffect, useRef, useState } from 'react'
import { ChevronLeft, ChevronRight, Plus } from 'lucide-react'
import { TaskDetails } from './TaskDetails'
import { addDays, dayKey, localDay, monday, onDay, time } from './dates'
import type { Task } from './types'
import './calendar.css'

type Props = {
  tasks: Task[]
  names: ReadonlyMap<number, string>
  date: string
  onDate: (day: string) => void
  onEdit: (task: Task) => void
  onCreate: (day: string, hour?: number) => void
}

const weekdays = ['Пн', 'Вт', 'Ср', 'Чт', 'Пт', 'Сб', 'Вс']
const range = new Intl.DateTimeFormat('ru', { day: 'numeric', month: 'short', year: 'numeric' })
const dayName = new Intl.DateTimeFormat('ru', { weekday: 'long', month: 'long', day: 'numeric' })
const hours = Array.from({ length: 24 }, (_, i) => String(i).padStart(2, '0') + ':00')

function shiftMonth(date: string, offset: number) {
  const next = localDay(date)
  const day = next.getDate()
  next.setMonth(next.getMonth() + offset + 1, 0)
  next.setDate(Math.min(day, next.getDate()))
  return dayKey(next)
}

function interval(task: Task, day: string) {
  const start = new Date(task.startsAt!)
  const end = new Date(task.endsAt!)
  const from = dayKey(start) === day ? time(task.startsAt!) : '00:00'
  const to = dayKey(end) === day ? time(task.endsAt!) : '24:00'
  return `${from} – ${to}`
}

// Сетка состоит из пятиминутных строк. Пересекающиеся события CSS разносит по колонкам.
function eventRow(task: Task, day: string) {
  const minutes = (date: Date) => date.getHours() * 60 + date.getMinutes()
  const start = new Date(task.startsAt!)
  const end = new Date(task.endsAt!)
  const from = dayKey(start) === day ? minutes(start) : 0
  const to = dayKey(end) === day ? minutes(end) : 1440
  const first = Math.min(283, Math.floor(from / 5))
  return `${first + 1} / ${Math.max(first + 5, Math.ceil(to / 5)) + 1}`
}

function chipClass(task: Task) {
  return 'cal-chip' + (task.isEvent ? ' cal-event' : '') + (task.completed ? ' cal-done' : '')
}

type Day = { key: string; items: Task[] }

function Week({ days, onEdit, onCreate }: Pick<Props, 'onEdit' | 'onCreate'> & { days: Day[] }) {
  const timeline = useRef<HTMLDivElement>(null)
  let first = 24
  for (const { key, items } of days) {
    const event = items.find(task => task.isEvent)
    if (event) {
      const start = new Date(event.startsAt!)
      first = Math.min(first, dayKey(start) === key ? start.getHours() : 0)
    }
  }
  useLayoutEffect(() => {
    const grid = timeline.current
    if (!grid) return
    // У скрытой мобильной сетки scrollTop не меняется. Прокручиваем при появлении.
    let visible = false
    const position = () => {
      const shown = grid.clientHeight > 0
      if (shown && !visible) grid.scrollTop = (first === 24 ? 8 : Math.max(0, first - 1)) * 60
      visible = shown
    }
    position()
    const observer = new ResizeObserver(position)
    observer.observe(grid)
    return () => observer.disconnect()
  }, [days[0].key, first])

  return <div className="cal-week">
    <div className="cal-strip cal-all">
      <span>На весь день</span>
      {days.map(({ key, items }) => <div key={key}>
        {items.filter(t => !t.isEvent).map(task =>
          <button type="button" className={chipClass(task)} title={task.title} key={task.id}
            onClick={() => onEdit(task)}>{task.title}</button>
        )}
        <button type="button" className="cal-cell-add" aria-label={`Добавить дело на ${dayName.format(localDay(key))}`}
          onClick={() => onCreate(key)}><Plus size={15} /></button>
      </div>)}
    </div>
    <div ref={timeline} className="cal-strip cal-timeline">
      <div className="cal-hours">{hours.map(h => <span key={h}>{h}</span>)}</div>
      {days.map(({ key, items }) => <div className="cal-column" key={key}>
        <button type="button" className="cal-slot" aria-label={`Добавить событие на ${dayName.format(localDay(key))}`}
          onClick={e => {
            const y = e.clientY - e.currentTarget.getBoundingClientRect().top
            onCreate(key, e.detail ? Math.max(0, Math.min(23, Math.floor(y / 60))) : 9)
          }} />
        {items.filter(t => t.isEvent).map(task => {
          const label = interval(task, key)
          return <button type="button" key={task.id} className={chipClass(task)}
            title={`${task.title} · ${label}`} style={{ gridRow: eventRow(task, key) }}
            onClick={() => onEdit(task)}>
            <strong>{task.title}</strong><small>{label.replaceAll(' ', '')}</small>
          </button>
        })}
      </div>)}
    </div>
  </div>
}

export function Calendar({ tasks, names, date, onDate, onEdit, onCreate }: Props) {
  const [month, setMonth] = useState(false)
  const today = dayKey(new Date())
  const first = date.slice(0, 7) + '-01'
  const start = monday(month ? first : date)
  const end = month ? addDays(monday(addDays(shiftMonth(first, 1), -1)), 6) : addDays(start, 6)
  const days: Day[] = []
  for (let key = start; days.length < 42; key = addDays(key, 1)) {
    const items = tasks.filter(task => onDay(task, key))
      .sort((a, b) => (a.startsAt ? Date.parse(a.startsAt) : 0) - (b.startsAt ? Date.parse(b.startsAt) : 0))
    days.push({ key, items })
    if (key === end) break
  }
  const selected = days.find(d => d.key === date)?.items ?? []
  const title = month
    ? localDay(date).toLocaleDateString('ru', { month: 'long', year: 'numeric' })
    : range.formatRange(localDay(start), localDay(end))
  const step = (direction: number) => onDate(month ? shiftMonth(date, direction) : addDays(date, direction * 7))

  return <section className={`cal ${month ? 'cal-month' : 'cal-seven'}`}>
    <div className="cal-heading">
      <h1>Календарь</h1>
      <div className="cal-tabs">
        <button type="button" aria-pressed={!month} onClick={() => setMonth(false)}>Неделя</button>
        <button type="button" aria-pressed={month} onClick={() => setMonth(true)}>Месяц</button>
      </div>
    </div>
    <div className="cal-toolbar">
      <button type="button" aria-label={month ? 'Предыдущий месяц' : 'Предыдущая неделя'}
        onClick={() => step(-1)}><ChevronLeft size={20} /></button>
      <strong aria-live="polite">{title.replace(/\s+г\./g, '')}</strong>
      <button type="button" aria-label={month ? 'Следующий месяц' : 'Следующая неделя'}
        onClick={() => step(1)}><ChevronRight size={20} /></button>
      <button type="button" className="cal-today" onClick={() => onDate(today)}>Сегодня</button>
      <button type="button" className="cal-add" onClick={() => onCreate(date)}
        aria-label="Добавить дело"><Plus size={18} /><span>Добавить дело</span></button>
    </div>
    <div className="cal-grid">
      {month ? weekdays.map(label => <span key={label} className="cal-label">{label}</span>) : <div className="cal-gutter" />}
      {days.map(({ key, items }, i) => <div className="cal-day" key={key}
        data-outside={month && key.slice(0, 7) !== date.slice(0, 7)}>
        <button type="button" className="cal-pick" aria-pressed={key === date}
          aria-current={key === today ? 'date' : undefined}
          aria-label={dayName.format(localDay(key))} onClick={() => onDate(key)}>
          {!month && <span className="cal-label">{weekdays[i]}</span>}
          <span className="cal-number">{Number(key.slice(-2))}</span>
          <span className="cal-dots">{items.slice(0, 3).map(t =>
            <i key={t.id} className={t.isEvent ? 'cal-event' : ''} />
          )}</span>
        </button>
        {month && items.slice(0, 2).map(task =>
          <button type="button" key={task.id} className={chipClass(task)} title={task.title}
            onClick={() => onEdit(task)}>
            {task.isEvent && interval(task, key).slice(0, 5) + ' '}{task.title}
          </button>
        )}
        {month && items.length > 2 && <span className="cal-more">ещё {items.length - 2}</span>}
      </div>)}
    </div>
    {!month && <Week days={days} onEdit={onEdit} onCreate={onCreate} />}
    <div className="cal-agenda">
      <h2>{dayName.format(localDay(date))}</h2>
      {selected.length === 0 && <p>На этот день планов пока нет</p>}
      {selected.map(task => <button type="button" key={task.id} className={chipClass(task)}
        onClick={() => onEdit(task)}>
        <small>{task.isEvent ? interval(task, date) : 'На весь день'}</small>
        <span><strong>{task.title}</strong><TaskDetails task={task} names={names} /></span>
      </button>)}
    </div>
  </section>
}
