ThisBuild / version := "0.1.0-SNAPSHOT"

ThisBuild / scalaVersion := "3.3.9"

lazy val root = (project in file("."))
  .settings(
    name := "backend",
    libraryDependencies ++= Seq(
      "dev.zio" %% "zio" % "2.1.28",
      "dev.zio" %% "zio-http" % "3.11.6",
      "dev.zio" %% "zio-json" % "1.0.0",
      "dev.zio" %% "zio-interop-cats" % "23.1.0.15",
      "org.typelevel" %% "doobie-postgres" % "1.0.0-RC14",
      "org.postgresql" % "postgresql" % "42.7.15",
      "org.slf4j" % "slf4j-simple" % "2.0.12",
      "com.password4j" % "password4j" % "1.8.4",
      "com.nimbusds" % "nimbus-jose-jwt" % "10.11.1",
      "dev.zio" %% "zio-test" % "2.1.28" % Test,
      "dev.zio" %% "zio-test-sbt" % "2.1.28" % Test
    ),
    testFrameworks += new TestFramework("zio.test.sbt.ZTestFramework")
  )
