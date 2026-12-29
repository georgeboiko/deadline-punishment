package db

import config.Settings.positiveInt
import org.postgresql.PGProperty
import org.typelevel.doobie.Transactor
import zio.{Config, Task, ZIO, ZLayer}
import zio.interop.catz.*

import java.util.Properties

object Database {
  private val MaxNetworkSeconds = Int.MaxValue / 1000

  val layer = ZLayer.fromZIO {
    for {
      database <- ZIO.config(Config.string("POSTGRES_DB"))
      user <- ZIO.config(Config.string("POSTGRES_USER"))
      password <- ZIO.config(Config.string("POSTGRES_PASSWORD"))
      host <- ZIO.config(Config.string("POSTGRES_HOST"))
      port <- ZIO.config(Config.int("POSTGRES_PORT"))
      connect <- positiveInt(
        "POSTGRES_CONNECT_TIMEOUT_SECONDS",
        3,
        MaxNetworkSeconds
      )
      socket <- positiveInt(
        "POSTGRES_SOCKET_TIMEOUT_SECONDS",
        10,
        MaxNetworkSeconds
      )
      statement <- positiveInt("POSTGRES_STATEMENT_TIMEOUT_MS", 5000)
      lock <- positiveInt("POSTGRES_LOCK_TIMEOUT_MS", 2000)
      _ <- ZIO
        .fail(
          new IllegalArgumentException(
            "Expected POSTGRES_LOCK_TIMEOUT_MS < POSTGRES_STATEMENT_TIMEOUT_MS " +
              "< POSTGRES_SOCKET_TIMEOUT_SECONDS * 1000"
          )
        )
        .unless(lock < statement && statement < socket * 1000L)
    } yield {
      val info = new Properties()
      PGProperty.PG_HOST.set(info, host)
      PGProperty.PG_PORT.set(info, port)
      PGProperty.PG_DBNAME.set(info, database)
      PGProperty.USER.set(info, user)
      PGProperty.PASSWORD.set(info, password)
      PGProperty.CONNECT_TIMEOUT.set(info, connect)
      PGProperty.SOCKET_TIMEOUT.set(info, socket)
      PGProperty.OPTIONS.set(
        info,
        s"-c statement_timeout=${statement}ms -c lock_timeout=${lock}ms"
      )
      Transactor.fromDriverManager[Task](
        driver = "org.postgresql.Driver",
        url = "jdbc:postgresql:///",
        info = info,
        logHandler = None
      )
    }
  }
}
