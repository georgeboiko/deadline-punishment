import type { Collection, Draft, Kind, Task, User } from './types'

type Session = { accessToken: string; user: User }
type Method = 'GET' | 'POST' | 'PATCH' | 'DELETE'
let access = ''
let generation = 0
let refreshing: Promise<void> | null = null
const channel = typeof BroadcastChannel === 'function' ? new BroadcastChannel('planner-session') : null

class HttpError extends Error {
  status: number
  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

export function message(error: unknown) {
  return error instanceof HttpError ? error.message : 'Не получилось связаться с сервером. Попробуйте ещё раз.'
}

async function request<T>(path: string, method: Method, data?: object, token = ''): Promise<T> {
  const headers = new Headers({ Accept: 'application/json' })
  if (data) headers.set('Content-Type', 'application/json')
  if (token) headers.set('Authorization', 'Bearer ' + token)
  const response = await fetch('/api/v1' + path, {
    method, headers, body: data ? JSON.stringify(data) : undefined,
    mode: 'same-origin', credentials: 'same-origin', cache: 'no-store', redirect: 'error',
    signal: AbortSignal.timeout(15000),
  })
  if (!response.ok) {
    const delay = Number(response.headers.get('Retry-After'))
    const errors: Record<number, string> = {
      400: 'Проверьте введённые данные.',
      401: path === '/auth/login' ? 'Неверная почта или пароль.' : 'Сессия истекла. Войдите снова.',
      404: 'Запись больше недоступна. Обновите страницу.',
      409: 'Эта почта уже зарегистрирована.',
      429: 'Слишком много запросов. Попробуйте позже.',
      503: 'Сервер занят. Попробуйте ещё раз.',
    }
    const wait = Number.isSafeInteger(delay) && delay > 0 ? ' Подождите ' + delay + ' сек.' : ''
    throw new HttpError(response.status, (errors[response.status] || 'Сервер недоступен. Повторите попытку.') + wait)
  }
  if (response.status === 204) return undefined as T
  if (!response.headers.get('Content-Type')?.includes('application/json')) throw new Error('Invalid response')
  return response.json()
}

// Одноразовую refresh-cookie обновляем по очереди во всех вкладках.
async function exclusive<T>(fn: () => Promise<T>): Promise<T> {
  return navigator.locks ? await navigator.locks.request('planner-auth', fn) : fn()
}

function clear() {
  generation++
  access = ''
  refreshing = null
  window.dispatchEvent(new Event('session-end'))
}
if (channel) channel.onmessage = clear

// Сравнение sid защищает от повтора старого действия в новой сессии.
// Проверкой токена и прав доступа занимается только сервер.
function sessionId(token: string): string {
  const payload = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')
  const sid = JSON.parse(atob(payload)).sid
  if (typeof sid !== 'string' || !sid) throw new Error('Invalid session')
  return sid
}

function refresh() {
  if (refreshing) return refreshing
  const started = generation
  const result = exclusive(async () => {
    if (started !== generation) throw new Error('Session changed')
    const data = await request<{ accessToken: string }>('/auth/refresh', 'POST')
    if (!data.accessToken || started !== generation) throw new Error('Session changed')
    if (access && sessionId(access) !== sessionId(data.accessToken)) {
      throw new HttpError(401, 'Сессия сменилась. Войдите снова.')
    }
    access = data.accessToken
  }).finally(() => {
    if (refreshing === result) refreshing = null
  })
  refreshing = result
  return result
}

export async function restore() {
  try {
    await refresh()
    return true
  } catch (e) {
    if (e instanceof HttpError && e.status === 401) return false
    throw e
  }
}

export function signIn(email: string, password: string, displayName?: string) {
  return exclusive(async () => {
    const path = displayName === undefined ? '/auth/login' : '/auth/register'
    const result = await request<Session>(path, 'POST', { email, password, displayName })
    generation++
    access = result.accessToken
    channel?.postMessage('changed')
    return result.user
  })
}

export function signOut() {
  return exclusive(async () => {
    try {
      await request('/auth/logout', 'POST', undefined, access)
    } catch (e) {
      if (!(e instanceof HttpError && e.status === 401)) throw e
    }
    clear()
    channel?.postMessage('logout')
  })
}

async function send<T>(path: string, method: Method = 'GET', body?: object): Promise<T> {
  const started = generation
  const original = access
  if (!original) throw new HttpError(401, 'Войдите снова.')
  try {
    return await request<T>(path, method, body, original)
  } catch (e) {
    if (!(e instanceof HttpError && e.status === 401) || started !== generation) throw e
    try {
      if (original === access) await refresh()
      if (started !== generation) throw e
      return await request<T>(path, method, body, access)
    } catch (retryError) {
      if (started === generation && retryError instanceof HttpError && retryError.status === 401) clear()
      throw retryError
    }
  }
}

export const api = {
  tasks: (listId?: number) => send<Task[]>(listId ? '/tasks?listId=' + listId : '/tasks'),
  collections: (kind: Kind) => send<Collection[]>('/' + kind + 's'),
  create: (draft: Draft) => send<Task>('/tasks', 'POST', draft),
  edit: (id: number, patch: Partial<Draft> & { completed?: boolean }) =>
    send<Task>('/tasks/' + id, 'PATCH', patch),
  remove: (id: number) => send<void>('/tasks/' + id, 'DELETE'),
  move: (list: number, task: number, beforeTaskId: number | null) =>
    send<void>(`/lists/${list}/items/${task}/position`, 'PATCH', { beforeTaskId }),
  saveCollection: (kind: Kind, name: string, id?: number) =>
    send<Collection>('/' + kind + 's' + (id ? '/' + id : ''), id ? 'PATCH' : 'POST', { name }),
}
