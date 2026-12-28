package model

import java.time.{LocalDate, ZoneId, ZoneOffset}

case class Filter(
    fromDate: Option[LocalDate] = None,
    toDate: Option[LocalDate] = None,
    completed: Option[Boolean] = None,
    listId: Option[Long] = None,
    isEvent: Option[Boolean] = None,
    folderId: Option[Long] = None,
    timeZone: ZoneId = ZoneOffset.UTC
)
