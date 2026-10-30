import java.net.{CookieManager, CookiePolicy, URI, URLDecoder, URLEncoder}
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.security.SecureRandom
import javax.net.ssl.{SSLContext, SSLParameters, X509TrustManager}
import java.security.cert.X509Certificate

object DemoSetupRunner:
  private val adminUsername = "auth_admin"
  private val demoPassword = "Demo-Admin-Password-42!"
  private val defaultBaseUrl = "https://localhost:9443/auth"
  private val proxyAuthDomain = "localhost:9443/*"

  def run(): Unit =
    val baseUrl = sys.env.getOrElse("VOIDAUTH_BASE_URL", defaultBaseUrl).stripSuffix("/")
    var client = newClient()
    val (userId, challenge) = resetChallenge()
    resetPassword(client, baseUrl, userId, challenge)
    login(client, baseUrl)
    val created = ensureProxyAuth(client, baseUrl)
    if created then
      restartVoidAuth()
      client = newClient()
      waitForAuth(client, baseUrl)
      login(client, baseUrl)
    checkProtectedMe(client, baseUrl)
    println("Demo admin password reset, ProxyAuth setup, and /me HTTP check passed.")

  private def resetChallenge(): (String, String) =
    val command = Seq("docker", "compose", "exec", "-T", "voidauth", "node", "./dist/index.mjs",
      "user", "password-reset", adminUsername)
    val output = runCommand(command)
    val link = raw"https?://\S+".r.findFirstIn(output).getOrElse(fail("VoidAuth did not return a reset link"))
    val query = Option(URI.create(link).getRawQuery).getOrElse(fail("Reset link has no query"))
    val fields = query.split('&').iterator.map { pair =>
      val parts = pair.split("=", 2)
      val value = if parts.length == 2 then URLDecoder.decode(parts(1), StandardCharsets.UTF_8) else ""
      parts(0) -> value
    }.toMap
    val userId = fields.get("id").orElse(fields.get("userId")).filter(_.nonEmpty)
      .getOrElse(fail("Reset link has no user id"))
    val challenge = fields.get("challenge").filter(_.nonEmpty)
      .getOrElse(fail("Reset link has no challenge"))
    userId -> challenge

  private def resetPassword(client: HttpClient, baseUrl: String, userId: String, challenge: String): Unit =
    val body = s"{\"userId\":${json(userId)},\"challenge\":${json(challenge)},\"newPassword\":${json(demoPassword)}}"
    val request = HttpRequest.newBuilder(URI.create(s"$baseUrl/api/public/reset_password"))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(body))
      .build()
    val response = client.send(request, HttpResponse.BodyHandlers.ofString())
    requireStatus(response, Set(200), "password reset")

  private def login(client: HttpClient, baseUrl: String): Unit =
    val callback = s"$baseUrl/api/cb?defaultRedir=true"
    val authorization = s"$baseUrl/oidc/auth?client_id=auth_internal_client&response_type=none&scope=openid" +
      s"&redirect_uri=${encode(callback)}"
    val start = client.send(get(URI.create(authorization)), HttpResponse.BodyHandlers.ofString())
    requireStatus(start, Set(302, 303), "OIDC login start")

    val loginBody = s"{\"input\":${json(adminUsername)},\"password\":${json(demoPassword)},\"remember\":false}"
    val loginRequest = HttpRequest.newBuilder(URI.create(s"$baseUrl/api/interaction/login"))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(loginBody))
      .build()
    val loginResponse = client.send(loginRequest, HttpResponse.BodyHandlers.ofString())
    requireStatus(loginResponse, Set(200), "login submission")
    val location = raw""""location"\s*:\s*"([^"]+)"""".r.findFirstMatchIn(loginResponse.body())
      .map(_.group(1)).getOrElse(fail("VoidAuth login returned no success location"))
    val callbackResponse = followRedirects(client, URI.create(baseUrl + "/").resolve(location))
    requireStatus(callbackResponse, Set(200, 301, 302, 303, 307, 308), "login callback")

    val userResponse = client.send(get(URI.create(s"$baseUrl/api/user/me")), HttpResponse.BodyHandlers.ofString())
    requireStatus(userResponse, Set(200), "authenticated user check")

  private def ensureProxyAuth(client: HttpClient, baseUrl: String): Boolean =
    val listRequest = get(URI.create(s"$baseUrl/api/admin/proxyauths"))
    val listResponse = client.send(listRequest, HttpResponse.BodyHandlers.ofString())
    requireStatus(listResponse, Set(200), "ProxyAuth list")
    val existing = raw""""domain"\s*:\s*"localhost:9443/\*"""".r.findFirstIn(listResponse.body()).nonEmpty
    if existing then false
    else
      val body = s"{\"domain\":${json(proxyAuthDomain)},\"groups\":[],\"maxSessionLength\":null,\"mfaRequired\":false}"
      val request = HttpRequest.newBuilder(URI.create(s"$baseUrl/api/admin/proxyauth"))
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(body))
        .build()
      val response = client.send(request, HttpResponse.BodyHandlers.ofString())
      requireStatus(response, Set(200), "ProxyAuth upsert")
      true

  private def restartVoidAuth(): Unit =
    runCommand(Seq("docker", "compose", "restart", "voidauth"))

  private def checkProtectedMe(client: HttpClient, baseUrl: String): Unit =
    val origin = URI.create(baseUrl).resolve("/")
    val response = client.send(get(origin.resolve("me")), HttpResponse.BodyHandlers.ofString())
    requireStatus(response, Set(200), "protected /me")

  private def waitForAuth(client: HttpClient, baseUrl: String): Unit =
    val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30)
    var ready = false
    while !ready && System.nanoTime() < deadline do
      try
        val response = client.send(get(URI.create(s"$baseUrl/api/public/config")), HttpResponse.BodyHandlers.ofString())
        ready = response.statusCode() == 200
      catch case _: Exception => ()
      if !ready then Thread.sleep(250)
    if !ready then fail("VoidAuth did not become ready after restart")

  private def followRedirects(client: HttpClient, initial: URI): HttpResponse[String] =
    var current = initial
    var response = client.send(get(current), HttpResponse.BodyHandlers.ofString())
    var redirects = 0
    while Set(301, 302, 303, 307, 308).contains(response.statusCode()) && redirects < 8 do
      val location = response.headers().firstValue("location")
      if location.isPresent then
        current = current.resolve(location.get)
        response = client.send(get(current), HttpResponse.BodyHandlers.ofString())
        redirects += 1
      else redirects = 8
    response

  private def get(uri: URI): HttpRequest = HttpRequest.newBuilder(uri).GET().build()

  private def newClient(): HttpClient =
    val trustAll = new X509TrustManager:
      def getAcceptedIssuers(): Array[X509Certificate] = Array.empty
      def checkClientTrusted(chain: Array[X509Certificate], authType: String): Unit = ()
      def checkServerTrusted(chain: Array[X509Certificate], authType: String): Unit = ()
    val sslContext = SSLContext.getInstance("TLS")
    sslContext.init(null, Array(trustAll), new SecureRandom())
    val sslParameters = new SSLParameters()
    sslParameters.setEndpointIdentificationAlgorithm("")
    val cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL)
    HttpClient.newBuilder()
      .sslContext(sslContext)
      .sslParameters(sslParameters)
      .cookieHandler(cookies)
      .followRedirects(HttpClient.Redirect.NEVER)
      .build()

  private def runCommand(command: Seq[String]): String =
    val process = new ProcessBuilder(command*).redirectErrorStream(true).start()
    val output = String(process.getInputStream.readAllBytes(), StandardCharsets.UTF_8)
    if process.waitFor() != 0 then fail("VoidAuth password-reset CLI failed")
    output

  private def requireStatus(response: HttpResponse[String], expected: Set[Int], action: String): Unit =
    if !expected.contains(response.statusCode()) then fail(s"$action returned HTTP ${response.statusCode()}")

  private def encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8)

  private def json(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

  private def fail(message: String): Nothing = throw new RuntimeException(message)

@main def demoSetup(): Unit = DemoSetupRunner.run()
