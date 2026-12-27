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

import static de.greluc.krt.profit.basetool.backend.support.HangarFixtures.LOANER;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusChange;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.CrossedMissionUnits;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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
 * Plays every hangar write that releases several mission units from their ships, the higher unit
 * first unless it locks them in order, against a writer that locks the same units in ascending
 * order.
 */
@SpringBootTest
class MissionUnitLockOrderTest {

  private static final Instant LIVE_AT = Instant.parse("2000-01-01T00:00:00Z");
  private static final Instant BEFORE = Instant.parse("1999-06-01T00:00:00Z");

  @Autowired private ApplicationContext context;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private HangarService hangarService;
  @Autowired private HangarPatchWipeService patchWipe;
  @Autowired private HangarConceptMarks conceptMarks;
  @Autowired private HangarLoanerVisibility visibility;
  @Autowired private LoanerHoldings loanerHoldings;

  /** Removes the missions, the members and the ship types with their ships. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private LockRace race;
  private HangarFixtures hangar;
  private User member;
  private UUID owner;

  @BeforeEach
  void setUp() {
    race = new LockRace(transactions, jdbc);
    hangar =
        HangarFixtures.of(context)
            .withTag("UnitOrder" + UUID.randomUUID())
            .withCommitted(committed);
    member = hangar.user("owner");
    owner = member.getId();
  }

  @AfterEach
  void closeRace() {
    race.close();
  }

  @Test
  void anEmptiedHangar() throws Exception {
    ShipType type = hangar.shipType("Mole", true);

    assertReleased(
        numbered(hangar.ship(member, type), LockRace.lowId()),
        numbered(hangar.ship(member, type), LockRace.highId()),
        this::emptyHangar);
  }

  @Test
  void anEmptiedHangar_whoseLoanerGoesToo() throws Exception {
    Granted granted = granted();

    assertReleased(granted.ship(), granted.loaner(), this::emptyHangar);
  }

  @Test
  void aDeletedShip_whoseLoanerGoesToo() throws Exception {
    Granted granted = granted();

    assertReleased(
        granted.ship(), granted.loaner(), () -> hangarService.deleteShip(owner, granted.ship()));
  }

  @Test
  void aWipedHangar() throws Exception {
    ShipType type = hangar.shipType("Mole", true);
    UUID first = numbered(hangar.ship(member, type), LockRace.lowId());
    UUID last = numbered(hangar.ship(member, type), LockRace.highId());
    jdbc.update(
        "UPDATE ship SET origin = 'IN_GAME', created_at = ? WHERE owner_id = ?",
        Timestamp.from(BEFORE),
        owner);

    assertReleased(first, last, this::wipe);
  }

  @Test
  void theEndedLoanersOfTwoMembers() throws Exception {
    List<User> members =
        Stream.of(member, hangar.user("other")).sorted(Comparator.comparing(User::getId)).toList();
    ShipType type = hangar.shipType("Polaris", true);
    UUID first = hangar.ship(members.getFirst(), type, LOANER).getId();
    UUID last = hangar.ship(members.getLast(), type, LOANER).getId();

    assertReleased(
        first,
        last,
        () ->
            transactions.execute(_ ->
                loanerHoldings.reconcile(
                    members.stream().map(User::getId).toList(), LoanerTrigger.REPAIR)));
  }

  @Test
  void theShipsOfTwoTypesThatBecomeConceptShips() throws Exception {
    ShipType firstType = hangar.shipType("Idris", true);
    ShipType lastType = hangar.shipType("Polaris", true);

    assertReleased(
        hangar.ship(member, firstType).getId(),
        hangar.ship(member, lastType).getId(),
        () ->
            transactions.execute(_ ->
                conceptMarks.typeStatusesChanged(
                    List.of(becameConcept(firstType), becameConcept(lastType)))));
  }

  @Test
  void theHiddenLoaners() throws Exception {
    UUID first = numbered(loaner("Polaris"), LockRace.lowId());
    UUID last = numbered(loaner("Mole"), LockRace.highId());

    assertReleased(first, last, () -> visibility.bulkSetHidden(owner, List.of(first, last), true));
  }

  @Test
  void aRetypedShipThatFliesInTwoUnits() throws Exception {
    ShipType kraken = hangar.shipType("Kraken", false);
    ShipType concept = transactions.execute(_ -> hangar.markConcept(kraken));
    Ship ship = hangar.ship(member, hangar.shipType("Mole", true));

    assertReleased(
        ship.getId(),
        ship.getId(),
        () ->
            hangarService.updateShip(
                owner,
                ship.getId(),
                new ShipRequestDto(
                    ship.getName(),
                    concept.getId(),
                    ship.getInsurance(),
                    null,
                    false,
                    ship.getVersion(),
                    null,
                    ShipOrigin.PLEDGE)));
  }

  @Test
  void aRetypedShip_whoseLoanerGoesToo() throws Exception {
    Granted granted = granted();
    ShipType concept =
        transactions.execute(_ -> hangar.markConcept(hangar.shipType("Idris", false)));

    assertReleased(
        granted.ship(),
        granted.loaner(),
        () ->
            hangarService.updateShip(
                owner,
                granted.ship(),
                new ShipRequestDto(
                    null, concept.getId(), "LTI", null, false, null, null, ShipOrigin.PLEDGE)));
  }

  @Test
  void aWipedShip_whoseLoanerGoesToo() throws Exception {
    Granted granted = granted();
    jdbc.update(
        "UPDATE ship SET origin = 'IN_GAME', created_at = ? WHERE id = ?",
        Timestamp.from(BEFORE),
        granted.ship());

    assertReleased(granted.ship(), granted.loaner(), this::wipe);
  }

  /**
   * Runs a write beside a unit writer and checks that both units lost their ships.
   *
   * @param first the ship the write releases first
   * @param last the ship the write releases last
   * @param write the write
   * @throws Exception when one of the two writes failed
   */
  private void assertReleased(UUID first, UUID last, Supplier<?> write) throws Exception {
    CrossedMissionUnits units = CrossedMissionUnits.carrying(jdbc, committed, first, last);

    units.besideAUnitWriter(race, LockRace.Caller.of(owner, Roles.KRT_MEMBER), write);

    assertThat(units.ships()).hasSize(2).containsOnlyNulls();
  }

  private Object wipe() {
    return transactions.execute(_ -> {
      patchWipe.lockMembers(Set.of(owner));
      return patchWipe.wipe(LIVE_AT, UUID.randomUUID(), "0.1");
    });
  }

  private Object emptyHangar() {
    hangarService.deleteAllShipsForUser(owner);
    return true;
  }

  /** Seeds a ship and the loaner it grants. */
  private Granted granted() {
    ShipType granting = hangar.shipType("Kraken", false);
    ShipType loanerType = hangar.shipType("Polaris", true);
    UUID ship = hangar.ship(member, granting).getId();
    UUID loaner = hangar.ship(member, loanerType, LOANER).getId();
    HangarFixtures.grantLoaner(jdbc, granting.getId(), loanerType.getId());
    return new Granted(ship, loaner);
  }

  private Ship loaner(String type) {
    return hangar.ship(member, hangar.shipType(type, true), LOANER);
  }

  private UUID numbered(Ship ship, UUID id) {
    jdbc.update("UPDATE ship SET id = ? WHERE id = ?", id, ship.getId());
    return id;
  }

  private static ShipTypeStatusChange becameConcept(ShipType type) {
    return new ShipTypeStatusChange(
        type.getId(), ShipTypeStatus.FLIGHT_READY, ShipTypeStatus.CONCEPT_SHIP);
  }

  /** A ship of a concept type and the loaner it grants. */
  private record Granted(UUID ship, UUID loaner) {}
}
