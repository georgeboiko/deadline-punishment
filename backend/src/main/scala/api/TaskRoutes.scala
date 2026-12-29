package api

import model.{Filter, Task as TaskModel, TaskSchedule}
import service.{AuthService, CreateTask, ServiceError, TaskService, UpdateTask}
import zio.{Chunk, IO, UIO, ZIO}
import zio.http.{Method, Request, Response, Routes, Status, handler}
import zio.http.codec.PathCodec.string
import zio.json.*
import zio.json.ast.Json

import java.time.{Instant, LocalDate, ZoneId, ZoneOffset}
import scala.util.Try

class TaskRoutes(taskService: TaskService, authService: AuthService) {
  import ApiSupport.*
  import TaskRoutes.*

  private val taskId = string("taskId")
  private val listId = string("listId")

  val routes = Routes(
    Method.GET / "api" / "v1" / "tasks" -> handler(listTasks(_)),
    Method.POST / "api" / "v1" / "tasks" -> handler(createTask(_)),
    Method.GET / "api" / "v1" / "tasks" / taskId -> handler(getTask(_, _)),
    Method.PATCH / "api" / "v1" / "tasks" / taskId -> handler(updateTask(_, _)),
    Method.DELETE / "api" / "v1" / "tasks" / taskId -> handler(
      deleteTask(_, _)
    ),
    Method.PATCH / "api" / "v1" / "lists" / listId / "items" / taskId / "position" ->
      handler(moveTask(_, _, _))
  )

  private def listTasks(request: Request): UIO[Response] =
    authenticated(authService, request) { userId =>
      for {
        filter <- readFilter(request)
        tasks <- taskService.list(userId, filter)
      } yield Response.json(
        Json.Arr(Chunk.fromIterable(tasks.map(taskJson))).toJson
      )
    }

  private def createTask(request: Request): UIO[Response] =
    authenticated(authService, request) { userId =>
      for {
        body <- readObject(request, createFields)
        input <- ZIO.fromEither(decodeCreate(body))
        created <- taskService.create(userId, input)
      } yield taskResponse(created).status(Status.Created)
    }

  private def getTask(rawTaskId: String, request: Request): UIO[Response] =
    authenticated(authService, request) { userId =>
      positiveId(rawTaskId, "taskId")
        .flatMap(taskService.get(userId, _))
        .map(taskResponse)
    }

  private def updateTask(rawTaskId: String, request: Request): UIO[Response] =
    authenticated(authService, request) { userId =>
      for {
        id <- positiveId(rawTaskId, "taskId")
        body <- readObject(request, updateFields)
        patch <- ZIO.fromEither(decodeUpdate(body))
        updated <- taskService.update(userId, id, patch)
      } yield taskResponse(updated)
    }

  private def deleteTask(rawTaskId: String, request: Request): UIO[Response] =
    authenticated(authService, request) { userId =>
      positiveId(rawTaskId, "taskId")
        .flatMap(taskService.delete(userId, _))
        .as(Response.status(Status.NoContent))
    }

  private def moveTask(
      rawListId: String,
      rawTaskId: String,
      request: Request
  ): UIO[Response] =
    authenticated(authService, request) { userId =>
      for {
        list <- positiveId(rawListId, "listId")
        task <- positiveId(rawTaskId, "taskId")
        body <- readObject(request, Set("beforeTaskId"))
        before <- ZIO.fromEither(
          nullableId(body, "beforeTaskId")
            .flatMap(
              _.toRight(ServiceError.BadRequest("beforeTaskId is required"))
            )
        )
        _ <- taskService.moveInList(userId, list, task, before)
      } yield Response.status(Status.NoContent)
    }
}

object TaskRoutes {
  import ApiSupport.*

  private val createFields =
    Set("title", "date", "startsAt", "endsAt", "isEvent", "listId", "folderId")
  private val updateFields = createFields + "completed"

  private def readFilter(request: Request): IO[ServiceError, Filter] = {
    def query[A](
        name: String
    )(decode: String => IO[ServiceError, A]): IO[ServiceError, Option[A]] = {
      val values = request.queryParameters.getAll(name)
      if (values.length > 1)
        ZIO.fail(ServiceError.BadRequest(s"$name can only appear once"))
      else ZIO.foreach(values.headOption)(decode)
    }

    def date(name: String)(value: String): IO[ServiceError, LocalDate] =
      ZIO
        .fromTry(Try(LocalDate.parse(value)))
        .orElseFail(ServiceError.BadRequest(s"$name must be a date"))

    def flag(name: String)(value: String): IO[ServiceError, Boolean] =
      value match {
        case "true"  => ZIO.succeed(true)
        case "false" => ZIO.succeed(false)
        case _       =>
          ZIO.fail(ServiceError.BadRequest(s"$name must be true or false"))
      }

    for {
      fromDate <- query("fromDate")(date("fromDate"))
      toDate <- query("toDate")(date("toDate"))
      completed <- query("completed")(flag("completed"))
      isEvent <- query("isEvent")(flag("isEvent"))
      listId <- query("listId")(positiveId(_, "listId"))
      folderId <- query("folderId")(positiveId(_, "folderId"))
      timeZone <- query("timeZone")(value =>
        ZIO
          .fromTry(Try(ZoneId.of(value)))
          .orElseFail(ServiceError.BadRequest("Invalid timeZone"))
      )
    } yield Filter(
      fromDate,
      toDate,
      completed,
      listId,
      isEvent,
      folderId,
      timeZone.getOrElse(ZoneOffset.UTC)
    )
  }

  private def readObject(
      request: Request,
      allowed: Set[String]
  ): zio.Task[Json.Obj] =
    readJson[Json.Obj](request).flatMap { body =>
      val keys = body.keys.toSet
      if (keys.size != body.fields.size)
        ZIO.fail(ServiceError.BadRequest("JSON field names must be unique"))
      else if (!keys.subsetOf(allowed))
        ZIO.fail(ServiceError.BadRequest("Unknown JSON field"))
      else ZIO.succeed(body)
    }

  private def optional[A: JsonDecoder](
      body: Json.Obj,
      name: String
  ): Either[ServiceError, Option[A]] =
    body.get(name) match {
      case None        => Right(None)
      case Some(value) =>
        value
          .as[A]
          .left
          .map(_ => ServiceError.BadRequest(s"Invalid $name"))
          .map(Some(_))
    }

  private def nullableId(
      body: Json.Obj,
      name: String
  ): Either[ServiceError, Option[Option[Long]]] =
    body.get(name) match {
      case None                   => Right(None)
      case Some(Json.Null)        => Right(Some(None))
      case Some(number: Json.Num) =>
        number.as[Long].toOption.filter(_ > 0) match {
          case Some(id) => Right(Some(Some(id)))
          case None     =>
            Left(
              ServiceError.BadRequest(
                s"$name must be a positive integer or null"
              )
            )
        }
      case Some(_) =>
        Left(
          ServiceError.BadRequest(s"$name must be a positive integer or null")
        )
    }

  private def decodeCreate(body: Json.Obj): Either[ServiceError, CreateTask] =
    for {
      title <- optional[String](body, "title").flatMap(
        _.toRight(ServiceError.BadRequest("title is required"))
      )
      date <- optional[LocalDate](body, "date")
      startsAt <- optional[Instant](body, "startsAt")
      endsAt <- optional[Instant](body, "endsAt")
      isEvent <- optional[Boolean](body, "isEvent")
      listId <- nullableId(body, "listId")
      folderId <- nullableId(body, "folderId")
    } yield CreateTask(
      title,
      date,
      startsAt,
      endsAt,
      isEvent.getOrElse(false),
      listId.flatten,
      folderId.flatten
    )

  private def decodeUpdate(body: Json.Obj): Either[ServiceError, UpdateTask] =
    for {
      title <- optional[String](body, "title")
      date <- optional[LocalDate](body, "date")
      startsAt <- optional[Instant](body, "startsAt")
      endsAt <- optional[Instant](body, "endsAt")
      isEvent <- optional[Boolean](body, "isEvent")
      completed <- optional[Boolean](body, "completed")
      listId <- nullableId(body, "listId")
      folderId <- nullableId(body, "folderId")
    } yield UpdateTask(
      title,
      date,
      startsAt,
      endsAt,
      isEvent,
      completed,
      listId,
      folderId
    )

  private def taskResponse(task: TaskModel): Response =
    Response.json(taskJson(task).toJson)

  private def taskJson(task: TaskModel): Json.Obj = {
    val schedule = task.schedule match {
      case TaskSchedule.AllDay(date) => Chunk("date" -> Json.Str(date.toString))
      case TaskSchedule.Event(startsAt, endsAt) =>
        Chunk(
          "startsAt" -> Json.Str(startsAt.toString),
          "endsAt" -> Json.Str(endsAt.toString)
        )
    }
    Json.Obj(
      Chunk(
        "id" -> Json.Num(task.id),
        "title" -> Json.Str(task.title),
        "isEvent" -> Json.Bool(task.isEvent),
        "completed" -> Json.Bool(task.completedAt.isDefined),
        "listId" -> task.listId.fold[Json](Json.Null)(Json.Num(_)),
        "folderId" -> task.folderId.fold[Json](Json.Null)(Json.Num(_))
      ) ++ schedule
    )
  }
}
