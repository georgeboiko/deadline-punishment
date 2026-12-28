package dao

import cats.syntax.functor.*
import org.typelevel.doobie.ConnectionIO
import org.typelevel.doobie.implicits.*
import org.typelevel.doobie.postgres.implicits.{JavaInstantMeta, UuidType}

import java.time.Instant
import java.util.UUID

class RefreshSessionDao {
  import RefreshSessionDao.Session

  def create(
      id: UUID,
      userId: Long,
      expiresAt: Instant
  ): ConnectionIO[Unit] =
    sql"""
      INSERT INTO auth_sessions (id, user_id, expires_at)
      VALUES ($id, $userId, $expiresAt)
    """.update.run.void

  def insertToken(
      sessionId: UUID,
      tokenHash: Array[Byte]
  ): ConnectionIO[Unit] =
    sql"""
      INSERT INTO refresh_tokens (session_id, token_hash)
      VALUES ($sessionId, $tokenHash)
    """.update.run.void

  def lockByTokenHash(tokenHash: Array[Byte]): ConnectionIO[Option[Session]] =
    sql"""
      SELECT s.id, s.user_id, s.expires_at, s.revoked_at
      FROM auth_sessions AS s
      JOIN refresh_tokens AS t ON t.session_id = s.id
      WHERE t.token_hash = $tokenHash
      FOR UPDATE OF s
    """.query[Session].option

  def isTokenUsed(tokenHash: Array[Byte]): ConnectionIO[Boolean] =
    sql"""
      SELECT EXISTS (
        SELECT 1 FROM refresh_tokens
        WHERE token_hash = $tokenHash AND used_at IS NOT NULL
      )
    """.query[Boolean].unique

  def markTokenUsed(
      tokenHash: Array[Byte],
      now: Instant
  ): ConnectionIO[Unit] =
    sql"""
      UPDATE refresh_tokens
      SET used_at = $now
      WHERE token_hash = $tokenHash AND used_at IS NULL
    """.update.run.void

  def revoke(sessionId: UUID, now: Instant): ConnectionIO[Unit] =
    sql"""
      UPDATE auth_sessions
      SET revoked_at = $now
      WHERE id = $sessionId AND revoked_at IS NULL
    """.update.run.void

  def isActive(
      sessionId: UUID,
      userId: Long,
      now: Instant
  ): ConnectionIO[Boolean] =
    sql"""
      SELECT EXISTS (
        SELECT 1 FROM auth_sessions
        WHERE id = $sessionId AND user_id = $userId
          AND revoked_at IS NULL AND expires_at > $now
      )
    """.query[Boolean].unique
}

object RefreshSessionDao {
  final case class Session(
      id: UUID,
      userId: Long,
      expiresAt: Instant,
      revokedAt: Option[Instant]
  )
}
