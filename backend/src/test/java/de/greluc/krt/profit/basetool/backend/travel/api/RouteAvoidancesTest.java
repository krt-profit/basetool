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

package de.greluc.krt.profit.basetool.backend.travel.api;

import static de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder.connection;
import static de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder.gate;
import static de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What a request avoids (REQ-TRADE-029). */
class RouteAvoidancesTest {

  @Test
  @DisplayName("an avoided connection is found from either end, one gone from the graph is ignored")
  void theAvoidedConnectionsAreFoundInTheGraph() {
    SystemGraph graph = new TravelFactsBuilder().tunnel("stanton", "nyx").build().systemGraph();
    AvoidedConnection known =
        new AvoidedConnection(id(gate("nyx", "stanton")), id(gate("stanton", "nyx")));
    AvoidedConnection gone = new AvoidedConnection(id("gone"), id(gate("stanton", "nyx")));
    AvoidedConnection same = new AvoidedConnection(id("gone"), id("gone"));

    assertThat(new RouteAvoidances(Set.of(known, gone, same), Set.of(id("pyro"))).in(graph))
        .isEqualTo(new Avoidances(Set.of(connection("stanton", "nyx")), Set.of(id("pyro"))));
  }

  @Test
  @DisplayName("lists left out avoid nothing")
  void listsLeftOutAvoidNothing() {
    assertThat(new RouteAvoidances(null, null)).isEqualTo(RouteAvoidances.DEFAULT);
  }
}
