scalaVersion := "3.10.1"

lazy val root = rootProject
  .aggregate(bot, miniApp, api, polling)
  .settings(
    name := "STelegram",
    publish / skip := true
  )

lazy val bot = project.in(file("bot"))

lazy val miniApp = Project("mini-app", file("mini-app"))
  .dependsOn(bot)

lazy val http4sVersion = "0.23.39"

lazy val api = project.in(file("api"))
  .dependsOn(bot)
  .settings(
    libraryDependencies ++= Seq(
      "org.typelevel" %% "cats-effect" % "3.7.1",
      "org.http4s" %% "http4s-client" % http4sVersion,
      "org.http4s" %% "http4s-circe" % http4sVersion,
      "org.typelevel" %% "munit-cats-effect" % "2.2.1" % Test
    )
  )

lazy val polling = project.in(file("polling"))
  .dependsOn(api)
  .settings(
    Compile / run / fork := true,
    libraryDependencies ++= Seq(
      "org.http4s" %% "http4s-ember-client" % http4sVersion,
      "org.slf4j" % "slf4j-simple" % "1.7.36" % Runtime,
      "org.typelevel" %% "munit-cats-effect" % "2.2.1" % Test
    )
  )

addCommandAlias("checkModels",
  ";bot / Test / runMain stelegram.checkModels;mini-app / Test / runMain stelegram.miniapp.MiniAppChecks")
