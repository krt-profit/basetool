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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import static de.greluc.krt.profit.basetool.backend.starmap.internal.MapObjectFixture.SYSTEM;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpEdge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpGateway;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapCatalogueFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapSystemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** The jump connections the starmap draws between its star systems (REQ-MAP-011). */
class StarmapConnectionsTest {

  private static final UUID PYRO = UUID.fromString("7e5b0000-0000-4000-8000-0000000000c2");
  private static final UUID TERRA = UUID.fromString("7e5b0000-0000-4000-8000-0000000000c3");
  private static final UUID NYX = UUID.fromString("7e5b0000-0000-4000-8000-0000000000c4");

  private static final JumpGateway STANTON_END =
      new JumpGateway(UUID.randomUUID(), "Pyro Gateway", SYSTEM, "Stanton");
  private static final JumpGateway PYRO_END =
      new JumpGateway(UUID.randomUUID(), "Stanton Gateway", PYRO, "Pyro");
  private static final JumpGateway TERRA_END =
      new JumpGateway(UUID.randomUUID(), "Stanton Gateway", TERRA, "Terra");

  @Test
  @DisplayName("both directions of a tunnel are one connection")
  void aTunnelIsOneConnection() {
    assertThat(
            connections(new JumpEdge(STANTON_END, PYRO_END), new JumpEdge(PYRO_END, STANTON_END)))
        .containsExactly(new StarmapConnectionDto(PYRO, "Stanton Gateway", SYSTEM, "Pyro Gateway"));
  }

  @Test
  @DisplayName("a connection to a system the map does not show is left out")
  void aConnectionToAHiddenSystemIsLeftOut() {
    assertThat(connections(new JumpEdge(STANTON_END, TERRA_END))).isEmpty();
  }

  @Test
  @DisplayName("a system's checksum follows its own jump connections and no others")
  void theChecksumFollowsTheOwnConnections() {
    Map<String, String> without = checksums();
    Map<String, String> with = checksums(new JumpEdge(STANTON_END, PYRO_END));

    assertThat(with.get("Stanton")).isNotEqualTo(without.get("Stanton"));
    assertThat(with.get("Pyro")).isNotEqualTo(without.get("Pyro"));
    assertThat(with.get("Nyx")).isEqualTo(without.get("Nyx"));
  }

  private static List<StarmapConnectionDto> connections(JumpEdge... edges) {
    return starmap(edges).connections();
  }

  private static Map<String, String> checksums(JumpEdge... edges) {
    return starmap(edges).systems().stream()
        .collect(Collectors.toMap(StarmapSystemDto::name, StarmapSystemDto::checksum));
  }

  private static StarmapResponse starmap(JumpEdge... edges) {
    return new StarmapService(
            () ->
                new MapCatalogueFacts(
                    List.of(
                        new MapSystemFacts(SYSTEM, "Stanton", true),
                        new MapSystemFacts(PYRO, "Pyro", true),
                        new MapSystemFacts(NYX, "Nyx", true),
                        new MapSystemFacts(TERRA, "Terra", false)),
                    List.of()),
            () -> new SystemGraph(List.of(edges)),
            new StarmapProperties(
                new StarmapProperties.Grouping(100_000),
                new StarmapProperties.Measure(10, 60),
                new StarmapProperties.Shops(30),
                new StarmapProperties.Filter(120)),
            JsonMapper.builder().build())
        .read();
  }
}
