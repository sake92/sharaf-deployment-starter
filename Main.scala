//> using scala 3.9.0
//> using nativeVersion 0.5.12
//> using dep ba.sake::sharaf-http4s::0.20.0
//> using dep org.http4s::http4s-ember-server::1.0.0-M48

import cats.effect.*
import com.comcast.ip4s.*
import org.http4s.ember.server.*
import org.typelevel.log4cats.LoggerFactory
import org.typelevel.log4cats.noop.NoOpFactory
import ba.sake.sharaf.*
import ba.sake.sharaf.http4s.*
import ba.sake.tupson.JsonRW

case class Identity(subject: String, name: Option[String], email: Option[String]) derives JsonRW

object Main extends IOApp.Simple:
  given LoggerFactory[IO] = NoOpFactory[IO]

  private val routes = Routes {
    case GET -> Path() =>
      Response.withBody("""<!doctype html>
        |<html lang="en"><head><meta charset="utf-8">
        |<meta name="viewport" content="width=device-width,initial-scale=1">
        |<title>Sharaf authentication demo</title>
        |<style>body{font:18px system-ui;max-width:640px;margin:80px auto;padding:24px;
        |background:#f5f6fa;color:#172033}a{color:#224bc5}li{margin:16px 0}</style></head>
        |<body><h1>You're signed in</h1>
        |<p>Caddy authenticated you. This page is served by a Scala Native application.</p>
        |<ul><li><a href="/me">View your forwarded identity</a></li>
        |<li><a href="/auth/profile/">Account settings</a></li>
        |<li><a href="/auth/logout">Sign out</a></li></ul>
        |<p>Authentication is handled by the proxy; application permissions belong in the app.</p>
        |</body></html>""".stripMargin)
        .settingHeader("Content-Type", "text/html; charset=utf-8")
    case GET -> Path("me") =>
      def header(name: String): Option[String] =
        Request.current.headers.get(HttpString(name)).flatMap(_.headOption).filter(_.nonEmpty)

      header("X-Token-Subject") match
        case Some(subject) =>
          val identity = Identity(subject, header("X-Token-User-Name"), header("X-Token-User-Email"))
          Response.withBody(identity).settingHeader("Content-Type", "application/json; charset=utf-8")
        case None => Response.withStatus(sttp.model.StatusCode.Unauthorized)
  }

  def run =
    EmberServerBuilder.default[IO]
      .withHost(ipv4"0.0.0.0")
      .withPort(port"8080")
      .withHttpApp(SharafHttpApp(SharafHandler.exceptions(SharafHandler.routes(routes))))
      .build
      .useForever
