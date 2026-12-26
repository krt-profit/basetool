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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link SystemGraph}: how directed edges pair into connections (REQ-TRADE-028). */
class SystemGraphTest {

  private static final UUID STANTON = UUID.randomUUID();
  private static final UUID PYRO = UUID.randomUUID();
  private static final UUID NYX = UUID.randomUUID();

  private final JumpGateway stantonToPyro = gateway("Pyro Gateway", STANTON, "Stanton");
  private final JumpGateway pyroToStanton = gateway("Stanton Gateway", PYRO, "Pyro");
  private final JumpGateway pyroToNyx = gateway("Nyx Gateway", PYRO, "Pyro");
  private final JumpGateway nyxToPyro = gateway("Pyro Gateway", NYX, "Nyx");

  @Test
  @DisplayName("the two edges between the same gateways are one connection")
  void bothDirectionsAreOneConnection() {
    SystemGraph graph =
        new SystemGraph(
            List.of(
                new JumpEdge(stantonToPyro, pyroToStanton),
                new JumpEdge(pyroToStanton, stantonToPyro),
                new JumpEdge(nyxToPyro, pyroToNyx)));

    assertThat(graph.connections())
        .containsExactly(
            new JumpConnection(pyroToStanton, stantonToPyro),
            new JumpConnection(nyxToPyro, pyroToNyx));
  }

  @Test
  @DisplayName("a connection is the same whichever edge names it")
  void aConnectionDoesNotDependOnTheDirection() {
    assertThat(JumpConnection.of(new JumpEdge(stantonToPyro, pyroToStanton)))
        .isEqualTo(JumpConnection.of(new JumpEdge(pyroToStanton, stantonToPyro)));
  }

  private static JumpGateway gateway(String name, UUID systemId, String systemName) {
    return new JumpGateway(UUID.randomUUID(), name, systemId, systemName);
  }
}
