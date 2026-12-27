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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoResultDto.LeftOutItem;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoService;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotName;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPosition;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotStep;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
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
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * What an undo names as left out: the parts and paints of the loadouts it set back that the
 * catalogue no longer holds (REQ-LOADOUT-019, REQ-LXCH-008). Writes commit.
 */
@SpringBootTest
class ExchangeLoadoutUndoLeftOutTest {

  private static final long SPAN_SECONDS = 3600;

  private static final SlotStep NOSE_SLOT =
      new SlotStep(
          ExchangeLoadoutStage.NOSE,
          new SlotName(LoadoutSlotKind.WEAPON_GUN, List.of(SlotPosition.NOSE), null),
          null);
  private static final SlotStep TAIL_SLOT =
      new SlotStep(
          ExchangeLoadoutStage.TAIL,
          new SlotName(LoadoutSlotKind.WEAPON_GUN, List.of(), null),
          null);

  @Autowired private WebApplicationContext context;
  @Autowired private ExchangeUndoService undoService;
  @Autowired private JdbcTemplate jdbc;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private final String gunName = "Badger " + UUID.randomUUID();
  private final String gunNameDe = "Dachs " + UUID.randomUUID();
  private final String paintName = "Twilight " + UUID.randomUUID();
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
            .withTag("Lo" + UUID.randomUUID())
            .withCommitted(committed)
            .member("loadout-left-out")
            .getId();
    stage = new ExchangeLoadoutStage(context, committed);
    ship = stage.ship(member, false);
    jdbc.update(
        "UPDATE game_item SET name = ?, name_de = ? WHERE id = ?", gunName, gunNameDe, stage.gun);
    jdbc.update("UPDATE game_item SET name = ? WHERE id = ?", paintName, stage.paint);
  }

  @AfterEach
  void restoreExchangeSwitch() {
    stage.close();
  }

  @Test
  void aShipThatCameBack_namesPerLoadoutTheSlotOrThePaintAndThePart() throws Exception {
    UUID racing = stored("Racing");
    set(racing, ExchangeLoadoutStage.TAIL, stage.gun);
    UUID escort = stored("Escort");
    set(escort, ExchangeLoadoutStage.NOSE, stage.gun);
    set(escort, ExchangeLoadoutStage.TAIL, stage.otherGun);
    jdbc.update("UPDATE ship_loadout SET paint_item_id = ? WHERE id = ?", stage.paint, escort);
    stage.removeShip(mockMvc, member, ship);
    vanish(stage.gun);
    vanish(stage.paint);

    ExchangeUndoResultDto result = undo();

    assertThat(result.skipped()).isEmpty();
    assertThat(result.leftOutTotal()).isEqualTo(3);
    assertThat(result.leftOut())
        .containsExactly(
            new LeftOutItem("Escort", null, paintName, null, List.of()),
            lost("Escort", NOSE_SLOT, gunName, gunNameDe),
            lost("Racing", TAIL_SLOT, gunName, gunNameDe));
    assertThat(entries()).isEqualTo(1);
  }

  @Test
  void aShipWhoseItemsAllExist_namesNone() throws Exception {
    set(stored("Escort"), ExchangeLoadoutStage.NOSE, stage.gun);
    stage.removeShip(mockMvc, member, ship);

    ExchangeUndoResultDto result = undo();

    assertThat(result.restored()).isEqualTo(1);
    assertThat(result.leftOut()).isEmpty();
    assertThat(result.leftOutTotal()).isZero();
  }

  @Test
  void aLoadoutSetBackOnItsShip_namesWhatItsEarlierStateLost() throws Exception {
    UUID escort = stored("Escort");
    set(escort, ExchangeLoadoutStage.NOSE, stage.gun);
    applied(slot(escort, stage.otherGun));
    vanish(stage.gun);

    ExchangeUndoResultDto result = undo();

    assertThat(result.leftOut()).containsExactly(lost("Escort", NOSE_SLOT, gunName, gunNameDe));
    assertThat(entries()).isZero();
  }

  @Test
  void aDeletedLoadout_namesWhatItLost() throws Exception {
    UUID escort = stored("Escort");
    set(escort, ExchangeLoadoutStage.NOSE, stage.gun);
    applied(
        "{\"op\":\"delete\",\"loadoutId\":\"%s\",\"version\":0,\"slotsVersion\":0}"
            .formatted(escort));
    vanish(stage.gun);

    assertThat(undo().leftOut()).containsExactly(lost("Escort", NOSE_SLOT, gunName, gunNameDe));
  }

  @Test
  void aLoadoutChangedBeforeItsShipWent_isNamedAsItCameBack_andOnce() throws Exception {
    UUID escort = stored("Escort");
    set(escort, ExchangeLoadoutStage.TAIL, stage.gun);
    applied(slot(escort, stage.gun));
    stage.removeShip(mockMvc, member, ship);
    vanish(stage.gun);

    assertThat(undo().leftOut()).containsExactly(lost("Escort", TAIL_SLOT, gunName, gunNameDe));
  }

  @Test
  void aLoadoutTheUndoTakesAway_isNotNamed() throws Exception {
    applied(
        ("{\"op\":\"create\",\"externalId\":\"new\",\"shipId\":\"%s\",\"name\":\"New\","
                + "\"slots\":[{\"slot\":\"nose\",\"itemBt\":\"%s\"}]}")
            .formatted(ship, stage.gun));
    stage.removeShip(mockMvc, member, ship);
    vanish(stage.gun);

    ExchangeUndoResultDto result = undo();

    assertThat(result.skipped()).isEmpty();
    assertThat(result.leftOut()).isEmpty();
  }

  @Test
  void aJournalRowWithoutTheNames_namesTheSlotAlone() throws Exception {
    set(stored("Escort"), ExchangeLoadoutStage.NOSE, stage.gun);
    stage.removeShip(mockMvc, member, ship);
    jdbc.update(
        """
        UPDATE exchange_journal SET before_state = jsonb_set(before_state::jsonb, '{loadouts,loadouts}',
          (SELECT jsonb_agg(kept - 'itemNames')
             FROM jsonb_array_elements(before_state::jsonb #> '{loadouts,loadouts}') kept))::text
        WHERE user_id = ? AND action = 'SHIP_REMOVE'
        """,
        member);
    vanish(stage.gun);

    assertThat(undo().leftOut()).containsExactly(lost("Escort", NOSE_SLOT, null, null));
  }

  @Test
  void aLongList_isCut_andTellsItsTotal() throws Exception {
    int more = 7;
    UUID escort = stored("Escort");
    for (int slot = 0; slot < ExchangeUndoResultDto.MAX_LISTED + more; slot++) {
      set(escort, "gone_" + slot, stage.gun);
    }
    stage.removeShip(mockMvc, member, ship);
    vanish(stage.gun);

    ExchangeUndoResultDto result = undo();

    assertThat(result.leftOut()).hasSize(ExchangeUndoResultDto.MAX_LISTED);
    assertThat(result.leftOut()).allSatisfy(item -> assertThat(item.trail()).isEmpty());
    assertThat(result.leftOutTotal()).isEqualTo(ExchangeUndoResultDto.MAX_LISTED + more);
  }

  private static @NotNull LeftOutItem lost(
      @NotNull String loadout,
      @NotNull SlotStep slot,
      @Nullable String part,
      @Nullable String partDe) {
    return new LeftOutItem(loadout, slot.path(), part, partDe, List.of(slot));
  }

  private @NotNull ExchangeUndoResultDto undo() {
    return undoService.undo(member, stage.client, Instant.now().minusSeconds(SPAN_SECONDS));
  }

  private void applied(@NotNull String op) throws Exception {
    stage
        .changes(mockMvc, member, op, false)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(1));
  }

  private static @NotNull String slot(@NotNull UUID loadout, @NotNull UUID item) {
    return ("{\"op\":\"slots\",\"loadoutId\":\"%s\",\"slotsVersion\":0,"
            + "\"slots\":[{\"slot\":\"nose\",\"itemBt\":\"%s\"}]}")
        .formatted(loadout, item);
  }

  private @NotNull UUID stored(@NotNull String name) {
    UUID id = UUID.randomUUID();
    stage.loadout(id, ship, name);
    return id;
  }

  private void set(@NotNull UUID loadout, @NotNull String slot, @Nullable UUID item) {
    jdbc.update(
        "INSERT INTO ship_loadout_entry (id, loadout_id, slot_path, item_id, acquisition)"
            + " VALUES (?, ?, ?, ?, 'UNKNOWN')",
        UUID.randomUUID(),
        loadout,
        slot,
        item);
  }

  private void vanish(@NotNull UUID item) {
    assertThat(jdbc.update("DELETE FROM game_item WHERE id = ?", item)).isEqualTo(1);
  }

  private long entries() {
    Long rows =
        jdbc.queryForObject(
            "SELECT count(*) FROM ship_loadout_entry e JOIN ship_loadout l ON l.id = e.loadout_id"
                + " JOIN ship s ON s.id = l.ship_id WHERE s.owner_id = ?",
            Long.class,
            member);
    return rows == null ? 0 : rows;
  }
}
