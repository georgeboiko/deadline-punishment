package model

import java.time.Instant

case class User(
    id: Long,
    displayName: String,
    email: String,
    passwordHash: String,
    createdAt: Instant
)
