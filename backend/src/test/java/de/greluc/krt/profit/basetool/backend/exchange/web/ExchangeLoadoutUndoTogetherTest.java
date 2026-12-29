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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoService;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * An undo of writes that depend on each other: loadouts that took each other's names or places, the
 * active mark, and a ship that went with its loadouts (REQ-LXCH-008). Writes commit.
 */
@SpringBootTest
class ExchangeLoadoutUndoTogetherTest {

  private static final long SPAN_SECONDS = 3600;
  private static final int PER_SHIP = 10;
  private static final String CHANGED = "CHANGED_AFTERWARDS";
  private static final String GONE = "GONE";

  @Autowired private WebApplicationContext context;
  @Autowired private LoadoutCommands commands;
  @Autowired private ExchangeUndoService undoService;
  @Autowired private JdbcTemplate jdbc;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private MockMvc mockMvc;
  private ExchangeLoadoutStage stage;
  private UUID member;
  private UUID ship;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    member =
        HangarFixtures.of(context)
            .withTag("Lt" + UUID.randomUUID())
            .withCommitted(committed)
            .member("loadout-undoer")
            .getId();
    stage = new ExchangeLoadoutStage(context, committed);
    ship = stage.ship(member, false);
  }

  @AfterEach
  void restoreExchangeSwitch() {
    stage.close();
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void aReplacedLoadout_returns_whicheverIdSortsFirst(boolean low) throws Exception {
    UUID cargo = stored("Cargo", low);
    applied(delete(cargo, 0) + "," + create("Cargo"), 2);

    assertThat(undo().skipped()).isEmpty();

    assertThat(names()).containsExactly("Cargo");
    assertThat(linked()).isZero();
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void aLoadoutReplacedOnAFullShip_returns_whicheverIdSortsFirst(boolean low) throws Exception {
    UUID cargo = stored("Cargo", low);
    stage.loadouts(ship, PER_SHIP - 1);
    applied(delete(cargo, 0) + "," + create("New"), 2);

    assertThat(undo().skipped()).isEmpty();

    assertThat(names()).hasSize(PER_SHIP).contains("Cargo").doesNotContain("New");
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void aNameGivenToANewLoadout_returns_whicheverIdSortsFirst(boolean low) throws Exception {
    UUID cargo = stored("Cargo", low);
    applied(rename(cargo, 0, "Old") + "," + create("Cargo"), 2);

    assertThat(undo().skipped()).isEmpty();

    assertThat(names()).containsExactly("Cargo");
    assertThat(name(cargo)).isEqualTo("Cargo");
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void swappedNames_areSwappedBack_whicheverIdSortsFirst(boolean low) throws Exception {
    UUID cargo = stored("Cargo", low);
    UUID escort = stored("Escort", !low);
    applied(
        String.join(
            ",", rename(cargo, 0, "Spare"), rename(escort, 0, "Cargo"), rename(cargo, 1, "Escort")),
        3);

    assertThat(undo().restored()).isEqualTo(2);

    assertThat(name(cargo)).isEqualTo("Cargo");
    assertThat(name(escort)).isEqualTo("Escort");
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void aNameTheMemberTookSince_keepsAlsoTheOneThatWaitsForIt(boolean low) throws Exception {
    UUID cargo = stored("Cargo", low);
    UUID escort = stored("Escort", !low);
    applied(rename(cargo, 0, "Old") + "," + rename(escort, 0, "Cargo"), 2);
    commands.create(member, ship, new LoadoutCreateRequest("ESCORT", null));

    assertThat(undo().skipped())
        .extracting(ExchangeUndoResultDto.Skipped::reason)
        .containsExactly(CHANGED, CHANGED);

    assertThat(names()).containsExactlyInAnyOrder("Old", "Cargo", "ESCORT");
  }

  @Test
  void theMark_returnsToALoadoutThatCameBackUnderANewId() throws Exception {
    UUID cargo = stored("Cargo", true);
    commands.changeActive(member, ship, new ActiveLoadoutRequest(cargo, 0L));
    applied(create("New"), 1);
    UUID created = named("New");
    applied(activate(created, 1) + "," + delete(cargo, 0), 2);

    assertThat(undo().skipped()).isEmpty();

    assertThat(names()).containsExactly("Cargo");
    assertThat(active(ship)).isEqualTo(named("Cargo"));
  }

  @Test
  void theMark_returns_whenTheClientDeletedTheLoadoutItHadMarked() throws Exception {
    UUID cargo = stored("Cargo", true);
    UUID escort = stored("Escort", false);
    commands.changeActive(member, ship, new ActiveLoadoutRequest(cargo, 0L));
    applied(activate(escort, 1) + "," + delete(escort, 0), 2);

    assertThat(undo().skipped()).isEmpty();

    assertThat(names()).containsExactlyInAnyOrder("Cargo", "Escort");
    assertThat(active(ship)).isEqualTo(cargo);
  }

  @Test
  void aMarkTheMemberMovedAfterTheClientsDelete_stays() throws Exception {
    UUID cargo = stored("Cargo", true);
    UUID escort = stored("Escort", false);
    UUID mine = stored("Mine", false);
    commands.changeActive(member, ship, new ActiveLoadoutRequest(cargo, 0L));
    applied(activate(escort, 1) + "," + delete(escort, 0), 2);
    commands.changeActive(member, ship, new ActiveLoadoutRequest(mine, 3L));

    assertThat(undo().skipped())
        .extracting(ExchangeUndoResultDto.Skipped::reason)
        .containsExactly(CHANGED);

    assertThat(active(ship)).isEqualTo(mine);
  }

  @Test
  void aLoadoutDeletedBeforeItsShip_returnsOnTheNewShip() throws Exception {
    UUID cargo = stored("Cargo", true);
    stored("Escort", false);
    applied(delete(cargo, 0), 1);
    removeShip();

    assertThat(undo().skipped()).isEmpty();

    ship = onlyShip();
    assertThat(names()).containsExactlyInAnyOrder("Cargo", "Escort");
  }

  @Test
  void loadoutsChangedBeforeTheirShipWent_returnAsTheyWereBefore() throws Exception {
    UUID cargo = stored("Cargo", true);
    UUID escort = stored("Escort", false);
    commands.changeActive(member, ship, new ActiveLoadoutRequest(cargo, 0L));
    applied(
        String.join(
            ",",
            rename(cargo, 0, "Old"),
            "{\"op\":\"slots\",\"loadoutId\":\"%s\",\"slotsVersion\":0,\"slots\":[{\"slot\":\"nose\"}]}"
                .formatted(cargo),
            create("New"),
            activate(escort, 1)),
        4);
    removeShip();

    assertThat(undo().skipped()).isEmpty();

    ship = onlyShip();
    assertThat(names()).containsExactlyInAnyOrder("Cargo", "Escort");
    assertThat(active(ship)).isEqualTo(named("Cargo"));
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM ship_loadout_entry WHERE loadout_id = ?",
                Long.class,
                named("Cargo")))
        .isZero();
  }

  @Test
  void aLoadoutTheMemberChangedBeforeTheShipWent_returnsAsTheMemberLeftIt() throws Exception {
    UUID cargo = stored("Cargo", true);
    applied(rename(cargo, 0, "Old"), 1);
    commands.changeLabel(member, cargo, new LoadoutLabelRequest("Mine", null, 1L));
    removeShip();

    assertThat(undo().skipped())
        .extracting(ExchangeUndoResultDto.Skipped::reason)
        .containsExactly(CHANGED);

    ship = onlyShip();
    assertThat(names()).containsExactly("Mine");
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void anAbsentCapturedVersion_preservesTheMembersRenameOnTheRestoredShip(boolean explicitNull)
      throws Exception {
    applied(create("New"), 1);
    commands.changeLabel(member, named("New"), new LoadoutLabelRequest("Mine", null, 0L));
    removeShip();
    assertThat(
            jdbc.update(
                """
                UPDATE exchange_journal
                   SET before_state = (CASE WHEN ?
                     THEN jsonb_set(before_state::jsonb, '{loadouts,loadouts,0,counters,label}', 'null')
                     ELSE before_state::jsonb #- '{loadouts,loadouts,0,counters,label}' END)::text
                 WHERE user_id = ? AND action = 'SHIP_REMOVE'
                """,
                explicitNull,
                member))
        .isOne();

    ExchangeUndoResultDto result = undo();

    assertThat(result.restored()).isOne();
    assertThat(result.skipped())
        .extracting(ExchangeUndoResultDto.Skipped::reason)
        .containsExactly(CHANGED);
    ship = onlyShip();
    assertThat(names()).containsExactly("Mine");
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aPartlyIdentifiedShipKeepsTheActiveLoadoutItHadAtDeletion(boolean missingId)
      throws Exception {
    UUID cargo = stored("Cargo", true);
    UUID escort = stored("Escort", false);
    commands.changeActive(member, ship, new ActiveLoadoutRequest(cargo, 0L));
    applied(activate(escort, 1), 1);
    removeShip();
    assertThat(
            jdbc.update(
                """
                UPDATE exchange_journal
                   SET before_state = jsonb_set(before_state::jsonb, '{loadouts,loadouts}',
                     (SELECT jsonb_agg(CASE WHEN kept->>'id' <> ? THEN kept
                                            WHEN ? THEN kept - 'id'
                                            ELSE kept #- '{counters,label}' END)
                        FROM jsonb_array_elements(before_state::jsonb #> '{loadouts,loadouts}') kept))::text
                 WHERE user_id = ? AND action = 'SHIP_REMOVE'
                """,
                cargo.toString(),
                missingId,
                member))
        .isOne();

    assertThat(undo().skipped())
        .extracting(ExchangeUndoResultDto.Skipped::reason)
        .containsExactly(CHANGED);
    ship = onlyShip();
    assertThat(names()).containsExactlyInAnyOrder("Cargo", "Escort");
    assertThat(active(ship)).isEqualTo(named("Escort"));
  }

  @Test
  void aShipJournaledWithoutTheIdsOfItsLoadouts_returnsWithThemAsTheClientLeftThem()
      throws Exception {
    UUID cargo = stored("Cargo", true);
    applied(rename(cargo, 0, "Old"), 1);
    removeShip();
    jdbc.update(
        """
        UPDATE exchange_journal SET before_state = jsonb_set(before_state::jsonb, '{loadouts,loadouts}',
          (SELECT jsonb_agg(kept - 'id' - 'counters')
             FROM jsonb_array_elements(before_state::jsonb #> '{loadouts,loadouts}') kept))::text
        WHERE user_id = ? AND action = 'SHIP_REMOVE'
        """,
        member);

    assertThat(undo().skipped())
        .singleElement()
        .satisfies(skipped -> {
          assertThat(skipped.resource()).isEqualTo("LOADOUT");
          assertThat(skipped.reason()).isEqualTo(CHANGED);
        });

    ship = onlyShip();
    assertThat(names()).containsExactly("Old");
  }

  @Test
  void anUndoThatFailsInOnePart_takesNothingBack() throws Exception {
    UUID cargo = stored("Cargo", true);
    applied(rename(cargo, 0, "Old"), 1);
    UUID kept = ship;
    ship = stage.ship(member, false);
    stored("Escort", false);
    removeShip();
    jdbc.update(
        """
        UPDATE exchange_journal
           SET before_state = jsonb_set(before_state::jsonb, '{loadouts}', '{"loadouts":5}')::text
         WHERE user_id = ? AND action = 'SHIP_REMOVE'
        """,
        member);

    assertThatThrownBy(this::undo).isInstanceOf(RuntimeException.class);

    ship = kept;
    assertThat(name(cargo)).isEqualTo("Old");
    assertThat(onlyShip()).isEqualTo(kept);
  }

  @ParameterizedTest
  @ValueSource(strings = {"before_state", "after_state"})
  void aStateTheJournalCannotRead_isGone_andTheLoadoutStays(@NotNull String column)
      throws Exception {
    UUID cargo = stored("Cargo", true);
    applied(rename(cargo, 0, "Old"), 1);
    unreadable(column);

    assertThat(undo().skipped())
        .extracting(ExchangeUndoResultDto.Skipped::reason)
        .containsExactly(GONE);

    assertThat(names()).containsExactly("Old");
  }

  @Test
  void aRenameWithoutItsAfterState_cannotBringBackASecondLoadout() throws Exception {
    UUID cargo = stored("Cargo", true);
    applied(rename(cargo, 0, "Renamed"), 1);
    assertThat(
            jdbc.update(
                "UPDATE exchange_journal SET after_state = NULL WHERE user_id = ? AND action ="
                    + " 'LOADOUT_UPDATE'",
                member))
        .isOne();

    assertThat(undo().skipped())
        .extracting(ExchangeUndoResultDto.Skipped::reason)
        .containsExactly(GONE);

    assertThat(names()).containsExactly("Renamed");
  }

  @Test
  void aDeletedLoadoutTheJournalCannotRead_isGone_notRestored() throws Exception {
    applied(delete(stored("Cargo", true), 0), 1);
    unreadable("before_state");

    ExchangeUndoResultDto result = undo();

    assertThat(result.restored()).isZero();
    assertThat(result.skipped())
        .extracting(ExchangeUndoResultDto.Skipped::reason)
        .containsExactly(GONE);
  }

  private void unreadable(@NotNull String column) {
    jdbc.update(
        "UPDATE exchange_journal SET " + column + " = '{\"id\":[]}' WHERE user_id = ?", member);
  }

  private @NotNull ExchangeUndoResultDto undo() {
    return undoService.undo(member, stage.client, Instant.now().minusSeconds(SPAN_SECONDS));
  }

  private void applied(@NotNull String ops, int count) throws Exception {
    stage
        .changes(mockMvc, member, ops, false)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(count));
  }

  private void removeShip() throws Exception {
    stage.removeShip(mockMvc, member, ship);
  }

  /**
   * Stores a loadout whose id sorts before or after any random one.
   *
   * @param name its name
   * @param low whether it sorts first
   * @return its id
   */
  private @NotNull UUID stored(@NotNull String name, boolean low) {
    UUID id = new UUID(low ? 0L : -1L, ThreadLocalRandom.current().nextLong());
    stage.loadout(id, ship, name);
    return id;
  }

  private @NotNull String create(@NotNull String name) {
    return "{\"op\":\"create\",\"externalId\":\"new\",\"shipId\":\"%s\",\"name\":\"%s\"}"
        .formatted(ship, name);
  }

  private static @NotNull String rename(@NotNull UUID loadout, long version, @NotNull String name) {
    return "{\"op\":\"update\",\"loadoutId\":\"%s\",\"version\":%d,\"name\":\"%s\"}"
        .formatted(loadout, version, name);
  }

  private @NotNull String activate(@NotNull UUID loadout, long version) {
    return "{\"op\":\"activate\",\"shipId\":\"%s\",\"loadoutId\":\"%s\",\"activeVersion\":%d}"
        .formatted(ship, loadout, version);
  }

  private static @NotNull String delete(@NotNull UUID loadout, long version) {
    return "{\"op\":\"delete\",\"loadoutId\":\"%s\",\"version\":%d,\"slotsVersion\":0}"
        .formatted(loadout, version);
  }

  private UUID onlyShip() {
    return jdbc.queryForObject("SELECT id FROM ship WHERE owner_id = ?", UUID.class, member);
  }

  private @NotNull List<String> names() {
    return jdbc.queryForList("SELECT name FROM ship_loadout WHERE ship_id = ?", String.class, ship);
  }

  private String name(@NotNull UUID loadout) {
    return jdbc.queryForObject("SELECT name FROM ship_loadout WHERE id = ?", String.class, loadout);
  }

  private UUID named(@NotNull String name) {
    return jdbc.queryForObject(
        "SELECT id FROM ship_loadout WHERE ship_id = ? AND name = ?", UUID.class, ship, name);
  }

  private UUID active(@NotNull UUID on) {
    return jdbc.queryForObject(
        "SELECT loadout_id FROM ship_active_loadout WHERE ship_id = ?", UUID.class, on);
  }

  private long linked() {
    Long rows =
        jdbc.queryForObject(
            "SELECT count(*) FROM exchange_loadout_link WHERE user_id = ?", Long.class, member);
    return rows == null ? 0 : rows;
  }
}
