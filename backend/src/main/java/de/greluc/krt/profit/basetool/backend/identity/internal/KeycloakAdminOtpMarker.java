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

package de.greluc.krt.profit.basetool.backend.identity.internal;

import de.greluc.krt.profit.basetool.backend.identity.api.AdminOtpMarker;
import de.greluc.krt.profit.basetool.backend.identity.api.IdentityMetricNames;
import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakService;
import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakSyncProperties;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.events.UserRolesChangedEvent;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Maps the realm role {@value #MARKER_ROLE}, the condition of the admin OTP flows, to the holders
 * of the Basetool's Admin (REQ-SEC-082, ADR-0355): after every committed role change it maps the
 * role to the member or removes it, and after every roster sync it maps it to every Admin holder
 * who lacks it.
 *
 * <p>Calls go through {@link KeycloakService} with the {@code backend-service} account's {@code
 * view-users} and {@code manage-users} roles. Nothing is written while the Keycloak sync is
 * disabled. A failed call is logged and counted under {@link
 * IdentityMetricNames#ADMIN_OTP_MARKER_WRITES}; the next sync maps a marker an admin still lacks.
 */
@Component
@Slf4j
public class KeycloakAdminOtpMarker implements AdminOtpMarker {

  /** The realm role whose holders the admin OTP flows ask for a second factor. */
  static final String MARKER_ROLE = "Admin";

  private final KeycloakService keycloakService;
  private final KeycloakSyncProperties syncProperties;
  private final UserRepository userRepository;
  private final MeterRegistry meterRegistry;

  /** Admin holders the last reconciliation could not map the marker to, published as a gauge. */
  private final AtomicInteger lastDrift = new AtomicInteger();

  /** What bringing one account's marker in step did. */
  private enum Adjustment {
    /** The account was in step already; nothing was written. */
    UNCHANGED,
    /** Keycloak mapped or removed the marker. */
    CHANGED,
    /** A Keycloak call failed; the account may still be out of step. */
    FAILED
  }

  /**
   * Wires the collaborators and registers the {@link IdentityMetricNames#ADMIN_OTP_MARKER_DRIFT}
   * gauge.
   *
   * @param keycloakService the Keycloak Admin API client
   * @param syncProperties whether the Keycloak sync, and with it every Admin API write, is enabled
   * @param userRepository reads the Basetool's Admin holders
   * @param meterRegistry the registry the write counter and drift gauge bind to
   */
  public KeycloakAdminOtpMarker(
      @NotNull KeycloakService keycloakService,
      @NotNull KeycloakSyncProperties syncProperties,
      @NotNull UserRepository userRepository,
      @NotNull MeterRegistry meterRegistry) {
    this.keycloakService = keycloakService;
    this.syncProperties = syncProperties;
    this.userRepository = userRepository;
    this.meterRegistry = meterRegistry;
    meterRegistry.gauge(IdentityMetricNames.ADMIN_OTP_MARKER_DRIFT, lastDrift);
  }

  /**
   * Brings one member's marker in line with their committed role set.
   *
   * @param event the committed role change
   */
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void onRolesChanged(@NotNull UserRolesChangedEvent event) {
    if (!syncProperties.enabled()) {
      return;
    }
    UUID userId = event.userId();
    adjust(userId, userRepository.hasAnyRoleCode(userId, List.of(Roles.ADMIN)));
  }

  @Override
  public void reconcileAll() {
    if (!syncProperties.enabled()) {
      return;
    }
    int mapped = 0;
    int unrepaired = 0;
    for (UUID adminId : userRepository.findUserIdsByRoleCode(Roles.ADMIN)) {
      Adjustment adjustment = adjust(adminId, true);
      if (adjustment == Adjustment.CHANGED) {
        mapped++;
      } else if (adjustment == Adjustment.FAILED) {
        unrepaired++;
      }
    }
    lastDrift.set(unrepaired);
    if (mapped > 0) {
      log.warn(
          "Admin-OTP marker reconcile mapped realm role {} to {} admin(s) who lacked it",
          MARKER_ROLE,
          mapped);
    }
  }

  /**
   * Maps or removes the marker for one member and counts the outcome as {@code success} when the
   * member is in step afterwards; a failure is logged, not thrown.
   *
   * @param userId the member, whose Keycloak id equals the Basetool's
   * @param admin {@code true} to map the marker, {@code false} to remove it
   * @return what the adjustment did
   */
  private Adjustment adjust(@NotNull UUID userId, boolean admin) {
    String action =
        admin ? IdentityMetricNames.MARKER_ACTION_GRANT : IdentityMetricNames.MARKER_ACTION_REVOKE;
    Adjustment adjustment;
    try {
      boolean changed =
          admin
              ? keycloakService.grantRealmRole(userId, MARKER_ROLE)
              : keycloakService.revokeRealmRole(userId, MARKER_ROLE);
      adjustment = changed ? Adjustment.CHANGED : Adjustment.UNCHANGED;
    } catch (RuntimeException e) {
      adjustment = Adjustment.FAILED;
      log.warn(
          "Admin-OTP marker {} for account {} failed ({})",
          action,
          userId,
          e.getClass().getSimpleName());
    }
    meterRegistry
        .counter(
            IdentityMetricNames.ADMIN_OTP_MARKER_WRITES,
            IdentityMetricNames.TAG_ACTION,
            action,
            IdentityMetricNames.TAG_OUTCOME,
            adjustment == Adjustment.FAILED
                ? IdentityMetricNames.MARKER_OUTCOME_FAILURE
                : IdentityMetricNames.MARKER_OUTCOME_SUCCESS)
        .increment();
    return adjustment;
  }
}
