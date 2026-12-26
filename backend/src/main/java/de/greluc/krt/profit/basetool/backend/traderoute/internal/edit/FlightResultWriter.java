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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.EditedFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightBase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobTicket;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.ResultWriter;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Makes the result of an edit in flight the flight's route (REQ-TRADE-146). */
@Component
@RequiredArgsConstructor
class FlightResultWriter implements ResultWriter {

  private final FlightRoutes flights;
  private final JsonMapper json;

  /**
   * Names a flight as the target of a job.
   *
   * @param flight the flight as the edit found it
   * @param block the building block that computes the edit
   * @return the target
   */
  @NotNull
  String targetOf(@NotNull FlightBase flight, @NotNull RouteJobKind block) {
    return json.writeValueAsString(EditedFlight.of(flight, block));
  }

  @Override
  public @NotNull Optional<TradeRouteResult> write(
      @NotNull JobTicket ticket, @NotNull TradeRouteResult found, @NotNull BooleanSupplier wanted) {
    String target = ticket.target();
    return target == null
        ? Optional.of(found)
        : flights.apply(
            json.readValue(target, EditedFlight.class),
            ticket.owner(),
            ticket.request(),
            found,
            wanted);
  }
}
