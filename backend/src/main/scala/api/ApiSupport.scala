package api

import service.{AuthService, ServiceError}
import zio.{IO, Task, UIO, ZIO}
import zio.http.{Header, Request, Response, Status}
import zio.json.*
import zio.json.internal.WithRetractReader

import java.io.StringReader
import scala.util.control.NonFatal

private[api] object ApiSupport {
  private final case class ErrorResponse(message: String) derives JsonEncoder

  def authenticated(authService: AuthService, request: Request)(
      run: Long => Task[Response]
  ): UIO[Response] =
    handle(bearerToken(request).flatMap(authService.authenticate).flatMap(run))

  def bearerToken(request: Request): IO[ServiceError, String] =
    ZIO
      .fromOption(request.header(Header.Authorization).collect {
        case Header.Authorization.Bearer(token) => token.value.mkString
      })
      .orElseFail(ServiceError.Unauthorized("Invalid credentials"))

  def positiveId(value: String, name: String): IO[ServiceError, Long] =
    ZIO
      .fromOption(value.toLongOption.filter(_ > 0))
      .orElseFail(ServiceError.BadRequest(s"$name must be a positive integer"))

  def readJson[A: JsonDecoder](request: Request): Task[A] =
    if (
      !request
        .header(Header.ContentType)
        .exists(_.mediaType.fullType == "application/json")
    )
      ZIO.fail(ServiceError.BadRequest("Content-Type must be application/json"))
    else {
      val invalid = ServiceError.BadRequest("Invalid JSON body")
      request.body.asString.orElseFail(invalid).flatMap { body =>
        ZIO.fromEither(decodeJson[A](body)).orElseFail(invalid)
      }
    }

  private def decodeJson[A](
      body: String
  )(using decoder: JsonDecoder[A]): Either[Unit, A] = {
    val reader = new WithRetractReader(new StringReader(body))
    try {
      val value = decoder.unsafeDecode(Nil, reader)
      val remaining = Iterator.continually(reader.read()).takeWhile(_ != -1)
      if (
        remaining.forall(c => c == ' ' || c == '\t' || c == '\r' || c == '\n')
      )
        Right(value)
      else Left(())
    } catch {
      case NonFatal(_)           => Left(())
      case _: StackOverflowError => Left(())
    }
  }

  def handle(effect: Task[Response]): UIO[Response] =
    effect
      .catchAll(errorResponse)
      .map(_.addHeader(Header.Custom("Cache-Control", "no-store")))

  private def errorResponse(error: Throwable): UIO[Response] = ZIO.succeed {
    def json(status: Status, message: String): Response =
      Response.json(ErrorResponse(message).toJson).status(status)

    error match {
      case ServiceError.BadRequest(message) => json(Status.BadRequest, message)
      case ServiceError.Conflict(message)   => json(Status.Conflict, message)
      case ServiceError.NotFound(message)   => json(Status.NotFound, message)
      case ServiceError.Unauthorized(message) =>
        json(Status.Unauthorized, message)
          .addHeader(Header.Custom("WWW-Authenticate", "Bearer"))
      case ServiceError.PasswordHashingBusy =>
        json(Status.ServiceUnavailable, error.getMessage)
          .addHeader(Header.Custom("Retry-After", "1"))
      case _ => json(Status.InternalServerError, "Internal server error")
    }
  }
}
