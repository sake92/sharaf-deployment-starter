package starter

import ba.sake.tupson.*
import org.typelevel.jawn.ast.*

class ApprovalSuite extends munit.FunSuite:
  private val existing = """{
    "id":"existing-id","username":"demo","passwords":[{"hash":"changed-password-hash"}],
    "email_addresses":[{"address":"demo@example.test"}],"unknown_private_field":{"preserve":true}
  }""".parseJson[Map[String, JValue]]
  private val candidate = """{
    "id":"new-id","username":"alice","passwords":[{"hash":"new-password-hash"}],
    "email_addresses":[{"address":"alice@example.test"}],"registration":{"id":"confirmed-registration"}
  }""".parseJson[Map[String, JValue]]
  private val database = Map("revision" -> JNum(7L), "users" -> JArray.fromSeq(Seq(existing).map(user => JObject.fromSeq(user.toSeq))),
    "policy" -> JsonRW[Map[String, Boolean]].write(Map("preserved" -> true)))

  test("approval preserves existing users, passwords, and unknown fields") {
    val result = approve(candidate).parseJson[Map[String, JValue]]
    val users = JsonRW[Seq[JValue]].parse("$", result("users")).map(v => JsonRW[Map[String, JValue]].parse("$", v))
    assertEquals(users.head, existing)
    assertEquals(result("policy"), database("policy"))
    assertEquals((result("revision")).asLong, 8L)
    assertEquals(users(1)("passwords"), candidate("passwords"))
    assert((JsonRW[Map[String, JValue]].parse("$", users(1)("registration"))("approved")).asBoolean)
    assertEquals(users(1)("roles"), JsonRW[Seq[Map[String, String]]].write(Seq(
      Map("organization" -> "authp", "name" -> "user"),
      Map("organization" -> "app", "name" -> "user"))))
  }

  test("username, id, email collisions and repeated approval are refused") {
    val collisions = Seq(
      candidate.updated("username", JString("DEMO")),
      candidate.updated("id", JString("existing-id")),
      candidate.updated("email_addresses", JsonRW[Seq[Map[String, String]]].write(Seq(Map("address" -> "DEMO@example.test"))))
    )
    collisions.foreach { user =>
      val error = intercept[IllegalArgumentException](approve(user))
      assert(error.getMessage.contains("already exists"))
    }
    val updated = approve(candidate)
    intercept[IllegalArgumentException] {
      ApproveRegistration.approvedDatabase(updated, registrations(candidate), "alice")
    }
  }

  test("missing confirmation and malformed records fail without exposing data") {
    intercept[IllegalArgumentException](approve(candidate.removed("registration")))
    intercept[IllegalArgumentException] {
      ApproveRegistration.approvedDatabase(database.toJson, registrations(candidate), "missing")
    }
    val error = intercept[IllegalArgumentException] {
      ApproveRegistration.approvedDatabase(database.toJson, "malformed-secret-input", "alice")
    }
    assert(error.getMessage.contains("registrations.json"))
    assert(!error.getMessage.contains("malformed-secret-input"))
  }

  private def registrations(user: Map[String, JValue]): String = Map[String, JValue]("users" -> JArray.fromSeq(Seq(user).map(user => JObject.fromSeq(user.toSeq)))).toJson
  private def approve(user: Map[String, JValue]): String =
    ApproveRegistration.approvedDatabase(database.toJson, registrations(user), (user("username")).asString)
