import type { Task } from './types'

const pad = (n: number) => String(n).padStart(2, '0')

// Даты обычных дел всегда локальные. Преобразование в UTC может сдвинуть день.
export function dayKey(date: Date) {
  return `${String(date.getFullYear()).padStart(4, '0')}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

export function localDay(day: string) {
  return new Date(`${day}T00:00:00`)
}

export function addDays(day: string, offset: number) {
  const date = localDay(day)
  date.setDate(date.getDate() + offset)
  return dayKey(date)
}

export function monday(day: string) {
  return addDays(day, -((localDay(day).getDay() + 6) % 7))
}

export function onDay(task: Task, day: string) {
  if (!task.isEvent) return task.date === day
  if (!task.startsAt || !task.endsAt) return false
  const start = localDay(day)
  const from = start.getTime()
  const to = start.setDate(start.getDate() + 1)
  return Date.parse(task.startsAt) < to && Date.parse(task.endsAt) > from
}

export function time(instant: string) {
  const date = new Date(instant)
  return `${pad(date.getHours())}:${pad(date.getMinutes())}`
}
