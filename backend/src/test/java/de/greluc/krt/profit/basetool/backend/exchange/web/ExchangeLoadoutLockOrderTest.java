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

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoService;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockLot;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/**
 * What a change set and an undo lock in the order of a patch change: refinery orders before ships,
 * and the active marks by id, since the reset takes them without their ships (REQ-LXCH-006,
 * REQ-LXCH-008, REQ-LOADOUT-023, REQ-PATCH-065). Writes commit.
 */
@SpringBootTest
class ExchangeLoadoutLockOrderTest {

  private static final long SPAN_SECONDS = 3600;

  @Autowired private WebApplicationContext context;
  @Autowired private LoadoutCommands commands;
  @Autowired private ExchangeUndoService undoService;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private TransactionTemplate transactions;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private MockMvc mockMvc;
  private ExchangeLoadoutStage stage;
  private LockOrderProbe probe;
  private UUID member;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    member = member("mark-locker");
    stage = new ExchangeLoadoutStage(context, committed);
    probe = new LockOrderProbe(context);
  }

  @AfterEach
  void restoreExchangeSwitch() {
    stage.close();
  }

  @Test
  void aChangeSet_locksTheMarksInAscendingOrder_whateverTheOrderOfItsOps() throws Exception {
    String high = replaceMark(markedShip(probe.high, member), probe.high);
    String low = replaceMark(markedShip(probe.low, member), probe.low);

    probe
        .lowerFirst(LockOrderProbe.MARK, () -> changes(high + ',' + low))
        .andExpect(jsonPath("$.applied").value(2));
  }

  @Test
  void aShipChangeSet_locksTheMarksInAscendingOrder_whateverTheOrderOfItsOps() throws Exception {
    markedShip(probe.high, member);
    markedShip(probe.low, member);

    probe.lowerFirst(
        LockOrderProbe.MARK,
        () -> {
          stage.changeShips(mockMvc, member, List.of(remove(probe.high), remove(probe.low)));
          return null;
        });

    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM ship WHERE owner_id = ?", Integer.class, member))
        .isZero();
  }

  @Test
  void aChangeSetWhoseShipAnotherWriteHolds_isRefused_andChangesNothing() throws Exception {
    UUID former = markedShip(probe.low, member);
    String op = replaceMark(former, probe.low);
    try (LockRace race = new LockRace(transactions, jdbc)) {
      LockRace.Held<?> other =
          race.hold(null, () -> jdbc.queryForList(LockOrderProbe.SHIP, probe.low));

      stage
          .changes(mockMvc, member, op, false)
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("HANGAR_LOANERS_BUSY"));

      other.commit();
    }

    assertThat(active(probe.low)).isEqualTo(former);
  }

  @Test
  void anUndo_locksTheMarksInAscendingOrder() throws Exception {
    UUID formerLow = markedShip(probe.low, member);
    UUID formerHigh = markedShip(probe.high, member);
    changes(replaceMark(formerLow, probe.low) + ',' + replaceMark(formerHigh, probe.high))
        .andExpect(jsonPath("$.applied").value(2));

    assertThat(probe.lowerFirst(LockOrderProbe.MARK, this::undo).skipped()).isEmpty();

    assertThat(active(probe.low)).isEqualTo(formerLow);
    assertThat(active(probe.high)).isEqualTo(formerHigh);
  }

  @Test
  void anUndo_locksItsRefineryOrdersBeforeItsShips() throws Exception {
    UUID former = markedShip(probe.low, member);
    changes(replaceMark(former, probe.low)).andExpect(jsonPath("$.applied").value(1));
    UUID order = refineryOrder();

    ExchangeUndoResultDto undone =
        probe.inOrder(
            LockOrderProbe.REFINERY_ORDER, order, LockOrderProbe.SHIP, probe.low, this::undo);

    assertThat(undone.restored()).isEqualTo(1);
    assertThat(undone.skipped())
        .extracting(ExchangeUndoResultDto.Skipped::resource, ExchangeUndoResultDto.Skipped::reason)
        .containsExactly(tuple("REFINERY_ORDER", "CHANGED_AFTERWARDS"));
  }

  @Test
  void anUndo_locksItsRefineryOrdersBeforeItsStock() throws Exception {
    UUID order = refineryOrder();
    UUID row = raisedLot();

    ExchangeUndoResultDto undone =
        probe.inOrder(
            LockOrderProbe.REFINERY_ORDER, order, LockOrderProbe.STOCK_ROW, row, this::undo);

    assertThat(undone.restored()).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT SUM(amount) FROM inventory_item WHERE user_id = ?", Double.class, member))
        .isEqualTo(2.0);
  }

  @Test
  void aChangeSetThatNamesAForeignShip_leavesItsMarkUnlocked() throws Exception {
    UUID foreign = markedShip(probe.low, member("mark-owner"));
    String op = activate(probe.low, foreign);

    probe
        .untouched(LockOrderProbe.MARK, probe.low, () -> changes(op))
        .andExpect(jsonPath("$.applied").value(0));
  }

  private @NotNull ExchangeUndoResultDto undo() {
    return undoService.undo(member, stage.client, Instant.now().minusSeconds(SPAN_SECONDS));
  }

  /**
   * Gives the member a refinery order the client wrote to and somebody changed since.
   *
   * @return its id
   */
  private @NotNull UUID refineryOrder() {
    UUID place = committed.place(UUID.randomUUID());
    TestPlaces.insertLocation(jdbc, place, "Lock order " + place);
    UUID order = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO refinery_order (id, version, owner_id, location_id, status, last_changed_at)"
            + " VALUES (?, 0, ?, ?, 'OPEN', now())",
        order,
        member,
        place);
    journaled(
        "REFINERY_ORDER",
        order.toString(),
        "REFINERY_UPDATE",
        orderState(place, 1),
        orderState(place, 2));
    return order;
  }

  /**
   * Gives the member a lot whose quantity the client raised from 2 to 3.
   *
   * @return the id of its only row
   */
  private @NotNull UUID raisedLot() {
    UUID place = committed.place(UUID.randomUUID());
    TestPlaces.insertLocation(jdbc, place, "Lock order " + place);
    UUID material = committed.material(UUID.randomUUID());
    jdbc.update(
        "INSERT INTO material (id, name, type, quantity_type, is_manual_raw_material,"
            + " is_job_order, is_visible, source_systems)"
            + " VALUES (?, ?, 'REFINED', 'SCU', FALSE, FALSE, TRUE, 'UEX_ONLY')",
        material,
        "Lock order " + material);
    UUID row = UUID.randomUUID();
    transactions.executeWithoutResult(_ -> {
      jdbc.update(
          "INSERT INTO inventory_item (id, user_id, material_id, location_id, quality, amount,"
              + " personal, stolen, version, created_at, updated_at)"
              + " VALUES (?, ?, ?, ?, 500, 3, TRUE, FALSE, 0, now(), now())",
          row,
          member,
          material,
          place);
      journaled(
          "STOCK",
          StockLot.key(material, null, place, 500, false),
          "STOCK_SET_QUANTITY",
          "{\"quantity\":2,\"unit\":\"SCU\"}",
          "{\"quantity\":3,\"unit\":\"SCU\"}");
    });
    return row;
  }

  private void journaled(
      @NotNull String resource,
      @NotNull String key,
      @NotNull String action,
      @NotNull String before,
      @NotNull String after) {
    jdbc.update(
        """
        INSERT INTO exchange_journal (id, user_id, client_id, installation_key, batch_id, resource,
          entity_key, action, removal, before_state, after_state, recorded_at)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, FALSE, ?, ?, now())
        """,
        UUID.randomUUID(),
        member,
        stage.client,
        ExchangeLoadoutStage.KEY,
        UUID.randomUUID(),
        resource,
        key,
        action,
        before,
        after);
  }

  private static @NotNull String orderState(@NotNull UUID place, int gameData) {
    return """
    {"location":"%s","locationName":"Lock order","status":"OPEN","goods":[],"gameData":%d,
     "finances":0,"stored":false}
    """
        .formatted(place, gameData);
  }

  private @NotNull UUID member(@NotNull String handle) {
    return HangarFixtures.of(context)
        .withTag("Ll" + UUID.randomUUID())
        .withCommitted(committed)
        .member(handle)
        .getId();
  }

  /**
   * Gives a member a ship with an active loadout.
   *
   * @param ship the ship's id
   * @param owner the member
   * @return the active loadout
   */
  private @NotNull UUID markedShip(@NotNull UUID ship, @NotNull UUID owner) {
    stage.ship(ship, owner, false);
    UUID active = stage.loadouts(ship, 1).getFirst();
    commands.changeActive(owner, ship, new ActiveLoadoutRequest(active, 0L));
    return active;
  }

  /**
   * Builds the op that marks a second loadout of a ship.
   *
   * @param former the active loadout
   * @param ship the ship
   * @return the op
   */
  private @NotNull String replaceMark(@NotNull UUID former, @NotNull UUID ship) {
    UUID second = UUID.randomUUID();
    stage.loadout(second, ship, "Instead of " + former);
    return activate(ship, second);
  }

  private static @NotNull String activate(@NotNull UUID ship, @NotNull UUID loadout) {
    return "{\"op\":\"activate\",\"shipId\":\"%s\",\"loadoutId\":\"%s\",\"activeVersion\":1}"
        .formatted(ship, loadout);
  }

  private static @NotNull String remove(@NotNull UUID ship) {
    return "{\"op\":\"remove\",\"shipId\":\"%s\",\"version\":0}".formatted(ship);
  }

  private @NotNull ResultActions changes(@NotNull String ops) throws Exception {
    return stage.changes(mockMvc, member, ops, false).andExpect(status().isOk());
  }

  private @Nullable UUID active(@NotNull UUID ship) {
    return jdbc.queryForObject(
        "SELECT loadout_id FROM ship_active_loadout WHERE ship_id = ?", UUID.class, ship);
  }
}
