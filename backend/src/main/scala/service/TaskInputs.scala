package service

import java.time.{Instant, LocalDate}

final case class CreateTask(
    title: String,
    date: Option[LocalDate] = None,
    startsAt: Option[Instant] = None,
    endsAt: Option[Instant] = None,
    isEvent: Boolean = false,
    listId: Option[Long] = None,
    folderId: Option[Long] = None
)

final case class UpdateTask(
    title: Option[String] = None,
    date: Option[LocalDate] = None,
    startsAt: Option[Instant] = None,
    endsAt: Option[Instant] = None,
    isEvent: Option[Boolean] = None,
    completed: Option[Boolean] = None,
    listId: Option[Option[Long]] = None,
    folderId: Option[Option[Long]] = None
) {
  def isEmpty: Boolean =
    title.isEmpty && date.isEmpty && startsAt.isEmpty && endsAt.isEmpty &&
      isEvent.isEmpty && completed.isEmpty && listId.isEmpty && folderId.isEmpty
}
