package db

import org.typelevel.doobie.Transactor
import zio.{Config, Task, ZIO, ZLayer}
import zio.interop.catz.*

object Database {
  val layer = ZLayer.fromZIO {
    for {
      database <- ZIO.config(Config.string("POSTGRES_DB"))
      user     <- ZIO.config(Config.string("POSTGRES_USER"))
      password <- ZIO.config(Config.string("POSTGRES_PASSWORD"))
      host     <- ZIO.config(Config.string("POSTGRES_HOST"))
      port     <- ZIO.config(Config.int("POSTGRES_PORT"))
    } yield Transactor.fromDriverManager[Task](
      driver = "org.postgresql.Driver",
      url = s"jdbc:postgresql://$host:$port/$database",
      user = user,
      password = password,
      logHandler = None
    )
  }
}