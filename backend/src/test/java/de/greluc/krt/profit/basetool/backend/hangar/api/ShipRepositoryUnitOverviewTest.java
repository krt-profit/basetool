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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import static de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures.persistedSquadron;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ManufacturerRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository.ShipTypeCount;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository.ShipTypeCounts;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * The two aggregates of the unit overview against real Postgres (REQ-HANGAR-001, -003): the type
 * rows leave every concept ship out, and the box „Nicht flugbereit" counts the held concept ships
 * per type under the same scope and search.
 */
@SpringBootTest
@Transactional
class ShipRepositoryUnitOverviewTest {

  private static final String TAG = "UnitOverview" + UUID.randomUUID().toString().substring(0, 8);

  @Autowired private ApplicationContext context;
  @Autowired private ShipRepository shipRepository;
  @Autowired private ManufacturerRepository manufacturerRepository;
  @Autowired private SquadronRepository squadronRepository;
  @Autowired private JdbcTemplate jdbc;

  private HangarFixtures seed;
  private User owner;
  private OrgUnit alpha;
  private OrgUnit bravo;
  private ShipType arrow;
  private ShipType kraken;
  private ShipType odin;

  @BeforeEach
  void setUp() {
    seed = HangarFixtures.of(context);
    owner = seed.user("overview");
    alpha = persistedSquadron(squadronRepository, TAG + "-A", null);
    bravo = persistedSquadron(squadronRepository, TAG + "-B", null);
    Manufacturer anvil = manufacturer(TAG + " Anvil");
    Manufacturer drake = manufacturer(TAG + " Drake");
    arrow = seed.shipType(TAG + " Arrow", true, type -> type.setManufacturer(anvil));
    kraken = conceptShipType(TAG + " Kraken", drake);
    odin = conceptShipType(TAG + " Odin", anvil);
  }

  @Test
  void theTypeRowsLeaveConceptShipsOutOfTheirRowsCountsAndReadiness() {
    ship(arrow, alpha, true);
    ship(arrow, alpha, false);
    ship(kraken, alpha, true);

    Page<ShipTypeCounts> rows = typeRows(false, alpha.getId(), Set.of(), TAG);

    assertThat(rows.getTotalElements()).isEqualTo(1L);
    assertThat(rows.getContent())
        .singleElement()
        .satisfies(row -> {
          assertThat(row.shipType()).isEqualTo(arrow);
          assertThat(row.total()).isEqualTo(2L);
          assertThat(row.fitted()).isEqualTo(1L);
        });
  }

  @Test
  void aLoanerCountsAsAShipOfItsTypeInItsOwnUnit_andTheRowNamesHowManyAreLoaners() {
    ship(arrow, alpha, false);
    loaner(owner, arrow, alpha, true);
    loaner(seed.user("overview"), arrow, bravo, true);

    Page<ShipTypeCounts> rows = typeRows(false, alpha.getId(), Set.of(), TAG);

    assertThat(rows.getTotalElements()).isEqualTo(1L);
    assertThat(rows.getContent())
        .singleElement()
        .satisfies(row -> {
          assertThat(row.shipType()).isEqualTo(arrow);
          assertThat(row.total()).as("an own Arrow and a loaner").isEqualTo(2L);
          assertThat(row.fitted()).as("the fitted loaner").isEqualTo(1L);
          assertThat(row.loaners()).as("davon Loaner").isEqualTo(1L);
        });
  }

  @Test
  void aTypeRowWithoutALoanerNamesNone() {
    ship(arrow, alpha, true);

    assertThat(typeRows(false, alpha.getId(), Set.of(), TAG).getContent())
        .singleElement()
        .satisfies(row -> assertThat(row.loaners()).isZero());
  }

  @Test
  void theConceptAggregateGivesOneRowPerConceptTypeInNameOrder() {
    ship(odin, alpha, false);
    ship(kraken, alpha, false);
    ship(kraken, alpha, false);
    ship(arrow, alpha, false);

    assertThat(conceptRows(false, alpha.getId(), Set.of(), TAG))
        .containsExactly(new ShipTypeCount(kraken, 2L), new ShipTypeCount(odin, 1L));
  }

  @Test
  void theConceptAggregateFollowsTheScopeOfTheTypeRows() {
    ship(kraken, alpha, false);
    ship(kraken, bravo, false);
    ship(kraken, null, false);
    ship(odin, bravo, false);

    assertThat(conceptRows(false, alpha.getId(), Set.of(), TAG))
        .containsExactly(new ShipTypeCount(kraken, 1L));
    assertThat(conceptRows(false, null, Set.of(alpha.getId(), bravo.getId()), TAG))
        .containsExactly(new ShipTypeCount(kraken, 2L), new ShipTypeCount(odin, 1L));
    assertThat(conceptRows(false, null, Set.of(bravo.getId()), TAG))
        .containsExactly(new ShipTypeCount(kraken, 1L), new ShipTypeCount(odin, 1L));
    assertThat(conceptRows(true, null, Set.of(), TAG))
        .containsExactly(new ShipTypeCount(kraken, 3L), new ShipTypeCount(odin, 1L));
  }

  @Test
  void theConceptAggregateFollowsTheSearchOnTypeOrManufacturer() {
    ship(kraken, alpha, false);
    ship(odin, alpha, false);

    assertThat(conceptRows(false, alpha.getId(), Set.of(), TAG + " kraken"))
        .containsExactly(new ShipTypeCount(kraken, 1L));
    assertThat(conceptRows(false, alpha.getId(), Set.of(), TAG + " ANVIL"))
        .containsExactly(new ShipTypeCount(odin, 1L));
  }

  @Test
  void theUnitsOfATypesShipsNameEveryUnitAndANullForAShipWithoutOne() {
    ship(kraken, alpha, false);
    ship(kraken, alpha, false);
    ship(kraken, bravo, false);
    ship(kraken, null, false);
    ship(odin, bravo, false);
    shipRepository.flush();

    assertThat(shipRepository.findOrgUnitIdsByShipTypeId(kraken.getId()))
        .containsExactlyInAnyOrder(alpha.getId(), bravo.getId(), null);
    assertThat(shipRepository.findOrgUnitIdsByShipTypeId(arrow.getId())).isEmpty();
  }

  @Test
  void theUnitsHoldingAConceptShipOfTheTypesNameEveryOneAndANullForAShipWithoutOne() {
    ship(kraken, alpha, false);
    ship(odin, alpha, false);
    ship(odin, null, false);
    ship(arrow, bravo, false);
    shipRepository.flush();

    assertThat(shipRepository.findOrgUnitIdsOfConceptShips(List.of(kraken.getId(), odin.getId())))
        .containsExactlyInAnyOrder(alpha.getId(), null);
    assertThat(shipRepository.findOrgUnitIdsOfConceptShips(List.of(kraken.getId())))
        .containsExactly(alpha.getId());
    assertThat(shipRepository.findOrgUnitIdsOfConceptShips(List.of(arrow.getId())))
        .as("the Arrow is no concept ship")
        .isEmpty();
  }

  @Test
  void theUnitsHoldingAMembersConceptShipsNameEveryOneAndANullForAShipWithoutOne() {
    ship(kraken, alpha, false);
    ship(odin, null, false);
    ship(arrow, bravo, false);
    seed.ship(seed.user("other"), kraken, HangarFixtures.ownedBy(bravo));
    shipRepository.flush();

    assertThat(shipRepository.findOrgUnitIdsOfConceptShipsOwnedBy(owner.getId()))
        .as("the Arrow is no concept ship, and the other member's Kraken is not the owner's")
        .containsExactlyInAnyOrder(alpha.getId(), null);
    assertThat(shipRepository.findOrgUnitIdsOfConceptShipsOwnedBy(UUID.randomUUID())).isEmpty();
  }

  /**
   * Reads the type rows of the unit overview.
   *
   * @param adminAll whether the caller is an admin without a pin
   * @param pin the pinned unit, or {@code null}
   * @param memberUnits the caller's units without a pin
   * @param search the search term
   * @return the page of the type rows with their counts
   */
  private Page<ShipTypeCounts> typeRows(
      boolean adminAll, @Nullable UUID pin, Collection<UUID> memberUnits, String search) {
    return shipRepository.countShipsByType(
        adminAll, pin, memberUnits, search, PageRequest.of(0, 50));
  }

  /**
   * Reads the concept rows of the unit overview.
   *
   * @param adminAll whether the caller is an admin without a pin
   * @param pin the pinned unit, or {@code null}
   * @param memberUnits the caller's units without a pin
   * @param search the search term
   * @return one row per concept type
   */
  private List<ShipTypeCount> conceptRows(
      boolean adminAll, @Nullable UUID pin, Collection<UUID> memberUnits, String search) {
    return shipRepository.countConceptShipsByType(adminAll, pin, memberUnits, search);
  }

  private Manufacturer manufacturer(@NotNull String name) {
    Manufacturer manufacturer = new Manufacturer();
    manufacturer.setName(name);
    manufacturer.setAbbreviation("UO" + UUID.randomUUID().toString().substring(0, 5));
    return manufacturerRepository.save(manufacturer);
  }

  /**
   * Saves a ship type an administrator marked a concept ship; the mapping never writes the
   * override, so the column is set in place.
   */
  private ShipType conceptShipType(@NotNull String name, @NotNull Manufacturer manufacturer) {
    ShipType type = seed.shipType(name, true, unsaved -> unsaved.setManufacturer(manufacturer));
    jdbc.update(
        "UPDATE ship_type SET concept_override = 'CONCEPT_SHIP' WHERE id = ?", type.getId());
    return type;
  }

  /** Saves an own ship of the test's owner, of unknown origin and named with the test's tag. */
  private void ship(@NotNull ShipType type, @Nullable OrgUnit unit, boolean fitted) {
    seed.ship(
        owner,
        type,
        ship -> {
          ship.setName(TAG + " " + UUID.randomUUID());
          ship.setOrigin(ShipOrigin.UNKNOWN);
          ship.setFitted(fitted);
          ship.setOwningOrgUnit(unit);
        });
  }

  /** Saves a loaner row the reconciler keeps: no name, no insurance, the origin {@code LOANER}. */
  private void loaner(
      @NotNull User member, @NotNull ShipType type, @Nullable OrgUnit unit, boolean fitted) {
    seed.ship(
        member,
        type,
        loaner -> {
          loaner.setName(null);
          loaner.setInsurance(null);
          loaner.setOrigin(ShipOrigin.LOANER);
          loaner.setFitted(fitted);
          loaner.setOwningOrgUnit(unit);
        });
  }
}
