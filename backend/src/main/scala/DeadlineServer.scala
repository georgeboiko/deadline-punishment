import api.{AuthRoutes, CollectionRoutes, TaskRoutes}
import dao.{CollectionDao, RefreshSessionDao, TaskDao, UserDao}
import db.Database
import service.{AuthService, CollectionService, TaskService}
import zio.*
import zio.http.*

object DeadlineServer extends ZIOAppDefault {
  private val routes = Routes(
    Method.GET / "test" -> handler(Response.text("privet"))
  )

  def run: ZIO[Any, Throwable, Nothing] =
    (for {
      authService <- ZIO.service[AuthService]
      taskService <- ZIO.service[TaskService]
      collectionService <- ZIO.service[CollectionService]
    } yield routes ++ new AuthRoutes(authService).routes ++
      new TaskRoutes(taskService, authService).routes ++
      new CollectionRoutes(collectionService, authService).routes)
      .flatMap(connectedRoutes => Server.serve(connectedRoutes))
      .provide(
        Server.default,
        Database.layer,
        AuthService.layer,
        TaskService.layer,
        CollectionService.layer,
        ZLayer.succeed(new UserDao),
        ZLayer.succeed(new RefreshSessionDao),
        ZLayer.succeed(new TaskDao),
        ZLayer.succeed(new CollectionDao)
      )
}
