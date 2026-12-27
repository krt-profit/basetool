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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemReassignmentParticipant;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCaller;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeOrgStockWriteService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeResource;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeStockWriteService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOrgStockChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStockChangeSet;
import de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyService;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBans;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.assertj.core.groups.Tuple;
import org.awaitility.Awaitility;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

/**
 * A write of several loadouts, or an undo of loadouts and stock, that names both items of a merge,
 * the one the merge locks last first, does not end in a deadlock with it (REQ-LXCH-006,
 * REQ-LXCH-008, REQ-LOADOUT-020). Writes commit.
 */
@SpringBootTest
class ExchangeLoadoutItemRaceTest {

  private static final int PIECES = 2;
  private static final String PLACE = "Item race ";
  private static final String CHANGED = "CHANGED_AFTERWARDS";

  @Autowired private WebApplicationContext context;
  @Autowired private ExchangeUndoService undoService;
  @Autowired private ExchangeStockWriteService stockWrites;
  @Autowired private ExchangeOrgStockWriteService orgStockWrites;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private GameItemRepository items;
  @Autowired private ProfitHierarchyService hierarchy;
  @Autowired private SharingBans bans;
  @Autowired private ExchangeClientRepository clients;
  @Autowired private List<GameItemReassignmentParticipant> participants;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private MockMvc mockMvc;
  private ExchangeLoadoutStage stage;
  private UUID member;

  /** The item a merge of the two locks first. */
  private UUID low;

  private UUID high;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    member =
        HangarFixtures.of(context)
            .withTag("Li" + UUID.randomUUID())
            .withCommitted(committed)
            .member("loadout-item-racer")
            .getId();
    stage = new ExchangeLoadoutStage(context, committed);
    List<UUID> ascending = ascending(stage.gun, stage.otherGun);
    low = ascending.getFirst();
    high = ascending.getLast();
  }

  @AfterEach
  void restoreExchangeSwitch() {
    stage.close();
  }

  @Test
  void aChangeSet_waitsForTheMerge_andThenWritesBothLoadouts() throws Exception {
    UUID ship = stage.ship(member, false);
    String ops =
        String.join(
            ",",
            stage.noseOp(loadout(ship, "First", null), high),
            stage.noseOp(loadout(ship, "Second", null), low));

    besideAMerge(() -> {
      applied(ops, 2);
      return null;
    });

    assertThat(stage.guns(ship)).containsExactly(high, low);
  }

  @Test
  void anUndoOfTwoLoadouts_waitsForTheMerge_andThenSetsBothBack() throws Exception {
    UUID ship = stage.ship(member, false);
    UUID first = loadout(ship, "First", high);
    UUID second = loadout(ship, "Second", low);
    applied(stage.noseOp(second, null) + "," + stage.noseOp(first, null), 2);

    assertThat(besideAMerge(this::undone)).isEqualTo(2);

    assertThat(stage.guns(ship)).containsExactly(high, low);
  }

  @Test
  void anUndoOfTwoRemovedShips_waitsForTheMerge_andThenBringsBothLoadoutsBack() throws Exception {
    List<UUID> ships = ascending(UUID.randomUUID(), UUID.randomUUID());
    ships.forEach(ship -> stage.ship(ship, member, false));
    loadout(ships.getFirst(), "First", high);
    loadout(ships.getLast(), "Second", low);
    for (UUID ship : ships) {
      stage.removeShip(mockMvc, member, ship);
    }

    assertThat(besideAMerge(this::undone)).isEqualTo(2);

    assertThat(
            jdbc.queryForList(
                "SELECT e.item_id FROM ship_loadout_entry e"
                    + " JOIN ship_loadout l ON l.id = e.loadout_id"
                    + " JOIN ship s ON s.id = l.ship_id WHERE s.owner_id = ? ORDER BY l.name",
                UUID.class,
                member))
        .containsExactly(high, low);
  }

  @Test
  void anUndoOfASharedEntryAndALoadout_waitsForTheMerge_andThenBringsBothBack() throws Exception {
    UUID pool = pool();
    UUID entry = stock(high, pool);
    UUID ship = stage.ship(member, false);
    UUID loadout = loadout(ship, "First", low);
    takeOut(pool, entry, PIECES);
    applied(stage.noseOp(loadout, null), 1);

    assertThat(besideAMerge(this::undone)).isEqualTo(2);

    assertThat(stage.guns(ship)).containsExactly(low);
    assertThat(pieces(high)).isEqualTo(PIECES);
  }

  @Test
  void anUndoOfALoadoutAndAPersonalLot_waitsForTheMerge_andThenBringsBothBack() throws Exception {
    UUID lot = stock(low, null);
    UUID ship = stage.ship(member, false);
    UUID loadout = loadout(ship, "First", high);
    assertThat(stockWrites.applyConfirmed(caller(), emptied(low, lot)).applied()).isEqualTo(1);
    applied(stage.noseOp(loadout, null), 1);

    assertThat(besideAMerge(this::undone)).isEqualTo(2);

    assertThat(stage.guns(ship)).containsExactly(high);
    assertThat(pieces(low)).isEqualTo(PIECES);
  }

  @Test
  void anUndoWaitsForTheHierarchy_beforeItHoldsAnItem() throws Exception {
    UUID ship = stage.ship(member, false);
    applied(stage.noseOp(loadout(ship, "First", low), null), 1);

    assertThat(holdingNoItemBehind(this::lockHierarchy, this::undone)).isEqualTo(1);

    assertThat(stage.guns(ship)).containsExactly(low);
  }

  @Test
  void anUndoWaitsForTheSharingLock_beforeItHoldsAnItem() throws Exception {
    UUID ship = stage.ship(member, false);
    applied(stage.noseOp(loadout(ship, "First", low), null), 1);

    assertThat(holdingNoItemBehind(this::lockSharing, this::undone)).isEqualTo(1);

    assertThat(stage.guns(ship)).containsExactly(low);
  }

  @Test
  void anUndoOfStockAlone_waitsForTheHierarchy_beforeItHoldsAnItem() throws Exception {
    UUID lot = stock(low, null);
    assertThat(stockWrites.applyConfirmed(caller(), emptied(low, lot)).applied()).isEqualTo(1);

    assertThat(holdingNoItemBehind(this::lockHierarchy, this::undoneStock)).isEqualTo(1);

    assertThat(pieces(low)).isEqualTo(PIECES);
  }

  @Test
  void anUndoOfALotWhoseItemWasMergedAwaySince_leavesTheItemThatStaysAlone() {
    UUID lot = stock(low, null);
    assertThat(stockWrites.applyConfirmed(caller(), emptied(low, lot)).applied()).isEqualTo(1);
    mergeLowIntoHigh();

    ExchangeUndoResultDto result = undo();

    assertThat(result.restored()).isZero();
    assertThat(result.skipped())
        .extracting(ExchangeUndoResultDto.Skipped::label, ExchangeUndoResultDto.Skipped::reason)
        .containsExactly(tuple(name(high), "GONE"));
    assertThat(pieces(high)).isZero();
  }

  @Test
  void anUndoOfASharedEntryWhoseItemWasMergedAwaySince_leavesTheEntryAsItIs() {
    UUID pool = pool();
    UUID entry = stock(low, pool);
    takeOut(pool, entry, 1);
    mergeLowIntoHigh();

    ExchangeUndoResultDto result = undo();

    assertThat(result.restored()).isZero();
    assertThat(result.skipped())
        .extracting(ExchangeUndoResultDto.Skipped::label, ExchangeUndoResultDto.Skipped::reason)
        .containsExactly(tuple(name(high), CHANGED));
    assertThat(pieces(high)).isEqualTo(PIECES - 1);
  }

  @Test
  void anUndoOfALoadoutWhoseItemWasMergedAwaySince_bringsItBackWithoutThePart() throws Exception {
    UUID ship = stage.ship(member, false);
    UUID loadout = loadout(ship, "First", low);
    applied(stage.noseOp(loadout, null), 1);
    String part = name(low);
    mergeLowIntoHigh();

    ExchangeUndoResultDto result = undo();

    assertThat(result.restored()).isEqualTo(1);
    assertThat(result.leftOut())
        .extracting(
            ExchangeUndoResultDto.LeftOutItem::loadout, ExchangeUndoResultDto.LeftOutItem::part)
        .containsExactly(tuple("First", part));
    assertThat(stage.guns(ship)).isEmpty();
  }

  @Test
  void anUndoOfAPartWhoseItemWasMergedAwaySince_leavesTheLoadoutWithTheItemThatStays()
      throws Exception {
    UUID ship = stage.ship(member, false);
    applied(stage.noseOp(loadout(ship, "First", null), low), 1);
    mergeLowIntoHigh();

    assertLeftAlone(undo(), tuple("LOADOUT", "First", CHANGED));
    assertThat(stage.guns(ship)).containsExactly(high);
  }

  @Test
  void anUndoOfANameWhoseLoadoutHoldsAnItemMergedAwaySince_leavesTheName() throws Exception {
    UUID ship = stage.ship(member, false);
    UUID loadout = loadout(ship, "First", low);
    applied(
        "{\"op\":\"update\",\"loadoutId\":\"%s\",\"version\":0,\"name\":\"Second\"}"
            .formatted(loadout),
        1);
    mergeLowIntoHigh();

    assertLeftAlone(undo(), tuple("LOADOUT", "Second", CHANGED));
    assertThat(stage.guns(ship)).containsExactly(high);
  }

  @Test
  void anUndoOfACreatedShipWhoseLoadoutHoldsAnItemMergedAwaySince_leavesBoth() throws Exception {
    UUID ship = createdShip();
    applied(
        ("{\"op\":\"create\",\"externalId\":\"new\",\"shipId\":\"%s\",\"name\":\"New\","
                + "\"slots\":[{\"slot\":\"%s\",\"itemBt\":\"%s\"}]}")
            .formatted(ship, ExchangeLoadoutStage.NOSE, low),
        1);
    mergeLowIntoHigh();

    assertLeftAlone(
        undo(), tuple("LOADOUT", "New", CHANGED), tuple("SHIP", typeName(), "HOLDS_OWN_LOADOUTS"));
    assertThat(stage.guns(ship)).containsExactly(high);
  }

  private static void assertLeftAlone(
      @NotNull ExchangeUndoResultDto result, @NotNull Tuple... skipped) {
    assertThat(result.restored()).isZero();
    assertThat(result.skipped())
        .extracting(
            ExchangeUndoResultDto.Skipped::resource,
            ExchangeUndoResultDto.Skipped::label,
            ExchangeUndoResultDto.Skipped::reason)
        .containsExactlyInAnyOrder(skipped);
  }

  /**
   * Merges one item into the other as the reconciliation does: every module moves its rows, and a
   * redirect takes the retired item's place.
   */
  private void mergeLowIntoHigh() {
    transactions.executeWithoutResult(_ -> {
      participants.forEach(participant -> participant.reassignGameItem(low, high));
      jdbc.update(
          "INSERT INTO game_item_redirect (id, canonical_id, retired_snapshot)"
              + " VALUES (?, ?, '{}')",
          low,
          high);
      jdbc.update("DELETE FROM game_item_tags WHERE game_item_id = ?", low);
      jdbc.update("DELETE FROM game_item WHERE id = ?", low);
    });
    assertThat(items.findById(low)).map(GameItem::getId).contains(high);
  }

  private @NotNull String name(@NotNull UUID item) {
    return items.findById(item).orElseThrow().getName();
  }

  private @Nullable String typeName() {
    return jdbc.queryForObject("SELECT name FROM ship_type WHERE id = ?", String.class, stage.type);
  }

  /** Lets the client add a ship to the member's hangar. */
  private @NotNull UUID createdShip() throws Exception {
    stage.changeShip(
        mockMvc,
        member,
        ("{\"op\":\"upsert\",\"externalId\":\"vk-new\",\"shipType\":{\"bt\":\"%s\"},"
                + "\"insurance\":{\"kind\":\"LTI\"}}")
            .formatted(stage.type));
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT ship_id FROM exchange_ship_link WHERE user_id = ? AND external_id = 'vk-new'",
            UUID.class,
            member));
  }

  /**
   * Runs a write that has to wait for a lock, and fails when it holds the item meanwhile.
   *
   * @param lock takes the lock
   * @param write the write, which names the item a merge locks first
   * @param <T> what it answers
   * @return its answer once the lock is free
   */
  private <T> T holdingNoItemBehind(@NotNull Supplier<?> lock, @NotNull Supplier<T> write)
      throws Exception {
    try (LockRace race = new LockRace(transactions, jdbc)) {
      LockRace.Held<?> held = race.hold(null, lock);
      Future<T> waiting = race.startWaiting(null, write);
      assertThat(new LockOrderProbe(context).isFree(LockOrderProbe.ITEM, low)).isTrue();
      held.commit();
      return LockRace.finish(waiting);
    }
  }

  private @Nullable Void lockHierarchy() {
    hierarchy.lockExclusively();
    return null;
  }

  private @Nullable Void lockSharing() {
    bans.ban(member);
    return null;
  }

  /** Undoes the client's writes to stock alone, as an administrator's run does. */
  private int undoneStock() {
    return Objects.requireNonNull(
            transactions.execute(_ ->
                undoService.undoWithinRun(
                    member,
                    clients.findWithCapabilitiesByClientId(stage.client).orElseThrow(),
                    Instant.now().minus(1, ChronoUnit.HOURS),
                    null,
                    ExchangeResource.STOCK,
                    UUID.randomUUID())))
        .restored();
  }

  /**
   * Runs a write that starts while a merge of the two items waits for the first of them, and lets
   * the merge go on once the write waits as well.
   *
   * @param write the write
   * @param <T> what it answers
   * @return its answer
   */
  private <T> T besideAMerge(@NotNull Supplier<T> write) throws Exception {
    try (LockRace race = new LockRace(transactions, jdbc)) {
      AtomicReference<Future<Integer>> merge = new AtomicReference<>();
      AtomicReference<Future<T>> written = new AtomicReference<>();
      transactions.executeWithoutResult(_ -> {
        items.lockReconciliationRows(List.of(low));
        merge.set(race.start(null, this::lockAsAMerge));
        awaitItemWaiters(1, merge.get());
        written.set(race.start(null, write));
        awaitItemWaiters(2, written.get());
      });
      assertThat(LockRace.finish(merge.get())).isEqualTo(2);
      return LockRace.finish(written.get());
    }
  }

  /**
   * Waits until some sessions wait for an item's row; a wait for any other row does not count.
   *
   * @param count how many sessions
   * @param last the work started last, which must not end before
   */
  private void awaitItemWaiters(int count, @NotNull Future<?> last) {
    Awaitility.await("sessions that wait for an item")
        .atMost(Duration.ofSeconds(30))
        .until(() -> last.isDone() || itemWaiters() == count);
    assertThat(last.isDone()).as("the work ended without waiting for an item").isFalse();
  }

  private int itemWaiters() {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'"
                + " AND datname = current_database() AND query ILIKE '%game_item%'",
            Integer.class));
  }

  private Integer lockAsAMerge() {
    return transactions.execute(_ -> items.lockReconciliationRows(List.of(low, high)).size());
  }

  private int undone() {
    return undo().restored();
  }

  private @NotNull ExchangeUndoResultDto undo() {
    return undoService.undo(member, stage.client, Instant.now().minus(1, ChronoUnit.HOURS));
  }

  private @NotNull UUID loadout(@NotNull UUID ship, @NotNull String name, @Nullable UUID gun) {
    return stage.armed(member, ship, name, gun);
  }

  private @NotNull ExchangeCaller caller() {
    return new ExchangeCaller(member, stage.client, ExchangeLoadoutStage.KEY);
  }

  /** Stores a unit whose pool the member writes as its Logistician. */
  private @NotNull UUID pool() {
    UUID unit = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO org_unit (id, kind, name, shorthand, active, is_profit_eligible)"
            + " VALUES (?, 'SPECIAL_COMMAND', ?, ?, TRUE, FALSE)",
        unit,
        "Pool " + unit,
        "L" + unit.toString().substring(0, 8));
    jdbc.update(
        "INSERT INTO org_unit_membership (user_id, org_unit_id, role, is_logistician)"
            + " VALUES (?, ?, 'MEMBER', TRUE)",
        member,
        unit);
    return committed.orgUnit(unit);
  }

  /**
   * Stores pieces of an item the member holds at a place of its own.
   *
   * @param item the item
   * @param pool the unit that shares them, or {@code null} for the member's own
   * @return the entry's id, which its place has as well
   */
  private @NotNull UUID stock(@NotNull UUID item, @Nullable UUID pool) {
    UUID id = UUID.randomUUID();
    committed.place(TestPlaces.insertLocation(jdbc, id, PLACE + id));
    jdbc.update(
        "INSERT INTO inventory_item (id, version, user_id, game_item_id, location_id, amount,"
            + " personal, stolen, owning_org_unit_id) VALUES (?, 0, ?, ?, ?, ?, ?, FALSE, ?)",
        id,
        member,
        item,
        id,
        PIECES,
        pool == null,
        pool);
    return id;
  }

  /** Books pieces out of a shared entry as the member, whose rights the answer names. */
  private void takeOut(@NotNull UUID pool, @NotNull UUID entry, int count) {
    Jwt token =
        Jwt.withTokenValue("token").header("alg", "none").subject(member.toString()).build();
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(token));
    try {
      assertThat(orgStockWrites.applyConfirmed(caller(), bookOut(pool, entry, count)).applied())
          .isEqualTo(1);
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  private @NotNull ExchangeOrgStockChangeSet bookOut(
      @NotNull UUID pool, @NotNull UUID entry, int count) {
    return objectMapper.readValue(
        """
        {"dryRun":false,"ops":[{"op":"book-out","unit":"%s","entry":"%s","version":0,
          "quantity":{"amount":%d,"unit":"PIECE"}}]}
        """
            .formatted(pool, entry, count),
        ExchangeOrgStockChangeSet.class);
  }

  private @NotNull ExchangeStockChangeSet emptied(@NotNull UUID item, @NotNull UUID place) {
    return objectMapper.readValue(
        """
        {"dryRun":false,"ops":[{"op":"set-quantity","material":{"bt":"%s"},
          "location":{"name":"%s"},"quality":0,"stolen":false,
          "quantity":{"amount":0,"unit":"PIECE"},"expectedQuantity":{"amount":%d,"unit":"PIECE"}}]}
        """
            .formatted(item, PLACE + place, PIECES),
        ExchangeStockChangeSet.class);
  }

  private int pieces(@NotNull UUID item) {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT COALESCE(SUM(amount), 0)::int FROM inventory_item"
                + " WHERE user_id = ? AND game_item_id = ?",
            Integer.class,
            member,
            item));
  }

  private void applied(@NotNull String ops, int count) {
    try {
      stage
          .changes(mockMvc, member, ops, false)
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.applied").value(count));
    } catch (Exception failure) {
      throw new IllegalStateException(failure);
    }
  }

  private static @NotNull List<UUID> ascending(@NotNull UUID one, @NotNull UUID other) {
    return Stream.of(one, other)
        .sorted((left, right) -> left.toString().compareTo(right.toString()))
        .toList();
  }
}
