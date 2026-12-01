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

package de.greluc.krt.profit.basetool.frontend.joborder.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.withBackendStatus;

import de.greluc.krt.profit.basetool.frontend.joborder.client.JobOrderMoneyBackendClient;
import de.greluc.krt.profit.basetool.frontend.joborder.model.OrderMoneyDraft;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Stages and retrieves exact money command terms for the signed-in order workspace. */
@RestController
@RequestMapping("/orders/{id}/money/draft")
@PreAuthorize("isAuthenticated()")
@RequiredArgsConstructor
public class OrderMoneyDraftController {

  private final OrderMoneyDraftStore drafts;
  private final JobOrderMoneyBackendClient money;

  /**
   * Stages a command only for an accessible money order with an empty recovery slot.
   *
   * @param id the money order
   * @param draft the original terms and staging identity
   * @param session the active login session
   * @param member the authenticated account
   * @return creation or a conflict with the outstanding draft
   */
  @PostMapping
  public ResponseEntity<Void> stage(
      @PathVariable UUID id,
      @Valid @RequestBody OrderMoneyDraft draft,
      @NotNull HttpSession session,
      @AuthenticationPrincipal @NotNull OidcUser member) {
    withBackendStatus(() -> money.view(id));
    boolean staged = drafts.stage(drafts.key(session.getId(), member.getSubject(), id), draft);
    return ResponseEntity.status(staged ? HttpStatus.CREATED : HttpStatus.CONFLICT).build();
  }

  /**
   * Reads this login's unexpired submission under current order access.
   *
   * @param id the money order
   * @param session the active login session
   * @param member the authenticated account
   * @return the draft or an empty response
   */
  @GetMapping
  public ResponseEntity<OrderMoneyDraft> read(
      @PathVariable UUID id,
      @NotNull HttpSession session,
      @AuthenticationPrincipal @NotNull OidcUser member) {
    OrderMoneyDraft draft = drafts.read(drafts.key(session.getId(), member.getSubject(), id));
    if (draft == null) {
      return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
    withBackendStatus(() -> money.view(id));
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(draft);
  }

  /**
   * Removes the resolved staging attempt if it still owns the slot.
   *
   * @param id the money order
   * @param reference the staging identity
   * @param session the active login session
   * @param member the authenticated account
   * @return success or a missing attempt
   */
  @DeleteMapping("/{reference}")
  public ResponseEntity<Void> forget(
      @PathVariable UUID id,
      @PathVariable UUID reference,
      @NotNull HttpSession session,
      @AuthenticationPrincipal @NotNull OidcUser member) {
    return drafts.forget(drafts.key(session.getId(), member.getSubject(), id), reference)
        ? ResponseEntity.noContent().build()
        : ResponseEntity.notFound().build();
  }
}
