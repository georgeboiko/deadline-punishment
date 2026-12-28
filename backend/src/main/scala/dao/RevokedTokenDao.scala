package dao

import cats.syntax.functor.*
import org.typelevel.doobie.ConnectionIO
import org.typelevel.doobie.implicits.*
import org.typelevel.doobie.postgres.implicits.{JavaInstantMeta, UuidType}

import java.time.Instant
import java.util.UUID

class RevokedTokenDao {
  def revoke(jti: UUID, expiresAt: Instant): ConnectionIO[Unit] =
    sql"""
      INSERT INTO revoked_access_tokens (jti, expires_at)
      VALUES ($jti, $expiresAt)
      ON CONFLICT (jti) DO NOTHING
    """.update.run.void

  def isRevoked(jti: UUID): ConnectionIO[Boolean] =
    sql"""
      SELECT EXISTS (
        SELECT 1 FROM revoked_access_tokens
        WHERE jti = $jti AND expires_at > now()
      )
    """.query[Boolean].unique
}
