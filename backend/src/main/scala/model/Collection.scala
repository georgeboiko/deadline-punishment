package model

import java.time.Instant

enum Kind:
  case List, Folder

case class Collection(
    id: Long,
    userId: Long,
    kind: Kind,
    name: String,
    createdAt: Instant
)
