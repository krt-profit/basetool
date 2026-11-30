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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixApplications;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFixture;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixParser;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixRevisions;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixTextRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerTextMappings;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeChangeResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeShipChangeSet;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import jakarta.persistence.EntityManager;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * The loaner counters of a ship change set's result (REQ-XCH-017): the loaners the batch's
 * reconcile added and removed, and the mission units a loaner left because the batch removed its
 * granting ship, each counted only when written. Ada's Kraken grants a Polaris and a Mole under the
 * applied matrix. Runs in a rolled-back transaction, so the matrix never reaches another test.
 */
@SpringBootTest
@Transactional
class ExchangeShipLoanerCountsIntegrationTest {

  private static final String TAG = "Xlc" + UUID.randomUUID().toString().substring(0, 8);
  private static final String LTI = "{\"kind\":\"LTI\"}";

  @Autowired private ExchangeShipWriteService writeService;
  @Autowired private LoanerMatrixParser parser;
  @Autowired private LoanerMatrixRevisions revisions;
  @Autowired private LoanerMatrixTextRepository texts;
  @Autowired private LoanerTextMappings mappings;
  @Autowired private LoanerMatrixApplications applications;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ObjectMapper objectMapper;

  private ShipType kraken;
  private ShipType polaris;
  private ExchangeCaller caller;

  @BeforeEach
  void setUp() {
    jdbc.update("DELETE FROM loaner_matrix_text");
    jdbc.update("DELETE FROM loaner_matrix_revision");
    kraken = shipType("Kraken", false);
    polaris = shipType("Polaris", true);
    ShipType mole = shipType("Mole", true);
    LoanerMatrixFixture matrix =
        new LoanerMatrixFixture(parser, revisions, texts, mappings, applications, entityManager);
    matrix.keep(new String[][] {{"Kraken", "Polaris, Mole"}});
    matrix.mapShip("Kraken", kraken);
    matrix.mapLoaner("Polaris", polaris);
    matrix.mapLoaner("Mole", mole);
    caller = new ExchangeCaller(member().getId(), "vk-counts", "Kx9_" + "c".repeat(39));
  }

  @Test
  void aBatchCountsTheLoanersItsReconcileAddedAndADryRunCountsNone() {
    String create = changeSet(false, createKraken());

    ExchangeChangeResultDto preview =
        writeService.apply(caller, read(changeSet(true, createKraken())));
    assertThat(preview.applied()).isEqualTo(1);
    assertThat(preview.loanersAdded()).isZero();
    assertThat(preview.loanersRemoved()).isZero();
    assertThat(loaners()).isZero();

    ExchangeChangeResultDto result = writeService.apply(caller, read(create));

    assertThat(result.applied()).isEqualTo(1);
    assertThat(result.loanersAdded()).isEqualTo(2);
    assertThat(result.loanersRemoved()).isZero();
    assertThat(result.detachedFromMissions()).isZero();
    assertThat(loaners()).isEqualTo(2);
  }

  @Test
  void removingTheGrantingShipCountsTheLoanersRemovedAndTheUnitsTheyLeft() {
    writeService.apply(caller, read(changeSet(false, createKraken())));
    UUID krakenShip = shipOf(kraken);
    UUID mission = UUID.randomUUID();
    jdbc.update("INSERT INTO mission (id, name, version) VALUES (?, ?, 0)", mission, TAG + " op");
    jdbc.update(
        "INSERT INTO mission_unit (id, mission_id, ship_id, name, high_value_unit, version)"
            + " VALUES (?, ?, ?, 'Alpha', false, 0)",
        UUID.randomUUID(),
        mission,
        shipOf(polaris));
    String remove =
        "{\"op\":\"remove\",\"shipId\":\"%s\",\"version\":%d}"
            .formatted(krakenShip, version(krakenShip));

    ExchangeChangeResultDto result = writeService.apply(caller, read(changeSet(false, remove)));

    assertThat(result.applied()).isEqualTo(1);
    assertThat(result.loanersAdded()).isZero();
    assertThat(result.loanersRemoved()).isEqualTo(2);
    assertThat(result.detachedFromMissions()).as("the Polaris left its unit").isEqualTo(1);
    assertThat(loaners()).isZero();
  }

  private @NotNull String createKraken() {
    return "{\"op\":\"upsert\",\"externalId\":\"vk-kraken\",\"shipType\":{\"bt\":\""
        + kraken.getId()
        + "\"},\"insurance\":"
        + LTI
        + "}";
  }

  private static @NotNull String changeSet(boolean dryRun, @NotNull String... ops) {
    return "{\"dryRun\":" + dryRun + ",\"ops\":[" + String.join(",", ops) + "]}";
  }

  private @NotNull ExchangeShipChangeSet read(@NotNull String json) {
    return objectMapper.readValue(json, ExchangeShipChangeSet.class);
  }

  private int loaners() {
    entityManager.flush();
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM ship WHERE owner_id = ? AND origin = 'LOANER'",
            Integer.class,
            caller.member()));
  }

  private @NotNull UUID shipOf(@NotNull ShipType type) {
    entityManager.flush();
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT id FROM ship WHERE owner_id = ? AND ship_type_id = ?",
            UUID.class,
            caller.member(),
            type.getId()));
  }

  private long version(@NotNull UUID ship) {
    return Objects.requireNonNull(
        jdbc.queryForObject("SELECT version FROM ship WHERE id = ?", Long.class, ship));
  }

  private @NotNull User member() {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(TAG + "-ada");
    user.getRoles().add(roleRepository.findByCode(Roles.KRT_MEMBER).orElseThrow());
    return userRepository.saveAndFlush(user);
  }

  private @NotNull ShipType shipType(@NotNull String name, boolean withGuid) {
    ShipType type = new ShipType();
    type.setName(TAG + " " + name);
    type.setP4kUuid(withGuid ? UUID.randomUUID() : null);
    return shipTypeRepository.saveAndFlush(type);
  }
}
