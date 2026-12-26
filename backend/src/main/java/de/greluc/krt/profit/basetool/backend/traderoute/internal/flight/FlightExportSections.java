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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import static de.greluc.krt.profit.basetool.backend.platform.api.PersonalDataExportSection.Right.ART_15_20;

import de.greluc.krt.profit.basetool.backend.platform.api.PersonalDataExportSection;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The flights' part of the Art. 15 / Art. 20 data export: the running flight with what was traded
 * and the ended ones (REQ-SEC-058).
 */
@Component
class FlightExportSections implements PersonalDataExportSection {

  private static final int FLIGHT_POSITION = 550;
  private static final int TRADES_POSITION = 560;
  private static final int MISSION_TICKS_POSITION = 562;
  private static final int EARLIER_PLANS_POSITION = 565;
  private static final int HISTORY_POSITION = 570;
  private static final String STOP_SEQUENCE =
      "The stop sequence: terminal names of the synced catalogue.";

  @Override
  public @NotNull List<Section> sections() {
    return List.of(
        new Section(
                FLIGHT_POSITION,
                "tradeRouteFlight",
                ART_15_20,
                "The route the member flies: its request, how far it got and the last write.",
                """
                SELECT f.source_kind, f.source_name, f.request::text AS request, f.position_step,
                       f.planned_profit, f.started_at, f.last_write_at, f.last_client, f.last_device,
                       f.created_at, f.updated_at
                FROM trade_route_flight f
                WHERE f.user_id = :userId
                """)
            .processedAs(Activity.OPERATIONS, Retention.ACCOUNT_LIFETIME, Source.MEMBER)
            .scrubbing("source_name"),
        new Section(
                TRADES_POSITION,
                "tradeRouteFlightTrades",
                ART_15_20,
                "The loading jobs of the running flight; the actual values are the member's.",
                """
                SELECT l.stop_index, l.ship_index, l.commodity_id, l.side, l.planned_scu,
                       l.planned_price, l.actual_scu, l.actual_price, l.created_at,
                       l.updated_at
                FROM trade_route_flight_loading l
                JOIN trade_route_flight f ON f.id = l.flight_id
                WHERE f.user_id = :userId
                ORDER BY l.stop_index, l.ship_index, l.side, l.commodity_id
                """)
            .processedAs(Activity.OPERATIONS, Retention.ACCOUNT_LIFETIME, Source.MEMBER),
        new Section(
                MISSION_TICKS_POSITION,
                "tradeRouteMissionFlightTicks",
                ART_15_20,
                "The loading jobs the member ticked in the running flight of a mission's fleet.",
                """
                SELECT f.started_at, l.stop_index, l.ship_index, l.commodity_id, l.side,
                       l.actual_scu, l.actual_price, l.updated_at
                FROM trade_route_flight_loading l
                JOIN trade_route_flight f ON f.id = l.flight_id
                WHERE l.ticked_by = :userId
                ORDER BY f.started_at, l.flight_id, l.stop_index, l.ship_index, l.side,
                         l.commodity_id
                """)
            .processedAs(Activity.OPERATIONS, Retention.UNLINKED_ON_DELETION, Source.MEMBER),
        new Section(
                EARLIER_PLANS_POSITION,
                "tradeRouteFlightEarlierPlans",
                ART_15_20,
                "The requests of the running flight before its edits and deviating trades.",
                """
                SELECT p.edit_step, p.route_counter, p.request::text AS request
                FROM trade_route_flight_plan p
                JOIN trade_route_flight f ON f.id = p.flight_id
                WHERE f.user_id = :userId
                ORDER BY p.route_counter, p.id
                """)
            .processedAs(Activity.OPERATIONS, Retention.ACCOUNT_LIFETIME, Source.MEMBER),
        new Section(
                HISTORY_POSITION,
                "tradeRouteFlightHistory",
                ART_15_20,
                "The flights the member ended, with what was planned and what was traded.",
                """
                SELECT h.source_kind, h.outcome, h.title, h.stop_reached, h.stop_count,
                       h.ship_count, h.earned_profit, h.planned_profit, h.ended_at,
                       h.request::text AS request, h.loading_jobs::text AS loading_jobs
                FROM trade_route_flight_history h
                WHERE h.user_id = :userId
                ORDER BY h.ended_at, h.id
                """)
            .processedAs(Activity.OPERATIONS, Retention.ACCOUNT_LIFETIME, Source.MEMBER)
            .keeping("title", STOP_SEQUENCE));
  }
}
