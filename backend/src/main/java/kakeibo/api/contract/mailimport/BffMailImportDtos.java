package kakeibo.api.contract.mailimport;

import jakarta.validation.constraints.NotBlank;

/** Contracts exposed only by the authenticated server-to-server Mail Import BFF bridge. */
public final class BffMailImportDtos {
  private BffMailImportDtos() {}

  /** Same-origin browser path containing a short-lived opaque verification capability. */
  public record RedirectPathResponse(@NotBlank String redirectPath) {}
}
