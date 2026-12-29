import { equal } from 'node:assert/strict'
import { test } from 'node:test'
import { addDays, dayKey, localDay, monday, onDay, time } from '../src/dates.ts'

// Фиксируем часовой пояс процесса с тестами независимо от настроек машины.
process.env.TZ = 'America/New_York'
const event = (startsAt, endsAt) => ({ isEvent: true, startsAt, endsAt })

test('Обычное дело привязано к локальной дате, даже если в UTC уже завтра', () => {
  const task = { isEvent: false, date: '2024-02-29' }
  const now = new Date('2024-03-01T04:05:00Z')
  equal(dayKey(localDay(task.date)), task.date)
  equal(onDay(task, dayKey(now)), true)
  equal(onDay(task, '2024-03-01'), false)
  equal(time(now.toISOString()), '23:05')
})

test('Неделя начинается в понедельник, в том числе на границе года', () => {
  equal(monday('2025-01-05'), '2024-12-30')
  equal(monday('2025-01-06'), '2025-01-06')
  equal(addDays('2024-03-01', -1), '2024-02-29')
})

test('Переход через местную полночь занимает два дня, конец ровно в полночь исключён', () => {
  const start = '2024-04-16T03:30:00Z'
  const overnight = event(start, '2024-04-16T04:30:00Z')
  equal(onDay(overnight, '2024-04-15'), true)
  equal(onDay(overnight, '2024-04-16'), true)
  equal(onDay(event(start, '2024-04-16T04:00:00Z'), '2024-04-16'), false)
})

test('В 23-часовые сутки весной не попадает начало следующего дня', () => {
  const next = event('2024-03-11T04:00:00Z', '2024-03-11T04:30:00Z')
  equal(onDay(next, '2024-03-10'), false)
  equal(onDay(next, '2024-03-11'), true)
  equal(addDays('2024-03-11', -1), '2024-03-10')
})

test('В 25-часовые сутки осенью виден последний час дня', () => {
  const late = event('2024-11-04T04:30:00Z', '2024-11-04T04:45:00Z')
  equal(onDay(late, '2024-11-03'), true)
  equal(onDay(late, '2024-11-04'), false)
  equal(addDays('2024-11-03', 1), '2024-11-04')
})
