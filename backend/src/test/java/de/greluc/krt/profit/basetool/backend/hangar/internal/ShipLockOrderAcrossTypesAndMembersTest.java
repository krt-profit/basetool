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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptMarkShipCounts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusChange;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Plays writes that take the ships of several types or members, the higher id first, against a
 * writer that locks the same ships in ascending order.
 */
@SpringBootTest
class ShipLockOrderAcrossTypesAndMembersTest {

  @Autowired private ApplicationContext context;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private HangarConceptMarks conceptMarks;
  @Autowired private LoanerHoldings loanerHoldings;
  @Autowired private HangarShipOriginService origins;

  /** Removes the members and the ship types with their ships. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private LockRace race;
  private HangarFixtures hangar;

  @BeforeEach
  void setUp() {
    race = new LockRace(transactions, jdbc);
    hangar =
        HangarFixtures.of(context)
            .withTag("ShipOrder" + UUID.randomUUID())
            .withCommitted(committed);
  }

  @AfterEach
  void closeRace() {
    race.close();
  }

  @Test
  void conceptMarksOfTwoTypesAndABulkChangeOverBoth_doNotDeadlock() throws Exception {
    User member = hangar.user("owner");
    UUID owner = member.getId();
    hangar.ship(member, hangar.shipType("Idris", true));
    hangar.ship(member, hangar.shipType("Polaris", true));
    List<UUID> ships =
        jdbc.queryForList("SELECT id FROM ship WHERE owner_id = ? ORDER BY id", UUID.class, owner);
    List<UUID> types =
        jdbc.queryForList(
            "SELECT ship_type_id FROM ship WHERE owner_id = ? ORDER BY id DESC", UUID.class, owner);
    List<ShipTypeStatusChange> changes =
        types.stream()
            .map(type ->
                new ShipTypeStatusChange(
                    type, ShipTypeStatus.FLIGHT_READY, ShipTypeStatus.CONCEPT_SHIP))
            .toList();

    Map<UUID, ConceptMarkShipCounts> counts =
        race.whileShipIsAwaited(
            ships.getFirst(),
            LockRace.Caller.of(owner, Roles.KRT_MEMBER),
            () -> origins.bulkChangeOrigin(owner, ships, ShipOrigin.IN_GAME),
            null,
            () -> transactions.execute(_ -> conceptMarks.typeStatusesChanged(changes)));

    assertThat(counts).containsOnlyKeys(types);
    assertThat(counts.values()).containsOnly(new ConceptMarkShipCounts(1, 0));
  }

  @Test
  void endingTheLoanersOfTwoMembersAndAWriterOfBoth_doNotDeadlock() throws Exception {
    List<User> members =
        Stream.of(hangar.user("one"), hangar.user("two"))
            .sorted(Comparator.comparing(User::getId))
            .toList();
    UUID first = members.getFirst().getId();
    UUID second = members.getLast().getId();
    hangar.ship(members.getFirst(), hangar.shipType("Polaris", true), HangarFixtures.LOANER);
    hangar.ship(members.getFirst(), hangar.shipType("Mole", true), HangarFixtures.LOANER);
    List<UUID> loaners =
        jdbc.queryForList("SELECT id FROM ship WHERE owner_id = ? ORDER BY id", UUID.class, first);
    jdbc.update("UPDATE ship SET owner_id = ? WHERE id = ?", second, loaners.getFirst());

    LoanerReconcile ended =
        race.whileShipIsAwaited(
            loaners.getFirst(),
            null,
            () ->
                jdbc.queryForList("SELECT id FROM ship WHERE id = ? FOR UPDATE", loaners.getLast()),
            null,
            () ->
                transactions.execute(
                    _ -> loanerHoldings.reconcile(List.of(first, second), LoanerTrigger.REPAIR)));

    assertThat(ended.byMember()).containsOnlyKeys(first, second);
  }

  @Test
  void rewritingTwoKeptLoanersAndAWriterOfBoth_doNotDeadlock() throws Exception {
    Loaners loaners = loanersOnBothSides();
    HangarFixtures.grantLoaner(jdbc, loaners.granting(), loaners.lowType());
    HangarFixtures.grantLoaner(jdbc, loaners.granting(), loaners.highType());

    reconcileBesideAWriterOf(loaners);

    assertThat(grantingTypes(loaners.low())).contains(loaners.granting().toString());
    assertThat(grantingTypes(loaners.high())).contains(loaners.granting().toString());
  }

  @Test
  void rewritingAKeptLoanerAndEndingAnotherBesideAWriterOfBoth_doNotDeadlock() throws Exception {
    Loaners loaners = loanersOnBothSides();
    HangarFixtures.grantLoaner(jdbc, loaners.granting(), loaners.highType());

    reconcileBesideAWriterOf(loaners);

    assertThat(
            jdbc.queryForList(
                "SELECT id FROM ship WHERE origin = 'LOANER' AND owner_id = ?",
                UUID.class,
                loaners.owner()))
        .containsExactly(loaners.high());
    assertThat(grantingTypes(loaners.high())).contains(loaners.granting().toString());
  }

  /**
   * Seeds a member with a concept ship and two loaners that store no granting type yet, the ids of
   * which PostgreSQL and Java order the other way round.
   */
  private Loaners loanersOnBothSides() {
    User member = hangar.user("owner");
    ShipType granting = hangar.shipType("Kraken", false);
    ShipType lowType = hangar.shipType("Polaris", true);
    ShipType highType = hangar.shipType("Mole", true);
    hangar.ship(member, granting);
    UUID low = LockRace.lowId();
    UUID high = LockRace.highId();
    renumber(hangar.ship(member, lowType, HangarFixtures.LOANER).getId(), low);
    renumber(hangar.ship(member, highType, HangarFixtures.LOANER).getId(), high);
    return new Loaners(
        member.getId(), granting.getId(), lowType.getId(), highType.getId(), low, high);
  }

  private void renumber(UUID ship, UUID id) {
    jdbc.update("UPDATE ship SET id = ? WHERE id = ?", id, ship);
  }

  private void reconcileBesideAWriterOf(Loaners loaners) throws Exception {
    race.whileShipIsAwaited(
        loaners.low(),
        null,
        () -> jdbc.queryForList("SELECT id FROM ship WHERE id = ? FOR UPDATE", loaners.high()),
        null,
        () ->
            transactions.execute(
                _ -> loanerHoldings.reconcile(List.of(loaners.owner()), LoanerTrigger.REPAIR)));
  }

  private String grantingTypes(UUID loaner) {
    return jdbc.queryForObject(
        "SELECT CAST(loaner_granting_types AS text) FROM ship WHERE id = ?", String.class, loaner);
  }

  /** A member's concept ship type and two loaners, one id on either side of the sign bit. */
  private record Loaners(
      UUID owner, UUID granting, UUID lowType, UUID highType, UUID low, UUID high) {}
}
