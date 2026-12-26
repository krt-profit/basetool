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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Puts other ships on a stored route, whose stops and figures stay. */
@Component
@RequiredArgsConstructor
public class OtherShips {

  private final RouteShipResolver resolver;
  private final Validator validator;

  /**
   * Replaces the ships of a stored route.
   *
   * @param stored the content of the route
   * @param ships the ships to count with
   * @param memberId the member who asks
   * @return the content with the ships; its figures are the stored ones
   * @throws ConstraintViolationException when the request with the ships is malformed
   * @throws de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException when an
   *     id names nothing the member may use
   * @throws de.greluc.krt.profit.basetool.backend.kernel.BadRequestException when a ship cannot fly
   *     a trade route
   */
  @NotNull
  public RouteContent on(
      @NotNull RouteContent stored, @NotNull List<RouteShipEntry> ships, @NotNull UUID memberId) {
    RouteRequest request = stored.getRequest().withShips(ships);
    Set<ConstraintViolation<RouteRequest>> violations = validator.validate(request);
    if (!violations.isEmpty()) {
      throw new ConstraintViolationException(violations);
    }
    return new RouteContent(
        request,
        resolver.resolve(ships, memberId, Set.of()).stream().map(FlyingShip::described).toList(),
        stored.getRoute(),
        stored.getDataVersion());
  }
}
