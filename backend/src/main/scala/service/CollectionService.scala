package service

import dao.CollectionDao
import model.{Collection, Kind}
import org.typelevel.doobie.Transactor
import org.typelevel.doobie.implicits.*
import zio.{IO, Task, URLayer, ZIO, ZLayer}
import zio.interop.catz.*

class CollectionService(collectionDao: CollectionDao, xa: Transactor[Task]) {
  def list(userId: Long, kind: Kind): Task[List[Collection]] =
    collectionDao.list(userId, kind).transact(xa)

  def create(userId: Long, kind: Kind, name: String): Task[Collection] =
    validateName(name) *> collectionDao.create(userId, kind, name).transact(xa)

  def rename(
      userId: Long,
      id: Long,
      kind: Kind,
      name: String
  ): Task[Collection] =
    for {
      _ <- ZIO
        .fail(ServiceError.BadRequest("Collection id must be positive"))
        .unless(id > 0)
      _ <- validateName(name)
      collection <- collectionDao
        .rename(userId, id, kind, name)
        .transact(xa)
        .someOrFail(ServiceError.NotFound("Collection not found"))
    } yield collection

  private def validateName(name: String): IO[ServiceError, Unit] =
    ZIO
      .fail(ServiceError.BadRequest("Collection name must not be blank"))
      .when(name.isBlank)
      .unit
}

object CollectionService {
  val layer: URLayer[CollectionDao & Transactor[Task], CollectionService] =
    ZLayer.derive[CollectionService]
}
