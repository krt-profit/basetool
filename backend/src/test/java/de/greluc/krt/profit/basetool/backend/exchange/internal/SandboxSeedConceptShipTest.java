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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogKind;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeItemRef;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolveRequest;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolveResponse.Entry;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolveResponse.Result;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeShipDto;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * The concept ship of the sandbox seed against the migrated schema (REQ-XCH-029): Sandbox Concept
 * Cruiser resolves holdable as a concept ship beside the flight-ready Sandbox Hauler, and SBX
 * Concept Cruiser One of {@code sandbox-member} reads {@code CONCEPT_SHIP} and {@code PLEDGE} in
 * the ship snapshot, as the scenario of the sandbox page says. The seed runs in the test's
 * transaction and is rolled back afterwards.
 */
@SpringBootTest
@Transactional
class SandboxSeedConceptShipTest {

  private static final UUID MEMBER = UUID.fromString("5a4d0000-0000-4000-8000-000000000001");
  private static final String CONCEPT_SHIP = "5a4d0000-0000-4000-8000-000000002103";

  @Autowired private JdbcTemplate jdbc;
  @Autowired private ExchangeResolveService resolveService;
  @Autowired private ExchangeShipFeedService shipFeed;

  @BeforeEach
  void applySeed() throws IOException {
    SandboxSeedScript.apply(jdbc);
  }

  @Test
  void theConceptTypeResolvesHoldableAsAConceptShipBesideTheFlightReadyOne() {
    List<Result> results =
        resolveService
            .resolve(
                new ExchangeResolveRequest(
                    ExchangeCatalogKind.SHIP_TYPE,
                    List.of(byName("Sandbox Hauler"), byName("Sandbox Concept Cruiser"))))
            .results();

    assertThat(results)
        .extracting(result -> Objects.requireNonNull(result.ref()))
        .extracting(Entry::name, Entry::holdable, Entry::typeStatus)
        .containsExactly(
            tuple("Sandbox Hauler", true, ShipTypeStatus.FLIGHT_READY),
            tuple("Sandbox Concept Cruiser", true, ShipTypeStatus.CONCEPT_SHIP));
  }

  @Test
  void theMembersConceptShipReadsConceptShipAndPledge() {
    List<ExchangeShipDto> ships =
        shipFeed
            .page(new ExchangeCaller(MEMBER, "sandbox-client", "sandbox-seed-test"), null, 50)
            .items();

    assertThat(ships)
        .filteredOn(ship -> CONCEPT_SHIP.equals(ship.shipId()))
        .singleElement()
        .satisfies(ship -> {
          assertThat(ship.typeStatus()).isEqualTo(ShipTypeStatus.CONCEPT_SHIP);
          assertThat(ship.origin()).isEqualTo("PLEDGE");
        });
    assertThat(ships)
        .filteredOn(ship -> !CONCEPT_SHIP.equals(ship.shipId()))
        .extracting(ExchangeShipDto::typeStatus)
        .containsOnly(ShipTypeStatus.FLIGHT_READY);
  }

  /**
   * Builds a ship-type reference by its name.
   *
   * @param name the name
   * @return the reference
   */
  private static @NotNull ExchangeItemRef byName(@NotNull String name) {
    return new ExchangeItemRef(null, null, null, null, null, null, name, null);
  }
}
