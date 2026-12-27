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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.TradeRouteAuditEventType;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Removes every report about one object for an admin (REQ-TRADE-120). */
@Service
@RequiredArgsConstructor
public class StopRatingReset {

  private final StopRatingRepository reports;
  private final StopRatingNames names;
  private final AuditRecorder auditRecorder;
  private final TradeRouteLiveSync liveSync;
  private final TradeRouteProperties properties;

  /**
   * Deletes the reports and tells each member whose list loses one; the aggregate is gone with the
   * next read. How many reports there were is told and audited only when the least number of
   * members for an aggregate had made them. A reset that finds none is audited as well, so that an
   * entry without a number does not say whether anybody had reported (REQ-TRADE-125).
   *
   * @param object what the reports rate; it may have left the catalogue
   * @return how many were removed, or {@code null} when fewer members had reported or none
   */
  @Nullable
  @Transactional
  public Integer reset(@NotNull RatingObject object) {
    List<UUID> members =
        reports.deleteAbout(
            object.scale().name(),
            object.placeId(),
            object.terminalId(),
            object.commodityId(),
            object.side() == null ? null : object.side().name());
    Set<UUID> reporters = Set.copyOf(members);
    reporters.forEach(liveSync::reportsChanged);
    Integer told =
        properties.ratings().minMembers().allowValue(reporters.size()) ? members.size() : null;
    AuditDetails details = detailsOf(object);
    auditRecorder.record(
        TradeRouteAuditEventType.STOP_RATINGS_RESET,
        object.placeId() == null ? object.terminalId() : object.placeId(),
        labelOf(object),
        null,
        told == null ? details : details.with("removed", told));
    return told;
  }

  @Nullable
  private String labelOf(@NotNull RatingObject object) {
    StopRatingNames.Names named = names.of(List.of(object));
    String label =
        Stream.of(named.objectOf(object, Locale.ENGLISH), named.commodityOf(object))
            .filter(Objects::nonNull)
            .collect(Collectors.joining(" · "));
    return label.isEmpty() ? null : label;
  }

  @NotNull
  private static AuditDetails detailsOf(@NotNull RatingObject object) {
    AuditDetails details = AuditDetails.of("scale", object.scale());
    return switch (object.scale()) {
      case DANGER -> details.with("objectKind", "PLACE").with("placeId", object.placeId());
      case BUGS -> details.with("objectKind", "TERMINAL").with("terminalId", object.terminalId());
      case AVAILABILITY ->
          details
              .with("objectKind", "COMMODITY")
              .with("side", object.side())
              .with("terminalId", object.terminalId())
              .with("commodityId", object.commodityId());
    };
  }
}
