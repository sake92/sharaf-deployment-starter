ThisBuild / scalaVersion := "3.9.0"

lazy val app = project.in(file("."))
  .enablePlugins(NativeImagePlugin)
  .settings(
    name := "server",
    Compile / scalaSource := baseDirectory.value / "src",
    Compile / resourceDirectory := baseDirectory.value / "resources",
    Compile / mainClass := Some("Main"),
    libraryDependencies ++= Seq(
      "ba.sake" %% "sharaf-potateh" % "0.24.0"
    ),
    nativeImageCommand := Seq("native-image"),
    nativeImageOptions ++= Seq("--no-fallback", "-march=compatibility")
  )
