export function navigateToLogin() {
  window.location.assign("/");
}

export function navigateToAuthenticatedApp() {
  window.location.replace("/transactions/new");
}

export function navigateToSessionExpired() {
  window.location.assign("/api/auth/session-expired");
}
