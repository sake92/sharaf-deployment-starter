const accountNavigation = document.getElementById("account-navigation");
const guestNavigation = accountNavigation.cloneNode(true);

function prepareDefaultRedirectLogin() {
  const login = guestNavigation.querySelector("a[data-default-redirect-login]");
  if (!login) return;
  const callback = new URL("/auth/api/cb?defaultRedir=true", window.location.origin);
  const authorization = new URL("/auth/oidc/auth", window.location.origin);
  authorization.search = new URLSearchParams({
    client_id: "auth_internal_client",
    response_type: "none",
    scope: "openid",
    redirect_uri: callback.href,
  });
  login.href = authorization.href;
}

prepareDefaultRedirectLogin();

async function showAccountNavigation() {
  accountNavigation.replaceChildren(
    ...guestNavigation.cloneNode(true).childNodes,
  );
  try {
    const response = await fetch("/auth/api/user/me", {
      credentials: "same-origin",
      cache: "no-store",
      redirect: "manual",
      headers: { Accept: "application/json" },
    });
    if (response.ok) {
      const links = document.getElementById("signed-in-navigation").content;
      accountNavigation.replaceChildren(links.cloneNode(true));
    }
  } catch {
    // Keep the public login links available if the session check cannot finish.
  }
}

showAccountNavigation();
window.addEventListener("pageshow", (event) => {
  if (event.persisted) showAccountNavigation();
});
