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

import static de.greluc.krt.profit.basetool.backend.platform.api.PersonalDataExportSection.Right.ART_15_20;

import de.greluc.krt.profit.basetool.backend.platform.api.PersonalDataExportSection;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The trade-route module's part of the Art. 15 / Art. 20 data export: the member's own stop
 * overheads, saved, shared and unit routes, stop reports (REQ-SEC-058). A route names no aggregate.
 */
@Component
class TradeRouteExportSections implements PersonalDataExportSection {

  private static final int OVERHEADS_POSITION = 510;
  private static final int SAVED_POSITION = 520;
  private static final int SHARED_POSITION = 530;
  private static final int UNIT_POSITION = 535;
  private static final int RATINGS_POSITION = 540;
  private static final String STOP_SEQUENCE =
      "The stop sequence: terminal names of the synced catalogue.";

  @Override
  public @NotNull List<Section> sections() {
    return List.of(
        new Section(
                OVERHEADS_POSITION,
                "tradeRouteStopOverheads",
                ART_15_20,
                "Set by the member: minutes per kind of place; an empty value is the default.",
                """
                SELECT o.station_overhead_minutes, o.outpost_overhead_minutes,
                       o.city_overhead_minutes, o.other_overhead_minutes,
                       o.station_surcharge_minutes, o.outpost_surcharge_minutes,
                       o.city_surcharge_minutes, o.other_surcharge_minutes,
                       o.created_at, o.updated_at
                FROM trade_route_stop_overheads o
                WHERE o.user_id = :userId
                """)
            .processedAs(Activity.OPERATIONS, Retention.ACCOUNT_LIFETIME, Source.MEMBER),
        new Section(
                SAVED_POSITION,
                "tradeRoutesSaved",
                ART_15_20,
                "Saved by the member: name, note and request; the ships' values and the route were"
                    + " computed from it.",
                """
                SELECT r.name, r.note, r.title, r.request::text AS request, r.ships::text AS ships,
                       %s AS route, r.stop_count, r.ship_count, r.profit, r.seconds,
                       r.profit_per_hour, r.cautious_profit, r.cautious_profit_per_hour,
                       r.created_at, r.updated_at, r.last_opened_at, r.snapshot_at
                FROM trade_route_saved r
                WHERE r.user_id = :userId
                ORDER BY r.created_at, r.id
                """
                    .formatted(ExportedRouteSql.withoutRatings("r.route")))
            .processedAs(Activity.OPERATIONS, Retention.ACCOUNT_LIFETIME, Source.MEMBER)
            .scrubbing("name", "note")
            .keeping("title", STOP_SEQUENCE),
        new Section(
                SHARED_POSITION,
                "tradeRoutesShared",
                ART_15_20,
                "Shared by the member: name and request; the ships' values and the route were"
                    + " computed from it.",
                """
                SELECT r.name, r.title, r.request::text AS request, r.ships::text AS ships,
                       %s AS route, r.stop_count, r.ship_count, r.profit, r.seconds,
                       r.profit_per_hour, r.cautious_profit, r.cautious_profit_per_hour,
                       r.created_at
                FROM trade_route_shared r
                WHERE r.user_id = :userId
                ORDER BY r.created_at, r.id
                """
                    .formatted(ExportedRouteSql.withoutRatings("r.route")))
            .processedAs(Activity.OPERATIONS, Retention.ACCOUNT_LIFETIME, Source.MEMBER)
            .scrubbing("name")
            .keeping("title", STOP_SEQUENCE),
        new Section(
                UNIT_POSITION,
                "tradeRoutesUnit",
                ART_15_20,
                "Added by the member to an org unit's list: name, note and request; the ships'"
                    + " values and the route were computed from it.",
                """
                SELECT o.name AS org_unit, r.name, r.note, r.title, r.request::text AS request,
                       r.ships::text AS ships, %s AS route, r.stop_count, r.ship_count,
                       r.profit, r.seconds, r.profit_per_hour, r.cautious_profit,
                       r.cautious_profit_per_hour, r.created_at, r.updated_at, r.snapshot_at
                FROM trade_route_unit r
                JOIN org_unit o ON o.id = r.owning_org_unit_id
                WHERE r.contributor_id = :userId
                ORDER BY r.created_at, r.id
                """
                    .formatted(ExportedRouteSql.withoutRatings("r.route")))
            .processedAs(Activity.OPERATIONS, Retention.UNLINKED_ON_DELETION, Source.MEMBER)
            .scrubbing("name", "note")
            .keeping("org_unit", "The name of the org unit that keeps the route.")
            .keeping("title", STOP_SEQUENCE),
        new Section(
                RATINGS_POSITION,
                "tradeRouteStopRatings",
                ART_15_20,
                "Reported by the member: what a stop was like, by catalogue ids.",
                """
                SELECT r.scale, r.place_id, r.terminal_id, r.commodity_id, r.side, r.rating,
                       r.reported_at, r.origin, r.counted_rating, r.counted_at
                FROM trade_route_stop_rating r
                WHERE r.user_id = :userId
                ORDER BY r.reported_at, r.id
                """)
            .processedAs(Activity.OPERATIONS, Retention.ACCOUNT_LIFETIME, Source.MEMBER));
  }
}
