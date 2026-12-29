/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.greluc.krt.profit.basetool.frontend.exchange.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.relay;

import de.greluc.krt.profit.basetool.frontend.exchange.client.ExchangeBackendClient;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ConnectedAppMassChangeRequestDto;
import de.greluc.krt.profit.basetool.frontend.exchange.model.ConnectedAppMassChangeResultDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.IngestHandoffService;
import de.greluc.krt.profit.basetool.frontend.kernel.model.HandoffKind;
import de.greluc.krt.profit.basetool.frontend.kernel.security.CurrentUser;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import jakarta.servlet.http.HttpSession;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/**
 * The confirmation page's requests (REQ-XCH-021, ADR-0110): the script consumes the handoff once,
 * the change set then waits in the {@link HeldMassChangeStore} until the staging lifetime counted
 * from the gateway's staging runs out, for the session that opened it alone, and the browser only
 * ever names it by its handoff id.
 */
@Slf4j
@RestController
@RequestMapping("/connected-apps/confirm")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ConnectedAppsConfirmRelayController {

  /** What the session attributes that hold the id of an opened handoff start with. */
  static final String SESSION_PREFIX = "connectedApps.massChange.";

  private final IngestHandoffService handoffService;
  private final ExchangeBackendClient exchangeClient;
  private final HeldMassChangeStore held;

  /**
   * Consumes the staged change set, keeps it for this session and previews it; a repeated load of a
   * handoff this session already consumed previews the kept change set again.
   *
   * @param ref the handoff id
   * @param principal the member
   * @param session the member's session
   * @return the preview, {@code 404} when the handoff is unknown, expired, consumed by another
   *     session or carries no staging time, or the relayed backend error
   */
  @PostMapping(value = "/load", headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> load(
      @RequestBody @NotNull HandoffRef ref,
      @AuthenticationPrincipal @Nullable OidcUser principal,
      @NotNull HttpSession session) {
    ConnectedAppMassChangeRequestDto request =
        consumeOrKept(CurrentUser.userIdText(principal), ref.handoffId(), session);
    if (request == null) {
      return ResponseEntity.notFound().build();
    }
    return relay(
        log,
        "preview held-back change set (ajax)",
        () -> ResponseEntity.ok(exchangeClient.previewMassChange(request)));
  }

  /**
   * Applies the change set kept for the handoff, once, while its staging lifetime lasts. A {@code
   * 409} of the backend wrote nothing, so the change set stays kept and can be confirmed again.
   *
   * @param ref the handoff id
   * @param principal the member
   * @param session the member's session
   * @return what was applied, {@code 404} when nothing live is kept for the id, or the relayed
   *     backend error
   */
  @PostMapping(value = "/apply", headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> apply(
      @RequestBody @NotNull HandoffRef ref,
      @AuthenticationPrincipal @Nullable OidcUser principal,
      @NotNull HttpSession session) {
    String member = CurrentUser.userIdText(principal);
    ConnectedAppMassChangeRequestDto request = take(member, ref.handoffId(), session);
    if (request == null) {
      return ResponseEntity.notFound().build();
    }
    return relay(
        log,
        "confirm held-back change set (ajax)",
        () -> ResponseEntity.ok(confirm(member, ref.handoffId(), session, request)));
  }

  /**
   * Confirms a taken change set and keeps it again when the backend refuses it with a conflict.
   *
   * @param member the member's subject
   * @param handoffId the handoff id
   * @param session the member's session
   * @param request the change set
   * @return what was applied
   * @throws BackendServiceException when the backend refuses the change set or does not answer
   */
  private @NotNull ConnectedAppMassChangeResultDto confirm(
      @NotNull String member,
      @NotNull String handoffId,
      @NotNull HttpSession session,
      @NotNull ConnectedAppMassChangeRequestDto request) {
    try {
      return exchangeClient.confirmMassChange(request);
    } catch (BackendServiceException refused) {
      SectionFallback.rethrowHandOff(refused);
      if (refused.getStatusCode() == HttpStatus.CONFLICT.value()) {
        keep(member, handoffId, session, request);
      }
      throw refused;
    }
  }

  /**
   * Drops the change set kept for the handoff; nothing is written.
   *
   * @param ref the handoff id
   * @param principal the member
   * @param session the member's session
   * @return {@code 204}
   */
  @PostMapping(value = "/discard", headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Void> discard(
      @RequestBody @NotNull HandoffRef ref,
      @AuthenticationPrincipal @Nullable OidcUser principal,
      @NotNull HttpSession session) {
    take(CurrentUser.userIdText(principal), ref.handoffId(), session);
    return ResponseEntity.noContent().build();
  }

  /**
   * Consumes the staged change set and keeps it for this session, or, when the handoff is already
   * consumed, reads the change set kept for the session that opened it.
   *
   * @param member the member's subject
   * @param handoffId the handoff id
   * @param session the member's session
   * @return the change set, or {@code null} when there is no live one for the id
   */
  private @Nullable ConnectedAppMassChangeRequestDto consumeOrKept(
      @Nullable String member, @Nullable String handoffId, @NotNull HttpSession session) {
    if (member == null || handoffId == null) {
      return null;
    }
    Optional<StagedMassChange> consumed =
        handoffService.consume(member, handoffId, HandoffKind.MASS_CHANGE, StagedMassChange.class);
    if (consumed.isEmpty()) {
      return openedHere(handoffId, session) ? held.read(member, handoffId) : null;
    }
    StagedMassChange staged = consumed.get();
    if (staged.changeSet() == null || staged.stagedAt() == null) {
      return null;
    }
    ConnectedAppMassChangeRequestDto request =
        new ConnectedAppMassChangeRequestDto(
            staged.clientId(),
            staged.installationKey(),
            staged.resource(),
            staged.changeSet().toString(),
            staged.stagedAt(),
            staged.idempotencyKey());
    return keep(member, handoffId, session, request) ? request : null;
  }

  /**
   * Keeps a change set for what is left of its staging lifetime; the session learns the id alone.
   *
   * @param member the member's subject
   * @param handoffId the handoff id
   * @param session the member's session
   * @param request the change set
   * @return whether it is kept; {@code false} when its lifetime has run out
   */
  private boolean keep(
      @NotNull String member,
      @NotNull String handoffId,
      @NotNull HttpSession session,
      @NotNull ConnectedAppMassChangeRequestDto request) {
    boolean kept = held.keep(member, handoffId, request);
    if (kept) {
      session.setAttribute(SESSION_PREFIX + handoffId, handoffId);
    }
    return kept;
  }

  /**
   * Takes the change set this session keeps for a handoff.
   *
   * @param member the member's subject
   * @param handoffId the handoff id
   * @param session the member's session
   * @return the change set, or {@code null} when none is kept for the id or its lifetime ran out
   */
  private @Nullable ConnectedAppMassChangeRequestDto take(
      @Nullable String member, @Nullable String handoffId, @NotNull HttpSession session) {
    if (member == null || handoffId == null || !openedHere(handoffId, session)) {
      return null;
    }
    session.removeAttribute(SESSION_PREFIX + handoffId);
    return held.take(member, handoffId);
  }

  private static boolean openedHere(@NotNull String handoffId, @NotNull HttpSession session) {
    return session.getAttribute(SESSION_PREFIX + handoffId) != null;
  }

  /**
   * A handoff id the page's script sends.
   *
   * @param handoffId the id
   */
  public record HandoffRef(@Nullable String handoffId) {}

  /**
   * A change set the gateway staged, as it stores it.
   *
   * @param clientId the client that sent it
   * @param installationKey the installation that sent it
   * @param resource {@code blueprints}, {@code stock} or {@code ships}
   * @param changeSet the change set as the client sent it
   * @param stagedAt when the gateway staged it
   * @param idempotencyKey the key the client sent it under
   */
  public record StagedMassChange(
      @Nullable String clientId,
      @Nullable String installationKey,
      @Nullable String resource,
      @Nullable JsonNode changeSet,
      @Nullable Instant stagedAt,
      @Nullable String idempotencyKey) {}
}
