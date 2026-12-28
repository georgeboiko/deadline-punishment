import api.TaskRoutes
import zio.*
import zio.http.*

object DeadlineServer extends ZIOAppDefault {
  private val routes = Routes(
    Method.GET / "test" -> handler(Response.text("privet"))
  )

  def run: ZIO[Any, Throwable, Nothing] =
    Server.serve(routes).provide(Server.default)
}
