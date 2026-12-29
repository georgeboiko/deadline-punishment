import { deepEqual, equal } from 'node:assert/strict'
import { test } from 'node:test'
import { asLocal, changes, toInstant } from '../src/tasks.ts'

process.env.TZ = 'America/New_York'

test('При повторении часа сохраняем исходный момент и секунды', () => {
  const instant = '2024-11-03T06:30:17.125Z'
  equal(asLocal(instant), '2024-11-03T01:30')
  equal(toInstant('2024-11-03T01:30', instant), instant)
})

test('Не заменяем несуществующее время другим при переходе на летнее время', () => {
  equal(toInstant('2024-03-10T02:05'), null)
  equal(toInstant('2024-03-10T03:05'), '2024-03-10T07:05:00.000Z')
})

test('PATCH передаёт только изменённые поля, в том числе отвязку списка', () => {
  const task = { id: 8, date: '2028-08-03', title: 'Встреча', isEvent: false, listId: 3, folderId: 4, completed: true }
  const fields = { title: 'Встреча', listId: null, folderId: 4 }
  deepEqual(changes(task, { ...fields, isEvent: false, date: task.date }), { listId: null })
  const schedule = { isEvent: true, startsAt: '2028-08-03T06:00:00Z', endsAt: '2028-08-03T06:45:00Z' }
  deepEqual(changes(task, { ...fields, ...schedule }), { ...schedule, listId: null })
})
