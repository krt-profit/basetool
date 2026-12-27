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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.admin.api.VersionedSetting;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.TradeRouteAuditEventType;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteSwitchChanged;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/** Changing the switch of the route tool and its audit event (REQ-TRADE-167). */
class TradeRouteSettingsServiceTest {

  private static final String KEY = "traderoutes.enabled";

  private final SystemSettings settings = mock(SystemSettings.class);
  private final AuditRecorder auditRecorder = mock(AuditRecorder.class);
  private final TradeRouteLiveSync liveSync = mock(TradeRouteLiveSync.class);
  private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
  private final TradeRouteSettingsService service =
      new TradeRouteSettingsService(settings, auditRecorder, liveSync, events);

  @Test
  void aFlipIsStoredUnderTheEchoedVersionAndAuditedOnce() {
    stored("false", 3);
    when(settings.replaceSetting(KEY, "true", 3)).thenReturn(new VersionedSetting("true", 4));

    assertThat(service.update(new TradeRouteSettingsUpdateRequest(true, 3L)))
        .isEqualTo(new TradeRouteSettingsResponse(true, 4));

    ArgumentCaptor<AuditDetails> details = ArgumentCaptor.captor();
    verify(auditRecorder)
        .record(
            eq(TradeRouteAuditEventType.TRADE_ROUTE_SETTINGS_CHANGED),
            eq(null),
            any(),
            eq(null),
            details.capture());
    assertThat(details.getValue()).hasToString("enabled=true wasEnabled=false");
    verify(liveSync).switchChanged();
    verify(events).publishEvent(new TradeRouteSwitchChanged(true));
  }

  @Test
  void aSaveWithoutAChangeRecordsNothing() {
    stored("true", 3);
    when(settings.replaceSetting(KEY, "true", 3)).thenReturn(new VersionedSetting("true", 3));

    assertThat(service.update(new TradeRouteSettingsUpdateRequest(true, 3L)).version())
        .isEqualTo(3);

    verifyNoInteractions(auditRecorder, liveSync, events);
  }

  @Test
  void aStaleVersionChangesAndRecordsNothing() {
    stored("false", 3);
    when(settings.replaceSetting(KEY, "true", 2))
        .thenThrow(new ObjectOptimisticLockingFailureException("SystemSetting", KEY));

    assertThatThrownBy(() -> service.update(new TradeRouteSettingsUpdateRequest(true, 2L)))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);

    verifyNoInteractions(auditRecorder, liveSync, events);
  }

  private void stored(String value, long version) {
    when(settings.findSetting(KEY)).thenReturn(Optional.of(new VersionedSetting(value, version)));
  }
}
