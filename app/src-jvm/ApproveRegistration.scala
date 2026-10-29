package starter

import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption.*
import java.time.Instant
import java.util.Locale
import ba.sake.tupson.*
import mainargs.{ParserForMethods, arg, main}
import org.typelevel.jawn.ast.*

object ApproveRegistration:
  @main(doc = "Approve an email-confirmed registration while the proxy is stopped.")
  def approve(@arg(positional = true) username: String): Unit =
    try
      run(os.pwd, username)
      println(s"Approved '$username'. Start the proxy: docker compose up -d proxy")
    catch
      case scala.util.control.NonFatal(error) =>
        Console.err.println(s"Approval failed: ${error.getMessage}")
        sys.exit(1)

  def main(args: Array[String]): Unit = ParserForMethods(this).runOrExit(args.toSeq)

  def run(root: os.Path, username: String): Unit =
    val channel = FileChannel.open((root / "data" / "approval.lock").toNIO, CREATE, WRITE)
    try
      val lock = channel.lock()
      try
        ensureStopped(root)
        val users = Compose.call(root, Seq("run", "--rm", "-T", "--no-deps", "--entrypoint", "cat",
          "proxy", "/data/authcrunch/users.json"))
        val registrations = Compose.call(root, Seq("run", "--rm", "-T", "--no-deps", "--entrypoint", "cat",
          "proxy", "/data/authcrunch/registrations.json"))
        val approved = approvedDatabase(users, registrations, username)
        ensureStopped(root)
        Compose.call(root, Seq("run", "--rm", "-T", "--no-deps", "--entrypoint", "sh", "proxy", "-c",
          "set -eu; umask 077; " +
          "trap 'rm -f /data/authcrunch/users.json.approval' EXIT; " +
          "cat > /data/authcrunch/users.json.approval; " +
          "mv /data/authcrunch/users.json.approval /data/authcrunch/users.json"), approved)
      finally lock.release()
    finally channel.close()

  private[starter] def approvedDatabase(usersJson: String, registrationsJson: String, username: String): String =
    val database = readDatabase(usersJson, "users.json")
    val registrations = readDatabase(registrationsJson, "registrations.json")
    val existing = database.get("users").map(v => JsonRW[Seq[JValue]].parse("$", v)).getOrElse(Seq.empty)
    val pending = registrations.get("users").map(v => JsonRW[Seq[JValue]].parse("$", v)).getOrElse(Seq.empty)
    val pendingUsers = pending.map(v => JsonRW[Map[String, JValue]].parse("$", v))
    val candidates = pendingUsers.filter(user => (user("username")).asString == username)
    require(candidates.size == 1, s"No confirmed registration for '$username'")
    val candidate = candidates.head
    val registration = candidate.get("registration").map(v => JsonRW[Map[String, JValue]].parse("$", v)).getOrElse(Map.empty)
    require(registration.get("id").exists(id => (id).asString.nonEmpty), s"No confirmed registration for '$username'")
    val candidateEmails = emails(candidate)
    val existingUsers = existing.map(v => JsonRW[Map[String, JValue]].parse("$", v))
    val collision = existingUsers.exists { user =>
      normalize((user("username")).asString) == normalize(username) ||
      user("id") == candidate("id") || emails(user).intersect(candidateEmails).nonEmpty
    }
    require(!collision, "An account with this username, ID, or email already exists; nothing changed")
    val now = Instant.now().toString
    val approvedRegistration = registration ++ Map("approved" -> JTrue, "approved_at" -> JString(now))
    val roles = Seq(Map("organization" -> "authp", "name" -> "user"), Map("organization" -> "app", "name" -> "user"))
    val approvedUser = candidate ++ Map("registration" -> JObject.fromSeq(approvedRegistration.toSeq), "roles" -> JsonRW[Seq[Map[String, String]]].write(roles))
    val revision = database.get("revision").map(_.asLong).getOrElse(0L) + 1
    val updated = database ++ Map("users" -> JArray.fromSeq(existing :+ JObject.fromSeq(approvedUser.toSeq)),
      "revision" -> JNum(revision), "last_modified" -> JString(now))
    updated.toJson + "\n"

  private def ensureStopped(root: os.Path): Unit =
    val running = Compose.call(root, Seq("ps", "--status", "running", "--services", "proxy"))
    require(running.trim.isEmpty, "Stop the proxy first: docker compose stop proxy")

  private def emails(user: Map[String, JValue]): Set[String] =
    val addresses = user.get("email_addresses").map(v => JsonRW[Seq[JValue]].parse("$", v)).getOrElse(Seq.empty)
    addresses.map(v => JsonRW[Map[String, JValue]].parse("$", v)).map(email => normalize((email("address")).asString)).toSet

  private def normalize(value: String): String = value.toLowerCase(Locale.ROOT)

  private def readDatabase(text: String, name: String): Map[String, JValue] =
    try
      val database = text.parseJson[Map[String, JValue]]
      database.get("users").foreach(v => JsonRW[Seq[JValue]].parse("$", v))
      database
    catch
      case scala.util.control.NonFatal(error) =>
        throw IllegalArgumentException(s"Cannot read $name: invalid user database", error)
