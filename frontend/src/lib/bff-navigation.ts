export function navigateToLogin() {
  window.location.assign("/");
}

export function navigateToSessionExpired() {
  window.location.assign("/api/auth/session-expired");
}
