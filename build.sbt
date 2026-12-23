scalaVersion := "3.10.1"

lazy val root = rootProject
  .aggregate(bot, miniApp, api, polling)
  .settings(
    name := "STelegram",
    publish / skip := true,

    // Generate a single searchable Scala 3 site from every module's compiled API.
    Compile / doc / aggregate := false,
    Compile / doc / target := baseDirectory.value / "target" / "scaladoc",
    Compile / doc / scalacOptions += "-dynamic-side-menu",
    Compile / doc / sources :=
      (bot / Compile / sources).value ++ (miniApp / Compile / sources).value ++
        (api / Compile / sources).value ++ (polling / Compile / sources).value,
    Compile / doc / tastyFiles :=
      (bot / Compile / tastyFiles).value ++ (miniApp / Compile / tastyFiles).value ++
        (api / Compile / tastyFiles).value.filterNot(_.getName.endsWith("Exports$package.tasty")) ++
        (polling / Compile / tastyFiles).value,
    Compile / doc / dependencyClasspath :=
      ((polling / Compile / fullClasspath).value ++ (miniApp / Compile / fullClasspath).value).distinct,
    Compile / doc := {
      val site = (Compile / doc).value
      val merge = baseDirectory.value / "tools" / "docs" / "merge-companions.mjs"
      if (scala.sys.process.Process(Seq("node", merge.getAbsolutePath, site.getAbsolutePath)).! != 0)
        sys.error("Failed to merge Scaladoc companion pages")
      site
    }
  )

lazy val chimney = "io.scalaland" %% "chimney" % "1.11.0"
lazy val munitCatsEffect = "org.typelevel" %% "munit-cats-effect" % "2.2.1" % Test

lazy val bot = project.in(file("bot"))
  .settings(
    libraryDependencies ++= Seq(
      "io.circe" %% "circe-core" % "0.14.17",
      chimney,
      munitCatsEffect
    )
  )

lazy val miniApp = Project("mini-app", file("mini-app"))
  .dependsOn(bot)
  .settings(libraryDependencies += munitCatsEffect)

lazy val http4sVersion = "0.23.39"

lazy val api = project.in(file("api"))
  .dependsOn(bot)
  .settings(
    libraryDependencies ++= Seq(
      chimney,
      "org.typelevel" %% "cats-effect" % "3.7.1",
      "org.http4s" %% "http4s-client" % http4sVersion,
      "org.http4s" %% "http4s-circe" % http4sVersion,
      munitCatsEffect
    )
  )

lazy val polling = project.in(file("polling"))
  .dependsOn(api)
  .settings(
    Compile / run / mainClass := Some("stelegram.example.Main"),
    Compile / run / fork := true,
    libraryDependencies ++= Seq(
      chimney,
      "org.typelevel" %% "cats-mtl" % "1.7.0",
      "org.http4s" %% "http4s-ember-client" % http4sVersion,
      "org.slf4j" % "slf4j-simple" % "1.7.36" % Runtime,
      munitCatsEffect
    )
  )

addCommandAlias("checkModels",
  ";bot / Test / testOnly stelegram.BotModelsSuite;mini-app / Test / testOnly stelegram.miniapp.MiniAppModelsSuite")
