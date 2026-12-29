package api

import service.{AuthService, ServiceError}
import zio.{Clock, Duration, UIO, ZIO}
import zio.http.{
  Cookie,
  Method,
  Path,
  Request,
  Response,
  Routes,
  Status,
  handler
}
import zio.json.*

import java.time.Instant

final class AuthRoutes(authService: AuthService) {
  import ApiSupport.{bearerToken, handle, readJson}
  import AuthRoutes.*

  val routes = Routes(
    Method.POST / "api" / "v1" / "auth" / "register" -> handler(register(_)),
    Method.POST / "api" / "v1" / "auth" / "login" -> handler(login(_)),
    Method.POST / "api" / "v1" / "auth" / "refresh" -> handler(refresh(_)),
    Method.POST / "api" / "v1" / "auth" / "logout" -> handler(logout(_))
  )

  private def register(request: Request): UIO[Response] =
    handle {
      for {
        input <- readJson[RegisterRequest](request)
        session <- authService.register(
          input.displayName,
          input.email,
          input.password
        )
        response <- sessionResponse(session, Status.Created)
      } yield response
    }

  private def login(request: Request): UIO[Response] =
    handle {
      for {
        input <- readJson[LoginRequest](request)
        session <- authService.login(input.email, input.password)
        response <- sessionResponse(session, Status.Ok)
      } yield response
    }

  private def refresh(request: Request): UIO[Response] =
    handle {
      for {
        raw <- ZIO.fromOption(refreshToken(request)).orElseFail(unauthorized)
        tokens <- authService.refresh(raw)
        cookie <- sessionCookie(tokens.refreshToken, tokens.refreshExpiresAt)
      } yield Response
        .json(AccessTokenResponse(tokens.accessToken).toJson)
        .addCookie(cookie)
    }

  private def logout(request: Request): UIO[Response] =
    handle {
      val revoke = refreshToken(request) match {
        case Some(raw) => authService.logoutRefresh(raw)
        case None      =>
          bearerToken(request).flatMap(authService.logout)
      }
      revoke.as(
        Response
          .status(Status.NoContent)
          .addCookie(refreshCookie("", Duration.Zero))
      )
    }
}

object AuthRoutes {
  @jsonNoExtraFields
  private final case class RegisterRequest(
      displayName: String,
      email: String,
      password: String
  ) derives JsonDecoder

  @jsonNoExtraFields
  private final case class LoginRequest(email: String, password: String)
      derives JsonDecoder

  private given JsonEncoder[AuthService.PublicUser] =
    DeriveJsonEncoder.gen[AuthService.PublicUser]

  private final case class SessionResponse(
      user: AuthService.PublicUser,
      accessToken: String
  ) derives JsonEncoder

  private final case class AccessTokenResponse(accessToken: String)
      derives JsonEncoder

  private val refreshCookieName = "refresh_token"
  private val unauthorized = ServiceError.Unauthorized("Invalid credentials")

  private def refreshToken(request: Request): Option[String] =
    request.cookie(refreshCookieName).map(_.content)

  private def refreshCookie(token: String, maxAge: Duration): Cookie.Response =
    Cookie.Response(
      name = refreshCookieName,
      content = token,
      path = Some(Path("/api/v1/auth")),
      isSecure = true,
      isHttpOnly = true,
      maxAge = Some(maxAge),
      sameSite = Some(Cookie.SameSite.Strict)
    )

  private def sessionCookie(
      token: String,
      expiresAt: Instant
  ): UIO[Cookie.Response] =
    Clock.instant.map { now =>
      val seconds =
        math.max(0L, java.time.Duration.between(now, expiresAt).getSeconds)
      refreshCookie(token, Duration.fromSeconds(seconds))
    }

  private def sessionResponse(
      session: AuthService.AuthSession,
      status: Status
  ): UIO[Response] =
    sessionCookie(session.refreshToken, session.refreshExpiresAt).map {
      cookie =>
        Response
          .json(SessionResponse(session.user, session.accessToken).toJson)
          .status(status)
          .addCookie(cookie)
    }
}
