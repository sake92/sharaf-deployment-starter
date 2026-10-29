package starter

import java.nio.file.Paths
import scala.util.Using
import scala.util.control.NonFatal
import com.microsoft.playwright.*
import com.microsoft.playwright.options.*
import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import ba.sake.tupson.*
import org.typelevel.jawn.ast.*

object BrowserSmoke:
  private val origin = "https://localhost:19443"
  private val inbox = "http://localhost:18025"

  def main(args: Array[String]): Unit =
    val repo = os.pwd
    os.makeDir.all(repo / "data")
    val root = os.temp.dir(dir = repo / "data", prefix = "registration-smoke-", deleteOnExit = false)
    try
      prepare(repo, root)
      Compose.call(root, Seq("up", "-d"))
      val driver = new Playwright.CreateOptions().setEnv(
        java.util.Map.of("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1"))
      Using.resource(Playwright.create(driver)) { playwright =>
        val options = new BrowserType.LaunchOptions().setHeadless(true)
        sys.env.get("BROWSER_EXECUTABLE").foreach(path => options.setExecutablePath(Paths.get(path)))
        Using.resource(playwright.chromium().launch(options)) { browser =>
          Using.resource(browser.newContext(new Browser.NewContextOptions().setIgnoreHTTPSErrors(true))) { context =>
            check(context, root)
          }
        }
      }
      println(s"PASS screenshots and isolated trial data: $root")
    finally Compose.call(root, Seq("down"))

  private def check(context: BrowserContext, root: os.Path): Unit =
    val page = context.newPage()
    val request = context.request()
    ready(page, request)
    assert(page.navigate(origin).status() == 200)
    assertThat(link(page, "Log in")).isVisible()
    assertThat(link(page, "Create an account")).isVisible()
    assertThat(link(page, "Log out")).hasCount(0)
    assertThat(link(page, "Account settings")).hasCount(0)
    assertThat(page.locator("body")).hasCSS("max-width", "800px")
    page.screenshot(new Page.ScreenshotOptions().setPath((root / "home.png").toNIO))
    page.setViewportSize(390, 844)
    assert(page.locator("body").boundingBox().width <= 390)
    page.screenshot(new Page.ScreenshotOptions().setPath((root / "home-mobile.png").toNIO))
    page.setViewportSize(1280, 720)
    println("PASS public homepage, anonymous account navigation, and responsive Water.css")

    denied(request.get(origin + "/me", noRedirects()))
    denied(request.get(origin + "/me", noRedirects().setHeader("X-Token-Subject", "forged")))
    println("PASS anonymous and forged identity denied")

    request.post(origin + "/auth/register/local", RequestOptions.create().setForm(
      FormData.create().set("registrant", "x").set("registrant_password", "short").set("registrant_email", "bad")))
    assert(JsonRW[Seq[JValue]].parse("$", json(request.get(inbox + "/api/v1/messages"))("messages")).isEmpty)
    assert(users(root, "registrations.json").isEmpty)
    link(page, "Create an account").click()
    page.locator("[name=registrant]").fill("alice")
    page.locator("[name=registrant_password]").fill("Alice-Trial-Password-42!")
    page.locator("[name=registrant_email]").fill("alice@example.test")
    page.locator("[name=first_name]").fill("Alice")
    page.locator("[name=last_name]").fill("Trial")
    submit(page, page.locator("button[type=submit]"))
    val messages = JsonRW[Seq[JValue]].parse("$", json(request.get(inbox + "/api/v1/messages"))("messages"))
    assert(messages.size == 1)
    val messageId = (JsonRW[Map[String, JValue]].parse("$", messages.head)("ID")).asString
    val html = (json(request.get(inbox + "/api/v1/message/" + messageId))("HTML")).asString
    val ack = """href="([^"]+/register/local/ack/[A-Za-z0-9]+)""".r
      .findFirstMatchIn(html).get.group(1).replace("&amp;", "&")
    val code = """<b><code>([A-Za-z0-9]+)</code></b>""".r.findFirstMatchIn(html).get.group(1)
    assert(ack.startsWith(origin))
    page.navigate(ack)
    page.locator("[name=registration_code]").fill("wrongcode")
    submit(page, page.locator("button[type=submit]"))
    assert(users(root, "registrations.json").isEmpty)
    page.navigate(ack)
    page.locator("[name=registration_code]").fill(code)
    submit(page, page.locator("button[type=submit]"))
    assert(users(root, "registrations.json").exists(user => (user("username")).asString == "alice"))
    assert(!users(root, "users.json").exists(user => (user("username")).asString == "alice"))
    println("PASS invalid registration, confirmation email, wrong-code rejection, pending approval")

    val existing = users(root, "users.json")
    val blocked = try
      ApproveRegistration.run(root, "alice")
      false
    catch
      case error: IllegalArgumentException => error.getMessage.contains("Stop the proxy first")
    assert(blocked)
    assert(users(root, "users.json") == existing)
    Compose.call(root, Seq("stop", "proxy"))
    ApproveRegistration.run(root, "alice")
    Compose.call(root, Seq("up", "-d", "proxy"))
    ready(page, request)
    assert(users(root, "users.json").take(existing.size) == existing)
    assert(Compose.call(root, Seq("exec", "-T", "proxy", "stat", "-c", "%a",
      "/data/authcrunch/users.json")).trim == "600")
    login(page, "alice", "wrong-password")
    denied(request.get(origin + "/me", noRedirects()))
    login(page, "alice", "Alice-Trial-Password-42!")
    val identity = json(request.get(origin + "/me", RequestOptions.create()
      .setHeader("X-Token-Subject", "forged").setHeader("X-Token-User-Email", "forged@example.test")))
    assert((identity("email")).asString == "alice@example.test")
    assert((identity("subject")).asString != "forged")
    page.navigate(origin)
    assertThat(link(page, "Log out")).isVisible()
    assertThat(link(page, "Log in")).hasCount(0)
    println("PASS Scala approval, approved login, authenticated forged-header replacement, account navigation")

    Compose.call(root, Seq("restart", "proxy"))
    ready(page, request)
    assert(request.get(origin + "/me").status() == 200)
    page.navigate(origin + "/auth/logout")
    denied(request.get(origin + "/me", noRedirects()))
    page.navigate(origin)
    assertThat(link(page, "Log in")).isVisible()
    assertThat(link(page, "Log out")).hasCount(0)
    println("PASS session persistence, logout, and anonymous homepage navigation")

    login(page, "demo", "demo-password")
    assert(request.get(origin + "/me").status() == 200)
    page.navigate(origin + "/auth/profile/")
    button(page, "Change password").click()
    page.getByLabel("Current password", new Page.GetByLabelOptions().setExact(true)).fill("demo-password")
    page.getByLabel("New password", new Page.GetByLabelOptions().setExact(true)).fill("Changed-Demo-Password-42!")
    page.getByLabel("Confirm new password", new Page.GetByLabelOptions().setExact(true)).fill("Changed-Demo-Password-42!")
    val dialog = page.getByRole(AriaRole.DIALOG)
    dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Change password").setExact(true)).click()
    assertThat(dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Close").setExact(true))).isVisible()
    Compose.call(root, Seq("restart", "proxy"))
    ready(page, request)
    page.navigate(origin + "/auth/logout")
    login(page, "demo", "demo-password")
    denied(request.get(origin + "/me", noRedirects()))
    login(page, "demo", "Changed-Demo-Password-42!")
    assert(request.get(origin + "/me").status() == 200)
    println("PASS form login without Google; changed password survives restart and initial password stays invalid")

  private def prepare(repo: os.Path, root: os.Path): Unit =
    os.makeDir.all(root / "caddy" / "identities")
    os.makeDir(root / "scripts")
    os.write(root / "caddy" / "Caddyfile", os.read(repo / "caddy" / "Caddyfile").replace("9443", "19443"))
    Seq("caddy/identities/local.caddy", ".env.example", "scripts/init.sh").foreach { file =>
      os.copy(repo / os.RelPath(file), root / os.RelPath(file))
    }
    os.proc("sh", "scripts/init.sh").call(cwd = root, timeout = 10000, stdout = os.Pipe, stderr = os.Pipe)
    os.write(root / "compose.yaml", """services:
      |  proxy:
      |    image: sharaf-deployment-starter-proxy
      |    ports: ["127.0.0.1:19443:19443"]
      |    env_file: .env
      |    volumes: ["./caddy:/etc/caddy:ro", "./data:/data", "./config:/config"]
      |    depends_on: [app, mailpit]
      |  app:
      |    image: sharaf-deployment-starter-app
      |  mailpit:
      |    image: axllent/mailpit:v1.32.0
      |    ports: ["127.0.0.1:18025:8025"]
      |""".stripMargin)

  private def ready(page: Page, request: APIRequestContext): Unit =
    val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30)
    var available = false
    while !available && System.nanoTime() < deadline do
      try available = request.get(origin, RequestOptions.create().setTimeout(1000)).status() == 200
      catch case NonFatal(_) => ()
      if !available then Thread.sleep(250)
    assert(available, "Proxy did not become ready")
    // Chromium on Linux coalesces Compose's interface changes for two seconds.
    if System.getProperty("os.name").toLowerCase.contains("linux") then page.waitForTimeout(3000)

  private def submit(page: Page, button: Locator): Unit =
    var navigated = false
    val listener: java.util.function.Consumer[Frame] = frame =>
      if frame == page.mainFrame() then navigated = true
    page.onFrameNavigated(listener)
    try
      button.click()
      page.waitForCondition(() => navigated)
      page.waitForLoadState()
    finally page.offFrameNavigated(listener)

  private def login(page: Page, username: String, password: String): Unit =
    page.navigate(origin + "/auth/login")
    page.locator("input[name=username]").fill(username)
    submit(page, button(page, "Proceed", exact = false))
    page.locator("input[name=secret]").fill(password)
    submit(page, button(page, "Authenticate"))

  private def link(page: Page, name: String): Locator =
    page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(name).setExact(true))
  private def button(page: Page, name: String, exact: Boolean = true): Locator =
    page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(exact))
  private def noRedirects(): RequestOptions = RequestOptions.create().setMaxRedirects(0)
  private def denied(response: APIResponse): Unit = assert(Set(302, 303, 307).contains(response.status()))
  private def json(response: APIResponse): Map[String, JValue] =
    assert(response.status() == 200, s"Expected JSON response, got ${response.status()}")
    response.text().parseJson[Map[String, JValue]]
  private def users(root: os.Path, name: String): Seq[Map[String, JValue]] =
    val data = Compose.call(root, Seq("exec", "-T", "proxy", "cat", s"/data/authcrunch/$name")).parseJson[Map[String, JValue]]
    val values = data.get("users").map(v => JsonRW[Seq[JValue]].parse("$", v)).getOrElse(Seq.empty)
    values.map(v => JsonRW[Map[String, JValue]].parse("$", v))
