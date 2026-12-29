package config

import zio.{Config, IO, ZIO}

object Settings {
  // Validate before narrowing to Int so out-of-range values cannot wrap.
  def positiveInt(
      name: String,
      default: Int,
      max: Int = Int.MaxValue
  ): IO[Config.Error, Int] =
    ZIO.config(
      Config
        .bigInt(name)
        .withDefault(BigInt(default))
        .validate(s"$name must be between 1 and $max")(n => n > 0 && n <= max)
        .map(_.toInt)
    )
}
