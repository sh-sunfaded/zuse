// Zuse — Scala 3 版（Phase 0＋1）
// 依存は upickle（JSON）・scopt（CLI）・munit（テスト）・sbt-wartremover（lint）のみ。

ThisBuild / scalaVersion := "3.9.0"
ThisBuild / version      := "0.1.0"
ThisBuild / organization := "zuse"
ThisBuild / scalacOptions ++= Seq("-Werror", "-deprecation", "-feature", "-unchecked")

val munitVersion   = "1.3.6"
val upickleVersion = "4.4.3"
val scoptVersion   = "4.2.0"

// テスト用 JVM の作業ディレクトリと参照パス（tests/sessions を相対参照するため）
lazy val testFork = Seq(
  Test / fork := true,
  Test / baseDirectory := (ThisBuild / baseDirectory).value,
  Test / javaOptions += s"-Dzuse.wurzel=${(ThisBuild / baseDirectory).value.getAbsolutePath}"
)

lazy val core = (project in file("zuse-core"))
  .settings(testFork)
  .settings(
    name := "zuse-core",
    libraryDependencies ++= Seq(
      "com.lihaoyi"   %% "upickle" % upickleVersion,
      "org.scalameta" %% "munit"   % munitVersion % Test
    ),
    // 本体コードにのみ wartremover を適用する（var は Wissen のフィールドだけ @SuppressWarnings で局所解除）
    Compile / compile / wartremoverErrors ++= Warts.unsafe ++ Seq(Wart.MutableDataStructures)
  )

lazy val zuseSkript = taskKey[File]("起動スクリプト zuse をビルドのルートに生成する")

lazy val cli = (project in file("zuse-cli"))
  .dependsOn(core)
  .settings(testFork)
  .settings(
    name := "zuse-cli",
    libraryDependencies ++= Seq(
      "com.github.scopt" %% "scopt" % scoptVersion,
      "org.scalameta"    %% "munit" % munitVersion % Test
    ),
    Compile / mainClass := Some("zuse.cli.Main"),
    // SessionsTest が別 JVM で zuse.cli.Main を起動するためのクラスパス
    // 絶対パスを含むので sbt 2 のキャッシュに載せない（チェックアウトを移すと古いパスが残るため）
    Test / javaOptions += Def.uncached {
      val conv = fileConverter.value
      val cp   = (Compile / fullClasspath).value.map(a => conv.toPath(a.data).toAbsolutePath.toString)
      s"-Dzuse.classpath=${cp.mkString(java.io.File.pathSeparator)}"
    },
    zuseSkript := Def.uncached {
      val conv   = fileConverter.value
      val cp     = (Compile / fullClasspath).value.map(a => conv.toPath(a.data).toAbsolutePath.toString)
      val skript = (ThisBuild / baseDirectory).value / "zuse"
      val inhalt =
        s"""#!/bin/sh
           |# von `sbt cli/zuseSkript` erzeugt — nicht von Hand bearbeiten
           |exec java -cp "${cp.mkString(java.io.File.pathSeparator)}" zuse.cli.Main "$$@"
           |""".stripMargin
      IO.write(skript, inhalt)
      skript.setExecutable(true)
      streams.value.log.info(s"Startskript: $skript")
      skript
    }
  )

lazy val root = (project in file("."))
  .aggregate(core, cli)
  .settings(name := "zuse", publish / skip := true)
