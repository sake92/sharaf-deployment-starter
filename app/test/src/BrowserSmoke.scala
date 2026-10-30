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
  private val userPassword = "Alice-Trial-Password-42!"
  private val resetPassword = "Alice-Reset-Password-99!"

  def main(args: Array[String]): Unit =
    val repo = os.pwd / os.up
    os.makeDir.all(repo / "data")
    val root = os.temp.dir(dir = repo / "data", prefix = "registration-smoke-", deleteOnExit = false)
    println(s"Isolated VoidAuth trial: $root")
    try
      prepare(repo, root)
      Compose.call(root, Seq("up", "-d"))
      val driver = new Playwright.CreateOptions().setEnv(
        java.util.Map.of("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1"))
      Using.resource(Playwright.create(driver)) { playwright =>
        val options = new BrowserType.LaunchOptions().setHeadless(true)
        sys.env.get("BROWSER_EXECUTABLE").foreach(path => options.setExecutablePath(Paths.get(path)))
        Using.resource(playwright.chromium().launch(options)) { browser =>
          Using.resource(browser.newContext(new Browser.NewContextOptions().setIgnoreHTTPSErrors(true))) { adminContext =>
            bootstrapVoidAuth(adminContext, root)
          }
          Using.resource(browser.newContext(new Browser.NewContextOptions().setIgnoreHTTPSErrors(true))) { context =>
            check(context, root)
          }
        }
      }
      println(s"PASS VoidAuth local login, signup, email verification, reset boundary, and persistence trial: $root")
    finally Compose.call(root, Seq("down"))

  private def bootstrapVoidAuth(context: BrowserContext, root: os.Path): Unit =
    val page = context.newPage()
    ready(page, context.request())
    val missingDomain = context.request().get(origin + "/me", noRedirects())
    assert(missingDomain.status() == 302)
    assert(missingDomain.headers().get("location").contains("proxyauth_domain_no_match"))
    println("PASS missing ProxyAuth domain is rejected before bootstrap")
    val resetUrl = waitForAdminReset(root)
    page.navigate(resetUrl)
    setPassword(page, 0, "Admin-Trial-Password-42!")
    setPassword(page, 1, "Admin-Trial-Password-42!")
    submit(page)
    page.waitForTimeout(500)

    page.navigate(origin + "/auth/login")
    login(page, "auth_admin", "Admin-Trial-Password-42!")
    page.navigate(origin + "/auth/admin/domain")
    page.waitForTimeout(1000)
    setInput(page, "domain", "localhost:19443/*")
    submit(page)
    page.waitForTimeout(500)
    val domains = context.request().get(origin + "/auth/api/admin/proxyauths")
    assert(domains.status() == 200, s"Expected authenticated ProxyAuth admin API, got ${domains.status()}")
    assert(domains.text().contains("localhost:19443/*"), s"ProxyAuth domain was not persisted: ${domains.text()}")
    context.clearCookies()
    page.evaluate("() => { localStorage.clear(); sessionStorage.clear(); }")
    println("PASS VoidAuth bootstrap and all-user ProxyAuth domain")

  private def check(context: BrowserContext, root: os.Path): Unit =
    val page = context.newPage()
    val request = context.request()
    ready(page, request)
    assert(page.navigate(origin).status() == 200)
    println(s"Public page URL: ${page.url()} title=${page.title()}")
    assertThat(page.locator("#account-navigation a[data-default-redirect-login]")).isVisible()
    assertThat(page.locator("#account-navigation a[href='/auth/register']")).isVisible()
    assertThat(page.locator("#account-navigation a[href='/auth/logout']")).hasCount(0)
    page.screenshot(new Page.ScreenshotOptions().setPath((root / "home.png").toNIO))
    println("PASS public homepage and assets")

    denied(request.get(origin + "/me", noRedirects()))
    denied(request.get(origin + "/me", noRedirects().setHeader("Remote-User", "forged")))
    denied(request.get(origin + "/me", noRedirects().setHeader("Remote-Email", "forged@example.test")))
    println("PASS anonymous, forged Remote-* headers, and denied access")

    val previous = messages(request).size
    page.navigate(origin + "/auth/register")
    setInput(page, "username", "alice")
    setInput(page, "email", "alice@example.test")
    setInput(page, "name", "Alice Trial")
    setPassword(page, 0, userPassword)
    submit(page)
    page.waitForCondition(() => messages(request).size > previous)
    val verifyUrl = verificationUrl(request)
    assert(request.get(origin + "/me", noRedirects()).status() != 200)
    page.navigate(verifyUrl)
    page.waitForTimeout(500)
    println("PASS signup email delivery and activation link")
    authenticatedChecks(context.browser(), root)


  private def authenticatedChecks(browser: Browser, root: os.Path): Unit =
    Using.resource(browser.newContext(new Browser.NewContextOptions().setIgnoreHTTPSErrors(true))) { context =>
      val page = context.newPage()
      val request = context.request()
      ready(page, request)
      login(page, "alice", userPassword)
      assert(page.url() == origin + "/", s"Expected homepage after registered-user login, got ${page.url()}")
      val identity = json(request.get(origin + "/me", RequestOptions.create()
        .setHeader("Remote-User", "forged")
        .setHeader("Remote-Email", "forged@example.test")))
      assert((identity("username")).asString == "alice")
      assert((identity("email")).asString == "alice@example.test")
      println("PASS authenticated identity replacement and optional-field forwarding")

      clearBrowserState(context, page)
      val resetBefore = messages(request).size
      page.navigate(origin + "/auth/forgot_password")
      setEmailOrUsername(page, "alice@example.test")
      submit(page)
      page.waitForCondition(() => messages(request).size > resetBefore)
      val resetUrl = passwordResetUrl(request)
      page.navigate(resetUrl)
      setPassword(page, 0, resetPassword)
      setPassword(page, 1, resetPassword)
      submit(page)
      page.waitForTimeout(500)
      println("PASS registered-user email password reset")

      clearBrowserState(context, page)
      login(page, "alice", userPassword)
      denied(request.get(origin + "/me", noRedirects()))
      clearBrowserState(context, page)
      login(page, "alice", resetPassword)
      assert(request.get(origin + "/me").status() == 200)
      println("PASS old-password rejection and new-password login")

      Compose.call(root, Seq("restart", "proxy", "voidauth"))
      ready(page, request)
      val postRestart = request.get(origin + "/me", noRedirects())
      assert(postRestart.status() == 200, s"Expected the active session to persist across restart, got ${postRestart.status()}")
      println("PASS session persistence across proxy and VoidAuth restart")
      clearBrowserState(context, page)
      login(page, "alice", resetPassword)
      val persistedIdentity = json(request.get(origin + "/me"))
      assert((persistedIdentity("username")).asString == "alice")
      println("PASS SQLite account persistence across restart")

      page.navigate(origin + "/auth/logout")
      page.waitForTimeout(500)
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Yes").setExact(true)).click()
      page.waitForTimeout(500)
      denied(request.get(origin + "/me", noRedirects()))
      println("PASS logout")

      Compose.call(root, Seq("stop", "voidauth"))
      val unavailable = request.get(origin + "/me", noRedirects())
      assert(Set(502, 503).contains(unavailable.status()), s"Expected auth failure to fail closed, got ${unavailable.status()}")
      Compose.call(root, Seq("up", "-d", "voidauth"))
      ready(page, request)
      println("PASS unavailable auth fails closed")
    }

  private def clearBrowserState(context: BrowserContext, page: Page): Unit =
    context.clearCookies()
    page.evaluate("() => { localStorage.clear(); sessionStorage.clear(); }")

  private def prepare(repo: os.Path, root: os.Path): Unit =
    os.makeDir.all(root / "caddy")
    os.makeDir.all(root / "voidauth")
    os.copy(repo / "caddy" / "Caddyfile", root / "caddy" / "Caddyfile")
    os.write.over(root / "caddy" / "Caddyfile", os.read(root / "caddy" / "Caddyfile").replace("9443", "19443"))
    os.copy(repo / "voidauth" / ".env.example", root / "voidauth" / ".env.example")
    os.copy(repo / "voidauth" / "init.sh", root / "voidauth" / "init.sh")
    os.proc("sh", "voidauth/init.sh").call(cwd = root, timeout = 10000, stdout = os.Pipe, stderr = os.Pipe)
    os.write(root / "compose.yaml", """services:
      |  proxy:
      |    image: sharaf-deployment-starter-proxy
      |    ports: ["127.0.0.1:19443:19443"]
      |    volumes: ["./caddy:/etc/caddy:ro", "./caddy/data:/data", "./caddy/config:/config"]
      |    depends_on: [app, voidauth]
      |    networks:
      |      internal:
      |        ipv4_address: 172.31.42.2
      |  app:
      |    image: sharaf-deployment-starter-app
      |    networks:
      |      internal:
      |        ipv4_address: 172.31.42.3
      |  voidauth:
      |    image: voidauth/voidauth:1.17.1
      |    env_file: .env
      |    environment:
      |      APP_URL: https://localhost:19443/auth
      |      DEFAULT_REDIRECT: https://localhost:19443/
      |      APP_TITLE: Sharaf deployment starter
      |      STORAGE_KEY: ${VOIDAUTH_STORAGE_KEY}
      |      DB_ADAPTER: sqlite
      |      SIGNUP: "true"
      |      SIGNUP_REQUIRES_APPROVAL: "false"
      |      EMAIL_VERIFICATION: "true"
      |      SMTP_HOST: mailpit
      |      SMTP_PORT: "1025"
      |      SMTP_NOAUTH: "true"
      |      SMTP_FROM: noreply@example.test
      |      TRUSTED_PROXIES: 172.31.42.2/32
      |    volumes: ["./voidauth/data:/app/db", "./voidauth/config:/app/config"]
      |    depends_on: [mailpit]
      |    networks:
      |      internal:
      |        ipv4_address: 172.31.42.4
      |  mailpit:
      |    image: axllent/mailpit:v1.32.0
      |    ports: ["127.0.0.1:18025:8025"]
      |    environment: { MP_DATABASE: /data/mailpit.db }
      |    volumes: ["./voidauth/data/mailpit:/data"]
      |    networks:
      |      internal:
      |        ipv4_address: 172.31.42.5
      |networks:
      |  internal:
      |    ipam:
      |      config:
      |        - subnet: 172.31.42.0/24
      |""".stripMargin)

  private def waitForAdminReset(root: os.Path): String =
    val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(60)
    val pattern = "https://localhost:19443/auth/reset_password\\?id=[^\\s]+".r
    var result: Option[String] = None
    while result.isEmpty && System.nanoTime() < deadline do
      val logs = Compose.call(root, Seq("logs", "--no-color", "voidauth"))
      result = pattern.findFirstIn(logs)
      if result.isEmpty then Thread.sleep(500)
    assert(result.nonEmpty, "VoidAuth did not print its initial admin reset URL")
    result.get

  private def verificationUrl(request: APIRequestContext): String =
    mailLink(request, "verify_email", "verification")

  private def passwordResetUrl(request: APIRequestContext): String =
    mailLink(request, "reset_password", "password-reset")

  private def mailLink(request: APIRequestContext, path: String, label: String): String =
    val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30)
    val pattern = s"https://localhost:19443/auth/$path[^\\\" ]+".r
    var result: Option[String] = None
    while result.isEmpty && System.nanoTime() < deadline do
      result = messages(request).iterator.flatMap { entry =>
        val id = (JsonRW[Map[String, JValue]].parse("$", entry)("ID")).asString
        val html = (json(request.get(inbox + "/api/v1/message/" + id))("HTML")).asString
        pattern.findFirstIn(html).map(_.replace("&amp;", "&")).toSeq
      }.toSeq.headOption
      if result.isEmpty then Thread.sleep(250)
    assert(result.nonEmpty, s"Mailpit did not contain a VoidAuth $label link")
    result.get

  private def messages(request: APIRequestContext): Seq[JValue] =
    JsonRW[Seq[JValue]].parse("$", json(request.get(inbox + "/api/v1/messages"))("messages"))

  private def ready(page: Page, request: APIRequestContext): Unit =
    val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(60)
    var available = false
    while !available && System.nanoTime() < deadline do
      try
        val appReady = request.get(origin, RequestOptions.create().setTimeout(1000)).status() == 200
        val authReady = request.get(origin + "/auth/api/public/config", RequestOptions.create().setTimeout(1000)).status() == 200
        available = appReady && authReady
      catch case NonFatal(_) => ()
      if !available then Thread.sleep(250)
    assert(available, "Proxy did not become ready")
    page.waitForTimeout(1000)

  private def login(page: Page, username: String, password: String): Unit =
    page.navigate(origin)
    page.locator("#account-navigation a[data-default-redirect-login]").click()
    setInput(page, "email", username)
    setPassword(page, 0, password)
    submit(page)
    page.waitForTimeout(500)
    val skipPasskey = page.getByRole(AriaRole.BUTTON,
      new Page.GetByRoleOptions().setName("Skip").setExact(true))
    if skipPasskey.count() > 0 then
      skipPasskey.click()
      page.waitForTimeout(500)

  private def submit(page: Page): Unit =
    page.locator("button[type=submit]").click()
    page.waitForTimeout(500)

  private def setInput(page: Page, name: String, value: String): Unit =
    val field = page.locator(s"input[formcontrolname=$name], input[name=$name], input#$name").first()
    field.waitFor()
    field.fill(value)

  private def setEmailOrUsername(page: Page, value: String): Unit =
    val field = page.locator("input").first()
    field.waitFor()
    field.fill(value)

  private def setPassword(page: Page, index: Int, value: String): Unit =
    page.locator("input[type=password]").nth(index).fill(value)

  private def noRedirects(): RequestOptions = RequestOptions.create().setMaxRedirects(0)

  private def denied(response: APIResponse): Unit =
    assert(Set(302, 303, 307, 401, 403).contains(response.status()), s"Expected denied request, got ${response.status()}")

  private def json(response: APIResponse): Map[String, JValue] =
    assert(response.status() == 200, s"Expected JSON response, got ${response.status()}")
    response.text().parseJson[Map[String, JValue]]
