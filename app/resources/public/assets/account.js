const accountNavigation = document.getElementById("account-navigation");
const guestNavigation = accountNavigation.cloneNode(true);

async function showAccountNavigation() {
  accountNavigation.replaceChildren(
    ...guestNavigation.cloneNode(true).childNodes,
  );
  try {
    const response = await fetch("/auth/whoami?probe=true", {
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
