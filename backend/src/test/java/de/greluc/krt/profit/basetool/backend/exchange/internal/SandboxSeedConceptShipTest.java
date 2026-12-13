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
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeChangeResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeItemRef;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolveRequest;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolveResponse.Entry;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolveResponse.Result;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolveResponse.Status;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeShipChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeShipDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * The concept ship of the sandbox seed against the migrated schema (REQ-XCH-029): Sandbox Concept
 * Cruiser resolves holdable as a concept ship beside the flight-ready Sandbox Hauler, SBX Concept
 * Cruiser One of {@code sandbox-member} reads {@code CONCEPT_SHIP} and {@code PLEDGE} in the ship
 * snapshot, and a dry-run change set answers {@code ORIGIN_SET_BY_TYPE} and, once the override
 * marks the type flight ready, {@code SHIP_TYPE_NOT_HOLDABLE}, as the scenarios of the sandbox page
 * say. The type resolves by the store name of its RSI identity as well, in {@code catalog/resolve}
 * and in a change set. The applied loaner matrix revision marks the type, as a real apply does. The
 * seed runs in the test's transaction and is rolled back afterwards.
 */
@SpringBootTest
@Transactional
class SandboxSeedConceptShipTest {

  private static final UUID MEMBER = UUID.fromString("5a4d0000-0000-4000-8000-000000000001");
  private static final String CONCEPT_SHIP = "5a4d0000-0000-4000-8000-000000002103";
  private static final String CONCEPT_TYPE = "5a4d0000-0000-4000-8000-000000001303";
  private static final ExchangeCaller CALLER =
      new ExchangeCaller(MEMBER, "sandbox-client", "sandbox-seed-test");

  @Autowired private JdbcTemplate jdbc;
  @Autowired private ExchangeResolveService resolveService;
  @Autowired private ExchangeShipFeedService shipFeed;
  @Autowired private ExchangeShipWriteService shipWrites;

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
    assertThat(
            jdbc.queryForMap(
                "SELECT concept_override, loaner_matrix_grants FROM ship_type WHERE id = ?",
                UUID.fromString(CONCEPT_TYPE)))
        .as("the applied revision marks it, as a real apply does, under an automatic override")
        .containsEntry("concept_override", "AUTOMATIC")
        .containsEntry("loaner_matrix_grants", true);
  }

  @Test
  void theMembersConceptShipReadsConceptShipAndPledge() {
    List<ExchangeShipDto> ships = shipFeed.page(CALLER, null, 50).items();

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

  @Test
  void aChangeSetCreatesTheConceptTypePledgedAndRefusesAnotherOriginForTheMembersConceptShip() {
    ExchangeChangeResultDto result =
        shipWrites.apply(
            CALLER,
            new ExchangeShipChangeSet(
                List.of(
                    upsert("sbx-new", null, null),
                    upsert("sbx-one", CONCEPT_SHIP, ShipOrigin.IN_GAME.name())),
                true));

    assertThat(result.applied()).isEqualTo(1);
    assertThat(result.results())
        .singleElement()
        .satisfies(op -> {
          assertThat(op.index()).isEqualTo(1);
          assertThat(op.result()).isEqualTo(ExchangeOps.REJECTED);
          assertThat(op.reason()).isEqualTo("ORIGIN_SET_BY_TYPE");
        });
  }

  @Test
  void onceTheOverrideMarksTheConceptTypeFlightReadyACreateIsRefusedAndTheMembersShipUpdates() {
    jdbc.update(
        "UPDATE ship_type SET concept_override = 'FLIGHT_READY' WHERE id = ?",
        UUID.fromString(CONCEPT_TYPE));

    ExchangeChangeResultDto result =
        shipWrites.apply(
            CALLER,
            new ExchangeShipChangeSet(
                List.of(upsert("sbx-new", null, null), upsert("sbx-one", CONCEPT_SHIP, null)),
                true));

    assertThat(result.applied()).isEqualTo(1);
    assertThat(result.results())
        .singleElement()
        .satisfies(op -> {
          assertThat(op.index()).isZero();
          assertThat(op.result()).isEqualTo(ExchangeOps.REJECTED);
          assertThat(op.reason()).isEqualTo("SHIP_TYPE_NOT_HOLDABLE");
        });
  }

  @Test
  void theConceptTypeResolvesByTheStoreNameOfItsRsiIdentityWhateverItsCase() {
    Result result =
        resolveService
            .resolve(
                new ExchangeResolveRequest(
                    ExchangeCatalogKind.SHIP_TYPE, List.of(byRsiName("SANDBOX cruiser"))))
            .results()
            .getFirst();

    assertThat(result.status()).isEqualTo(Status.RESOLVED);
    assertThat(Objects.requireNonNull(result.ref()))
        .extracting(Entry::bt, Entry::name, Entry::typeStatus)
        .containsExactly(CONCEPT_TYPE, "Sandbox Concept Cruiser", ShipTypeStatus.CONCEPT_SHIP);
  }

  @Test
  void aChangeSetCreatesAShipOfTheConceptTypeItNamesByItsRsiStoreName() {
    ExchangeChangeResultDto result =
        shipWrites.apply(
            CALLER,
            new ExchangeShipChangeSet(
                List.of(upsert(byRsiName("Sandbox Cruiser"), "sbx-rsi", null, null)), true));

    assertThat(result.applied()).isEqualTo(1);
    assertThat(result.notApplied()).isZero();
    assertThat(result.results()).isEmpty();
  }

  /**
   * Builds an upsert of a Sandbox Concept Cruiser by its name, as the sandbox page's scenario sends
   * it.
   *
   * @param externalId the installation's id
   * @param shipId SBX Concept Cruiser One's id at version 0, or {@code null} for a create
   * @param origin the origin, or {@code null} to send none
   * @return the op
   */
  private static @NotNull ExchangeShipChangeSet.Op upsert(
      @NotNull String externalId, @Nullable String shipId, @Nullable String origin) {
    return upsert(byName("Sandbox Concept Cruiser"), externalId, shipId, origin);
  }

  /**
   * Builds an upsert of a Sandbox Concept Cruiser.
   *
   * @param shipType the reference naming the type
   * @param externalId the installation's id
   * @param shipId SBX Concept Cruiser One's id at version 0, or {@code null} for a create
   * @param origin the origin, or {@code null} to send none
   * @return the op
   */
  private static @NotNull ExchangeShipChangeSet.Op upsert(
      @NotNull ExchangeItemRef shipType,
      @NotNull String externalId,
      @Nullable String shipId,
      @Nullable String origin) {
    return new ExchangeShipChangeSet.Op(
        null,
        ExchangeShipChangeSet.UPSERT,
        externalId,
        shipId,
        shipId == null ? null : 0L,
        shipType,
        "SBX Concept Cruiser One",
        new ExchangeShipChangeSet.Insurance("LTI", null),
        null,
        null,
        null,
        null,
        null,
        origin);
  }

  /**
   * Builds a ship-type reference by its name.
   *
   * @param name the ship type's catalogue name
   * @return the reference
   */
  private static @NotNull ExchangeItemRef byName(@NotNull String name) {
    return new ExchangeItemRef(null, null, null, null, null, null, null, name, null);
  }

  /**
   * Builds a ship-type reference by an RSI store name.
   *
   * @param rsiName the store name
   * @return the reference
   */
  private static @NotNull ExchangeItemRef byRsiName(@NotNull String rsiName) {
    return new ExchangeItemRef(null, null, null, null, null, null, rsiName, null, null);
  }
}
