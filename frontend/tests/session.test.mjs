import { deepEqual, equal, rejects } from 'node:assert/strict'
import { test } from 'node:test'

// В отдельном процессе моделируем ответы API без браузера и внешней сети.
globalThis.window = new EventTarget()
globalThis.BroadcastChannel = undefined
const { api, restore } = await import('../src/api.ts')

function session(sid, version) {
  const payload = btoa(JSON.stringify({ sid, version }))
  return Response.json({ accessToken: 'header.' + payload + '.signature' })
}
const denied = () => new Response(null, { status: 401 })

test('Параллельные 401 приводят к одному обновлению сессии и одному повтору каждого запроса', async t => {
  let refreshes = 0
  let calls = 0
  t.mock.method(globalThis, 'fetch', async (path, options) => {
    equal(options.credentials, 'same-origin')
    equal(options.redirect, 'error')
    if (path === '/api/v1/auth/refresh') return session('one', ++refreshes)
    return ++calls <= 3 ? denied() : Response.json([])
  })
  equal(await restore(), true)
  deepEqual(await Promise.all([api.tasks(), api.collections('list'), api.collections('folder')]), [[], [], []])
  equal(refreshes, 2)
  equal(calls, 6)
})

test('После смены сессии не отправляем дело в другой аккаунт', async t => {
  let writes = 0
  let ended = false
  window.addEventListener('session-end', () => { ended = true }, { once: true })
  let sid = 'one'
  t.mock.method(globalThis, 'fetch', async path => {
    if (path === '/api/v1/auth/refresh') return session(sid, 1)
    writes++
    return denied()
  })
  await restore()
  sid = 'two'
  await rejects(api.create({ title: 'План', date: '2028-08-03' }))
  equal(writes, 1)
  equal(ended, true)
})
