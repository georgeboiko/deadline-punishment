package db

import zio.{ConfigProvider, UIO, ZIO}
import zio.test.{ZIOSpecDefault, assertTrue}

object DatabaseSpec extends ZIOSpecDefault {
  private val base = Map(
    "POSTGRES_DB" -> "test",
    "POSTGRES_USER" -> "test",
    "POSTGRES_PASSWORD" -> "test",
    "POSTGRES_HOST" -> "db.invalid",
    "POSTGRES_PORT" -> "5432"
  )

  private def valid(overrides: (String, String)*): UIO[Boolean] =
    ZIO
      .scoped(Database.layer.build)
      .withConfigProvider(ConfigProvider.fromMap(base ++ overrides))
      .isSuccess

  private def rejects(name: String, value: String) =
    test(s"rejects $name=$value") {
      valid(name -> value).map(ok => assertTrue(!ok))
    }

  def spec = suite("Database timeouts")(
    test("accepts defaults") {
      valid().map(ok => assertTrue(ok))
    },
    test("compares socket seconds with statement and lock milliseconds") {
      valid(
        "POSTGRES_CONNECT_TIMEOUT_SECONDS" -> "1",
        "POSTGRES_SOCKET_TIMEOUT_SECONDS" -> "1",
        "POSTGRES_STATEMENT_TIMEOUT_MS" -> "999",
        "POSTGRES_LOCK_TIMEOUT_MS" -> "998"
      ).map(ok => assertTrue(ok))
    },
    rejects("POSTGRES_LOCK_TIMEOUT_MS", "5000"),
    rejects("POSTGRES_STATEMENT_TIMEOUT_MS", "1999"),
    rejects("POSTGRES_SOCKET_TIMEOUT_SECONDS", "5"),
    rejects("POSTGRES_STATEMENT_TIMEOUT_MS", "10001"),
    rejects("POSTGRES_CONNECT_TIMEOUT_SECONDS", "0"),
    rejects("POSTGRES_LOCK_TIMEOUT_MS", "-1"),
    rejects("POSTGRES_STATEMENT_TIMEOUT_MS", "5s"),
    rejects("POSTGRES_SOCKET_TIMEOUT_SECONDS", "2147484"),
    rejects("POSTGRES_CONNECT_TIMEOUT_SECONDS", "2147484"),
    rejects("POSTGRES_LOCK_TIMEOUT_MS", "4294967297")
  )
}
