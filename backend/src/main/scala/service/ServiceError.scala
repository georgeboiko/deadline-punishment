package service

enum ServiceError(message: String) extends RuntimeException(message):
  case BadRequest(message: String) extends ServiceError(message)
  case NotFound(message: String) extends ServiceError(message)
  case Conflict(message: String) extends ServiceError(message)
  case Unauthorized(message: String) extends ServiceError(message)
  case PasswordHashingBusy
      extends ServiceError("Authentication temporarily unavailable")
