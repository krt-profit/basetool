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

import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutStage.NOSE;
import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutStage.TAIL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoService;
import de.greluc.krt.profit.basetool.backend.loadout.api.Acquisition;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** The undo of a client's loadout writes (REQ-LXCH-008). Writes commit. */
@SpringBootTest
class ExchangeLoadoutUndoTest {

  private static final long SPAN_SECONDS = 3600;

  @Autowired private WebApplicationContext context;
  @Autowired private LoadoutCommands commands;
  @Autowired private ExchangeUndoService undoService;
  @Autowired private JdbcTemplate jdbc;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private MockMvc mockMvc;
  private ExchangeLoadoutStage stage;
  private UUID member;
  private UUID ship;
  private UUID escort;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    member =
        HangarFixtures.of(context)
            .withTag("Lu" + UUID.randomUUID())
            .withCommitted(committed)
            .member("loadout-undoer")
            .getId();
    stage = new ExchangeLoadoutStage(context, committed);
    ship = stage.ship(member, false);
    escort = commands.create(member, ship, new LoadoutCreateRequest("Escort", null)).id();
    commands.saveEquipment(
        member,
        escort,
        new LoadoutEquipmentRequest(
            0L,
            List.of(
                new SlotEntryRequest(NOSE, stage.gun, Acquisition.PLEDGE, null, null),
                new SlotEntryRequest(TAIL, null, null, null, null)),
            stage.paint,
            List.of(new SlotAssignmentDto(NOSE, WeaponAssignment.PILOT))));
    commands.changeActive(member, ship, new ActiveLoadoutRequest(escort, 0L));
  }

  @AfterEach
  void restoreExchangeSwitch() {
    stage.close();
  }

  @Test
  void aDeletedLoadout_returnsWithItsEntriesAndItsMark() throws Exception {
    applied(delete(0, 1), 1);

    assertThat(undo().restored()).isOne();

    UUID back = onlyLoadout();
    assertThat(back).isNotEqualTo(escort);
    assertThat(row(back))
        .containsEntry("name", "Escort")
        .containsEntry("paint_item_id", stage.paint);
    assertThat(entries(back))
        .containsExactly(NOSE + "=" + stage.gun + "/PLEDGE", TAIL + "=null/null");
    assertThat(count("ship_loadout_weapon_assignment WHERE loadout_id = ?", back)).isOne();
    assertThat(active()).isEqualTo(back);
  }

  @Test
  void aStaleEntryAndAnItemTheCatalogueLost_doNotStopTheReturn() throws Exception {
    applied(delete(0, 1), 1);
    jdbc.update("DELETE FROM ship_type_paint WHERE game_item_id = ?", stage.paint);
    jdbc.update("DELETE FROM game_item_tags WHERE game_item_id = ?", stage.paint);
    jdbc.update("DELETE FROM game_item WHERE id = ?", stage.paint);
    jdbc.update("DELETE FROM ship_type_loadout_port WHERE ship_type_id = ?", stage.type);

    assertThat(undo().skipped()).isEmpty();

    assertThat(row(onlyLoadout())).containsEntry("paint_item_id", null);
    assertThat(entries(onlyLoadout())).hasSize(2);
  }

  @Test
  void createdLoadouts_go_andTheMarkTheyHeldReturns() throws Exception {
    applied(
        "{\"op\":\"create\",\"externalId\":\"new\",\"shipId\":\"%s\",\"name\":\"New\"}"
            .formatted(ship),
        1);
    UUID created =
        jdbc.queryForObject(
            "SELECT loadout_id FROM exchange_loadout_link WHERE user_id = ?", UUID.class, member);
    applied(
        "{\"op\":\"activate\",\"shipId\":\"%s\",\"loadoutId\":\"%s\",\"activeVersion\":1}"
            .formatted(ship, created),
        1);

    assertThat(undo().skipped()).isEmpty();

    assertThat(onlyLoadout()).isEqualTo(escort);
    assertThat(active()).isEqualTo(escort);
  }

  @Test
  void severalWritesOfOneSet_areTakenBackToTheFirst_whateverTheIdsOfTheJournal() throws Exception {
    applied(rename(0, "First") + "," + rename(1, "Second"), 2);
    journalId("First", new UUID(escort.getMostSignificantBits(), 2L));
    journalId("Second", new UUID(escort.getMostSignificantBits(), 1L));

    assertThat(undo().restored()).isOne();

    assertThat(row(escort)).containsEntry("name", "Escort");
  }

  private void journalId(String name, UUID id) {
    assertThat(
            jdbc.update(
                "UPDATE exchange_journal SET id = ? WHERE user_id = ?"
                    + " AND CAST(after_state AS jsonb) ->> 'name' = ?",
                id,
                member,
                name))
        .isOne();
  }

  @Test
  void labelSlotsAndLink_returnTogether() throws Exception {
    applied(
        "{\"op\":\"link\",\"externalId\":\"mine\",\"loadoutId\":\"%s\"}".formatted(escort)
            + ","
            + rename(0, "Other")
            + (",{\"op\":\"slots\",\"loadoutId\":\"%s\",\"slotsVersion\":1,\"resetSlots\":[\"nose\"],"
                   + "\"paint\":{\"itemBt\":null},\"resetAssignments\":[\"nose\"]}")
                .formatted(escort),
        3);

    assertThat(undo().restored()).isOne();

    assertThat(row(escort))
        .containsEntry("name", "Escort")
        .containsEntry("paint_item_id", stage.paint);
    assertThat(entries(escort)).contains(NOSE + "=" + stage.gun + "/PLEDGE");
    assertThat(count("ship_loadout_weapon_assignment WHERE loadout_id = ?", escort)).isOne();
    assertThat(count("exchange_loadout_link WHERE user_id = ?", member)).isZero();
    assertThat(undo().restored()).isZero();
  }

  @Test
  void aMembersEquipmentBetweenTwoRenames_preventsRestoringTheEarlierLoadout() throws Exception {
    applied(rename(0, "First"), 1);
    commands.saveEquipment(
        member,
        escort,
        new LoadoutEquipmentRequest(
            1L,
            List.of(new SlotEntryRequest(NOSE, stage.otherGun, Acquisition.PLEDGE, null, null)),
            null,
            List.of()));
    applied(rename(1, "Second"), 1);

    ExchangeUndoResultDto result = undo();

    assertThat(result.restored()).isZero();
    assertThat(result.skipped())
        .extracting(ExchangeUndoResultDto.Skipped::reason)
        .containsExactly("CHANGED_AFTERWARDS");
    assertThat(row(escort)).containsEntry("name", "Second");
    assertThat(entries(escort)).containsExactly(NOSE + "=" + stage.otherGun + "/PLEDGE");
  }

  @Test
  void aLoadoutChangedSince_isSkippedByItsName() throws Exception {
    applied(rename(0, "Other"), 1);
    commands.changeLabel(member, escort, new LoadoutLabelRequest("Mine", null, 1L));

    ExchangeUndoResultDto result = undo();

    assertThat(result.restored()).isZero();
    assertThat(result.skipped())
        .singleElement()
        .satisfies(skipped -> {
          assertThat(skipped.resource()).isEqualTo("LOADOUT");
          assertThat(skipped.label()).isEqualTo("Other");
          assertThat(skipped.reason()).isEqualTo("CHANGED_AFTERWARDS");
        });
    assertThat(row(escort)).containsEntry("name", "Mine");
  }

  @Test
  void aNameTakenMeanwhile_keepsTheLoadoutAway_andALostShipIsGone() throws Exception {
    applied(delete(0, 1), 1);
    UUID namesake = commands.create(member, ship, new LoadoutCreateRequest("ESCORT", null)).id();
    assertThat(undo().skipped())
        .singleElement()
        .satisfies(skipped -> assertThat(skipped.reason()).isEqualTo("CHANGED_AFTERWARDS"));

    commands.delete(member, namesake);
    jdbc.update("DELETE FROM ship WHERE id = ?", ship);
    assertThat(undo().skipped())
        .singleElement()
        .satisfies(skipped -> assertThat(skipped.reason()).isEqualTo("GONE"));
  }

  @Test
  void aMarkSetSince_stays() throws Exception {
    applied(
        "{\"op\":\"activate\",\"shipId\":\"%s\",\"loadoutId\":null,\"activeVersion\":1}"
            .formatted(ship),
        1);
    commands.changeActive(member, ship, new ActiveLoadoutRequest(escort, 2L));

    assertThat(undo().skipped())
        .singleElement()
        .satisfies(skipped -> assertThat(skipped.reason()).isEqualTo("CHANGED_AFTERWARDS"));
    assertThat(active()).isEqualTo(escort);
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

  private @NotNull String rename(long version, @NotNull String name) {
    return "{\"op\":\"update\",\"loadoutId\":\"%s\",\"version\":%d,\"name\":\"%s\"}"
        .formatted(escort, version, name);
  }

  private @NotNull String delete(long version, long slotsVersion) {
    return "{\"op\":\"delete\",\"loadoutId\":\"%s\",\"version\":%d,\"slotsVersion\":%d}"
        .formatted(escort, version, slotsVersion);
  }

  private UUID onlyLoadout() {
    return jdbc.queryForObject("SELECT id FROM ship_loadout WHERE ship_id = ?", UUID.class, ship);
  }

  private @NotNull Map<String, Object> row(@NotNull UUID loadout) {
    return jdbc.queryForMap("SELECT * FROM ship_loadout WHERE id = ?", loadout);
  }

  private @NotNull List<String> entries(@NotNull UUID loadout) {
    return jdbc.queryForList(
        "SELECT slot_path || '=' || COALESCE(item_id::text, 'null') || '/'"
            + " || COALESCE(acquisition, 'null') FROM ship_loadout_entry"
            + " WHERE loadout_id = ? ORDER BY slot_path",
        String.class,
        loadout);
  }

  private UUID active() {
    return jdbc.queryForObject(
        "SELECT loadout_id FROM ship_active_loadout WHERE ship_id = ?", UUID.class, ship);
  }

  private long count(@NotNull String from, @NotNull UUID id) {
    Long rows = jdbc.queryForObject("SELECT count(*) FROM " + from, Long.class, id);
    return rows == null ? 0 : rows;
  }
}
