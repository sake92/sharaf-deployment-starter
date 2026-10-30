package starter

private[starter] object Compose:
  def call(root: os.Path, arguments: Seq[String], input: String = ""): String =
    val command = Seq("docker", "compose") ++ arguments
    val result = os.proc(command).call(cwd = root, stdin = input, stdout = os.Pipe,
      stderr = os.Pipe, timeout = 60000, check = false)
    // Account databases travel over stdin/stdout; never include them in errors.
    require(result.exitCode == 0, s"Docker Compose ${arguments.head} failed (exit ${result.exitCode})")
    result.out.text()
