package demo

import ba.sake.sharaf.*
import ba.sake.sharaf.potateh.PotatehSharafServer
import ba.sake.tupson.JsonRW

case class Identity(username: String, name: Option[String], email: Option[String]) derives JsonRW

private def currentIdentity(using request: Request): Option[Identity] =
  def header(name: String): Option[String] =
    request.headers.get(HttpString(name)).flatMap(_.headOption).filter(_.nonEmpty)

  header("Remote-User").map(username => Identity(username, header("Remote-Name"), header("Remote-Email")))

private val routes = Routes {
  case GET -> Path() =>
    Response.redirect("/index.html")
  case GET -> Path("me") =>
    currentIdentity(using Request.current) match
      case Some(identity) =>
        Response.withBody(identity).settingHeader("Content-Type", "application/json; charset=utf-8")
      case None => Response.withStatus(sttp.model.StatusCode.Unauthorized)
}

@main def runServer(): Unit =
  val resources = SharafHandler.classpathResources("public")
  val server = PotatehSharafServer(routes, "0.0.0.0", 8080, notFoundHandler = resources)
  server.start()
