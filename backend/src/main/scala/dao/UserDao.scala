package dao

import model.User
import org.typelevel.doobie.ConnectionIO
import org.typelevel.doobie.implicits.*
import org.typelevel.doobie.postgres.implicits.JavaInstantMeta

class UserDao {
  def create(
      displayName: String,
      email: String,
      passwordHash: String
  ): ConnectionIO[Option[User]] =
    sql"""
      INSERT INTO users (display_name, email, password_hash)
      VALUES ($displayName, $email, $passwordHash)
      ON CONFLICT (email) DO NOTHING
      RETURNING id, display_name, email, password_hash, created_at
    """.query[User].option

  def findByEmail(email: String): ConnectionIO[Option[User]] =
    sql"""
      SELECT id, display_name, email, password_hash, created_at
      FROM users
      WHERE email = $email
    """.query[User].option
}
