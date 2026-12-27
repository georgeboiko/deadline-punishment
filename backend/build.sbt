ThisBuild / version := "0.1.0-SNAPSHOT"

ThisBuild / scalaVersion := "3.3.9"

lazy val root = (project in file("."))
  .settings(
    name := "backend",
    libraryDependencies ++= Seq(
      "dev.zio" %% "zio" % "2.1.28",
      "dev.zio" %% "zio-http" % "3.11.6",
      "dev.zio" %% "zio-json" % "1.0.0",
      "org.postgresql" % "postgresql" % "42.7.15"
    )
  )
