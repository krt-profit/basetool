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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoService;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteRequest;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * An undo that sets ships and their loadouts back together: retyped ships and their active marks,
 * and ships the client created (REQ-LXCH-008). Writes commit.
 */
@SpringBootTest
class ExchangeLoadoutUndoShipsTest {

  private static final long SPAN_SECONDS = 3600;
  private static final String CHANGED = "CHANGED_AFTERWARDS";
  private static final String HOLDS_OWN = "HOLDS_OWN_LOADOUTS";

  @Autowired private WebApplicationContext context;
  @Autowired private LoadoutCommands commands;
  @Autowired private LoadoutNoteCommands notes;
  @Autowired private ExchangeUndoService undoService;
  @Autowired private JdbcTemplate jdbc;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private MockMvc mockMvc;
  private ExchangeLoadoutStage stage;
  private UUID member;
  private UUID ship;
  private UUID otherType;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    member =
        HangarFixtures.of(context)
            .withTag("Ls" + UUID.randomUUID())
            .withCommitted(committed)
            .member("loadout-ship-undoer")
            .getId();
    stage = new ExchangeLoadoutStage(context, committed);
    otherType = stage.shipType(List.of(ExchangeLoadoutStage.NOSE, ExchangeLoadoutStage.TAIL));
    ship = stage.ship(member, false);
  }

  @AfterEach
  void restoreExchangeSwitch() {
    stage.close();
  }

  @Test
  void theDeletedActiveLoadout_isActiveAgain_whenTheShipWasRetypedAfterwards() throws Exception {
    UUID cargo = stored("Cargo");
    mark(cargo, 0);
    applied(delete(cargo));
    retype(otherType);

    assertThat(undo().skipped()).isEmpty();

    assertThat(type()).isEqualTo(stage.type);
    assertThat(active()).isEqualTo(named("Cargo"));
  }

  @Test
  void theDeletedActiveLoadout_isActiveAgain_whenTheClientThenActivatedAnotherOne()
      throws Exception {
    UUID cargo = stored("Cargo");
    UUID escort = stored("Escort");
    mark(cargo, 0);
    applied(delete(cargo));
    applied(activate(escort, 2));

    assertThat(undo().skipped()).isEmpty();

    assertThat(names(ship)).containsExactlyInAnyOrder("Cargo", "Escort");
    assertThat(active()).isEqualTo(named("Cargo"));
  }

  @Test
  void theDeletedActiveLoadout_isActiveAgain_whenTheClientReplacedIt() throws Exception {
    UUID cargo = stored("Cargo");
    mark(cargo, 0);
    applied(delete(cargo));
    applied(create(ship, "New"));
    applied(activate(linked(), 2));

    assertThat(undo().skipped()).isEmpty();

    assertThat(names(ship)).containsExactly("Cargo");
    assertThat(active()).isEqualTo(named("Cargo"));
  }

  @Test
  void theDeletedActiveLoadout_isActiveAgain_whenTheClientActivatedAnotherOneAndRetypedTheShip()
      throws Exception {
    UUID cargo = stored("Cargo");
    UUID escort = stored("Escort");
    mark(cargo, 0);
    applied(delete(cargo));
    applied(activate(escort, 2));
    retype(otherType);

    assertThat(undo().skipped()).isEmpty();

    assertThat(type()).isEqualTo(stage.type);
    assertThat(active()).isEqualTo(named("Cargo"));
  }

  @Test
  void theDeletedActiveLoadout_isActiveAgain_whenTheClientActivatedAnotherOneAndRemovedTheShip()
      throws Exception {
    UUID cargo = stored("Cargo");
    UUID escort = stored("Escort");
    mark(cargo, 0);
    applied(delete(cargo));
    applied(activate(escort, 2));
    remove(ship);

    assertThat(undo().skipped()).isEmpty();

    ship = onlyShip();
    assertThat(names(ship)).containsExactlyInAnyOrder("Cargo", "Escort");
    assertThat(active()).isEqualTo(named("Cargo"));
  }

  @Test
  void theLoadoutTheMemberMarkedBetweenTwoClientWrites_isActiveAgain() throws Exception {
    UUID cargo = stored("Cargo");
    applied(rename(cargo, "Renamed"));
    mark(cargo, 0);
    applied(delete(cargo, 1));

    assertThat(undo().skipped()).isEmpty();

    assertThat(names(ship)).containsExactly("Cargo");
    assertThat(active()).isEqualTo(named("Cargo"));
  }

  @Test
  void theLoadoutTheMemberUnmarkedBetweenTwoClientWrites_staysInactive() throws Exception {
    UUID cargo = stored("Cargo");
    mark(cargo, 0);
    applied(rename(cargo, "Renamed"));
    mark(null, 1);
    applied(delete(cargo, 1));

    assertThat(undo().skipped()).isEmpty();

    assertThat(names(ship)).containsExactly("Cargo");
    assertThat(active()).isNull();
  }

  @Test
  void theLoadoutTheMemberReplacedBetweenTwoClientWrites_leavesTheirChoiceActive()
      throws Exception {
    UUID cargo = stored("Cargo");
    UUID escort = stored("Escort");
    mark(cargo, 0);
    applied(rename(cargo, "Renamed"));
    mark(escort, 1);
    applied(delete(cargo, 1));

    assertThat(undo().skipped()).isEmpty();

    assertThat(names(ship)).containsExactlyInAnyOrder("Cargo", "Escort");
    assertThat(active()).isEqualTo(escort);
  }

  @Test
  void theDeletedActiveLoadout_staysInactive_whenTheMemberClearedTheMarkAfterwards()
      throws Exception {
    UUID cargo = stored("Cargo");
    UUID escort = stored("Escort");
    applied(activate(cargo, 0));
    applied(delete(cargo));
    mark(escort, 2);
    mark(null, 3);

    ExchangeUndoResultDto result = undo();
    assertThat(result.skipped())
        .extracting(ExchangeUndoResultDto.Skipped::reason)
        .containsExactly(CHANGED);
    assertThat(result.inactiveLoadouts()).isEmpty();

    assertThat(names(ship)).containsExactlyInAnyOrder("Cargo", "Escort");
    assertThat(active()).isNull();
  }

  @Test
  void theClientsMark_isCleared_andNamed_whenTheEarlierActiveLoadoutDoesNotReturn()
      throws Exception {
    UUID escort = stored("Escort");
    applied(create(ship, "New"));
    UUID created = linked();
    mark(created, 0);
    applied(delete(created));
    applied(activate(escort, 2));

    assertThat(undo().skipped())
        .extracting(ExchangeUndoResultDto.Skipped::reason)
        .containsExactly("ACTIVE_LOADOUT_GONE");

    assertThat(names(ship)).containsExactly("Escort");
    assertThat(active()).isNull();
  }

  @Test
  void theMark_returns_whenTheClientSetItBeforeAndAfterItsRetype() throws Exception {
    UUID cargo = stored("Cargo");
    UUID escort = stored("Escort");
    mark(cargo, 0);
    applied(activate(escort, 1));
    retype(otherType);
    applied(activate(escort, 3));

    assertThat(undo().skipped()).isEmpty();

    assertThat(type()).isEqualTo(stage.type);
    assertThat(active()).isEqualTo(cargo);
  }

  @Test
  void theMark_returns_whenTheClientsRetypeClearedTheOneItSet() throws Exception {
    UUID cargo = stored("Cargo");
    UUID escort = stored("Escort");
    mark(cargo, 0);
    applied(activate(escort, 1));
    retype(otherType);

    assertThat(undo().skipped()).isEmpty();

    assertThat(active()).isEqualTo(cargo);
  }

  @Test
  void theMark_returns_whenTheClientOnlyRetypedTheShip() throws Exception {
    UUID cargo = stored("Cargo");
    mark(cargo, 0);
    retype(otherType);
    assertThat(active()).isNull();

    assertThat(undo().skipped()).isEmpty();

    assertThat(type()).isEqualTo(stage.type);
    assertThat(active()).isEqualTo(cargo);
  }

  @Test
  void theMark_returns_whenTheClientRetypedTheShipAndRemovedIt() throws Exception {
    mark(stored("Cargo"), 0);
    retype(otherType);
    remove(ship);

    assertThat(undo().skipped()).isEmpty();

    ship = onlyShip();
    assertThat(type()).isEqualTo(stage.type);
    assertThat(active()).isEqualTo(named("Cargo"));
  }

  @Test
  void aMarkTheMemberSetAfterTheRetype_stays() throws Exception {
    UUID cargo = stored("Cargo");
    UUID escort = stored("Escort");
    mark(cargo, 0);
    retype(otherType);
    mark(escort, 2);

    assertThat(undo().skipped()).isEmpty();

    assertThat(type()).isEqualTo(stage.type);
    assertThat(active()).isEqualTo(escort);
  }

  @Test
  void aCreatedLoadout_goes_whenTheClientsTypeCarriesNone() throws Exception {
    applied(create(ship, "New"));
    retype(stage.shipType(List.of()));

    assertThat(undo().skipped()).isEmpty();

    assertThat(type()).isEqualTo(stage.type);
    assertThat(names(ship)).isEmpty();
  }

  @Test
  void aCreatedShip_stays_whenTheMemberGaveItALoadout() throws Exception {
    UUID created = createShip();
    commands.create(member, created, new LoadoutCreateRequest("Mine", null));

    assertSkipped(undo(), "SHIP");

    assertThat(names(created)).containsExactly("Mine");
  }

  @Test
  void aCreatedShip_stays_whenTheMemberChangedTheClientsLoadoutOnIt() throws Exception {
    UUID created = createShip();
    applied(create(created, "New"));
    commands.changeLabel(member, linked(), new LoadoutLabelRequest("Mine", null, 0L));

    assertSkipped(undo(), "LOADOUT", "SHIP");

    assertThat(names(created)).containsExactly("Mine");
  }

  @Test
  void aCreatedShipAndLoadout_keepTheMembersNameBetweenClientWrites() throws Exception {
    UUID created = shipWithInterveningRename();

    assertSkipped(undo(), "LOADOUT", "SHIP");

    assertThat(names(created)).containsExactly("Mine");
    assertThat(stage.guns(created)).containsExactly(stage.gun);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void anEditWithoutItsBeforeState_doesNotMakeTheMembersLoadoutTheClientsOwn(boolean slots)
      throws Exception {
    UUID created = createShip();
    UUID loadout = commands.create(member, created, new LoadoutCreateRequest("Mine", null)).id();
    applied(slots ? stage.noseOp(loadout, stage.gun) : rename(loadout, "Renamed"));
    removeBeforeState(loadout);

    assertUnreadableLoadout(undo());

    assertThat(names(created)).containsExactly(slots ? "Mine" : "Renamed");
  }

  @Test
  void aNoteEditWithoutItsBeforeState_preservesTheMembersNoteAndShip() throws Exception {
    UUID created = createShip();
    applied(create(created, "New"));
    UUID loadout = linked();
    UUID written = note(loadout);
    editClientNote(loadout, written, 0);
    removeBeforeState(written);

    assertSkipped(undo(), "LOADOUT", "SHIP");

    assertThat(noteTexts(created)).containsExactly("Again");
  }

  private void removeBeforeState(@NotNull UUID id) {
    assertThat(
            jdbc.update(
                """
                UPDATE exchange_journal SET before_state = NULL
                 WHERE user_id = ? AND entity_key = ? AND before_state IS NOT NULL
                """,
                member,
                id.toString()))
        .isOne();
  }

  @Test
  void aMissingLabelCounter_cannotHideTheMembersInterveningRename() throws Exception {
    UUID created = shipWithInterveningRename();
    assertThat(
            jdbc.update(
                """
                UPDATE exchange_journal
                   SET before_state = (before_state::jsonb #- '{counters,label}')::text
                 WHERE user_id = ? AND action = 'LOADOUT_SLOTS'
                """,
                member))
        .isOne();

    assertUnreadableLoadout(undo());

    assertThat(names(created)).containsExactly("Mine");
  }

  @ParameterizedTest
  @ValueSource(strings = {"{counters}", "{counters,label}", "{counters,equipment}"})
  void aMissingFinalCounter_isNotProofTheClientOwnsTheLoadout(@NotNull String path)
      throws Exception {
    UUID created = createShip();
    applied(create(created, "New"));
    assertThat(
            jdbc.update(
                """
                UPDATE exchange_journal
                   SET after_state = (after_state::jsonb #- ?::text[])::text
                 WHERE user_id = ? AND action = 'LOADOUT_CREATE'
                """,
                path,
                member))
        .isOne();

    assertUnreadableLoadout(undo());

    assertThat(names(created)).containsExactly("New");
  }

  private static void assertUnreadableLoadout(@NotNull ExchangeUndoResultDto result) {
    assertThat(result.restored()).isZero();
    assertThat(result.skipped())
        .extracting(ExchangeUndoResultDto.Skipped::reason)
        .containsExactly("GONE", HOLDS_OWN);
  }

  private @NotNull UUID shipWithInterveningRename() throws Exception {
    UUID created = createShip();
    applied(create(created, "New"));
    UUID loadout = linked();
    commands.changeLabel(member, loadout, new LoadoutLabelRequest("Mine", null, 0L));
    applied(stage.noseOp(loadout, stage.gun));
    return created;
  }

  @Test
  void aCreatedShip_stays_whenTheMemberWroteANoteOnTheClientsLoadout() throws Exception {
    UUID created = createShip();
    applied(create(created, "New"));
    note(linked());

    assertSkipped(undo(), "LOADOUT", "SHIP");

    assertThat(noteTexts(created)).containsExactly("Mine");
  }

  @Test
  void aCreatedShip_stays_whenTheMemberChangedTheClientsNote() throws Exception {
    UUID created = createShip();
    applied(create(created, "New"));
    UUID loadout = linked();
    UUID written = clientNote(loadout);
    notes.change(member, loadout, written, new LoadoutNoteRequest("Mine", 0L));

    assertSkipped(undo(), "LOADOUT", "SHIP");

    assertThat(noteTexts(created)).containsExactly("Mine");
  }

  @Test
  void aCreatedShipAndLoadout_stayAfterAMemberEditBetweenClientNoteWrites() throws Exception {
    UUID created = shipWithInterveningNoteEdit();

    assertSkipped(undo(), "LOADOUT", "SHIP");

    assertThat(noteTexts(created)).containsExactly("Again");
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void anAbsentNoteVersion_cannotHideTheMembersInterveningEdit(boolean explicitNull)
      throws Exception {
    UUID created = shipWithInterveningNoteEdit();
    assertThat(
            jdbc.update(
                """
                UPDATE exchange_journal
                   SET before_state = (CASE WHEN ? THEN jsonb_set(before_state::jsonb, '{version}', 'null')
                                            ELSE before_state::jsonb - 'version' END)::text
                 WHERE user_id = ? AND action = 'LOADOUT_NOTE_SET' AND before_state IS NOT NULL
                """,
                explicitNull,
                member))
        .isOne();

    assertSkipped(undo(), "LOADOUT", "SHIP");

    assertThat(noteTexts(created)).containsExactly("Again");
  }

  private @NotNull UUID shipWithInterveningNoteEdit() throws Exception {
    UUID created = createShip();
    applied(create(created, "New"));
    UUID loadout = linked();
    UUID written = clientNote(loadout);
    notes.change(member, loadout, written, new LoadoutNoteRequest("Mine", 0L));
    editClientNote(loadout, written, 1);
    return created;
  }

  @Test
  void aCreatedShip_goes_withTheClientsOwnLoadoutAndNote() throws Exception {
    UUID created = createShip();
    applied(create(created, "New"));
    UUID loadout = linked();
    editClientNote(loadout, clientNote(loadout), 0);

    ExchangeUndoResultDto result = undo();

    assertThat(result.skipped()).isEmpty();
    assertThat(result.restored()).isEqualTo(2);
    assertThat(onlyShip()).isEqualTo(ship);
  }

  @Test
  void aLoadoutOnAShipTheClientCreatedAndRemoved_countsAsTakenBack() throws Exception {
    UUID created = createShip();
    applied(create(created, "New"));
    applied(activate(created, linked(), 0));
    remove(created);

    ExchangeUndoResultDto result = undo();

    assertThat(result.skipped()).isEmpty();
    assertThat(result.restored()).isEqualTo(3);
    assertThat(onlyShip()).isEqualTo(ship);
  }

  @Test
  void aCreatedLoadout_stays_whenTheMemberWroteANoteOnIt() throws Exception {
    applied(create(ship, "New"));
    note(linked());

    assertSkipped(undo(), "LOADOUT");

    assertThat(noteTexts(ship)).containsExactly("Mine");
  }

  @Test
  void theShips_areLockedInAscendingOrder_thoseWithoutLoadoutWritesIncluded() throws Exception {
    LockOrderProbe probe = new LockOrderProbe(context);
    stage.ship(probe.low, member, false);
    stage.ship(probe.high, member, false);
    ship = probe.low;
    retype(otherType);
    applied(create(probe.high, "New"));

    assertThat(probe.lowerFirst(LockOrderProbe.SHIP, this::undo).skipped()).isEmpty();
  }

  @Test
  void aLoanerTheUndoEnds_isLockedBeforeAShipWithAHigherId() throws Exception {
    LockOrderProbe probe = new LockOrderProbe(context);
    stage.ship(probe.high, member, false);
    ship = probe.high;
    retype(otherType);
    stage.ship(probe.low, member, true);

    assertThat(probe.lowerFirst(LockOrderProbe.SHIP, this::undo).skipped()).isEmpty();

    assertThat(type()).isEqualTo(stage.type);
    assertThat(jdbc.queryForList("SELECT 1 FROM ship WHERE id = ?", probe.low)).isEmpty();
  }

  private static void assertSkipped(
      @NotNull ExchangeUndoResultDto result, @NotNull String... resources) {
    assertThat(result.restored()).isZero();
    assertThat(result.skipped())
        .extracting(ExchangeUndoResultDto.Skipped::resource)
        .containsExactly(resources);
    assertThat(result.skipped())
        .allSatisfy(skipped ->
            assertThat(skipped.reason())
                .isEqualTo("SHIP".equals(skipped.resource()) ? HOLDS_OWN : CHANGED));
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

  private void retype(@NotNull UUID type) throws Exception {
    stage.changeShip(
        mockMvc,
        member,
        ("{\"op\":\"upsert\",\"externalId\":\"vk-ship\",\"shipId\":\"%s\",\"version\":%d,"
                + "\"shipType\":{\"bt\":\"%s\"},\"insurance\":{\"kind\":\"LTI\"}}")
            .formatted(ship, version(ship), type));
  }

  private @NotNull UUID createShip() throws Exception {
    stage.changeShip(
        mockMvc,
        member,
        ("{\"op\":\"upsert\",\"externalId\":\"vk-new\",\"shipType\":{\"bt\":\"%s\"},"
                + "\"insurance\":{\"kind\":\"LTI\"}}")
            .formatted(stage.type));
    return jdbc.queryForObject(
        "SELECT ship_id FROM exchange_ship_link WHERE user_id = ? AND external_id = 'vk-new'",
        UUID.class,
        member);
  }

  private void remove(@NotNull UUID target) throws Exception {
    stage.changeShip(
        mockMvc,
        member,
        "{\"op\":\"remove\",\"shipId\":\"%s\",\"version\":%d}".formatted(target, version(target)));
  }

  private long version(@NotNull UUID of) {
    Long version = jdbc.queryForObject("SELECT version FROM ship WHERE id = ?", Long.class, of);
    return version == null ? 0 : version;
  }

  private @NotNull UUID stored(@NotNull String name) {
    UUID id = UUID.randomUUID();
    stage.loadout(id, ship, name);
    return id;
  }

  private void mark(@Nullable UUID loadout, long version) {
    commands.changeActive(member, ship, new ActiveLoadoutRequest(loadout, version));
  }

  private static @NotNull String create(@NotNull UUID on, @NotNull String name) {
    return "{\"op\":\"create\",\"externalId\":\"new\",\"shipId\":\"%s\",\"name\":\"%s\"}"
        .formatted(on, name);
  }

  private @NotNull String activate(@NotNull UUID loadout, long version) {
    return activate(ship, loadout, version);
  }

  private static @NotNull String activate(@NotNull UUID on, @NotNull UUID loadout, long version) {
    return "{\"op\":\"activate\",\"shipId\":\"%s\",\"loadoutId\":\"%s\",\"activeVersion\":%d}"
        .formatted(on, loadout, version);
  }

  private static @NotNull String rename(@NotNull UUID loadout, @NotNull String name) {
    return "{\"op\":\"update\",\"loadoutId\":\"%s\",\"version\":0,\"name\":\"%s\"}"
        .formatted(loadout, name);
  }

  private static @NotNull String delete(@NotNull UUID loadout) {
    return delete(loadout, 0);
  }

  private static @NotNull String delete(@NotNull UUID loadout, long version) {
    return "{\"op\":\"delete\",\"loadoutId\":\"%s\",\"version\":%d,\"slotsVersion\":0}"
        .formatted(loadout, version);
  }

  private @NotNull UUID note(@NotNull UUID loadout) {
    return notes
        .create(member, loadout, new LoadoutNoteCreateRequest(ExchangeLoadoutStage.NOSE, "Mine"))
        .id();
  }

  private UUID clientNote(@NotNull UUID loadout) throws Exception {
    writeNote(loadout, "{\"op\":\"set\",\"slot\":\"nose\",\"text\":\"Theirs\"}");
    return jdbc.queryForObject(
        "SELECT id FROM ship_loadout_note WHERE loadout_id = ?", UUID.class, loadout);
  }

  private void editClientNote(@NotNull UUID loadout, @NotNull UUID written, long version)
      throws Exception {
    writeNote(
        loadout,
        "{\"op\":\"set\",\"noteId\":\"%s\",\"version\":%d,\"text\":\"Again\"}"
            .formatted(written, version));
  }

  private void writeNote(@NotNull UUID loadout, @NotNull String op) throws Exception {
    mockMvc
        .perform(
            stage.relayed(
                post(ExchangeLoadoutStage.LOADOUTS + "/" + loadout + "/notes/changes")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"ops\":[" + op + "]}"),
                member))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(1));
  }

  private UUID linked() {
    return jdbc.queryForObject(
        "SELECT loadout_id FROM exchange_loadout_link WHERE user_id = ?", UUID.class, member);
  }

  private UUID onlyShip() {
    return jdbc.queryForObject("SELECT id FROM ship WHERE owner_id = ?", UUID.class, member);
  }

  private UUID type() {
    return jdbc.queryForObject("SELECT ship_type_id FROM ship WHERE id = ?", UUID.class, ship);
  }

  private UUID active() {
    return jdbc.queryForObject(
        "SELECT loadout_id FROM ship_active_loadout WHERE ship_id = ?", UUID.class, ship);
  }

  private UUID named(@NotNull String name) {
    return jdbc.queryForObject(
        "SELECT id FROM ship_loadout WHERE ship_id = ? AND name = ?", UUID.class, ship, name);
  }

  private @NotNull List<String> names(@NotNull UUID on) {
    return jdbc.queryForList("SELECT name FROM ship_loadout WHERE ship_id = ?", String.class, on);
  }

  private @NotNull List<String> noteTexts(@NotNull UUID on) {
    return jdbc.queryForList(
        "SELECT n.note FROM ship_loadout_note n JOIN ship_loadout l ON l.id = n.loadout_id"
            + " WHERE l.ship_id = ?",
        String.class,
        on);
  }
}
