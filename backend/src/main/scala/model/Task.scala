package model

import java.time.{Instant, LocalDate}

enum TaskSchedule:
  case AllDay(date: LocalDate)
  case Event(startsAt: Instant, endsAt: Instant)

case class Task(
    id: Long,
    userId: Long,
    title: String,
    schedule: TaskSchedule,
    completedAt: Option[Instant],
    listId: Option[Long],
    folderId: Option[Long],
    listPosition: Option[Int],
    createdAt: Instant
) {
  def isEvent: Boolean = schedule match {
    case TaskSchedule.AllDay(_)   => false
    case TaskSchedule.Event(_, _) => true
  }
}
