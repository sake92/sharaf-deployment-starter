import java.net.InetSocketAddress
import ba.sake.potateh.ServerConfig
import ba.sake.sharaf.*
import ba.sake.sharaf.potateh.PotatehSharafServer
import ba.sake.tupson.JsonRW

case class Identity(username: String, name: Option[String], email: Option[String]) derives JsonRW

object Main:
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

      header("Remote-User") match
        case Some(username) =>
          val identity = Identity(username, header("Remote-Name"), header("Remote-Email"))
          Response.withBody(identity).settingHeader("Content-Type", "application/json; charset=utf-8")
        case None => Response.withStatus(sttp.model.StatusCode.Unauthorized)
  }

  def main(args: Array[String]): Unit =
    val config = ServerConfig.Default.withBindAddress(InetSocketAddress("0.0.0.0", 8080))
    val handler = SharafHandler.exceptions(SharafHandler.routes(routes))
    val server = PotatehSharafServer.start(config, handler)
    Runtime.getRuntime.addShutdownHook(Thread(() => server.stop(), "server-shutdown"))

  private def resource(path: String, contentType: String): Response[java.io.InputStream] =
    Response.withBody(getClass.getResourceAsStream(s"/public/$path"))
      .settingHeader("Content-Type", contentType)
