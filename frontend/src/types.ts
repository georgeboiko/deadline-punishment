export type Kind = 'list' | 'folder'
export type Collection = { id: number; kind: Kind; name: string }
export type Task = {
  id: number
  title: string
  completed: boolean
  isEvent: boolean
  date?: string
  startsAt?: string
  endsAt?: string
  listId: number | null
  folderId: number | null
}
export type Draft = Omit<Task, 'id' | 'completed'>
export type User = { id: number; email: string; displayName: string }
