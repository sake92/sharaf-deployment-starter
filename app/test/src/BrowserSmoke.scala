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
    println(s"Isolated registration trial: $root")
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

    link(page, "Log in").click()
    assertThat(page.locator("input[name=username]")).isVisible()
    assertThat(page.locator("#authenticators")).hasCount(0)
    page.screenshot(new Page.ScreenshotOptions().setPath((root / "login.png").toNIO))
    page.navigate(origin)
    println("PASS one directly visible login form, without account-selection buttons")

    request.post(origin + "/auth/register/registered", RequestOptions.create().setForm(
      FormData.create().set("registrant", "x").set("registrant_password", "short").set("registrant_email", "bad")))
    assert(messages(request).isEmpty)
    val (ack, code) = register(page, request, "alice", "alice@example.test", "Alice-Trial-Password-42!")
    login(page, "alice", "Alice-Trial-Password-42!")
    denied(request.get(origin + "/me", noRedirects()))
    page.navigate(ack)
    page.locator("[name=registration_code]").fill("wrongcode")
    submit(page, page.locator("button[type=submit]"))
    login(page, "alice", "Alice-Trial-Password-42!")
    denied(request.get(origin + "/me", noRedirects()))
    // Pending confirmations, as well as accounts, must survive a restart.
    Compose.call(root, Seq("restart", "proxy"))
    ready(page, request)
    page.navigate(ack)
    page.locator("[name=registration_code]").fill(code)
    submit(page, page.locator("button[type=submit]"))
    assert(page.url().contains("/auth/login"))
    assert(Compose.call(root, Seq("exec", "-T", "proxy", "stat", "-c", "%a",
      "/data/authcrunch/sqlite/accounts.db")).trim == "600")
    println("PASS invalid registration, unconfirmed login denied, wrong-code rejection, persistent confirmation")

    login(page, "alice", "wrong-password")
    denied(request.get(origin + "/me", noRedirects()))
    login(page, "alice", "Alice-Trial-Password-42!")
    val identity = json(request.get(origin + "/me", RequestOptions.create()
      .setHeader("X-Token-Subject", "forged").setHeader("X-Token-User-Email", "forged@example.test")))
    assert((identity("email")).asString == "alice@example.test")
    assert((identity("subject")).asString != "forged")
    assert((identity("subject")).asString == "alice")
    val claims = json(request.get(origin + "/auth/whoami?probe=true",
      RequestOptions.create().setHeader("Accept", "application/json")))
    val roles = JsonRW[Seq[String]].parse("$", claims("roles")).toSet
    assert(roles == Set("authp/user", "app/user"))
    page.navigate(origin)
    assertThat(link(page, "Log out")).isVisible()
    assertThat(link(page, "Log in")).hasCount(0)
    assertThat(link(page, "Account settings")).hasCount(0)
    println("PASS immediate confirmed login, authenticated forged-header replacement, account navigation")
    page.screenshot(new Page.ScreenshotOptions().setPath((root / "registered.png").toNIO))

    Compose.call(root, Seq("restart", "proxy"))
    ready(page, request)
    assert(request.get(origin + "/me").status() == 200)
    page.navigate(origin + "/auth/logout")
    denied(request.get(origin + "/me", noRedirects()))
    page.navigate(origin)
    assertThat(link(page, "Log in")).isVisible()
    assertThat(link(page, "Log out")).hasCount(0)
    login(page, "alice", "Alice-Trial-Password-42!")
    assert(request.get(origin + "/me").status() == 200)
    page.navigate(origin + "/auth/logout")
    val replay = request.post(ack, noRedirects().setForm(FormData.create().set("registration_code", code)))
    assert(replay.status() == 200, "A spent confirmation must not redirect to login as a success")
    Seq(("alice", "other@example.test"), ("bob", "alice@example.test")).foreach { (username, email) =>
      val (duplicateAck, duplicateCode) = register(page, request, username, email, "Replacement-Password-42!")
      val response = request.post(duplicateAck,
        noRedirects().setForm(FormData.create().set("registration_code", duplicateCode)))
      assert(response.status() == 200, "Duplicate identities must not be activated")
      login(page, username, "Replacement-Password-42!")
      denied(request.get(origin + "/me", noRedirects()))
    }
    login(page, "alice", "Alice-Trial-Password-42!")
    assert(request.get(origin + "/me").status() == 200)
    page.navigate(origin + "/auth/logout")
    println("PASS account/session persistence, logout, replay and duplicate rejection, original passwords preserved")

  private def prepare(repo: os.Path, root: os.Path): Unit =
    os.makeDir.all(root / "caddy" / "identities")
    os.makeDir(root / "scripts")
    os.write(root / "caddy" / "Caddyfile", os.read(repo / "caddy" / "Caddyfile").replace("9443", "19443"))
    Seq(".env.example", "scripts/init.sh").foreach { file =>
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
    assertThat(page.locator("#authenticators")).hasCount(0)
    assertThat(page.locator("input[name=username]")).isVisible()
    page.locator("input[name=username]").fill(username)
    submit(page, button(page, "Proceed", exact = false))
    page.locator("input[name=secret]").fill(password)
    submit(page, button(page, "Authenticate"))

  private def messages(request: APIRequestContext): Seq[JValue] =
    JsonRW[Seq[JValue]].parse("$", json(request.get(inbox + "/api/v1/messages"))("messages"))

  private def register(page: Page, request: APIRequestContext, username: String,
      email: String, password: String): (String, String) =
    val previous = messages(request).size
    page.navigate(origin)
    link(page, "Create an account").click()
    page.locator("[name=registrant]").fill(username)
    page.locator("[name=registrant_password]").fill(password)
    page.locator("[name=registrant_email]").fill(email)
    page.locator("[name=first_name]").fill("Alice")
    page.locator("[name=last_name]").fill("Trial")
    submit(page, page.locator("button[type=submit]"))
    // SMTP delivery is asynchronous through the durable outbox.
    page.waitForCondition(() => messages(request).size > previous)
    val message = messages(request).head
    val messageId = (JsonRW[Map[String, JValue]].parse("$", message)("ID")).asString
    val html = (json(request.get(inbox + "/api/v1/message/" + messageId))("HTML")).asString
    val ack = """href="([^"]+/register/registered/ack/[A-Za-z0-9]+)""".r
      .findFirstMatchIn(html).get.group(1).replace("&amp;", "&")
    val code = """<b><code>([A-Za-z0-9]+)</code></b>""".r.findFirstMatchIn(html).get.group(1)
    assert(ack.startsWith(origin))
    (ack, code)

  private def link(page: Page, name: String): Locator =
    page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(name).setExact(true))
  private def button(page: Page, name: String, exact: Boolean = true): Locator =
    page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(exact))
  private def noRedirects(): RequestOptions = RequestOptions.create().setMaxRedirects(0)
  private def denied(response: APIResponse): Unit = assert(Set(302, 303, 307).contains(response.status()))
  private def json(response: APIResponse): Map[String, JValue] =
    assert(response.status() == 200, s"Expected JSON response, got ${response.status()}")
    response.text().parseJson[Map[String, JValue]]
