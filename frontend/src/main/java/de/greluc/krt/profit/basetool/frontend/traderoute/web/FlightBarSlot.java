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

package de.greluc.krt.profit.basetool.frontend.traderoute.web;

import de.greluc.krt.profit.basetool.frontend.kernel.layout.HeaderSlot;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Puts the bar of a running flight below the header of every page of a member who may fly
 * (REQ-TRADE-161).
 */
@Component
public class FlightBarSlot implements HeaderSlot {

  @Override
  public @NotNull String fragment() {
    return "traderoute/fragments/flight-bar :: flightBar";
  }

  @Override
  public boolean shownOn(@NotNull Function<String, Object> page) {
    return page.apply(TradeRouteNavigationAdvice.FLIGHT_TOPIC) != null;
  }

  @Override
  public int getOrder() {
    return 0;
  }
}
