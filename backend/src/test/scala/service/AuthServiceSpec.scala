package service

import zio.Semaphore
import zio.test.{ZIOSpecDefault, assertTrue}

import java.util.concurrent.atomic.AtomicBoolean

object AuthServiceSpec extends ZIOSpecDefault {
  def spec = suite("AuthService.withHashPermit")(
    test("rejects work without evaluating it when the only slot is busy") {
      val started = new AtomicBoolean(false)
      for {
        slots <- Semaphore.make(1)
        result <- slots.withPermit(
          AuthService.withHashPermit(slots)(started.set(true)).either
        )
      } yield assertTrue(
        result == Left(ServiceError.PasswordHashingBusy),
        !started.get()
      )
    },
    test("returns the result and releases the slot after success") {
      for {
        slots <- Semaphore.make(1)
        result <- AuthService.withHashPermit(slots)(42)
        available <- slots.available
      } yield assertTrue(result == 42, available == 1L)
    },
    test("propagates the exception and releases the slot after failure") {
      val failure = new IllegalStateException("hashing failed")
      for {
        slots <- Semaphore.make(1)
        result <- AuthService.withHashPermit[Int](slots)(throw failure).either
        available <- slots.available
      } yield assertTrue(result == Left(failure), available == 1L)
    }
  )
}
