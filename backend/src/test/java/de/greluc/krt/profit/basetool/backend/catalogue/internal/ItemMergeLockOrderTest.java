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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemReassignmentParticipant;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SelectableGameItems;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexItemDto;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItemCreateDto;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItemReassignment;
import de.greluc.krt.profit.basetool.backend.inventory.internal.InventoryItemService;
import de.greluc.krt.profit.basetool.backend.joborder.api.CreateJobOrderItemLineDto;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderItem;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderItemPlans;
import de.greluc.krt.profit.basetool.backend.joborder.internal.JobOrderItemReassignment;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyService;
import de.greluc.krt.profit.basetool.backend.platform.api.BusyRetry;
import de.greluc.krt.profit.basetool.backend.platform.api.LockWaitBound;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.awaitility.Awaitility;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * An item merge gives way to the writes it meets (REQ-DATA-034): it holds its items while it waits
 * for the rows that name them, and a write that holds such a row may still name one of the items. A
 * write that holds nothing yet waits for the merge before it names an item, but is refused while
 * its sender still listens.
 */
@SpringBootTest
class ItemMergeLockOrderTest {

  /** PostgreSQL's SQLSTATE for a lock wait that reached {@code lock_timeout}. */
  private static final String LOCK_NOT_AVAILABLE = "55P03";

  /** More than a member's write waits even on a slow machine, and less than any general bound. */
  private static final Duration MEMBER_WRITE_ANSWERED = Duration.ofSeconds(10);

  @Autowired private ItemReconciliationService reconciliation;
  @Autowired private GameItemRepository items;
  @Autowired private GameItemRedirectRepository redirects;
  @Autowired private CatalogueItemReassignmentRepository recipes;
  @Autowired private P4kLoadoutValueReconciler loadoutValues;
  @Autowired private GameItemPriceRepository prices;
  @Autowired private GameItemStatRepository stats;
  @Autowired private GameItemWeaponModeRepository weaponModes;
  @Autowired private List<GameItemReassignmentParticipant> participants;
  @Autowired private JobOrderItemReassignment orderLines;
  @Autowired private InventoryItemReassignment stock;
  @Autowired private SelectableGameItems selectableItems;
  @Autowired private JobOrderItemPlans orderPlans;
  @Autowired private InventoryItemService bookings;
  @Autowired private SyncReportService reports;
  @Autowired private P4kMergeConflictRecorder p4kConflicts;
  @Autowired private AuditRecorder auditRecorder;
  @Autowired private ItemSelectabilityAnnouncer selectability;
  @Autowired private LockWaitBound waitBound;
  @Autowired private ProfitHierarchyService hierarchy;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private final UUID run = UUID.randomUUID();
  private final int uexItemId =
      Math.floorMod(UUID.randomUUID().hashCode(), 1_000_000_000) + 100_000;
  private final String name = "Merge order " + UUID.randomUUID();
  private UUID retired;
  private UUID survivor;
  private UUID member;
  private UUID place;
  private UUID line;
  private UUID recipe;
  private LockRace race;

  @BeforeEach
  void seed() {
    race = new LockRace(transactions, jdbc);
    survivor =
        insert(
            committed.gameItem(UUID.randomUUID()),
            "INSERT INTO game_item (id, name, kind, p4k_uuid, source_systems, p4k_synced_at)"
                + " VALUES (?, ?, 'GENERIC', gen_random_uuid(), 'P4K', now())",
            name);
    retired =
        insert(
            committed.gameItem(UUID.randomUUID()),
            "INSERT INTO game_item (id, name, uex_name, kind, uex_item_id, source_systems,"
                + " uex_synced_at) VALUES (?, ?, ?, 'GENERIC', ?, 'UEX_ONLY', now())",
            name,
            name,
            uexItemId);
    member =
        insert(
            committed.user(UUID.randomUUID()),
            "INSERT INTO app_user (id, username, version) VALUES (?, ?, 0)",
            name);
    place = committed.place(UUID.randomUUID());
    TestPlaces.insertLocation(jdbc, place, name);
    UUID unit = committed.orgUnit(UUID.randomUUID());
    insert(
        unit,
        "INSERT INTO org_unit (id, kind, name, shorthand) VALUES (?, 'SPECIAL_COMMAND', ?, ?)",
        name,
        unit.toString().substring(0, 8));
    UUID order =
        insert(
            UUID.randomUUID(),
            "INSERT INTO job_order (id, priority, created_at, updated_at, version, status,"
                + " requesting_org_unit_id, responsible_org_unit_id, type)"
                + " VALUES (?, 2, now(), now(), 0, 'OPEN', ?, ?, 'ITEM')",
            unit,
            unit);
    recipe =
        insert(
            committed.blueprint(UUID.randomUUID()),
            "INSERT INTO blueprint (id, scwiki_uuid, output_item_id)"
                + " VALUES (?, gen_random_uuid(), ?)",
            retired);
    line =
        insert(
            UUID.randomUUID(),
            "INSERT INTO job_order_item (id, job_order_id, game_item_id, blueprint_id, amount,"
                + " delivered_amount, manufactured_amount, created_at, updated_at, version)"
                + " VALUES (?, ?, ?, ?, 4, 0, 0, now(), now(), 0)",
            order,
            retired,
            recipe);
  }

  @AfterEach
  void tearDown() {
    race.close();
    jdbc.update("DELETE FROM external_sync_report WHERE run_id = ?", run);
  }

  @Test
  @DisplayName("a merge that waits for an order line lets the booking go on and merges after it")
  void aMergeThatWaitsForTheLine_mergesAfterTheBooking() throws Exception {
    CountDownLatch triedAgain = new CountDownLatch(2);
    ItemReconciliationService observed = service(triedAgain::countDown, orderLines);

    Future<Boolean> merge =
        transactions.execute(_ -> {
          hierarchy.lockForOrderWrite();
          bookProductionOnTheLine();
          Future<Boolean> started =
              race.start(null, () -> BusyRetry.whileBusy(() -> merge(observed)));
          await(triedAgain);
          storeTheProduct();
          return started;
        });

    assertThat(LockRace.finish(merge)).isTrue();
    assertTheBookingMoved();
  }

  @Test
  @DisplayName("a booking that waits for the item of a merge is not the one that fails")
  void aBookingThatWaitsForTheItem_isKept() throws Exception {
    CountDownLatch itemsLocked = new CountDownLatch(1);
    ItemReconciliationService observed =
        service(
            () -> {
              itemsLocked.countDown();
              awaitAWaitForThisTransaction();
            },
            orderLines);

    Future<Boolean> merge =
        transactions.execute(_ -> {
          hierarchy.lockForOrderWrite();
          bookProductionOnTheLine();
          Future<Boolean> started = race.start(null, () -> merge(observed));
          await(itemsLocked);
          storeTheProduct();
          return started;
        });

    assertGaveWay(merge);
    assertThat(merge(reconciliation)).isTrue();
    assertTheBookingMoved();
  }

  @Test
  @DisplayName("a merge that queues behind a patch change lets the write before both go on")
  void aMergeBehindAPatchChange_letsTheWriteGoOn() throws Exception {
    CountDownLatch itemsLocked = new CountDownLatch(1);
    ItemReconciliationService observed = service(itemsLocked::countDown, stock);
    List<Future<Boolean>> patchChange = new ArrayList<>();

    Future<Boolean> merge =
        transactions.execute(_ -> {
          hierarchy.lockForOrderWrite();
          patchChange.add(
              race.start(
                  null,
                  () ->
                      transactions.execute(_ -> {
                        hierarchy.lockExclusively();
                        return true;
                      })));
          awaitAWaitForTheHierarchy();
          Future<Boolean> started = race.start(null, () -> merge(observed));
          await(itemsLocked);
          bookProductionOnTheLine();
          storeTheProduct();
          return started;
        });

    assertThat(LockRace.finish(patchChange.getFirst())).isTrue();
    assertGaveWay(merge);
    assertThat(merge(reconciliation)).isTrue();
    assertTheBookingMoved();
  }

  @Test
  @DisplayName("a new entry that names an item under a merge waits and names the survivor")
  void aNewEntryBehindAMerge_namesTheSurvivor() throws Exception {
    LockRace.Held<Boolean> merge = race.hold(null, () -> merge(reconciliation));
    Future<UUID> entry =
        race.startWaiting(
            null,
            () ->
                transactions.execute(_ -> {
                  UUID named = selectableItems.require(retired).getId();
                  storeOne(named);
                  return named;
                }));

    assertThat(merge.commit()).isTrue();
    assertThat(LockRace.finish(entry)).isEqualTo(survivor);
    assertThat(stockOf(survivor)).isOne();
  }

  @Test
  @DisplayName("an order line whose item a merge retires meanwhile is refused as changed")
  void anOrderLineBehindAMerge_isRefusedAsChanged() throws Exception {
    LockRace.Held<Boolean> merge = race.hold(null, () -> merge(reconciliation));
    Future<UUID> applied =
        race.startWaiting(null, () -> transactions.execute(_ -> storeOne(nameOnAnOrderLine())));

    assertThat(merge.commit()).isTrue();
    assertThatThrownBy(() -> LockRace.finish(applied))
        .hasCauseInstanceOf(BusinessConflictException.class)
        .hasRootCauseMessage("error.inventory.concurrent_scope_changed");
  }

  @Test
  @DisplayName("a booking behind a long hold of its item is refused while its sender still listens")
  void aBookingBehindALongHold_isRefusedInTime() throws Exception {
    InventoryItemCreateDto booking =
        new InventoryItemCreateDto(
            null, null, survivor, place, null, 1.0, false, false, null, null, null, null, null,
            null);
    LockRace.Held<Integer> longWrite = race.hold(null, () -> lockForUpdate(survivor));

    assertRefusedInTime(
        race.start(
            LockRace.Caller.of(member, Roles.KRT_MEMBER),
            () -> bookings.createInventoryItem(booking, member)));

    assertThat(longWrite.commit()).isOne();
    assertThat(stockOf(survivor)).isZero();
  }

  @Test
  @DisplayName("an order line behind a long hold of its item is refused while its sender listens")
  void anOrderLineBehindALongHold_isRefusedInTime() throws Exception {
    LockRace.Held<Integer> longWrite = race.hold(null, () -> lockForUpdate(retired));

    assertRefusedInTime(
        race.start(null, () -> transactions.execute(_ -> storeOne(nameOnAnOrderLine()))));

    assertThat(longWrite.commit()).isOne();
    assertThat(stockOf(retired)).isZero();
  }

  @Test
  @DisplayName("a write that holds its items waits for later locks as long as before")
  void aHold_putsTheOwnLockTimeoutBack() {
    transactions.executeWithoutResult(_ -> {
      jdbc.execute("SET LOCAL lock_timeout = '20s'");

      selectableItems.require(survivor);
      assertThat(lockTimeout()).isEqualTo("20s");

      nameOnAnOrderLine();
      assertThat(lockTimeout()).isEqualTo("20s");
    });
  }

  private void assertRefusedInTime(@NotNull Future<?> write) {
    assertThatThrownBy(() -> write.get(MEMBER_WRITE_ANSWERED.toSeconds(), TimeUnit.SECONDS))
        .hasCauseInstanceOf(PessimisticLockingFailureException.class);
  }

  /** Locks an item as a write of one of its GUIDs does. */
  private int lockForUpdate(@NotNull UUID item) {
    return jdbc.queryForList("SELECT id FROM game_item WHERE id = ? FOR UPDATE", item).size();
  }

  /** Names the retired item on a new order line and returns the item the line names then. */
  private UUID nameOnAnOrderLine() {
    CreateJobOrderItemLineDto wanted =
        new CreateJobOrderItemLineDto(null, retired, recipe, 1, List.of(), null, null);
    JobOrderItem target = JobOrderItem.builder().build();
    orderPlans.apply(List.of(target), orderPlans.prepare(List.of(wanted), List.of()).lines());
    return target.getGameItem().getId();
  }

  private String lockTimeout() {
    return jdbc.queryForObject("SELECT current_setting('lock_timeout')", String.class);
  }

  /** The merge ended with its own bound, not as the victim of a deadlock, and changed nothing. */
  private void assertGaveWay(@NotNull Future<Boolean> merge) {
    assertThatThrownBy(() -> LockRace.finish(merge))
        .isInstanceOf(ExecutionException.class)
        .hasCauseInstanceOf(PessimisticLockingFailureException.class)
        .rootCause()
        .isInstanceOfSatisfying(
            SQLException.class,
            cause -> assertThat(cause.getSQLState()).isEqualTo(LOCK_NOT_AVAILABLE));
    assertThat(stockOf(retired)).isOne();
  }

  /** The order line and the stock the booking wrote name the survivor after the merge. */
  private void assertTheBookingMoved() {
    assertThat(stockOf(survivor)).isOne();
    assertThat(
            jdbc.queryForObject(
                "SELECT manufactured_amount FROM job_order_item WHERE id = ? AND game_item_id = ?",
                Integer.class,
                line,
                survivor))
        .isOne();
  }

  private void awaitAWaitForTheHierarchy() {
    Awaitility.await("a transaction waits for the hierarchy")
        .pollInSameThread()
        .pollDelay(Duration.ZERO)
        .pollInterval(Duration.ofMillis(10))
        .atMost(Duration.ofSeconds(10))
        .until(() ->
            Boolean.TRUE.equals(
                jdbc.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM pg_locks"
                        + " WHERE locktype = 'advisory' AND NOT granted)",
                    Boolean.class)));
  }

  /** Writes the order line as a production booking does before it stores the product. */
  private void bookProductionOnTheLine() {
    jdbc.update(
        "UPDATE job_order_item SET manufactured_amount = 1, version = version + 1 WHERE id = ?",
        line);
  }

  /** Stores one produced item, whose foreign key needs the item row. */
  private UUID storeTheProduct() {
    return storeOne(retired);
  }

  private UUID storeOne(@NotNull UUID item) {
    return insert(
        UUID.randomUUID(),
        "INSERT INTO inventory_item (id, user_id, game_item_id, location_id, amount, personal,"
            + " stolen, version) VALUES (?, ?, ?, ?, 1, false, false, 0)",
        member,
        item,
        place);
  }

  private Boolean merge(@NotNull ItemReconciliationService service) {
    UexItemTwins.Twin pair = new UexItemTwins.Twin(retired, survivor, UexItemTwinRule.UNIQUE_NAME);
    UexIdentityCensus census =
        UexIdentityCensus.of(
            List.of(listing()), UexItemDto::id, UexItemDto::uuid, UexItemDto::name, true);
    return transactions.execute(_ -> service.mergeUexTwin(pair, census, run));
  }

  /**
   * The merge service, observed from inside: once a merge holds its items it runs the step, and
   * then asks for the lock the test is about before any other module's.
   */
  private @NotNull ItemReconciliationService service(
      @NotNull Runnable onceItemsAreLocked, @NotNull GameItemReassignmentParticipant next) {
    List<GameItemReassignmentParticipant> observed = new ArrayList<>();
    observed.add((_, _) -> {
      onceItemsAreLocked.run();
      return 0;
    });
    observed.add(next);
    participants.stream().filter(participant -> participant != next).forEach(observed::add);
    return new ItemReconciliationService(
        items,
        redirects,
        recipes,
        loadoutValues,
        prices,
        stats,
        weaponModes,
        observed,
        reports,
        p4kConflicts,
        auditRecorder,
        selectability,
        waitBound);
  }

  private void awaitAWaitForThisTransaction() {
    Integer own = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
    Awaitility.await("a transaction waits for the merge")
        .pollInSameThread()
        .pollDelay(Duration.ZERO)
        .pollInterval(Duration.ofMillis(10))
        .atMost(Duration.ofSeconds(10))
        .until(() ->
            Boolean.TRUE.equals(
                jdbc.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM pg_stat_activity"
                        + " WHERE ? = ANY(pg_blocking_pids(pid)))",
                    Boolean.class,
                    own)));
  }

  private Integer stockOf(@NotNull UUID item) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM inventory_item WHERE game_item_id = ?", Integer.class, item);
  }

  private @NotNull UUID insert(@NotNull UUID id, @NotNull String sql, Object @NotNull ... values) {
    List<Object> arguments = new ArrayList<>();
    arguments.add(id);
    arguments.addAll(List.of(values));
    jdbc.update(sql, arguments.toArray());
    return id;
  }

  private static void await(@NotNull CountDownLatch latch) {
    try {
      assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
  }

  private @NotNull UexItemDto listing() {
    return new UexItemDto(
        uexItemId,
        0,
        3,
        1,
        0,
        name,
        "twin-" + uexItemId,
        "",
        "1",
        null,
        null,
        0,
        null,
        "Personal Weapons",
        "Pistols",
        "Klaus & Werner",
        null,
        null,
        0,
        0,
        0,
        0,
        0,
        "4.8.0-LIVE",
        0L,
        0L,
        null);
  }
}
