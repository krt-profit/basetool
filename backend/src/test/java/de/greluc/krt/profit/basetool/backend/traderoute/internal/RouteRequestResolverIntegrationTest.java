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

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** The resolver wired as in production, on the Flyway-built schema. */
@SpringBootTest
class RouteRequestResolverIntegrationTest {

  @Autowired private RouteRequestResolver resolver;

  @Test
  @DisplayName("a request reads the snapshot and is refused for a hangar ship nobody owns")
  void anUnknownHangarShipIsRefused() {
    RouteShipEntry ship =
        new RouteShipEntry(null, null, UUID.randomUUID(), null, 0, null, null, null);
    RouteRequest request =
        new RouteRequest(
            List.of(ship),
            null,
            false,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null);

    assertThatThrownBy(() -> resolver.resolve(request, UUID.randomUUID()))
        .isInstanceOf(TradeRouteProblemException.class)
        .hasMessage("error.traderoute.unknown.hangarShip");
  }
}
