package dao

import cats.syntax.all.*
import dao.TaskDao.*
import model.{Filter, Task, TaskSchedule}
import org.typelevel.doobie.{ConnectionIO, Fragment, Update}
import org.typelevel.doobie.free.connection as FC
import org.typelevel.doobie.implicits.*
import org.typelevel.doobie.postgres.implicits.{
  JavaInstantMeta,
  JavaLocalDateMeta
}
import org.typelevel.doobie.util.fragments.whereAndOpt

import java.time.{Instant, LocalDate}

class TaskDao {
  def list(userId: Long, filter: Filter): ConnectionIO[List[Task]] =
    (select ++ where(userId, filter) ++ order(filter))
      .query[TaskRow]
      .map(_.toTask)
      .to[List]

  def find(userId: Long, taskId: Long): ConnectionIO[Option[Task]] =
    (select ++ fr"WHERE user_id = $userId AND id = $taskId")
      .query[TaskRow]
      .map(_.toTask)
      .option

  def create(userId: Long, task: Task): ConnectionIO[Task] = {
    val (date, start, end) = scheduleColumns(task.schedule)
    for {
      position <- appendPosition(userId, task.listId)
      inserted <- (fr"""
        INSERT INTO tasks (user_id, title, scheduled_on, starts_at, ends_at, list_id, folder_id, list_position)
        VALUES ($userId, ${task.title}, $date, $start, $end, ${task.listId}, ${task.folderId}, $position)
      """ ++ returning).query[TaskRow].map(_.toTask).unique
    } yield inserted
  }

  def update(userId: Long, task: Task): ConnectionIO[Option[Task]] = {
    val (date, start, end) = scheduleColumns(task.schedule)
    for {
      current <- find(userId, task.id)
      updated <- current.traverse { existing =>
        val position =
          if (existing.listId == task.listId) FC.pure(existing.listPosition)
          else appendPosition(userId, task.listId)

        for {
          nextPosition <- position
          row <- (fr"""
            UPDATE tasks
            SET title = ${task.title}, scheduled_on = $date, starts_at = $start, ends_at = $end,
                completed_at = ${task.completedAt}, list_id = ${task.listId}, folder_id = ${task.folderId},
                list_position = $nextPosition
            WHERE user_id = $userId AND id = ${task.id}
          """ ++ returning).query[TaskRow].map(_.toTask).unique
        } yield row
      }
    } yield updated
  }

  def delete(userId: Long, taskId: Long): ConnectionIO[Boolean] =
    sql"DELETE FROM tasks WHERE user_id = $userId AND id = $taskId".update.run
      .map(_ == 1)

  def moveInList(
      userId: Long,
      listId: Long,
      taskId: Long,
      beforeTaskId: Option[Long]
  ): ConnectionIO[Boolean] =
    for {
      taskIds <- sql"""
        SELECT id FROM tasks
        WHERE user_id = $userId AND list_id = $listId
        ORDER BY list_position, id
      """.query[Long].to[List]
      moved <-
        if (
          !taskIds.contains(taskId) || beforeTaskId
            .exists(id => !taskIds.contains(id))
        ) FC.pure(false)
        else if (beforeTaskId.contains(taskId)) FC.pure(true)
        else {
          val remaining = taskIds.filterNot(_ == taskId)
          val (before, after) = beforeTaskId match {
            case Some(target) => remaining.span(_ != target)
            case None         => (remaining, Nil)
          }
          val reordered = before ++ (taskId :: after)
          val positions = reordered.zipWithIndex.map { case (id, index) =>
            (index + 1, userId, listId, id)
          }
          updatePosition.updateMany(positions).as(true)
        }
    } yield moved
}

object TaskDao {
  private case class TaskRow(
      id: Long,
      userId: Long,
      title: String,
      date: Option[LocalDate],
      startsAt: Option[Instant],
      endsAt: Option[Instant],
      completedAt: Option[Instant],
      listId: Option[Long],
      folderId: Option[Long],
      listPosition: Option[Int],
      createdAt: Instant
  ) {
    def toTask: Task = {
      val schedule = (date, startsAt, endsAt) match {
        case (Some(day), None, None)        => TaskSchedule.AllDay(day)
        case (None, Some(start), Some(end)) => TaskSchedule.Event(start, end)
        case _                              =>
          throw new IllegalStateException(s"Invalid schedule for task $id")
      }
      Task(
        id,
        userId,
        title,
        schedule,
        completedAt,
        listId,
        folderId,
        listPosition,
        createdAt
      )
    }
  }

  private def scheduleColumns(
      schedule: TaskSchedule
  ): (Option[LocalDate], Option[Instant], Option[Instant]) = schedule match {
    case TaskSchedule.AllDay(date)      => (Some(date), None, None)
    case TaskSchedule.Event(start, end) => (None, Some(start), Some(end))
  }

  private val taskColumns =
    fr"""id, user_id, title, scheduled_on, starts_at, ends_at,
        completed_at, list_id, folder_id, list_position, created_at"""

  private val select = fr"SELECT" ++ taskColumns ++ fr"FROM tasks"
  private val returning = fr"RETURNING" ++ taskColumns

  private val updatePosition = Update[(Int, Long, Long, Long)](
    "UPDATE tasks SET list_position = ? WHERE user_id = ? AND list_id = ? AND id = ?"
  )

  private def appendPosition(
      userId: Long,
      listId: Option[Long]
  ): ConnectionIO[Option[Int]] =
    listId.traverse { id =>
      sql"""
        SELECT COALESCE(MAX(list_position), 0) + 1
        FROM tasks
        WHERE user_id = $userId AND list_id = $id
      """.query[Int].unique
    }

  private def order(filter: Filter): Fragment =
    if (filter.listId.isDefined) fr"ORDER BY list_position, id"
    else fr"ORDER BY id"

  private def where(userId: Long, filter: Filter): Fragment =
    whereAndOpt(
      Some(fr"user_id = $userId"),
      filter.completed.map(value => fr"(completed_at IS NOT NULL) = $value"),
      filter.listId.map(id => fr"list_id = $id"),
      filter.folderId.map(id => fr"folder_id = $id"),
      filter.isEvent.map(value => fr"(starts_at IS NOT NULL) = $value"),
      baseCheck(filter)
    )

  private def baseCheck(filter: Filter): Option[Fragment] = {
    val fromDate = filter.fromDate
    val toDate = filter.toDate
    val fromInstant = fromDate.map(_.atStartOfDay(filter.timeZone).toInstant)
    val toInstant = toDate.map(_.atStartOfDay(filter.timeZone).toInstant)
    Option.when(fromDate.isDefined || toDate.isDefined) {
      fr"""(
        (
          scheduled_on IS NOT NULL AND daterange($fromDate, $toDate, '[)') @> scheduled_on
        )
        OR
        (
          starts_at IS NOT NULL AND tstzrange(starts_at, ends_at, '[)') &&
          tstzrange($fromInstant, $toInstant, '[)')
        )
      )"""
    }
  }
}
