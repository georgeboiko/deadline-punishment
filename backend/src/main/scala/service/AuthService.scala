package service

import com.nimbusds.jose.{JOSEObjectType, JWSAlgorithm, JWSHeader}
import com.nimbusds.jose.crypto.{MACSigner, MACVerifier}
import com.nimbusds.jwt.{JWTClaimsSet, SignedJWT}
import com.password4j.{Argon2Function, Password}
import com.password4j.types.Argon2
import dao.{RevokedTokenDao, UserDao}
import model.User
import org.typelevel.doobie.implicits.*
import org.typelevel.doobie.util.transactor.Transactor
import zio.{Clock, Config, Task, ZIO, ZLayer}
import zio.interop.catz.*

import java.time.Instant
import java.util.{Base64, Date, Locale, UUID}
import scala.util.Try

final class AuthService private (
    users: UserDao,
    revokedTokens: RevokedTokenDao,
    xa: Transactor[Task],
    secret: Array[Byte],
    tokenTtlSeconds: Int,
    dummyPasswordHash: String
) {
  import AuthService.*
  import ServiceError.*

  private val signer = new MACSigner(secret)
  private val verifier = new MACVerifier(secret)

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
      hash <- hashPassword(password)
      user <- users
        .create(name, normalizedEmail, hash)
        .transact(xa)
        .someOrFail(Conflict("Email is already registered"))
      session <- issueSession(user)
    } yield session
  }

  def login(email: String, password: String): Task[AuthSession] =
    for {
      normalizedEmail <- normalizeEmail(email)
      _ <- ZIO
        .fail(BadRequest("Password must not be empty"))
        .when(password.isEmpty)
      user <- users.findByEmail(normalizedEmail).transact(xa)
      matches <- ZIO.attemptBlocking {
        val hash = user.fold(dummyPasswordHash)(_.passwordHash)
        Password
          .check(password, hash)
          .`with`(Argon2Function.getInstanceFromHash(hash))
      }
      authenticated <- ZIO
        .fromOption(user.filter(_ => matches))
        .orElseFail(Unauthorized("Invalid email or password"))
      session <- issueSession(authenticated)
    } yield session

  def authenticate(accessToken: String): Task[Long] =
    activeToken(accessToken).map(_.userId)

  def logout(accessToken: String): Task[Unit] =
    activeToken(accessToken).flatMap { token =>
      revokedTokens.revoke(token.id, token.expiresAt).transact(xa)
    }

  private def issueSession(user: User): Task[AuthSession] =
    Clock.instant.flatMap { now =>
      ZIO.attempt {
        val claims = new JWTClaimsSet.Builder()
          .issuer(Issuer)
          .subject(user.id.toString)
          .jwtID(UUID.randomUUID().toString)
          .issueTime(Date.from(now))
          .expirationTime(Date.from(now.plusSeconds(tokenTtlSeconds.toLong)))
          .build()
        val header = new JWSHeader.Builder(JWSAlgorithm.HS256)
          .`type`(JOSEObjectType.JWT)
          .build()
        val jwt = new SignedJWT(header, claims)
        jwt.sign(signer)
        AuthSession(
          PublicUser(user.id, user.displayName, user.email),
          jwt.serialize()
        )
      }
    }

  private def activeToken(accessToken: String): Task[AccessToken] =
    for {
      token <- readToken(accessToken)
      revoked <- revokedTokens.isRevoked(token.id).transact(xa)
      _ <- ZIO.fail(invalidToken).when(revoked)
    } yield token

  private def readToken(accessToken: String): Task[AccessToken] =
    Clock.instant.flatMap { now =>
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
              id <- Option(claims.getJWTID).flatMap(value =>
                Try(UUID.fromString(value)).toOption
              )
              expiresAt <- Option(claims.getExpirationTime)
                .map(_.toInstant)
                .filter(_.isAfter(now))
              if claims.getIssuer == Issuer
              if !Option(claims.getNotBeforeTime).exists(
                _.toInstant.isAfter(now)
              )
            } yield AccessToken(userId, id, expiresAt)
          }
        }
        .orElseFail(invalidToken)
        .someOrFail(invalidToken)
    }

  private def invalidToken = Unauthorized("Invalid access token")

  private def normalizeEmail(email: String): Task[String] = {
    val normalized = email.strip().toLowerCase(Locale.ROOT)
    if (normalized.matches("""[^\s@]+@[^\s@]+""")) ZIO.succeed(normalized)
    else ZIO.fail(BadRequest("Invalid email address"))
  }
}

object AuthService {
  final case class PublicUser(id: Long, displayName: String, email: String)

  final case class AuthSession(user: PublicUser, accessToken: String) {
    override def toString: String =
      s"AuthSession(user=$user, accessToken=[redacted])"
  }

  private final case class AccessToken(
      userId: Long,
      id: UUID,
      expiresAt: Instant
  )

  private val Issuer = "deadline-n-punishment"
  private val argon2id = Argon2Function.getInstance(65536, 3, 4, 32, Argon2.ID)

  private def hashPassword(password: String): Task[String] =
    ZIO.attemptBlocking(
      Password.hash(password).addRandomSalt(16).`with`(argon2id).getResult
    )

  val layer: ZLayer[
    UserDao & RevokedTokenDao & Transactor[Task],
    Throwable,
    AuthService
  ] =
    ZLayer.fromZIO {
      for {
        users <- ZIO.service[UserDao]
        revokedTokens <- ZIO.service[RevokedTokenDao]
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
          Config.int("AUTH_ACCESS_TOKEN_TTL_SECONDS").withDefault(3600)
        )
        _ <- ZIO
          .fail(
            new IllegalArgumentException(
              "AUTH_ACCESS_TOKEN_TTL_SECONDS must be positive"
            )
          )
          .when(tokenTtlSeconds <= 0)

        dummyHash <- hashPassword(
          "unused login password for an unknown account"
        )
        auth <- ZIO.attempt(
          new AuthService(
            users,
            revokedTokens,
            xa,
            secret,
            tokenTtlSeconds,
            dummyHash
          )
        )
      } yield auth
    }
}
