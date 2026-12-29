package api

import service.ServiceError
import zio.ZIO
import zio.http.Status
import zio.test.{ZIOSpecDefault, assertTrue}

object ApiSupportSpec extends ZIOSpecDefault {
  def spec = suite("ApiSupport.handle")(
    test("returns 503 with a retry delay when password hashing is busy") {
      for {
        response <- ApiSupport.handle(
          ZIO.fail(ServiceError.PasswordHashingBusy)
        )
        body <- response.body.asString
      } yield assertTrue(
        response.status == Status.ServiceUnavailable,
        response.headers.get("Retry-After").contains("1"),
        response.headers.get("Cache-Control").contains("no-store"),
        body == """{"message":"Authentication temporarily unavailable"}"""
      )
    }
  )
}
