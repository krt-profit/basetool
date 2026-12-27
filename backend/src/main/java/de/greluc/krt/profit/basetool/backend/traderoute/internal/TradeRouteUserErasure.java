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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.TradeRouteAuditEventType;
import de.greluc.krt.profit.basetool.backend.platform.api.PreparedUserErasureParticipant;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records how many trade routes go with a deleted account, in the transaction of the deletion; the
 * foreign key deletes the rows (REQ-TRADE-170).
 */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class TradeRouteUserErasure implements PreparedUserErasureParticipant {

  static final int POSITION = 27;

  private final List<MemberRoutes> routes;
  private final MemberRouteLocks locks;
  private final AuditRecorder auditRecorder;

  @Override
  public @NotNull Phase phase() {
    return Phase.DELETE;
  }

  @Override
  public int position() {
    return POSITION;
  }

  @Override
  public void prepareErasure(@NotNull UUID userId) {
    locks.lock(List.of(userId));
  }

  /**
   * Records one summary event when the member has routes.
   *
   * @param userId the departing member's {@code app_user.id}
   * @param fallbackAdminId unused
   * @return an empty map; the deletion's own audit rows count no routes
   */
  @Override
  public @NotNull Map<Erased, Integer> erase(@NotNull UUID userId, @NotNull UUID fallbackAdminId) {
    NavigableMap<String, Long> held = new TreeMap<>();
    routes.forEach(kind -> held.put(kind.summaryKey(), kind.countOf(userId)));
    if (held.values().stream().anyMatch(count -> count > 0)) {
      Map.Entry<String, Long> first = Objects.requireNonNull(held.pollFirstEntry());
      AuditDetails details = AuditDetails.of(first.getKey(), first.getValue());
      held.forEach(details::with);
      auditRecorder.record(
          TradeRouteAuditEventType.TRADE_ROUTES_PURGED_ON_USER_DELETION,
          null,
          null,
          userId,
          details);
    }
    return Map.of();
  }
}
