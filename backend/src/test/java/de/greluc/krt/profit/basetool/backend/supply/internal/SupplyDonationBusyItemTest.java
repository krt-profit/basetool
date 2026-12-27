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

package de.greluc.krt.profit.basetool.backend.supply.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.supply.api.NeedStatus;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A donation of an item another transaction holds, as a P4K APPLY does, is refused while its sender
 * still listens and stores nothing, so the member who sends it again donates once; behind an item
 * merge it takes the surviving item (REQ-DATA-034).
 */
@SpringBootTest
class SupplyDonationBusyItemTest {

  private static final String SUPPLY_ENABLED = "supply.enabled";
  private static final double NEEDED = 10.0;
  private static final double DONATED = 2.0;

  @Autowired private SupplyDonationService donations;
  @Autowired private SupplyItemReassignment references;
  @Autowired private SupplyUnitSettingRepository unitSettings;
  @Autowired private SystemSettings systemSettings;
  @Autowired private SquadronRepository squadrons;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;

  /** Removes the unit, the member, the items and the place with everything that names them. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private final String name = "Busy donation " + UUID.randomUUID();
  private LockRace race;
  private Optional<String> supplyWasEnabled;
  private UUID item;
  private UUID survivor;
  private UUID member;
  private UUID place;
  private UUID unit;
  private UUID need;

  @BeforeEach
  void seed() {
    race = new LockRace(transactions, jdbc);
    supplyWasEnabled = systemSettings.getSettingValue(SUPPLY_ENABLED);
    systemSettings.putSettingValue(SUPPLY_ENABLED, "true");
    item = gameItem("Needed");
    survivor = gameItem("Survivor");
    member = committed.user(UUID.randomUUID());
    jdbc.update("INSERT INTO app_user (id, username, version) VALUES (?, ?, 0)", member, name);
    place = committed.place(UUID.randomUUID());
    TestPlaces.insertLocation(jdbc, place, name);
    unit =
        committed.orgUnit(
            OrgUnitFixtures.persistedSquadron(squadrons, name, name.substring(14, 19), null)
                .getId());
    unitSettings.save(new SupplyUnitSetting(unit, false, true));
    need = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO supply_need (id, org_unit_id, game_item_id, amount, priority, status)"
            + " VALUES (?, ?, ?, ?, 'NORMAL', 'OPEN')",
        need,
        unit,
        item,
        NEEDED);
  }

  @AfterEach
  void tearDown() {
    race.close();
    systemSettings.putSettingValue(SUPPLY_ENABLED, supplyWasEnabled.orElse("false"));
  }

  @Test
  void aRecordedDonationOfABusyItem_isRefused_andSentAgainIsBookedOnce() throws Exception {
    Throwable refusal = sendTwiceWhileTheItemIsBusy(this::recordForTheNeed);

    assertThat(donated(item)).isEqualTo(DONATED);
    assertThat(stored(item)).isEqualTo(DONATED);
    assertThat(covered()).isEqualTo(DONATED);
    assertBusy(refusal);
  }

  @Test
  void aPledgeOfABusyItem_isRefused_andSentAgainIsStoredOnce() throws Exception {
    Throwable refusal = sendTwiceWhileTheItemIsBusy(() -> pledge(need, null));

    assertThat(donated(item)).isEqualTo(DONATED);
    assertBusy(refusal);
  }

  @Test
  void aPledgeFromAStockRowOfABusyItem_isRefused_andSentAgainIsStoredOnce() throws Exception {
    UUID row = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO inventory_item (id, user_id, game_item_id, location_id, amount, personal,"
            + " stolen, version) VALUES (?, ?, ?, ?, 10, true, false, 0)",
        row,
        member,
        item,
        place);

    Throwable refusal = sendTwiceWhileTheItemIsBusy(() -> pledge(null, row));

    assertThat(donated(item)).isEqualTo(DONATED);
    assertBusy(refusal);
  }

  @Test
  void aDonationThatWaitedForAMerge_takesTheSurvivor_andFulfilsTheNeed() throws Exception {
    jdbc.update("UPDATE supply_need SET amount = ? WHERE id = ?", DONATED, need);
    LockRace.Held<Integer> merge = race.hold(null, this::mergeTheItem);
    Future<DonationDto> donation = race.startWaiting(sender(), this::recordForTheNeed);

    assertThat(merge.commit()).isOne();
    LockRace.finish(donation);

    assertThat(donated(survivor)).isEqualTo(DONATED);
    assertThat(stored(survivor)).isEqualTo(DONATED);
    assertThat(
            jdbc.queryForObject("SELECT status FROM supply_need WHERE id = ?", String.class, need))
        .isEqualTo(NeedStatus.FULFILLED.name());
  }

  /** Sends a donation while its item is held and, once the item is free, the same one again. */
  private Throwable sendTwiceWhileTheItemIsBusy(@NotNull Supplier<DonationDto> donation)
      throws Exception {
    Throwable refusal =
        race.refusalWhileLocked(
            () -> jdbc.queryForList("SELECT id FROM game_item WHERE id = ? FOR UPDATE", item),
            sender(),
            donation);
    LockRace.finish(race.start(sender(), donation));
    return refusal;
  }

  private DonationDto recordForTheNeed() {
    return donations.record(
        new RecordDonationRequest(unit, need, null, null, null, DONATED, null, place));
  }

  private DonationDto pledge(UUID toNeed, UUID fromRow) {
    return donations.pledge(new PledgeRequest(toNeed, unit, null, null, null, DONATED, fromRow));
  }

  /** Retires the needed item in favour of the survivor, as an item merge does. */
  private int mergeTheItem() {
    jdbc.queryForList(
        "SELECT id FROM game_item WHERE id IN (?, ?) ORDER BY id FOR UPDATE", item, survivor);
    int moved = references.reassignGameItem(item, survivor);
    jdbc.update(
        "INSERT INTO game_item_redirect (id, canonical_id, retired_snapshot)"
            + " VALUES (?, ?, '{}'::jsonb)",
        item,
        survivor);
    jdbc.update("DELETE FROM game_item WHERE id = ?", item);
    return moved;
  }

  private Double donated(@NotNull UUID ofItem) {
    return jdbc.queryForObject(
        "SELECT COALESCE(sum(pledged_amount), 0) FROM supply_donation WHERE game_item_id = ?",
        Double.class,
        ofItem);
  }

  private Double stored(@NotNull UUID ofItem) {
    return jdbc.queryForObject(
        "SELECT COALESCE(sum(amount), 0) FROM inventory_item WHERE game_item_id = ?",
        Double.class,
        ofItem);
  }

  private Double covered() {
    return jdbc.queryForObject(
        "SELECT fulfilled_amount FROM supply_need WHERE id = ?", Double.class, need);
  }

  private LockRace.Caller sender() {
    return LockRace.Caller.of(member, Roles.ADMIN);
  }

  private UUID gameItem(@NotNull String label) {
    UUID id = committed.gameItem(UUID.randomUUID());
    jdbc.update(
        "INSERT INTO game_item (id, name, kind, p4k_uuid, source_systems, p4k_synced_at)"
            + " VALUES (?, ?, 'GENERIC', gen_random_uuid(), 'P4K', now())",
        id,
        label + " " + name);
    return id;
  }

  private static void assertBusy(@NotNull Throwable refusal) {
    assertThat(refusal)
        .isInstanceOf(ExecutionException.class)
        .hasCauseInstanceOf(PessimisticLockingFailureException.class);
  }
}
