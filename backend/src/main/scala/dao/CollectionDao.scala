package dao

import model.{Collection, Kind}
import org.typelevel.doobie.{ConnectionIO, Meta}
import org.typelevel.doobie.implicits.*
import org.typelevel.doobie.postgres.implicits.JavaInstantMeta

class CollectionDao {
  private given Meta[Kind] =
    Meta[String].tiemap {
      case "list"   => Right(Kind.List)
      case "folder" => Right(Kind.Folder)
      case kind     => Left(s"Unknown collection kind: $kind")
    } {
      case Kind.List   => "list"
      case Kind.Folder => "folder"
    }

  private val columns = fr"id, user_id, kind, name, created_at"
  private val select = fr"SELECT" ++ columns ++ fr"FROM collections"
  private val returning = fr"RETURNING" ++ columns

  def list(userId: Long, kind: Kind): ConnectionIO[List[Collection]] =
    (select ++ fr"WHERE user_id = $userId AND kind = $kind ORDER BY id")
      .query[Collection]
      .to[List]

  def find(userId: Long, id: Long): ConnectionIO[Option[Collection]] =
    (select ++ fr"WHERE user_id = $userId AND id = $id")
      .query[Collection]
      .option

  def create(userId: Long, kind: Kind, name: String): ConnectionIO[Collection] =
    (fr"INSERT INTO collections (user_id, kind, name) VALUES ($userId, $kind, $name)" ++ returning)
      .query[Collection]
      .unique

  def rename(
      userId: Long,
      id: Long,
      kind: Kind,
      name: String
  ): ConnectionIO[Option[Collection]] =
    (fr"UPDATE collections SET name = $name WHERE user_id = $userId AND id = $id AND kind = $kind" ++ returning)
      .query[Collection]
      .option
}
