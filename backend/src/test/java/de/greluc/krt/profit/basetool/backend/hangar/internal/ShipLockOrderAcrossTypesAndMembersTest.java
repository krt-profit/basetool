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

import static de.greluc.krt.profit.basetool.backend.support.HangarFixtures.ownedBy;
import static de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures.persistedSquadron;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptMarkShipCounts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusChange;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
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
 * Plays writes that take several ships, the higher id first unless they lock them in order, against
 * a writer that locks the same ships in ascending order.
 */
@SpringBootTest
class ShipLockOrderAcrossTypesAndMembersTest {

  private static final Instant LIVE_AT = Instant.parse("2000-01-01T00:00:00Z");

  @Autowired private ApplicationContext context;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private HangarConceptMarks conceptMarks;
  @Autowired private HangarPatchWipeService patchWipe;
  @Autowired private LoanerHoldings loanerHoldings;
  @Autowired private HangarShipOriginService origins;
  @Autowired private HangarService hangarService;
  @Autowired private HangarFittedResetService fittedReset;
  @Autowired private SquadronRepository squadrons;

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
  void endingTheLoanersOfTwoMembersAndAResetOfTheirMarks_doNotDeadlock() throws Exception {
    List<User> members =
        Stream.of(hangar.user("one"), hangar.user("two"))
            .sorted(Comparator.comparing(User::getId))
            .toList();
    UUID high =
        hangar
            .ship(
                members.getFirst(), hangar.shipType("Polaris", true), HangarFixtures.LOANER)
            .getId();
    UUID low =
        hangar
            .ship(members.getLast(), hangar.shipType("Mole", true), HangarFixtures.LOANER)
            .getId();
    StoredHighFirst loaners = storedHighFirst(high, low);
    List.of(loaners.high(), loaners.low())
        .forEach(loaner ->
            jdbc.update("INSERT INTO ship_active_loadout (ship_id) VALUES (?)", loaner));
    List<UUID> owners = members.stream().map(User::getId).toList();

    LoanerReconcile ended =
        race.whileLockIsAwaited(
            () -> lockMark(loaners.low()),
            null,
            () -> lockMark(loaners.high()),
            null,
            () ->
                transactions.execute(
                    _ -> loanerHoldings.reconcile(owners, LoanerTrigger.REPAIR)));

    assertThat(ended.byMember()).containsOnlyKeys(owners);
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

  @Test
  void theHomeLocationOfTwoShipsAndAWriterOfBoth_doNotDeadlock() throws Exception {
    User member = hangar.user("owner");
    ShipType type = hangar.shipType("Mole", true);
    UUID home =
        committed.place(TestPlaces.insertHomeLocation(jdbc, "ShipOrder " + UUID.randomUUID()));
    StoredHighFirst ships =
        storedHighFirst(hangar.ship(member, type).getId(), hangar.ship(member, type).getId());

    Integer moved =
        besideAWriterOf(
            ships,
            LockRace.Caller.of(member.getId(), Roles.KRT_MEMBER),
            () -> hangarService.setHomeLocationForMyShips(member.getId(), home));

    assertThat(moved).isEqualTo(2);
  }

  @Test
  void theFittedResetOfTwoShipsAndAWriterOfBoth_doNotDeadlock() throws Exception {
    Squadron unit =
        persistedSquadron(
            squadrons, "ShipOrder " + UUID.randomUUID().toString().substring(0, 8), null);
    committed.orgUnit(unit.getId());
    ShipType type = hangar.shipType("Mole", true);
    Consumer<Ship> fitted = ownedBy(unit).andThen(ship -> ship.setFitted(true));
    StoredHighFirst ships =
        storedHighFirst(
            hangar.ship(hangar.user("one"), type, fitted).getId(),
            hangar.ship(hangar.user("two"), type, fitted).getId());

    besideAWriterOf(
        ships,
        new LockRace.Caller(hangar.user("admin").getId(), Roles.ADMIN, unit.getId()),
        () -> {
          fittedReset.resetAllFittedStatus();
          return null;
        });

    assertThat(
            jdbc.queryForList(
                "SELECT fitted FROM ship WHERE id IN (?, ?)",
                Boolean.class,
                ships.low(),
                ships.high()))
        .containsExactly(false, false);
  }

  @Test
  void aRetypeThatEndsALoanerBelowTheShipAndAWriterOfBoth_doNotDeadlock() throws Exception {
    User member = hangar.user("owner");
    StoredHighFirst ships = shipAboveItsLoaner(member, _ -> {});
    ShipType mole = hangar.shipType("Mole", true);

    besideAWriterOf(
        ships,
        LockRace.Caller.of(member.getId(), Roles.KRT_MEMBER),
        () ->
            hangarService.updateShip(
                member.getId(),
                ships.high(),
                new ShipRequestDto(null, mole.getId(), "LTI", null, false, null, null, null)));

    assertThat(shipsOf(member)).containsExactly(ships.high());
  }

  @Test
  void aWipeThatEndsALoanerBelowTheWipedShipAndAWriterOfBoth_doNotDeadlock() throws Exception {
    User member = hangar.user("owner");
    StoredHighFirst ships = shipAboveItsLoaner(member, ship -> ship.setOrigin(ShipOrigin.IN_GAME));
    jdbc.update(
        "UPDATE ship SET created_at = ? WHERE id = ?",
        Timestamp.from(LIVE_AT.minusSeconds(1)),
        ships.high());

    besideAWriterOf(
        ships,
        LockRace.Caller.of(hangar.user("admin").getId(), Roles.ADMIN),
        () ->
            transactions.execute(_ -> {
              patchWipe.lockMembers(Set.of(member.getId()));
              return patchWipe.wipe(LIVE_AT, UUID.randomUUID(), "0.1");
            }));

    assertThat(shipsOf(member)).isEmpty();
  }

  /** Seeds a ship and the loaner only it grants, whose id lies below the ship's. */
  private StoredHighFirst shipAboveItsLoaner(User member, Consumer<Ship> details) {
    ShipType granting = hangar.shipType("Kraken", false);
    ShipType loaner = hangar.shipType("Polaris", true);
    UUID low = LockRace.lowId();
    UUID high = LockRace.highId();
    renumber(hangar.ship(member, granting, details).getId(), high);
    renumber(hangar.ship(member, loaner, HangarFixtures.LOANER).getId(), low);
    HangarFixtures.grantLoaner(jdbc, granting.getId(), loaner.getId());
    return new StoredHighFirst(low, high);
  }

  private List<UUID> shipsOf(User member) {
    return jdbc.queryForList("SELECT id FROM ship WHERE owner_id = ?", UUID.class, member.getId());
  }

  private List<UUID> lockMark(UUID ship) {
    return jdbc.queryForList(
        "SELECT ship_id FROM ship_active_loadout WHERE ship_id = ? FOR UPDATE",
        UUID.class,
        ship);
  }

  /** Gives two ships new ids so that a scan of the table meets the higher one first. */
  private StoredHighFirst storedHighFirst(UUID one, UUID other) {
    UUID low = LockRace.lowId();
    UUID high = LockRace.highId();
    renumber(one, high);
    renumber(other, low);
    return new StoredHighFirst(low, high);
  }

  private <T> T besideAWriterOf(StoredHighFirst ships, LockRace.Caller caller, Supplier<T> write)
      throws Exception {
    return race.whileShipIsAwaited(
        ships.low(),
        null,
        () -> jdbc.queryForList("SELECT id FROM ship WHERE id = ? FOR UPDATE", ships.high()),
        caller,
        write);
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

  /** Two ships, the higher id stored before the lower one. */
  private record StoredHighFirst(UUID low, UUID high) {}

  /** A member's concept ship type and two loaners, one id on either side of the sign bit. */
  private record Loaners(
      UUID owner, UUID granting, UUID lowType, UUID highType, UUID low, UUID high) {}
}
