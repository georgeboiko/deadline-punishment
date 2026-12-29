import { addDays, dayKey, localDay, time } from './dates.ts'
import type { Task, Draft, Collection } from './types'

export function taskDay(task: Task) {
  return task.isEvent ? dayKey(new Date(task.startsAt!)) : task.date!
}

const shortDate = new Intl.DateTimeFormat('ru', { day: 'numeric', month: 'short' })
const readable = (day: string) => {
  const date = localDay(day)
  const label = shortDate.format(date).replace(/\.$/, '')
  return date.getFullYear() === new Date().getFullYear() ? label : label + ' ' + date.getFullYear()
}

export function schedule(task: Task, showDate: boolean) {
  const day = taskDay(task)
  if (!task.isEvent) return showDate ? readable(day) : ''
  const end = dayKey(new Date(task.endsAt!))
  const from = (showDate || day !== end ? readable(day) + ', ' : '') + time(task.startsAt!)
  const to = (day !== end ? readable(end) + ', ' : '') + time(task.endsAt!)
  return from + ' – ' + to
}

export function asLocal(instant: string) {
  return dayKey(new Date(instant)) + 'T' + time(instant)
}

export function toInstant(value: string, previous?: string) {
  // Сохраняем секунды и исходное смещение, если пользователь не менял время.
  if (previous && asLocal(previous) === value) return previous
  const date = new Date(value)
  if (!Number.isFinite(date.getTime()) || asLocal(value) !== value) return null
  return date.toISOString()
}

export const changes = (task: Task, draft: Draft) =>
  Object.fromEntries(Object.entries(draft).filter(([key, value]) => task[key as keyof Draft] !== value))

export function example(today: string) {
  const collections: Collection[] = [
    { id: 1, kind: 'list', name: 'Покупки' }, { id: 2, kind: 'list', name: 'На потом' },
    { id: 3, kind: 'folder', name: 'Учёба' }, { id: 4, kind: 'folder', name: 'Хобби' },
  ]
  const base = { completed: false, listId: null, folderId: null }
  const task = { ...base, isEvent: false, date: today }
  const next = addDays(today, 1)
  const tasks: Task[] = [
    { ...task, id: 1, title: 'Купить струны', listId: 1, folderId: 4 },
    { ...task, id: 2, title: 'Полить цветы' },
    { ...base, id: 3, title: 'Репетиция', isEvent: true, startsAt: today + 'T18:00', endsAt: today + 'T19:30', folderId: 4 },
    { ...task, id: 4, title: 'Забрать посылку', completed: true },
    { ...task, id: 5, title: 'Купить тетради', date: next, listId: 1, folderId: 3 },
    { ...base, id: 6, title: 'Кофе с Машей', isEvent: true, startsAt: next + 'T12:00', endsAt: next + 'T13:00' },
    { ...task, id: 7, title: 'Разобрать фотографии', date: addDays(today, 3), listId: 2 },
  ]
  return { tasks, collections }
}
