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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixApplications;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFixture;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixParser;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixRevisions;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixTextRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerTextMappings;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import jakarta.persistence.EntityManager;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Every catalogue trigger that moves a ship type's status re-announces each ship of the type in the
 * exchange ship feed of its holder, once per trigger (REQ-XCH-017): a loaner matrix revision
 * applied, a mapping edit of a text of the revision in force and a P4K write of the type's GUID.
 * Each trigger commits on its own, since the feed announces a ship at most once per transaction.
 */
@SpringBootTest
class CatalogueTriggerReannouncementIntegrationTest {

  private static final String TAG = "Reannounce" + UUID.randomUUID().toString().substring(0, 8);

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  @Autowired private P4kConceptMarks conceptMarks;
  @Autowired private LoanerMatrixParser parser;
  @Autowired private LoanerMatrixRevisions revisions;
  @Autowired private LoanerMatrixTextRepository texts;
  @Autowired private LoanerTextMappings mappings;
  @Autowired private LoanerMatrixApplications applications;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShipRepository shipRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;

  private LoanerMatrixFixture matrix;
  private ShipType hullD;
  private ShipType hullE;
  private ShipType hullC;
  private User ada;
  private Ship adasHull;

  @BeforeEach
  void setUp() {
    wipeMatrix();
    matrix =
        new LoanerMatrixFixture(parser, revisions, texts, mappings, applications, entityManager);
    hullD = shipType("Hull D", false);
    hullE = shipType("Hull E", false);
    hullC = shipType("Hull C", true);
    ada = user();
    adasHull = ship(ada, hullD);
  }

  @AfterEach
  void tearDown() {
    wipeMatrix();
  }

  @Test
  void aRevisionAppliedAMappingEditAndAP4kGuidWriteEachReannounceTheTypesShips() {
    inTransaction(() -> {
      matrix.keep(new String[][] {{"Hull D", "Hull C"}});
      matrix.mapShip("Hull D", hullD);
    });
    int beforeApply = announcements();

    inTransaction(() -> matrix.mapLoaner("Hull C", hullC));

    assertThat(status(hullD)).isEqualTo(ShipTypeStatus.CONCEPT_SHIP);
    assertThat(announcements()).as("the revision applied").isEqualTo(beforeApply + 1);

    inTransaction(() -> matrix.mapShip("Hull D", hullE));

    assertThat(status(hullD)).isEqualTo(ShipTypeStatus.NOT_IN_GAME);
    assertThat(announcements()).as("the mapping edit").isEqualTo(beforeApply + 2);

    inTransaction(() -> matrix.mapShip("Hull D", hullD));
    inTransaction(() -> {
      P4kConceptMarks.GuidHolders guids = conceptMarks.before();
      jdbc.update(
          "UPDATE ship_type SET p4k_uuid = ? WHERE id = ?", UUID.randomUUID(), hullD.getId());
      conceptMarks.settle(guids);
    });

    assertThat(status(hullD)).isEqualTo(ShipTypeStatus.FLIGHT_READY);
    assertThat(announcements())
        .as("the mapping back and the P4K write, each once")
        .isEqualTo(beforeApply + 4);
  }

  /**
   * Runs a step in a transaction of its own that commits.
   *
   * @param step the catalogue writes of one trigger
   */
  private void inTransaction(@NotNull Runnable step) {
    transactions.executeWithoutResult(_ -> step.run());
  }

  /**
   * Counts the entries of Ada's ship in her exchange ship feed.
   *
   * @return how often the feed announced it
   */
  private int announcements() {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM exchange_change WHERE user_id = ? AND resource = 'SHIP'"
                + " AND entity_key = ?",
            Integer.class,
            ada.getId(),
            adasHull.getId().toString()));
  }

  private ShipTypeStatus status(@NotNull ShipType type) {
    return ConceptShips.typeStatus(shipTypeRepository.findById(type.getId()).orElseThrow());
  }

  /**
   * Removes every kept revision, text and RSI report row, which the matrix tests own between them;
   * keeping a revision reports its rows to the RSI sync report.
   */
  private void wipeMatrix() {
    jdbc.update("DELETE FROM loaner_matrix_text");
    jdbc.update("DELETE FROM loaner_matrix_revision");
    jdbc.update("DELETE FROM external_sync_report WHERE source_system = 'RSI'");
  }

  private User user() {
    User user = new User();
    user.setId(committed.user(UUID.randomUUID()));
    user.setUsername(TAG + "-ada-" + UUID.randomUUID());
    return userRepository.saveAndFlush(user);
  }

  private ShipType shipType(@NotNull String name, boolean withGuid) {
    ShipType type = new ShipType();
    type.setName(TAG + " " + name);
    type.setP4kUuid(withGuid ? UUID.randomUUID() : null);
    ShipType saved = shipTypeRepository.saveAndFlush(type);
    committed.shipType(saved.getId());
    return saved;
  }

  private Ship ship(@NotNull User owner, @NotNull ShipType type) {
    Ship ship = new Ship();
    ship.setName("Private name " + UUID.randomUUID());
    ship.setShipType(type);
    ship.setInsurance("LTI");
    ship.setOwner(owner);
    ship.setOrigin(ShipOrigin.PLEDGE);
    return shipRepository.saveAndFlush(ship);
  }
}
