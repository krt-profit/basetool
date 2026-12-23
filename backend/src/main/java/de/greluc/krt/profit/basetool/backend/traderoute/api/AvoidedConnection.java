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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * A jump connection a route must not take, named by the orbits of its two gateways in either order
 * (REQ-TRADE-029).
 *
 * @param gatewayOrbitId the orbit of the one gateway
 * @param otherGatewayOrbitId the orbit of the other gateway
 */
public record AvoidedConnection(@NotNull UUID gatewayOrbitId, @NotNull UUID otherGatewayOrbitId) {

  /**
   * Whether the connection lies between two gateways.
   *
   * @param first the orbit of a gateway
   * @param second the orbit of another gateway
   * @return {@code true} when these are its ends, in either order
   */
  public boolean isBetween(UUID first, UUID second) {
    return (first.equals(gatewayOrbitId) && second.equals(otherGatewayOrbitId))
        || (first.equals(otherGatewayOrbitId) && second.equals(gatewayOrbitId));
  }
}
