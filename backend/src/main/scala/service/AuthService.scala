package service

import com.nimbusds.jose.{JOSEObjectType, JWSAlgorithm, JWSHeader}
import com.nimbusds.jose.crypto.{MACSigner, MACVerifier}
import com.nimbusds.jwt.{JWTClaimsSet, SignedJWT}
import com.password4j.{Argon2Function, Password}
import com.password4j.types.Argon2
import config.Settings.positiveInt
import dao.{RefreshSessionDao, UserDao}
import model.User
import org.typelevel.doobie.ConnectionIO
import org.typelevel.doobie.free.connection as FC
import org.typelevel.doobie.implicits.*
import org.typelevel.doobie.util.transactor.Transactor
import zio.{Clock, Config, Semaphore, Task, ZIO, ZLayer}
import zio.interop.catz.*

import java.nio.charset.StandardCharsets
import java.security.{MessageDigest, SecureRandom}
import java.time.Instant
import java.util.{Base64, Date, Locale, UUID}
import scala.util.Try

final class AuthService private (
    users: UserDao,
    sessions: RefreshSessionDao,
    xa: Transactor[Task],
    secret: Array[Byte],
    tokenTtlSeconds: Int,
    refreshTtlSeconds: Int,
    dummyPasswordHash: String,
    hashSlots: Semaphore
) {
  import AuthService.*
  import ServiceError.*

  private val signer = new MACSigner(secret)
  private val verifier = new MACVerifier(secret)
  private val random = new SecureRandom()

  def register(
      displayName: String,
      email: String,
      password: String
  ): Task[AuthSession] = {
    val name = displayName.strip()
    for {
      _ <- ZIO
        .fail(BadRequest("Display name must not be blank"))
        .when(name.isBlank)
      normalizedEmail <- normalizeEmail(email)
      _ <- ZIO
        .fail(BadRequest("Password must contain at least 15 characters"))
        .when(password.codePointCount(0, password.length) < 15)
      hash <- hashPassword(hashSlots, password)
      now <- Clock.instant
      session <- users
        .create(name, normalizedEmail, hash)
        .flatMap {
          case Some(user) => issueSession(user, now)
          case None => FC.raiseError(Conflict("Email is already registered"))
        }
        .transact(xa)
    } yield session
  }

  def login(email: String, password: String): Task[AuthSession] =
    for {
      normalizedEmail <- normalizeEmail(email)
      _ <- ZIO
        .fail(BadRequest("Password must not be empty"))
        .when(password.isEmpty)
      user <- users.findByEmail(normalizedEmail).transact(xa)
      matches <- withHashPermit(hashSlots) {
        val hash = user.fold(dummyPasswordHash)(_.passwordHash)
        Password
          .check(password, hash)
          .`with`(Argon2Function.getInstanceFromHash(hash))
      }
      authenticated <- ZIO
        .fromOption(user.filter(_ => matches))
        .orElseFail(Unauthorized("Invalid email or password"))
      now <- Clock.instant
      session <- issueSession(authenticated, now).transact(xa)
    } yield session

  def authenticate(accessToken: String): Task[Long] =
    Clock.instant.flatMap(now => readToken(accessToken, now)).map(_.userId)

  def refresh(refreshToken: String): Task[SessionTokens] =
    for {
      digest <- readRefreshToken(refreshToken)
      now <- Clock.instant
      tokens <- rotate(digest, now).transact(xa).someOrFail(invalidRefreshToken)
    } yield tokens

  def logout(accessToken: String): Task[Unit] =
    for {
      now <- Clock.instant
      token <- readToken(accessToken, now)
      _ <- sessions
        .isActive(token.sessionId, token.userId, now)
        .flatMap {
          case true  => sessions.revoke(token.sessionId, now)
          case false => FC.raiseError(invalidToken)
        }
        .transact(xa)
    } yield ()

  def logoutRefresh(refreshToken: String): Task[Unit] =
    for {
      digest <- readRefreshToken(refreshToken)
      now <- Clock.instant
      found <- sessions
        .lockByTokenHash(digest)
        .flatMap {
          case Some(session) => sessions.revoke(session.id, now).map(_ => true)
          case None          => FC.pure(false)
        }
        .transact(xa)
      _ <- ZIO.fail(invalidRefreshToken).unless(found)
    } yield ()

  private def rotate(
      digest: Array[Byte],
      now: Instant
  ): ConnectionIO[Option[SessionTokens]] =
    sessions.lockByTokenHash(digest).flatMap {
      case Some(session)
          if session.revokedAt.isEmpty && session.expiresAt.isAfter(now) =>
        sessions.isTokenUsed(digest).flatMap {
          case true  => sessions.revoke(session.id, now).map(_ => None)
          case false =>
            sessions.markTokenUsed(digest, now).flatMap { _ =>
              issueTokens(session.userId, session.id, session.expiresAt, now)
                .map(Some(_))
            }
        }
      case _ => FC.pure(None)
    }

  private def issueSession(
      user: User,
      now: Instant
  ): ConnectionIO[AuthSession] = {
    val expiresAt = now.plusSeconds(refreshTtlSeconds.toLong)
    for {
      sessionId <- FC.delay(UUID.randomUUID())
      _ <- sessions.create(sessionId, user.id, expiresAt)
      tokens <- issueTokens(user.id, sessionId, expiresAt, now)
    } yield AuthSession(
      PublicUser(user.id, user.displayName, user.email),
      tokens.accessToken,
      tokens.refreshToken,
      tokens.refreshExpiresAt
    )
  }

  private def issueTokens(
      userId: Long,
      sessionId: UUID,
      expiresAt: Instant,
      now: Instant
  ): ConnectionIO[SessionTokens] =
    for {
      refreshToken <- FC.delay {
        val bytes = new Array[Byte](32)
        random.nextBytes(bytes)
        Base64.getUrlEncoder.withoutPadding().encodeToString(bytes)
      }
      digest <- FC.delay(hashRefreshToken(refreshToken))
      _ <- sessions.insertToken(sessionId, digest)
      accessToken <- FC.delay(
        signAccessToken(userId, sessionId, expiresAt, now)
      )
    } yield SessionTokens(accessToken, refreshToken, expiresAt)

  private def signAccessToken(
      userId: Long,
      sessionId: UUID,
      sessionExpiresAt: Instant,
      now: Instant
  ): String = {
    val accessExpiresAt = now.plusSeconds(tokenTtlSeconds.toLong)
    val expiresAt =
      if (accessExpiresAt.isBefore(sessionExpiresAt)) accessExpiresAt
      else sessionExpiresAt
    val claims = new JWTClaimsSet.Builder()
      .issuer(Issuer)
      .subject(userId.toString)
      .jwtID(UUID.randomUUID().toString)
      .claim("sid", sessionId.toString)
      .issueTime(Date.from(now))
      .expirationTime(Date.from(expiresAt))
      .build()
    val header = new JWSHeader.Builder(JWSAlgorithm.HS256)
      .`type`(JOSEObjectType.JWT)
      .build()
    val jwt = new SignedJWT(header, claims)
    jwt.sign(signer)
    jwt.serialize()
  }

  private def readToken(accessToken: String, now: Instant): Task[AccessToken] =
    ZIO
      .attempt {
        val jwt = SignedJWT.parse(accessToken)
        if (
          jwt.getHeader.getAlgorithm != JWSAlgorithm.HS256 || !jwt.verify(
            verifier
          )
        ) None
        else {
          val claims = jwt.getJWTClaimsSet
          for {
            userId <- Option(claims.getSubject)
              .flatMap(_.toLongOption)
              .filter(_ > 0)
            sessionId <- Option(claims.getStringClaim("sid")).flatMap(value =>
              Try(UUID.fromString(value)).toOption
            )
            if Option(claims.getJWTID).exists(value =>
              Try(UUID.fromString(value)).isSuccess
            )
            if Option(claims.getExpirationTime).exists(_.toInstant.isAfter(now))
            if Option(claims.getIssueTime).exists { issued =>
              val issuedAt = issued.toInstant
              !issuedAt.isAfter(now) &&
              now.isBefore(
                issuedAt.plusSeconds(MaxAccessTokenTtlSeconds.toLong)
              )
            }
            if claims.getIssuer == Issuer
            if !Option(claims.getNotBeforeTime).exists(_.toInstant.isAfter(now))
          } yield AccessToken(userId, sessionId)
        }
      }
      .orElseFail(invalidToken)
      .someOrFail(invalidToken)

  private def readRefreshToken(value: String): Task[Array[Byte]] =
    if (value.length != 43 || !value.matches("[A-Za-z0-9_-]{43}"))
      ZIO.fail(invalidRefreshToken)
    else ZIO.attempt(hashRefreshToken(value))

  private def hashRefreshToken(value: String): Array[Byte] =
    MessageDigest
      .getInstance("SHA-256")
      .digest(value.getBytes(StandardCharsets.US_ASCII))

  private def invalidToken = Unauthorized("Invalid access token")
  private def invalidRefreshToken = Unauthorized("Invalid refresh token")

  private def normalizeEmail(email: String): Task[String] = {
    val normalized = email.strip().toLowerCase(Locale.ROOT)
    if (normalized.matches("""[^\s@]+@[^\s@]+""")) ZIO.succeed(normalized)
    else ZIO.fail(BadRequest("Invalid email address"))
  }
}

object AuthService {
  final case class PublicUser(id: Long, displayName: String, email: String)

  final case class AuthSession(
      user: PublicUser,
      accessToken: String,
      refreshToken: String,
      refreshExpiresAt: Instant
  ) {
    override def toString: String =
      s"AuthSession(user=$user, accessToken=[redacted], refreshToken=[redacted], refreshExpiresAt=$refreshExpiresAt)"
  }

  final case class SessionTokens(
      accessToken: String,
      refreshToken: String,
      refreshExpiresAt: Instant
  ) {
    override def toString: String =
      s"SessionTokens(accessToken=[redacted], refreshToken=[redacted], refreshExpiresAt=$refreshExpiresAt)"
  }

  private final case class AccessToken(userId: Long, sessionId: UUID)

  private val Issuer = "deadline-n-punishment"
  private val MaxAccessTokenTtlSeconds = 15 * 60
  private val argon2id = Argon2Function.getInstance(32768, 3, 1, 32, Argon2.ID)

  private[service] def withHashPermit[A](slots: Semaphore)(
      work: => A
  ): Task[A] =
    slots
      .tryWithPermit(ZIO.attemptBlocking(work).uninterruptible)
      .someOrFail(ServiceError.PasswordHashingBusy)

  private def hashPassword(slots: Semaphore, password: String): Task[String] =
    withHashPermit(slots)(
      Password.hash(password).addRandomSalt(16).`with`(argon2id).getResult
    )

  val layer: ZLayer[
    UserDao & RefreshSessionDao & Transactor[Task],
    Throwable,
    AuthService
  ] =
    ZLayer.fromZIO {
      for {
        users <- ZIO.service[UserDao]
        sessions <- ZIO.service[RefreshSessionDao]
        xa <- ZIO.service[Transactor[Task]]
        encodedSecret <- ZIO.config(Config.secret("AUTH_JWT_SECRET"))
        secret <- ZIO
          .attempt(Base64.getDecoder.decode(encodedSecret.value.mkString))
          .orElseFail(
            new IllegalArgumentException(
              "AUTH_JWT_SECRET must be standard Base64"
            )
          )
        _ <- ZIO
          .fail(
            new IllegalArgumentException(
              "AUTH_JWT_SECRET must decode to at least 32 bytes"
            )
          )
          .when(secret.length < 32)
        tokenTtlSeconds <- ZIO.config(
          Config
            .int("AUTH_ACCESS_TOKEN_TTL_SECONDS")
            .withDefault(MaxAccessTokenTtlSeconds)
        )
        _ <- ZIO
          .fail(
            new IllegalArgumentException(
              "AUTH_ACCESS_TOKEN_TTL_SECONDS must be positive"
            )
          )
          .when(tokenTtlSeconds <= 0)
        refreshTtlSeconds <- ZIO.config(
          Config
            .int("AUTH_REFRESH_TOKEN_TTL_SECONDS")
            .withDefault(14 * 24 * 60 * 60)
        )
        _ <- ZIO
          .fail(
            new IllegalArgumentException(
              "AUTH_REFRESH_TOKEN_TTL_SECONDS must be positive"
            )
          )
          .when(refreshTtlSeconds <= 0)

        maxConcurrentHashes <- positiveInt("AUTH_ARGON2_MAX_CONCURRENT", 4)
        hashSlots <- Semaphore.make(maxConcurrentHashes.toLong)
        dummyHash <- hashPassword(
          hashSlots,
          "unused login password for an unknown account"
        )
        auth <- ZIO.attempt(
          new AuthService(
            users,
            sessions,
            xa,
            secret,
            tokenTtlSeconds.min(MaxAccessTokenTtlSeconds),
            refreshTtlSeconds,
            dummyHash,
            hashSlots
          )
        )
      } yield auth
    }
}
