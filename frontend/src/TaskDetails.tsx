import { Folder, List } from 'lucide-react'
import type { Task } from './types'

export function TaskDetails({ task, names, note }: {
  task: Task; names: ReadonlyMap<number, string>; note?: string
}) {
  const list = task.listId != null && names.get(task.listId)
  const folder = task.folderId != null && names.get(task.folderId)
  if (!note && !list && !folder) return null

  return <small className="task-details">
    {note && <span className="task-schedule">{note}</span>}
    {list && <span title="Список"><List size={16} role="img" aria-label="Список" /><bdi>{list}</bdi></span>}
    {folder && <span title="Папка"><Folder size={16} role="img" aria-label="Папка" /><bdi>{folder}</bdi></span>}
  </small>
}
