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
      resource("index.html", "text/html; charset=utf-8")
    case GET -> Path("assets", "water.css") =>
      resource("assets/water.css", "text/css; charset=utf-8")
    case GET -> Path("assets", "account.js") =>
      resource("assets/account.js", "text/javascript; charset=utf-8")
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

  private def resource(path: String, contentType: String): Response[java.io.InputStream] =
    Response.withBody(getClass.getResourceAsStream(s"/public/$path"))
      .settingHeader("Content-Type", contentType)
