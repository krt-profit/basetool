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

package de.greluc.krt.profit.basetool.backend.bank.internal;

import de.greluc.krt.profit.basetool.backend.bank.api.BankActor;
import de.greluc.krt.profit.basetool.backend.bank.api.BankActors;
import de.greluc.krt.profit.basetool.backend.kernel.RequestMemo;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The web side of the bank's actor: the {@link BankActor} of the request's authenticated member,
 * read once per request and member through {@link BankActors}, without a stored Admin role the
 * token withholds (REQ-SEC-082). Knows who calls, never what they may do.
 */
@Component
@RequiredArgsConstructor
public class BankCaller {

  /** Request memo of the actors read in this request, keyed by member id. */
  private static final RequestMemo.Key<Map<UUID, BankActor>> CACHE_KEY_ACTORS =
      RequestMemo.Key.of(BankCaller.class, "actors");

  private final AuthHelperService authHelperService;
  private final BankActors bankActors;

  /**
   * The actor of the current request.
   *
   * @return the authenticated member's actor, or {@link BankActor#NOBODY} without one
   */
  @NotNull
  public BankActor actor() {
    return authHelperService.currentUserId().map(this::actorOf).orElse(BankActor.NOBODY);
  }

  /**
   * The member id of the current request, for a decision that needs no more than who calls.
   *
   * @return the authenticated member's id, or {@code null} without one
   */
  @Nullable
  public UUID userId() {
    return authHelperService.currentUserId().orElse(null);
  }

  /**
   * Reads a member's actor afresh, past the request memo, for a decision after a resource wait.
   *
   * <p>The member's stored {@code ADMIN} role does not count when they are the caller and the
   * request's token withholds it for want of an attested second factor (REQ-SEC-082).
   *
   * @param userId the member
   * @return the member's actor as this request may act for them
   */
  @NotNull
  public BankActor freshActorOf(@NotNull UUID userId) {
    boolean adminWithheld =
        authHelperService.adminSecondFactorRequired() && userId.equals(userId());
    return bankActors.ofCaller(userId, adminWithheld);
  }

  /**
   * The memoised actor of one member.
   *
   * @param userId the member
   * @return the member's actor
   */
  @NotNull
  private BankActor actorOf(@NotNull UUID userId) {
    Map<UUID, BankActor> memo = RequestMemo.getIfBound(CACHE_KEY_ACTORS, HashMap::new);
    return memo == null ? freshActorOf(userId) : memo.computeIfAbsent(userId, this::freshActorOf);
  }
}
