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

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.admin.api.VersionedSetting;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.TradeRouteAuditEventType;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteSwitchChanged;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads and changes the switch of the route tool for its admin page (REQ-TRADE-167). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TradeRouteSettingsService {

  /** The subject label of the switch's audit event. */
  private static final String AUDIT_SUBJECT = "Trade route settings";

  private final SystemSettings settings;
  private final AuditRecorder auditRecorder;
  private final TradeRouteLiveSync liveSync;
  private final ApplicationEventPublisher events;

  /**
   * Reads the switch.
   *
   * @return the switch and its version
   */
  @NotNull
  public TradeRouteSettingsResponse read() {
    return response(stored());
  }

  /**
   * Sets the switch, audits a flip, announces it and shows it on the open admin pages; a value it
   * already has changes, records and announces nothing.
   *
   * @param request the switch and the version the caller last saw
   * @return the switch and its new version
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the version is
   *     stale
   */
  @NotNull
  @Transactional
  public TradeRouteSettingsResponse update(@NotNull TradeRouteSettingsUpdateRequest request) {
    final boolean before = TradeRouteSwitch.isOn(stored().value());
    TradeRouteSettingsResponse after =
        response(
            settings.replaceSetting(
                TradeRouteSwitch.ENABLED_KEY,
                Boolean.toString(request.enabled()),
                request.version()));
    if (after.enabled() != before) {
      auditRecorder.record(
          TradeRouteAuditEventType.TRADE_ROUTE_SETTINGS_CHANGED,
          null,
          AUDIT_SUBJECT,
          null,
          AuditDetails.of("enabled", after.enabled()).with("wasEnabled", before));
      liveSync.switchChanged();
      events.publishEvent(new TradeRouteSwitchChanged(after.enabled()));
    }
    return after;
  }

  @NotNull
  private VersionedSetting stored() {
    return Entities.require(
        settings.findSetting(TradeRouteSwitch.ENABLED_KEY), "Trade route switch missing");
  }

  @NotNull
  private static TradeRouteSettingsResponse response(@NotNull VersionedSetting setting) {
    return new TradeRouteSettingsResponse(
        TradeRouteSwitch.isOn(setting.value()), setting.version());
  }
}
