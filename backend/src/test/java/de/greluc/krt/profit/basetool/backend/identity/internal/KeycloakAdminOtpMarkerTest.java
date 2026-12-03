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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.identity.api.IdentityMetricNames;
import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakService;
import de.greluc.krt.profit.basetool.backend.identity.api.KeycloakSyncProperties;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.events.UserRolesChangedEvent;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit tests for {@link KeycloakAdminOtpMarker}: the realm role that conditions the admin OTP
 * follows a member's Admin after a role change, every Admin holder gets it after a roster sync, a
 * failed Keycloak call is counted instead of thrown, and nothing is written while the sync is
 * disabled (REQ-SEC-082).
 */
@ExtendWith(MockitoExtension.class)
class KeycloakAdminOtpMarkerTest {

  private static final UUID ADMIN = UUID.fromString("00000000-0000-0000-0000-00000000a001");
  private static final UUID MEMBER = UUID.fromString("00000000-0000-0000-0000-00000000a002");
  private static final UUID SECOND_ADMIN = UUID.fromString("00000000-0000-0000-0000-00000000a003");

  @Mock private KeycloakService keycloakService;
  @Mock private UserRepository userRepository;

  private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

  private KeycloakAdminOtpMarker marker;

  @BeforeEach
  void setUp() {
    marker = markerWithSync(true);
  }

  @Test
  void aRoleChangeOfAnAdminMapsTheMarker() {
    when(userRepository.hasAnyRoleCode(ADMIN, List.of(Roles.ADMIN))).thenReturn(true);

    marker.onRolesChanged(new UserRolesChangedEvent(ADMIN));

    verify(keycloakService).grantRealmRole(ADMIN, KeycloakAdminOtpMarker.MARKER_ROLE);
    verify(keycloakService, never()).revokeRealmRole(any(), any());
    assertThat(writes(IdentityMetricNames.MARKER_ACTION_GRANT, "success")).isEqualTo(1.0);
  }

  @Test
  void aRoleChangeOfANonAdminRemovesTheMarker() {
    when(userRepository.hasAnyRoleCode(MEMBER, List.of(Roles.ADMIN))).thenReturn(false);

    marker.onRolesChanged(new UserRolesChangedEvent(MEMBER));

    verify(keycloakService).revokeRealmRole(MEMBER, KeycloakAdminOtpMarker.MARKER_ROLE);
    verify(keycloakService, never()).grantRealmRole(any(), any());
    assertThat(writes(IdentityMetricNames.MARKER_ACTION_REVOKE, "success")).isEqualTo(1.0);
  }

  @Test
  void aFailedWriteIsCountedAndNeverThrown() {
    when(userRepository.hasAnyRoleCode(ADMIN, List.of(Roles.ADMIN))).thenReturn(true);
    doThrow(new IllegalStateException("keycloak down"))
        .when(keycloakService)
        .grantRealmRole(ADMIN, KeycloakAdminOtpMarker.MARKER_ROLE);

    assertThatNoException()
        .isThrownBy(() -> marker.onRolesChanged(new UserRolesChangedEvent(ADMIN)));

    assertThat(writes(IdentityMetricNames.MARKER_ACTION_GRANT, "failure")).isEqualTo(1.0);
  }

  @Test
  void aDisabledSyncWritesNothing() {
    KeycloakAdminOtpMarker disabled = markerWithSync(false);

    disabled.onRolesChanged(new UserRolesChangedEvent(ADMIN));
    disabled.reconcileAll();

    verifyNoInteractions(keycloakService, userRepository);
  }

  @Test
  void theReconciliationMapsTheMarkerToEveryAdminAndRemovesItFromNobody() {
    when(userRepository.findUserIdsByRoleCode(Roles.ADMIN)).thenReturn(Set.of(ADMIN, SECOND_ADMIN));
    when(keycloakService.grantRealmRole(ADMIN, KeycloakAdminOtpMarker.MARKER_ROLE))
        .thenReturn(true);
    when(keycloakService.grantRealmRole(SECOND_ADMIN, KeycloakAdminOtpMarker.MARKER_ROLE))
        .thenReturn(false);

    marker.reconcileAll();

    verify(keycloakService).grantRealmRole(ADMIN, KeycloakAdminOtpMarker.MARKER_ROLE);
    verify(keycloakService).grantRealmRole(SECOND_ADMIN, KeycloakAdminOtpMarker.MARKER_ROLE);
    verify(keycloakService, never()).revokeRealmRole(any(), any());
    assertThat(writes(IdentityMetricNames.MARKER_ACTION_GRANT, "success"))
        .as("the admin who lacked the marker and the admin who held it are both in step")
        .isEqualTo(2.0);
    assertThat(drift()).isZero();
  }

  @Test
  void aMappingThatFailsIsReportedAsRemainingDrift() {
    when(userRepository.findUserIdsByRoleCode(Roles.ADMIN)).thenReturn(Set.of(ADMIN, SECOND_ADMIN));
    when(keycloakService.grantRealmRole(ADMIN, KeycloakAdminOtpMarker.MARKER_ROLE))
        .thenThrow(new IllegalStateException("keycloak down"));
    when(keycloakService.grantRealmRole(SECOND_ADMIN, KeycloakAdminOtpMarker.MARKER_ROLE))
        .thenReturn(true);

    assertThatNoException().isThrownBy(marker::reconcileAll);

    verify(keycloakService).grantRealmRole(SECOND_ADMIN, KeycloakAdminOtpMarker.MARKER_ROLE);
    assertThat(drift()).isEqualTo(1.0);
    assertThat(writes(IdentityMetricNames.MARKER_ACTION_GRANT, "failure")).isEqualTo(1.0);
    assertThat(writes(IdentityMetricNames.MARKER_ACTION_GRANT, "success")).isEqualTo(1.0);
  }

  @Test
  void aLaterReconciliationThatMapsTheMarkerClearsTheDrift() {
    when(userRepository.findUserIdsByRoleCode(Roles.ADMIN)).thenReturn(Set.of(ADMIN));
    when(keycloakService.grantRealmRole(ADMIN, KeycloakAdminOtpMarker.MARKER_ROLE))
        .thenThrow(new IllegalStateException("keycloak down"))
        .thenReturn(true);

    marker.reconcileAll();
    assertThat(drift()).isEqualTo(1.0);

    marker.reconcileAll();
    assertThat(drift()).isZero();
  }

  @Test
  void aReconciliationWithoutAdminsCallsNoKeycloakEndpoint() {
    when(userRepository.findUserIdsByRoleCode(Roles.ADMIN)).thenReturn(Set.of());

    marker.reconcileAll();

    verifyNoInteractions(keycloakService);
    assertThat(drift()).isZero();
  }

  /**
   * Builds the marker over the mocks with the Keycloak sync on or off.
   *
   * @param syncEnabled the value of {@code app.keycloak.sync.enabled}
   * @return the marker under test
   */
  private KeycloakAdminOtpMarker markerWithSync(boolean syncEnabled) {
    KeycloakSyncProperties properties =
        BoundProperties.bind(
            KeycloakSyncProperties.class,
            Map.of(
                "enabled",
                syncEnabled,
                "admin-url",
                "http://keycloak.example.com",
                "realm",
                "basetool",
                "client-id",
                "backend-service",
                "client-secret",
                "test-secret"));
    return new KeycloakAdminOtpMarker(keycloakService, properties, userRepository, meterRegistry);
  }

  /**
   * Reads the drift gauge the last reconciliation left.
   *
   * @return the number of Admin holders the last reconciliation could not map the marker to
   */
  private double drift() {
    return meterRegistry.get(IdentityMetricNames.ADMIN_OTP_MARKER_DRIFT).gauge().value();
  }

  /**
   * Reads the marker write counter for one action and outcome.
   *
   * @param action the {@code action} tag value
   * @param outcome the {@code outcome} tag value
   * @return the counter value, {@code 0} when no such series exists
   */
  private double writes(String action, String outcome) {
    var counter =
        meterRegistry
            .find(IdentityMetricNames.ADMIN_OTP_MARKER_WRITES)
            .tag(IdentityMetricNames.TAG_ACTION, action)
            .tag(IdentityMetricNames.TAG_OUTCOME, outcome)
            .counter();
    return counter == null ? 0.0 : counter.count();
  }
}
