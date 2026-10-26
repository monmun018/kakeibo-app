package kakeibo.api.controller;

import kakeibo.contexts.ledger.finance.application.FinanceCommand;
import kakeibo.contexts.ledger.finance.application.FinanceRepository.Receipt;
import kakeibo.contexts.ledger.finance.application.FinanceService;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Authenticated delivery boundary for explicit financial commands and monetary previews. */
@RestController
@RequestMapping("/finance")
public class FinanceController {
  private final FinanceService service;

  /** Uses only the authenticated principal as the financial-data owner. */
  public FinanceController(FinanceService service) {
    this.service = service;
  }

  /** Returns the current owner's financial positions and review checkpoints. */
  @GetMapping
  public FinanceService.Summary summary(@AuthenticationPrincipal UserPrincipal principal) {
    return service.summary(principal.id());
  }

  /** Produces a revision-bound preview; no money is moved. */
  @PostMapping("/preview/{action}")
  public FinanceService.Preview preview(
      @AuthenticationPrincipal UserPrincipal principal,
      @PathVariable String action,
      @RequestBody FinanceCommand command) {
    return service.preview(principal.id(), action, command);
  }

  /** Commits one supported action atomically and returns its replayable receipt. */
  @kakeibo.platform.observability.MutationAction("finance.execute")
  @PostMapping("/{action}")
  public Receipt execute(
      @AuthenticationPrincipal UserPrincipal principal,
      @PathVariable String action,
      @RequestBody FinanceCommand command) {
    return service.execute(principal.id(), action, command);
  }
}
