package api

import model.{Collection, Kind}
import service.{AuthService, CollectionService}
import zio.UIO
import zio.http.{Method, Request, Response, Routes, Status, handler}
import zio.http.codec.PathCodec.string
import zio.json.*

final class CollectionRoutes(
    collectionService: CollectionService,
    authService: AuthService
) {
  import ApiSupport.*
  import CollectionRoutes.*

  val routes = Routes(
    Method.GET / "api" / "v1" / "lists" -> handler(list(Kind.List)(_)),
    Method.POST / "api" / "v1" / "lists" -> handler(create(Kind.List)(_)),
    Method.PATCH / "api" / "v1" / "lists" / string("listId") ->
      handler((id: String, request: Request) =>
        rename(Kind.List, id, "listId", request)
      ),
    Method.GET / "api" / "v1" / "folders" -> handler(list(Kind.Folder)(_)),
    Method.POST / "api" / "v1" / "folders" -> handler(create(Kind.Folder)(_)),
    Method.PATCH / "api" / "v1" / "folders" / string("folderId") ->
      handler((id: String, request: Request) =>
        rename(Kind.Folder, id, "folderId", request)
      )
  )

  private def list(kind: Kind)(request: Request): UIO[Response] =
    authenticated(authService, request) { userId =>
      collectionService
        .list(userId, kind)
        .map(items => Response.json(items.map(CollectionResponse.from).toJson))
    }

  private def create(kind: Kind)(request: Request): UIO[Response] =
    authenticated(authService, request) { userId =>
      for {
        input <- readJson[CollectionName](request)
        collection <- collectionService.create(userId, kind, input.name)
      } yield Response
        .json(CollectionResponse.from(collection).toJson)
        .status(Status.Created)
    }

  private def rename(
      kind: Kind,
      rawId: String,
      idName: String,
      request: Request
  ): UIO[Response] =
    authenticated(authService, request) { userId =>
      for {
        id <- positiveId(rawId, idName)
        input <- readJson[CollectionName](request)
        collection <- collectionService.rename(userId, id, kind, input.name)
      } yield Response.json(CollectionResponse.from(collection).toJson)
    }
}

object CollectionRoutes {
  @jsonNoExtraFields
  private final case class CollectionName(name: String) derives JsonDecoder

  private final case class CollectionResponse(
      id: Long,
      kind: String,
      name: String
  ) derives JsonEncoder

  private object CollectionResponse {
    def from(collection: Collection): CollectionResponse = {
      val kind = collection.kind match {
        case Kind.List   => "list"
        case Kind.Folder => "folder"
      }
      CollectionResponse(collection.id, kind, collection.name)
    }
  }
}
