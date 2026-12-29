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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ItemReconciliationService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoService;
import de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyService;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import java.sql.SQLException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/**
 * A change set of loadouts and an undo beside the item merge of the catalogue: the merge gives way
 * to both, and both wait for a held row only as long as a member's write may (REQ-LXCH-006,
 * REQ-LXCH-008, REQ-DATA-034). Writes commit.
 */
@SpringBootTest
class ExchangeLoadoutItemMergeTest {

  /** PostgreSQL's SQLSTATE for a lock wait that reached {@code lock_timeout}. */
  private static final String LOCK_NOT_AVAILABLE = "55P03";

  /** More than a member's write waits even on a slow machine, and less than any general bound. */
  private static final long ANSWERED_WITHIN_SECONDS = 10;

  @Autowired private WebApplicationContext context;
  @Autowired private ExchangeUndoService undoService;
  @Autowired private ItemReconciliationService reconciliation;
  @Autowired private GameItemRepository items;
  @Autowired private ProfitHierarchyService hierarchy;
  @Autowired private TransactionTemplate transactions;
  @Autowired private JdbcTemplate jdbc;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private final UUID run = UUID.randomUUID();
  private MockMvc mockMvc;
  private ExchangeLoadoutStage stage;
  private LockRace race;
  private LockRace merger;
  private UUID member;
  private UUID ship;

  /** The item the merge retires, which it locks first. */
  private UUID retired;

  private UUID survivor;
  private String name;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    member =
        HangarFixtures.of(context)
            .withTag("Lm" + UUID.randomUUID())
            .withCommitted(committed)
            .member("loadout-item-merger")
            .getId();
    stage = new ExchangeLoadoutStage(context, committed);
    ship = stage.ship(member, false);
    List<UUID> ascending =
        jdbc.queryForList(
            "SELECT id FROM game_item WHERE id IN (?, ?) ORDER BY id",
            UUID.class,
            stage.gun,
            stage.otherGun);
    retired = ascending.getFirst();
    survivor = ascending.getLast();
    name = "Loadout merge " + retired;
    race = new LockRace(transactions, jdbc);
    merger = new LockRace(transactions, jdbc);
  }

  @AfterEach
  void tearDown() {
    race.close();
    merger.close();
    stage.close();
    jdbc.update("DELETE FROM external_sync_report WHERE run_id = ?", run);
  }

  @Test
  void aMergeBesideAnUndoAndAChangeSetOnOneShip_givesWay_andBothFinish() throws Exception {
    UUID first = stage.armed(member, ship, "First", survivor);
    UUID second = stage.armed(member, ship, "Second", null);
    changes(stage.noseOp(first, null)).andExpect(jsonPath("$.applied").value(1));
    makeTwins();
    AtomicReference<Future<Boolean>> merge = new AtomicReference<>();

    ExchangeUndoResultDto undone =
        race.whileShipIsAwaited(
            ship,
            null,
            () -> {
              merge.set(merger.startWaiting(null, this::merge));
              return expectApplied(changes(stage.noseOp(second, retired)));
            },
            null,
            this::undo);

    assertGaveWay(merge.get());
    assertThat(undone.restored()).isEqualTo(1);
    assertThat(stage.guns(ship)).containsExactly(survivor, retired);
    assertThat(merge()).isTrue();
    assertThat(stage.guns(ship)).containsExactly(survivor, survivor);
  }

  @Test
  void aMergeBesideAnUndoBehindAPatchChange_givesWay_andTheUndoFinishes() throws Exception {
    changes(stage.noseOp(stage.armed(member, ship, "First", retired), null))
        .andExpect(jsonPath("$.applied").value(1));
    makeTwins();
    LockRace.Held<?> patchChange =
        race.hold(
            null,
            () -> {
              hierarchy.lockExclusively();
              return null;
            });
    Future<ExchangeUndoResultDto> undone = race.startWaiting(null, this::undo);

    assertGaveWay(merger.start(null, this::merge));
    patchChange.commit();

    assertThat(LockRace.finish(undone).restored()).isEqualTo(1);
    assertThat(stage.guns(ship)).containsExactly(retired);
    assertThat(merge()).isTrue();
    assertThat(stage.guns(ship)).containsExactly(survivor);
  }

  @Test
  void anUndoBehindAMerge_bringsTheLoadoutBackWithoutTheRetiredPart() throws Exception {
    changes(stage.noseOp(stage.armed(member, ship, "First", retired), null))
        .andExpect(jsonPath("$.applied").value(1));
    makeTwins();
    LockRace.Held<Boolean> merge = race.hold(null, this::merge);
    Future<ExchangeUndoResultDto> undone = race.startWaiting(null, this::undo);

    assertThat(merge.commit()).isTrue();

    assertThat(LockRace.finish(undone).leftOut())
        .extracting(ExchangeUndoResultDto.LeftOutItem::loadout)
        .containsExactly("First");
    assertThat(stage.guns(ship)).isEmpty();
  }

  @Test
  void aChangeSetBehindAMerge_storesTheOpsWhoseItemsStay() throws Exception {
    String naming =
        stage.noseOp(stage.armed(member, ship, "First", null), survivor)
            + ","
            + stage.noseOp(stage.armed(member, ship, "Second", null), retired);
    makeTwins();
    LockRace.Held<Boolean> merge = race.hold(null, this::merge);
    Future<ResultActions> answer = race.startWaiting(null, () -> changes(naming));

    assertThat(merge.commit()).isTrue();

    LockRace.finish(answer)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(1))
        .andExpect(jsonPath("$.results[0].index").value(1))
        .andExpect(jsonPath("$.results[0].reason").value("ITEM_DOES_NOT_FIT"));
    assertThat(stage.guns(ship)).containsExactly(survivor);
  }

  @Test
  void aChangeSetWhoseItemStaysHeld_isRefusedInTime_andHoldsNoShip() throws Exception {
    assertRefusedInTimeBehind(LockOrderProbe.ITEM, retired);
  }

  @Test
  void aChangeSetWhoseMarkStaysHeld_isRefusedInTime_andHoldsNoShip() throws Exception {
    jdbc.update("INSERT INTO ship_active_loadout (ship_id) VALUES (?)", ship);

    assertRefusedInTimeBehind(LockOrderProbe.MARK, ship);
  }

  @Test
  void anUndoWhoseItemStaysHeld_isRefusedInTime_andFreesTheHierarchy() throws Exception {
    changes(stage.noseOp(stage.armed(member, ship, "First", retired), null))
        .andExpect(jsonPath("$.applied").value(1));
    LockRace.Held<?> other = race.hold(null, () -> jdbc.queryForList(LockOrderProbe.ITEM, retired));
    Future<ResultActions> refused = race.startWaiting(null, this::requestUndo);

    merger.start(null, this::patchChange).get(ANSWERED_WITHIN_SECONDS, TimeUnit.SECONDS);

    LockRace.finish(refused)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PESSIMISTIC_LOCK"));
    assertThat(stage.guns(ship)).containsOnlyNulls();
    other.commit();
    requestUndo().andExpect(status().isOk()).andExpect(jsonPath("$.restored").value(1));
    assertThat(stage.guns(ship)).containsExactly(retired);
  }

  /**
   * Sends a change set of two loadouts while another transaction keeps a row it needs, and again
   * once the row is free.
   *
   * @param sql locks the row by its id
   * @param id the row
   */
  private void assertRefusedInTimeBehind(@NotNull String sql, @NotNull UUID id) throws Exception {
    String naming =
        stage.noseOp(stage.armed(member, ship, "First", null), survivor)
            + ","
            + stage.noseOp(stage.armed(member, ship, "Second", null), retired);
    LockRace.Held<?> other = race.hold(null, () -> jdbc.queryForList(sql, id));

    race.start(null, () -> changes(naming))
        .get(ANSWERED_WITHIN_SECONDS, TimeUnit.SECONDS)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PESSIMISTIC_LOCK"));

    assertThat(new LockOrderProbe(context).isFree(LockOrderProbe.SHIP, ship)).isTrue();
    assertThat(stage.guns(ship)).isEmpty();
    other.commit();
    changes(naming).andExpect(jsonPath("$.applied").value(2));
    assertThat(stage.guns(ship)).containsExactly(survivor, retired);
  }

  /** Takes the hierarchy as a patch change does, and lets it go. */
  private boolean patchChange() {
    transactions.executeWithoutResult(_ -> hierarchy.lockExclusively());
    return true;
  }

  private @NotNull ResultActions requestUndo() {
    try {
      return mockMvc.perform(
          post("/api/v1/connected-apps/" + stage.client + "/undo")
              .contentType(MediaType.APPLICATION_JSON)
              .content("{\"since\":\"" + Instant.now().minus(1, ChronoUnit.HOURS) + "\"}")
              .with(
                  jwt()
                      .jwt(token ->
                          token.subject(member.toString()).claim("azp", "basetool-frontend"))));
    } catch (Exception failure) {
      throw new IllegalStateException(failure);
    }
  }

  /** The merge ended with its own bound, not as the victim of a deadlock. */
  private static void assertGaveWay(@NotNull Future<?> merge) {
    assertThatThrownBy(() -> LockRace.finish(merge))
        .hasCauseInstanceOf(PessimisticLockingFailureException.class)
        .rootCause()
        .isInstanceOfSatisfying(
            SQLException.class,
            cause -> assertThat(cause.getSQLState()).isEqualTo(LOCK_NOT_AVAILABLE));
  }

  /** Turns the two guns into the UEX row and the Wiki row of one item, which a sync merges. */
  private void makeTwins() {
    jdbc.update(
        "UPDATE game_item SET name = ?, uex_name = ?, uex_item_id = ?, source_systems = 'UEX_ONLY'"
            + " WHERE id = ?",
        name,
        name,
        Math.floorMod(retired.hashCode(), 1_000_000_000) + 100_000,
        retired);
    jdbc.update(
        "UPDATE game_item SET name = ?, external_uuid = ?, source_systems = 'WIKI_ONLY'"
            + " WHERE id = ?",
        name,
        UUID.randomUUID(),
        survivor);
  }

  private boolean merge() {
    return Boolean.TRUE.equals(
        transactions.execute(_ ->
            reconciliation.mergeExisting(
                    items.findById(survivor).orElseThrow(),
                    retired,
                    run,
                    new ItemReconciliationService.WikiIdentity(
                        name, GameItemKind.GENERIC, null, null))
                != null));
  }

  private @NotNull ExchangeUndoResultDto undo() {
    return undoService.undo(member, stage.client, Instant.now().minus(1, ChronoUnit.HOURS));
  }

  private @NotNull ResultActions changes(@NotNull String ops) {
    try {
      return stage.changes(mockMvc, member, ops, false);
    } catch (Exception failure) {
      throw new IllegalStateException(failure);
    }
  }

  private static @Nullable Void expectApplied(@NotNull ResultActions answer) {
    try {
      answer.andExpect(status().isOk()).andExpect(jsonPath("$.applied").value(1));
      return null;
    } catch (Exception failure) {
      throw new IllegalStateException(failure);
    }
  }
}
