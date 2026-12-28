package service

import cats.syntax.all.*
import dao.{CollectionDao, TaskDao}
import model.{Filter, Kind, Task, TaskSchedule}
import org.typelevel.doobie.{ConnectionIO, Transactor}
import org.typelevel.doobie.free.connection as FC
import org.typelevel.doobie.implicits.*
import zio.{Clock, URLayer, ZIO, ZLayer}
import zio.interop.catz.*

import java.time.{Instant, LocalDate}

class TaskService(
    taskDao: TaskDao,
    collectionDao: CollectionDao,
    xa: Transactor[zio.Task]
) {
  import ServiceError.{BadRequest, NotFound}
  import TaskService.ScheduleError

  def list(userId: Long, filter: Filter): zio.Task[List[Task]] =
    if (
      filter.fromDate
        .exists(from => filter.toDate.exists(to => !from.isBefore(to)))
    )
      ZIO.fail(BadRequest("fromDate must be before toDate"))
    else if (filter.listId.exists(_ <= 0) || filter.folderId.exists(_ <= 0))
      ZIO.fail(BadRequest("Collection IDs must be positive"))
    else taskDao.list(userId, filter).transact(xa)

  def get(userId: Long, taskId: Long): zio.Task[Task] =
    findTask(userId, taskId).transact(xa)

  def create(userId: Long, input: CreateTask): zio.Task[Task] =
    for {
      _ <- ZIO
        .fail(BadRequest("Task title must not be blank"))
        .when(input.title.isBlank)
      planned <- ZIO.fromEither(
        schedule(input.date, input.startsAt, input.endsAt, input.isEvent).left
          .map(scheduleError)
      )
      task <- (for {
        _ <- checkCollections(userId, input.listId, input.folderId)
        inserted <- taskDao.create(
          userId,
          Task(
            id = 0L,
            userId = userId,
            title = input.title,
            schedule = planned,
            completedAt = None,
            listId = input.listId,
            folderId = input.folderId,
            listPosition = None,
            createdAt = Instant.EPOCH
          )
        )
      } yield inserted).transact(xa)
    } yield task

  def update(userId: Long, taskId: Long, patch: UpdateTask): zio.Task[Task] =
    for {
      _ <- ZIO
        .fail(BadRequest("At least one task field must be supplied"))
        .when(patch.isEmpty)
      _ <- ZIO
        .fail(BadRequest("Task title must not be blank"))
        .when(patch.title.exists(_.isBlank))
      now <- Clock.instant
      updated <- (for {
        current <- findTask(userId, taskId)
        planned <- scheduleForUpdate(current.schedule, patch).fold(
          error => FC.raiseError[TaskSchedule](scheduleError(error)),
          FC.pure
        )
        listId = patch.listId.getOrElse(current.listId)
        folderId = patch.folderId.getOrElse(current.folderId)
        completedAt = patch.completed match {
          case Some(true)  => current.completedAt.orElse(Some(now))
          case Some(false) => None
          case None        => current.completedAt
        }
        _ <- checkCollections(userId, listId, folderId)
        result <- taskDao.update(
          userId,
          current.copy(
            title = patch.title.getOrElse(current.title),
            schedule = planned,
            completedAt = completedAt,
            listId = listId,
            folderId = folderId
          )
        )
        task <- result.fold(FC.raiseError[Task](NotFound("Task not found")))(
          FC.pure
        )
      } yield task).transact(xa)
    } yield updated

  def delete(userId: Long, taskId: Long): zio.Task[Unit] =
    taskDao.delete(userId, taskId).transact(xa).flatMap {
      case true  => ZIO.unit
      case false => ZIO.fail(NotFound("Task not found"))
    }

  def moveInList(
      userId: Long,
      listId: Long,
      taskId: Long,
      beforeTaskId: Option[Long]
  ): zio.Task[Unit] =
    if (listId <= 0 || taskId <= 0 || beforeTaskId.exists(_ <= 0))
      ZIO.fail(BadRequest("Task and list IDs must be positive"))
    else if (beforeTaskId.contains(taskId)) ZIO.unit
    else
      (for {
        _ <- checkCollection(userId, listId, Kind.List)
        moved <- taskDao.moveInList(userId, listId, taskId, beforeTaskId)
        _ <-
          if (moved) FC.unit
          else FC.raiseError[Unit](NotFound("Task not found in list"))
      } yield ()).transact(xa)

  def schedule(
      date: Option[LocalDate],
      startsAt: Option[Instant],
      endsAt: Option[Instant],
      isEvent: Boolean
  ): Either[ScheduleError, TaskSchedule] =
    (isEvent, date, startsAt, endsAt) match {
      case (false, Some(day), None, None) =>
        Right(TaskSchedule.AllDay(day))
      case (false, _, _, _) =>
        Left(ScheduleError.InvalidTaskSchedule)
      case (true, None, Some(start), Some(end)) if start.isBefore(end) =>
        Right(TaskSchedule.Event(start, end))
      case (true, None, Some(_), Some(_)) =>
        Left(ScheduleError.EndNotAfterStart)
      case (true, _, _, _) =>
        Left(ScheduleError.InvalidEventSchedule)
    }

  private def findTask(userId: Long, taskId: Long): ConnectionIO[Task] =
    taskDao
      .find(userId, taskId)
      .flatMap(
        _.fold(FC.raiseError[Task](NotFound("Task not found")))(FC.pure)
      )

  private def checkCollections(
      userId: Long,
      listId: Option[Long],
      folderId: Option[Long]
  ): ConnectionIO[Unit] =
    listId.traverse_(checkCollection(userId, _, Kind.List)) *>
      folderId.traverse_(checkCollection(userId, _, Kind.Folder))

  private def checkCollection(
      userId: Long,
      id: Long,
      kind: Kind
  ): ConnectionIO[Unit] =
    if (id <= 0) FC.raiseError(BadRequest("Collection IDs must be positive"))
    else
      collectionDao.find(userId, id).flatMap {
        case Some(collection) if collection.kind == kind => FC.unit
        case Some(_)                                     =>
          FC.raiseError(BadRequest(s"Collection must be a ${kind.toString}"))
        case None => FC.raiseError(NotFound("Collection not found"))
      }

  private def scheduleForUpdate(
      current: TaskSchedule,
      patch: UpdateTask
  ): Either[ScheduleError, TaskSchedule] = {
    val isEvent = patch.isEvent.getOrElse(current match {
      case TaskSchedule.AllDay(_)   => false
      case TaskSchedule.Event(_, _) => true
    })
    val (date, start, end) = current match {
      case TaskSchedule.AllDay(day) if !isEvent    => (Some(day), None, None)
      case TaskSchedule.Event(from, to) if isEvent =>
        (None, Some(from), Some(to))
      case _ => (None, None, None)
    }
    schedule(
      patch.date.orElse(date),
      patch.startsAt.orElse(start),
      patch.endsAt.orElse(end),
      isEvent
    )
  }

  private def scheduleError(error: ScheduleError): ServiceError =
    error match {
      case ScheduleError.InvalidTaskSchedule =>
        BadRequest("An ordinary task requires only a date")
      case ScheduleError.InvalidEventSchedule =>
        BadRequest("An event requires startsAt and endsAt")
      case ScheduleError.EndNotAfterStart =>
        BadRequest("endsAt must be after startsAt")
    }
}

object TaskService {
  enum ScheduleError:
    case InvalidTaskSchedule, InvalidEventSchedule, EndNotAfterStart

  val layer
      : URLayer[TaskDao & CollectionDao & Transactor[zio.Task], TaskService] =
    ZLayer.derive[TaskService]
}
