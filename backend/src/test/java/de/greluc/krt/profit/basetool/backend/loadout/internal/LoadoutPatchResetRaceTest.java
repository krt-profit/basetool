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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusChange;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipCommands;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipsBusyException;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarConceptMarks;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarService;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarUserErasure;
import de.greluc.krt.profit.basetool.backend.hangar.internal.HangarUserErasureLock;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.patchchange.api.PatchKind;
import de.greluc.krt.profit.basetool.backend.patchchange.internal.PatchChangeOptions;
import de.greluc.krt.profit.basetool.backend.patchchange.internal.PatchChangeTrigger;
import de.greluc.krt.profit.basetool.backend.patchchange.internal.PatchCount;
import de.greluc.krt.profit.basetool.backend.patchchange.internal.PatchCountDto;
import de.greluc.krt.profit.basetool.backend.patchchange.internal.TriggerPatchChangeRequest;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Plays the reset of the active loadouts by a patch change against members' hangar writes
 * (REQ-LOADOUT-023). Every patch change rolls back, so the database the test classes share keeps
 * none of them.
 */
@SpringBootTest
class LoadoutPatchResetRaceTest {

  private static final String LABEL = "0.1";
  private static final Instant LIVE_AT = Instant.parse("2000-01-01T00:00:00Z");
  private static final Instant BEFORE = Instant.parse("1999-06-01T00:00:00Z");
  private static final Instant AFTER = Instant.parse("2000-06-01T00:00:00Z");
  private static final PatchChangeOptions RESET_ONLY =
      new PatchChangeOptions(Set.of(), false, false, false, false, true);

  @Autowired private ApplicationContext context;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private PatchChangeTrigger trigger;
  @Autowired private ShipCommands ships;
  @Autowired private LoadoutCommands loadouts;
  @Autowired private ActiveLoadoutService activeLoadouts;
  @Autowired private HangarService hangarService;
  @Autowired private HangarUserErasure erasure;
  @Autowired private HangarUserErasureLock erasureLock;
  @Autowired private HangarConceptMarks conceptMarks;
  @Autowired private ShipTypeRepository shipTypes;

  /** Removes the members and the ship types with their ships and loadouts. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private LockRace race;
  private HangarFixtures hangar;
  private ShipType gladius;
  private User adaAccount;
  private UUID ada;
  private UUID bob;
  private UUID adasShip;
  private UUID bobsShip;
  private LockRace.Caller admin;

  @BeforeEach
  void seed() {
    race = new LockRace(transactions, jdbc);
    hangar =
        HangarFixtures.of(context)
            .withTag("ResetRace" + UUID.randomUUID())
            .withCommitted(committed);
    gladius = LoadoutFixtures.of(context).withPorts(hangar.shipType("Gladius", true));
    adaAccount = hangar.user("ada");
    User bobAccount = hangar.user("bob");
    ada = adaAccount.getId();
    bob = bobAccount.getId();
    adasShip = marked(ada, renumbered(hangar.ship(adaAccount, gladius), LockRace.highId()));
    bobsShip = marked(bob, hangar.ship(bobAccount, gladius).getId());
    markAt(adasShip, BEFORE);
    markAt(bobsShip, BEFORE);
    admin = LockRace.Caller.of(hangar.user("admin").getId(), Roles.ADMIN);
  }

  @AfterEach
  void closeRace() {
    race.close();
  }

  @Test
  void aWriteThatRetypesAShipAndThenEndsALoanerBelowIt_doesNotDeadlockWithTheReset()
      throws Exception {
    ShipType mole = type("Mole");
    ShipType kraken = hangar.shipType("Kraken", false);
    UUID granting = hangar.ship(adaAccount, kraken).getId();
    UUID loaner = loanerBelow(kraken);

    LockRace.Held<Future<List<PatchCountDto>>> write =
        race.hold(
            LockRace.Caller.of(ada, Roles.KRT_MEMBER),
            () -> {
              ships.lockLoaners(ada);
              ships.updateShip(ada, adasShip, retypedTo(mole));
              Future<List<PatchCountDto>> patchChange = race.startWaiting(admin, this::reset);
              ships.deleteShip(ada, granting);
              ships.settleLoaners(ada);
              return patchChange;
            });

    assertThat(LockRace.finish(write.commit())).containsAll(cleared(1, 1));
    assertThat(exists(loaner)).isFalse();
  }

  @Test
  void anEmptiedHangar_doesNotDeadlockWithTheReset() throws Exception {
    ShipType kraken = hangar.shipType("Kraken", false);
    hangar.ship(adaAccount, kraken);
    UUID loaner = loanerBelow(kraken);

    List<PatchCountDto> counts =
        resetBehind(
            adasShip,
            LockRace.Caller.of(ada, Roles.KRT_MEMBER),
            () -> {
              hangarService.deleteAllShipsForUser(ada);
              return null;
            });

    assertThat(counts).containsAll(cleared(1, 1));
    assertThat(exists(loaner)).isFalse();
  }

  @Test
  void anErasedHangar_doesNotDeadlockWithTheReset() throws Exception {
    UUID loaner = loanerBelow(hangar.shipType("Kraken", false));

    List<PatchCountDto> counts =
        resetBehind(
            adasShip,
            admin,
            () ->
                transactions.execute(_ -> {
                  erasureLock.prepareErasure(ada);
                  return erasure.erase(ada, admin.userId());
                }));

    assertThat(counts).containsAll(cleared(1, 1));
    assertThat(exists(loaner)).isFalse();
  }

  @Test
  void twoTypesThatBecomeConceptShips_doNotDeadlockWithTheReset() throws Exception {
    ShipType first = type("Mole");
    ShipType second = type("Polaris");
    UUID above = marked(ada, renumbered(hangar.ship(adaAccount, first), LockRace.highId()));
    UUID below = marked(ada, renumbered(hangar.ship(adaAccount, second), LockRace.lowId()));
    markAt(above, BEFORE);
    markAt(below, BEFORE);

    List<PatchCountDto> counts =
        resetBehind(
            above,
            admin,
            () ->
                transactions.execute(_ -> {
                  shipTypes.lockLoanerGrants();
                  return conceptMarks.typeStatusesChanged(
                      List.of(becameConcept(first), becameConcept(second)));
                }));

    assertThat(counts).containsAll(cleared(2, 2));
  }

  @Test
  void aShipAddedWhileThePatchChangeRuns_isRefused_andNotAddedLater() throws Exception {
    LockRace.Held<List<PatchCountDto>> patchChange = race.holdRolledBack(admin, this::resetHere);

    Future<Ship> added =
        race.start(
            LockRace.Caller.of(ada, Roles.KRT_MEMBER),
            () ->
                hangarService.addShip(
                    ada,
                    new ShipRequestDto(
                        "Second",
                        gladius.getId(),
                        "LTI",
                        null,
                        false,
                        null,
                        null,
                        ShipOrigin.PLEDGE)));

    assertThatThrownBy(() -> LockRace.finish(added)).hasCauseInstanceOf(ShipsBusyException.class);
    assertThat(patchChange.commit()).containsAll(cleared(2, 2));
    assertThat(jdbc.queryForList("SELECT id FROM ship WHERE owner_id = ?", UUID.class, ada))
        .containsExactly(adasShip);
  }

  @Test
  void aMarkThatComesBackWhileThePatchChangeWaits_isClearedToo() throws Exception {
    markAt(bobsShip, AFTER);
    LockRace.Held<Void> write = race.hold(null, () -> lockLoaners(ada));
    Future<List<PatchCountDto>> patchChange = race.startWaiting(admin, this::reset);
    markAt(bobsShip, BEFORE);

    write.commit();

    assertThat(LockRace.finish(patchChange)).containsAll(cleared(2, 2));
  }

  @Test
  void aMarkThatComesBackBesideAnotherWriteOfItsMember_refusesThePatchChange() throws Exception {
    markAt(bobsShip, AFTER);
    LockRace.Held<Void> write = race.hold(null, () -> lockLoaners(ada));
    Future<List<PatchCountDto>> patchChange = race.startWaiting(admin, this::reset);
    markAt(bobsShip, BEFORE);
    try (LockRace other = new LockRace(transactions, jdbc)) {
      LockRace.Held<Void> bobsWrite = other.hold(null, () -> lockLoaners(bob));

      write.commit();

      assertThatThrownBy(() -> LockRace.finish(patchChange))
          .hasCauseInstanceOf(PessimisticLockingFailureException.class);
      bobsWrite.commit();
    }
    assertThat(List.of(adasShip, bobsShip))
        .allSatisfy(ship -> assertThat(activeLoadouts.of(ship).loadoutId()).isNotNull());
  }

  /**
   * Lets a write wait for the first mark it takes and the patch change queue behind it, then lets
   * both go on. A write that goes on to a mark the reset holds already deadlocks here.
   *
   * @param first the ship whose mark the write takes first
   * @param caller who writes
   * @param write the write, which opens its own transaction
   * @return what the patch change counted
   * @throws Exception when the write or the patch change failed or did not end in time
   */
  private @NotNull List<PatchCountDto> resetBehind(
      @NotNull UUID first, @NotNull LockRace.Caller caller, @NotNull Supplier<?> write)
      throws Exception {
    try (LockRace other = new LockRace(transactions, jdbc)) {
      LockRace.Held<?> mark =
          other.hold(
              null,
              () ->
                  jdbc.queryForList(
                      "SELECT ship_id FROM ship_active_loadout WHERE ship_id = ? FOR UPDATE",
                      first));
      Future<?> waiting = race.startWaiting(caller, write);
      Future<List<PatchCountDto>> patchChange = race.startWaiting(admin, this::reset);

      mark.commit();

      LockRace.finish(waiting);
      return LockRace.finish(patchChange);
    }
  }

  private @NotNull ShipType type(@NotNull String name) {
    return LoadoutFixtures.of(context).withPorts(hangar.shipType(name, true));
  }

  private static @NotNull ShipTypeStatusChange becameConcept(@NotNull ShipType type) {
    return new ShipTypeStatusChange(
        type.getId(), ShipTypeStatus.FLIGHT_READY, ShipTypeStatus.CONCEPT_SHIP);
  }

  /**
   * Gives Ada a loaner with an old mark whose id lies below that of her other marked ship.
   *
   * @param granting the ship type that grants it
   * @return the id of the loaner
   */
  private @NotNull UUID loanerBelow(@NotNull ShipType granting) {
    ShipType polaris = type("Polaris");
    UUID loaner =
        marked(
            ada,
            renumbered(hangar.ship(adaAccount, polaris, HangarFixtures.LOANER), LockRace.lowId()));
    markAt(loaner, BEFORE);
    HangarFixtures.grantLoaner(jdbc, granting.getId(), polaris.getId());
    return loaner;
  }

  /**
   * Triggers a patch change that only resets the active loadouts, and rolls it back.
   *
   * @return what the patch change counted
   */
  private @NotNull List<PatchCountDto> reset() {
    return transactions.execute(status -> {
      status.setRollbackOnly();
      return resetHere();
    });
  }

  /**
   * Triggers the patch change of {@link #reset()} in the running transaction.
   *
   * @return what the patch change counted
   */
  private @NotNull List<PatchCountDto> resetHere() {
    return trigger
        .trigger(
            new TriggerPatchChangeRequest(LABEL, PatchKind.REBUILD, LIVE_AT, RESET_ONLY, LABEL))
        .counts();
  }

  private static @NotNull List<PatchCountDto> cleared(int marks, int members) {
    return List.of(
        new PatchCountDto(PatchCount.ACTIVE_LOADOUTS_CLEARED, marks),
        new PatchCountDto(PatchCount.ACTIVE_LOADOUT_MEMBERS_AFFECTED, members));
  }

  private static @NotNull ShipRequestDto retypedTo(@NotNull ShipType type) {
    return new ShipRequestDto(null, type.getId(), "LTI", null, false, null, null, null);
  }

  private Void lockLoaners(@NotNull UUID member) {
    ships.lockLoaners(member);
    return null;
  }

  private @NotNull UUID renumbered(@NotNull Ship ship, @NotNull UUID id) {
    jdbc.update("UPDATE ship SET id = ? WHERE id = ?", id, ship.getId());
    return id;
  }

  private @NotNull UUID marked(@NotNull UUID owner, @NotNull UUID ship) {
    UUID loadout = loadouts.create(owner, ship, new LoadoutCreateRequest("Escort", null)).id();
    loadouts.changeActive(owner, ship, new ActiveLoadoutRequest(loadout, 0L));
    return ship;
  }

  private void markAt(@NotNull UUID ship, @NotNull Instant markedAt) {
    jdbc.update(
        "UPDATE ship_active_loadout SET marked_at = ? WHERE ship_id = ?",
        Timestamp.from(markedAt),
        ship);
  }

  private boolean exists(@NotNull UUID ship) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM ship WHERE id = ?)", Boolean.class, ship));
  }
}
