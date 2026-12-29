import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { Trash2, X } from 'lucide-react'
import { message } from './api'
import { Friends } from './Art'
import { asLocal, taskDay, toInstant } from './tasks'
import { addDays } from './dates'
import type { Collection, Draft, Kind, Task } from './types'

type ModalProps = { onClose: () => void }

function Modal({ onClose, title, submit, children, actions, illustration, onSave }: ModalProps & {
  title: string; submit: string; children: ReactNode; actions?: ReactNode; illustration?: ReactNode
  onSave: (fields: FormData) => Promise<string | void>
}) {
  const dialog = useRef<HTMLDialogElement>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  useEffect(() => {
    const element = dialog.current!
    element.showModal()
    element.querySelector('input')?.focus()
    return () => element.close()
  }, [])

  async function save(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    if (busy) return
    setBusy(true)
    setError('')
    try {
      const validation = await onSave(new FormData(e.currentTarget))
      if (validation) setError(validation)
      else onClose()
    } catch (e) {
      setError(message(e))
    } finally {
      setBusy(false)
    }
  }

  return <dialog ref={dialog} aria-labelledby="modal-title"
    onCancel={e => { e.preventDefault(); if (!busy) onClose() }}
    onClick={e => { if (!busy && e.target === dialog.current) onClose() }}>
    <form onSubmit={save} className="paper" inert={busy}>
      <header><h2 id="modal-title">{title}</h2>{illustration}
        <button type="button" className="icon" aria-label="Закрыть" onClick={onClose} disabled={busy}><X /></button>
      </header>
      {children}
      {error && <p className="error" role="alert">{error}</p>}
      <footer>{actions}
        <button className="primary" type="submit" disabled={busy}>{busy ? 'Секунду…' : submit}</button>
      </footer>
    </form>
  </dialog>
}

export type GroupEdit = { kind: Kind; group?: Collection }
export function GroupDialog({ kind, group, onSave, onClose }: GroupEdit & ModalProps & {
  onSave: (name: string) => Promise<void>
}) {
  return <Modal title={group ? 'Переименовать' : kind === 'list' ? 'Новый список' : 'Новая папка'}
    submit={group ? 'Сохранить' : 'Создать'} onClose={onClose}
    onSave={async fields => {
      const name = String(fields.get('name')).trim()
      if (!name) return 'Введите название.'
      await onSave(name)
    }}>
    <label>Название<input name="name" required defaultValue={group?.name} autoComplete="off" /></label>
  </Modal>
}

export type TaskEdit = { day: string; hour?: number; task?: Task }
export function TaskDialog({ day, hour, task, group, dark, collections, onSave, onDelete, onClose }: TaskEdit & ModalProps & {
  group?: Collection; dark: boolean; collections: Collection[]; onSave: (draft: Draft) => Promise<void>; onDelete: () => Promise<void>
}) {
  const [event, setEvent] = useState(task?.isEvent ?? (hour !== undefined))
  const [deleting, setDeleting] = useState(false)
  const [date, setDate] = useState(task ? taskDay(task) : day)
  const at = (h: number) => (h === 24 ? addDays(date, 1) : date) + 'T' + String(h % 24).padStart(2, '0') + ':00'
  const [start, setStart] = useState(task?.startsAt ? asLocal(task.startsAt) : at(hour ?? 9))
  const [end, setEnd] = useState(task?.endsAt ? asLocal(task.endsAt) : at((hour ?? 9) + 1))

  function pick(kind: Kind) {
    const field = kind === 'list' ? 'listId' : 'folderId'
    const initial = task ? task[field] : group?.kind === kind ? group.id : null
    return <label>{kind === 'list' ? 'Список' : 'Папка'}
      <select name={field} defaultValue={initial ?? ''}>
        <option value="">{kind === 'list' ? 'Без списка' : 'Без папки'}</option>
        {collections.filter(c => c.kind === kind).map(c => <option value={c.id} key={c.id}>{c.name}</option>)}
      </select>
    </label>
  }

  async function save(fields: FormData) {
    if (deleting) return onDelete()
    const title = String(fields.get('title')).trim()
    if (!title) return 'Введите название дела.'
    const base = { title, isEvent: event, listId: Number(fields.get('listId')) || null, folderId: Number(fields.get('folderId')) || null }
    if (!event) return onSave({ ...base, date })
    const startsAt = toInstant(start, task?.startsAt)
    const endsAt = toInstant(end, task?.endsAt)
    if (!startsAt || !endsAt) return 'Такого местного времени нет. Выберите другое время.'
    if (Date.parse(endsAt) <= Date.parse(startsAt)) return 'Конец должен быть позже начала.'
    return onSave({ ...base, startsAt, endsAt })
  }

  return <Modal title={deleting ? 'Удалить дело?' : task ? 'Изменить дело' : 'Новое дело'}
    illustration={!task && <Friends dark={dark} />}
    submit={deleting ? 'Удалить' : task ? 'Сохранить' : 'Добавить'} onSave={save} onClose={onClose}
    actions={deleting ? <button type="button" onClick={() => setDeleting(false)}>Отмена</button>
      : task && <button type="button" className="icon error" aria-label="Удалить дело" onClick={() => setDeleting(true)}><Trash2 size={21} /></button>}>
    {deleting && <p>«{task?.title}» нельзя будет восстановить.</p>}
    <fieldset hidden={deleting} disabled={deleting}>
      <label>Название<input name="title" defaultValue={task?.title} autoComplete="off" required placeholder="Что запланируем?" /></label>
      <div className="switch">
        <button type="button" aria-pressed={!event} onClick={() => {
          if (event && start) setDate(start.slice(0, 10))
          setEvent(false)
        }}>Весь день</button>
        <button type="button" aria-pressed={event} onClick={() => {
          if (!event && date && start.slice(0, 10) !== date) {
            setStart(date + start.slice(10))
            setEnd((end.slice(0, 10) > start.slice(0, 10) ? addDays(date, 1) : date) + end.slice(10))
          }
          setEvent(true)
        }}>Мероприятие</button>
      </div>
      {event ? <>
        <label>Начало<input type="datetime-local" min="0001-01-01T00:00" max="9999-12-31T23:59" value={start} onChange={e => setStart(e.target.value)} required /></label>
        <label>Конец<input type="datetime-local" min="0001-01-01T00:00" max="9999-12-31T23:59" value={end} onChange={e => setEnd(e.target.value)} required /></label>
      </> : <label>Дата<input type="date" min="0001-01-01" max="9999-12-31" value={date} onChange={e => setDate(e.target.value)} required /></label>}
      <div className="pair">{pick('list')}{pick('folder')}</div>
    </fieldset>
  </Modal>
}
