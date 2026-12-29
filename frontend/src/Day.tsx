import { ChevronLeft, ChevronRight } from 'lucide-react'
import { Circle, Friends, Pencil } from './Art'
import { addDays, dayKey, localDay, monday } from './dates'
import type { Task } from './types'

const weekdays = ['Пн', 'Вт', 'Ср', 'Чт', 'Пт', 'Сб', 'Вс']
const fullDate = new Intl.DateTimeFormat('ru', { weekday: 'long', month: 'long', day: 'numeric' })

export function Day({ date, tasks, onDate, dark }: {
  date: string; tasks: Task[]; dark: boolean; onDate: (day: string) => void
}) {
  const today = dayKey(new Date())
  const day = localDay(date)
  const relative = date === today ? 'Сегодня' : date === addDays(today, 1) ? 'Завтра'
    : date === addDays(today, -1) ? 'Вчера' : ''
  const title = relative || day.toLocaleDateString('ru', { day: 'numeric', month: 'long' })
  const note = relative
    ? fullDate.format(day) : day.toLocaleDateString('ru', { weekday: 'long' }) + ', ' + day.getFullYear()
  const done = tasks.length > 0 && tasks.every(t => t.completed)
  const late = date < today || tasks.some(t => !t.completed && t.endsAt && Date.parse(t.endsAt) < Date.now())
  const start = monday(date)

  return <>
    <header className="day-header">
      <div aria-live="polite">
        <h1 className={relative ? '' : 'long-date'}>{title}</h1>
        <p>{note}</p>
        <Pencil dark={dark} />
      </div>
      <Friends dark={dark} mood={done ? 'happy' : late ? 'thinking' : 'day'} />
    </header>
    <div className="week" role="group" aria-label="Выбор дня">
      <button className="step" aria-label="Предыдущая неделя" onClick={() => onDate(addDays(date, -7))}><ChevronLeft /></button>
      {weekdays.map((name, i) => {
        const key = addDays(start, i)
        return <button className="weekday" key={key} aria-current={key === today ? 'date' : undefined}
          aria-pressed={key === date} aria-label={fullDate.format(localDay(key))} onClick={() => onDate(key)}>
          <small>{name}</small>
          <span>{Number(key.slice(-2))}{key === date && <Circle />}</span>
        </button>
      })}
      <button className="step" aria-label="Следующая неделя" onClick={() => onDate(addDays(date, 7))}><ChevronRight /></button>
    </div>
  </>
}
