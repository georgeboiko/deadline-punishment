import { useEffect, useState } from 'react'
import {
  ArrowLeft, ArrowDown, ArrowUp, CalendarCheck, CalendarDays, Check, ChevronRight,
  Folder, List, ListChecks, LogOut, Pencil, Plus, ShoppingBasket, X,
} from 'lucide-react'
import { api, message, signOut } from './api'
import { ThemeSwitch, type ThemeProps } from './Art'
import { Calendar } from './Calendar'
import { Day } from './Day'
import { TaskDetails } from './TaskDetails'
import { GroupDialog, TaskDialog, type GroupEdit, type TaskEdit } from './Dialogs'
import { dayKey, onDay } from './dates'
import { changes, example, schedule, taskDay } from './tasks'
import type { Collection, Draft, Kind, Task } from './types'

type View = 'day' | 'calendar' | 'directory' | 'all' | Collection
type Data = { tasks: Task[]; collections: Collection[] }

export function Planner({ theme, demo, leaveDemo }: { theme: ThemeProps; demo: boolean; leaveDemo: () => void }) {
  const today = dayKey(new Date())
  const [date, setDate] = useState(today)
  const [view, setView] = useState<View>('day')
  const [data, setData] = useState<Data | null>(() => demo ? example(today) : null)
  const [editor, setEditor] = useState<TaskEdit | null>(null)
  const [groupEdit, setGroupEdit] = useState<GroupEdit | null>(null)
  const [status, setStatus] = useState('')
  const [type, setType] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const { tasks, collections } = data ?? { tasks: [], collections: [] }
  const names = new Map(collections.map(c => [c.id, c.name]))
  const group = typeof view === 'object' ? view : undefined
  const list = group?.kind === 'list' ? group : undefined

  async function run(fn: () => Promise<void>) {
    if (busy) return
    setBusy(true)
    setError('')
    try { await fn() } catch (e) { setError(message(e)) } finally { setBusy(false) }
  }

  const load = () => run(async () => {
    const [tasks, lists, folders] = await Promise.all([api.tasks(), api.collections('list'), api.collections('folder')])
    setData({ tasks, collections: [...lists, ...folders] })
  })
  useEffect(() => { if (!demo) void load() }, [demo])

  useEffect(() => {
    const tick = window.setInterval(() => {
      const now = dayKey(new Date())
      if (now !== today && date === today) setDate(now)
    }, 30000)
    return () => clearInterval(tick)
  }, [date, today])

  function navigate(next: View) {
    return run(async () => {
      if (typeof next === 'object' && next.kind === 'list' && !demo) {
        const ordered = await api.tasks(next.id)
        setData({ tasks: [...tasks.filter(t => t.listId !== next.id), ...ordered], collections })
      }
      if (next === 'day') setDate(dayKey(new Date()))
      setView(next)
      setStatus('')
      setType('')
      window.scrollTo(0, 0)
    })
  }

  async function saveGroup(name: string) {
    const { kind, group } = groupEdit!
    const updated = demo ? { kind, name, id: group?.id ?? Date.now() } : await api.saveCollection(kind, name, group?.id)
    const next = group ? collections.map(c => c.id === updated.id ? updated : c) : [...collections, updated]
    setData({ tasks, collections: next })
    setView(updated)
  }

  async function saveTask(draft: Draft) {
    const task = editor?.task
    const patch = task && changes(task, draft)
    if (patch && !Object.keys(patch).length) return
    const updated = demo ? { ...draft, id: task?.id ?? Date.now(), completed: task?.completed ?? false }
      : task ? await api.edit(task.id, patch!) : await api.create(draft)
    const next = task && task.listId === updated.listId
      ? tasks.map(t => t.id === updated.id ? updated : t)
      : [...tasks.filter(t => t.id !== updated.id), updated]
    setData({ tasks: next, collections })
    if ((view === 'day' || view === 'calendar') && !onDay(updated, date)) setDate(taskDay(updated))
  }

  async function remove() {
    const id = editor!.task!.id
    if (!demo) await api.remove(id)
    setData({ tasks: tasks.filter(t => t.id !== id), collections })
  }
  function toggle(task: Task) {
    return run(async () => {
      const completed = !task.completed
      const updated = demo ? { ...task, completed } : await api.edit(task.id, { completed })
      setData({ tasks: tasks.map(t => t.id === task.id ? updated : t), collections })
    })
  }

  const visible = tasks.filter(task => {
    if (view === 'day') return onDay(task, date)
    if (group) return (list ? task.listId : task.folderId) === group.id
    return (!status || String(task.completed) === status) && (!type || String(task.isEvent) === type)
  })
  if (!list) visible.sort((a, b) => taskDay(a).localeCompare(taskDay(b)) || a.id - b.id)

  function move(i: number, offset: number) {
    return run(async () => {
      const task = visible[i]
      const before = visible[offset > 0 ? i + 2 : i - 1]
      if (!demo) await api.move(list!.id, task.id, before?.id ?? null)
      const ordered = [...visible]
      ordered.splice(i, 1)
      ordered.splice(i + offset, 0, task)
      setData({ tasks: [...tasks.filter(t => t.listId !== list!.id), ...ordered], collections })
    })
  }

  const edit = (task: Task) => setEditor({ task, day: date })
  const create = (day: string, hour?: number) => setEditor({ day, hour })
  const exit = <button className="nav-item exit" disabled={busy} onClick={() => demo ? leaveDemo() : run(signOut)}>
    <LogOut /><span>{demo ? 'Выйти из демо' : 'Выйти'}</span>
  </button>
  const all = <button className="nav-item" aria-current={view === 'all'} onClick={() => navigate('all')}>
    <ListChecks /><span>Все дела</span>
  </button>

  function section(kind: Kind) {
    const isList = kind === 'list'
    const items = collections.filter(c => c.kind === kind)
    return <section className="groups">
      <header><h2>{isList ? 'Списки' : 'Папки'}</h2>
        <button className="icon" aria-label={isList ? 'Новый список' : 'Новая папка'}
          disabled={!data || busy} onClick={() => setGroupEdit({ kind })}><Plus size={21} /></button>
      </header>
      {items.map(item => {
        const Icon = isList ? (item.name === 'Покупки' ? ShoppingBasket : List) : Folder
        return <button className="nav-item" key={item.id} aria-current={group?.id === item.id} onClick={() => navigate(item)}>
          <Icon /><span>{item.name}</span><ChevronRight className="mobile-only" size={18} />
        </button>
      })}
      {!items.length && data && <button className="new-group" onClick={() => setGroupEdit({ kind })} disabled={busy}>
        {isList ? 'Создать список' : 'Создать папку'}
      </button>}
    </section>
  }

  const directory = <>
    {all}
    {section('list')}
    {section('folder')}
  </>
  const navigation = <>
    <button className="nav-item" aria-current={view === 'day'} onClick={() => navigate('day')}><CalendarCheck /><span>Сегодня</span></button>
    <button className="nav-item" aria-current={view === 'calendar'} onClick={() => navigate('calendar')}><CalendarDays /><span>Календарь</span></button>
    <button className="nav-item mobile-only" aria-current={view !== 'day' && view !== 'calendar'}
      onClick={() => navigate('directory')}><List /><span>Списки</span></button>
  </>

  return <div className="planner">
    <aside className="paper">
      <button className="brand" onClick={() => navigate('day')}><img src="/mark.svg" alt="" /><span>Дедлайн<br />и наказание</span></button>
      <nav aria-label="Разделы">{navigation}<div className="wide">{directory}</div></nav>
      <div className="sidebar-bottom">
        {demo && <p>Деморежим<br /><small>Изменения не сохраняются</small></p>}
        <div>{exit}<ThemeSwitch {...theme} /></div>
      </div>
    </aside>
    <main className={'page paper' + (view === 'calendar' ? ' calendar-page' : '')}>
      <div className="sheet">
        {error && <div role="alert" className="notice">
          <span>{error}</span>
          {data ? <button className="icon" onClick={() => setError('')} aria-label="Закрыть"><X /></button>
            : <button onClick={load} disabled={busy}>Повторить</button>}
        </div>}
        {!data ? !error && <p role="status">Загружаем дела…</p>
          : view === 'directory' ? <div className="directory">
            <header><h1>Мои дела</h1><ThemeSwitch {...theme} /></header>
            {directory}
            {demo && <p>Деморежим. Изменения не сохраняются.</p>}
            {exit}
          </div>
          : view === 'calendar' ? <Calendar tasks={tasks} names={names} date={date} onDate={setDate} onEdit={edit} onCreate={create} />
          : <>
            {view === 'day' ? <Day date={date} tasks={visible} onDate={setDate} dark={theme.dark} />
              : <div className="list-heading">
                <header>
                  <button className="icon mobile-only" aria-label="Назад к спискам" onClick={() => navigate('directory')}><ArrowLeft /></button>
                  <h1>{group?.name ?? 'Все дела'}</h1>
                  {group && <button className="icon" aria-label="Переименовать" disabled={busy}
                    onClick={() => setGroupEdit({ kind: group.kind, group })}><Pencil size={20} /></button>}
                </header>
                {view === 'all' && <div className="pair">
                  <select value={status} aria-label="Статус" onChange={e => setStatus(e.target.value)}>
                    <option value="">Все статусы</option><option value="false">Активные</option><option value="true">Выполненные</option>
                  </select>
                  <select value={type} aria-label="Тип" onChange={e => setType(e.target.value)}>
                    <option value="">Все типы</option><option value="false">Обычные дела</option><option value="true">Мероприятия</option>
                  </select>
                </div>}
              </div>}
            {visible.length === 0 && <p className="empty">
              {view === 'day' ? 'На этот день пока нет планов' : status || type ? 'Нет дел с такими фильтрами' : 'Здесь пока нет дел'}
            </p>}
            <ul className="tasks">
              {visible.map((task, i) => {
                const note = schedule(task, view !== 'day')
                return <li key={task.id}>
                  <button className="check" role="checkbox" aria-label={task.title} aria-checked={task.completed} disabled={busy}
                    onClick={() => toggle(task)}><span>{task.completed && <Check strokeWidth={3.5} />}</span></button>
                  <button className="task-text" onClick={() => edit(task)} disabled={busy}>
                    <span>{task.title}</span>
                    <TaskDetails task={task} names={names} note={note} />
                  </button>
                  {list && <div className="reorder">
                    <button className="icon" aria-label="Выше" onClick={() => move(i, -1)} disabled={busy || i === 0}><ArrowUp size={19} /></button>
                    <button className="icon" aria-label="Ниже" onClick={() => move(i, 1)} disabled={busy || i === visible.length - 1}><ArrowDown size={19} /></button>
                  </div>}
                </li>
              })}
            </ul>
            <button type="button" className="fab" disabled={busy} onClick={() => create(view === 'day' ? date : today)} aria-label="Добавить дело">
              <Plus size={38} strokeWidth={2.7} />
            </button>
          </>}
      </div>
    </main>
    <nav className="bottom paper" aria-label="Разделы">{navigation}</nav>
    {editor && <TaskDialog {...editor} dark={theme.dark} group={group} collections={collections} onClose={() => setEditor(null)}
      onSave={saveTask} onDelete={remove} />}
    {groupEdit && <GroupDialog {...groupEdit} onClose={() => setGroupEdit(null)} onSave={saveGroup} />}
  </div>
}
