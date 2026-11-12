import scala.scalanative.build.Mode

ThisBuild / scalaVersion := "3.9.0"

lazy val app = project.in(file("."))
  .enablePlugins(ScalaNativePlugin)
  .settings(
    name := "server",
    Compile / scalaSource := baseDirectory.value / "src",
    Compile / resourceDirectory := baseDirectory.value / "resources",
    Compile / mainClass := Some("Main"),
    Compile / crossTarget := baseDirectory.value / "target" / "native",
    libraryDependencies ++= Seq(
      "ba.sake" %% "sharaf-potateh" % "0.21.0"
    ),
    nativeConfig ~= { _.withMode(Mode.releaseFast)
      .withMultithreading(true)
      .withEmbedResources(true)
    }
  )
