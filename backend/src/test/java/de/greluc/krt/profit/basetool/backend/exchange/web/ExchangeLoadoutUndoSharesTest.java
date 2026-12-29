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

import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeLoadoutStage.LOADOUTS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ConnectedAppsService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeBulkUndoRequest;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeBulkUndoService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClient;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeResource;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoService;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSharing;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipant;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyService;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBans;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Future;
import org.assertj.core.groups.Tuple;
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
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/**
 * An undo and what others do with a loadout: it ends the shares the client started and leaves a
 * loadout the member shares or an unfinished mission has chosen (REQ-LXCH-008, REQ-LOADOUT-045).
 * Writes commit.
 */
@SpringBootTest
class ExchangeLoadoutUndoSharesTest {

  private static final long SPAN_SECONDS = 3600;

  @Autowired private WebApplicationContext context;
  @Autowired private LoadoutSharing sharing;
  @Autowired private SharingBans bans;
  @Autowired private ProfitHierarchyService hierarchy;
  @Autowired private ExchangeUndoService undoService;
  @Autowired private ExchangeBulkUndoService bulkUndoService;
  @Autowired private ConnectedAppsService connectedApps;
  @Autowired private ExchangeClientRepository clients;
  @Autowired private MissionRepository missions;
  @Autowired private UserRepository users;
  @Autowired private TransactionTemplate transactions;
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
            .withTag("Us" + UUID.randomUUID())
            .withCommitted(committed)
            .member("share-undoer")
            .getId();
    stage = new ExchangeLoadoutStage(context, committed);
    ship = stage.ship(member, false);
  }

  @AfterEach
  void restoreExchangeSwitch() {
    stage.close();
  }

  @Test
  void aShareTheClientStarted_ends_andTheEventNamesTheUndo() throws Exception {
    UUID escort = stored("Escort");
    shareAsClient(escort);

    ExchangeUndoResultDto result = undo();

    assertThat(result.restored()).isEqualTo(1);
    assertThat(result.endedShares()).isEqualTo(1);
    assertThat(isShared(escort)).isFalse();
    assertThat(names()).containsExactly("Escort");
    assertThat(endings()).containsExactly("endedBy=UNDO");
  }

  @Test
  void anUndoThatRollsBack_leavesTheShareAndRecordsNothing() throws Exception {
    UUID escort = stored("Escort");
    shareAsClient(escort);

    transactions.executeWithoutResult(status -> {
      assertThat(undo().endedShares()).isEqualTo(1);
      status.setRollbackOnly();
    });

    assertThat(isShared(escort)).isTrue();
    assertThat(endings()).isEmpty();
  }

  @Test
  void aShareTheMemberStarted_survives() throws Exception {
    UUID escort = stored("Escort");
    sharing.share(member, escort);
    shareAsClient(escort);

    assertThat(undo().endedShares()).isZero();

    assertThat(isShared(escort)).isTrue();
  }

  @Test
  void aShareTheMemberStartedAfterTheClientsOne_survives() throws Exception {
    UUID escort = stored("Escort");
    shareAsClient(escort);
    sharing.end(member, escort);
    sharing.share(member, escort);

    assertThat(undo().endedShares()).isZero();

    assertThat(isShared(escort)).isTrue();
  }

  @Test
  void aShareFromBeforeTheSpan_survives() throws Exception {
    UUID escort = stored("Escort");
    shareAsClient(escort);
    jdbc.update(
        "UPDATE exchange_share_origin SET created_at = now() - interval '2 hours'"
            + " WHERE user_id = ?",
        member);

    assertThat(undo().endedShares()).isZero();

    assertThat(isShared(escort)).isTrue();
  }

  @Test
  void onlyAnUndoThatCoversLoadouts_endsShares() throws Exception {
    UUID escort = stored("Escort");
    shareAsClient(escort);

    assertThat(undoWithin(ExchangeResource.SHIP, null).endedShares()).isZero();
    assertThat(undoWithin(null, "another-installation").endedShares()).isZero();
    assertThat(isShared(escort)).isTrue();

    assertThat(undoWithin(ExchangeResource.LOADOUT, ExchangeLoadoutStage.KEY).endedShares())
        .isEqualTo(1);
    assertThat(isShared(escort)).isFalse();
  }

  @Test
  void aCreatedLoadoutTheClientShared_goesWithItsShare_whichEndsOnce() throws Exception {
    UUID created = createdLoadout(ship);
    shareAsClient(created);

    assertThat(undo().skipped()).isEmpty();

    assertThat(names()).isEmpty();
    assertThat(endings()).hasSize(1);
  }

  @Test
  void aCreatedLoadoutTheMemberShared_stays() throws Exception {
    UUID created = createdLoadout(ship);
    sharing.share(member, created);

    assertSkipped(undo(), tuple("LOADOUT", "CHANGED_AFTERWARDS"));

    assertThat(names()).containsExactly("New");
    assertThat(isShared(created)).isTrue();
    assertThat(endings()).isEmpty();
  }

  @Test
  void aCreatedLoadoutTheMemberShared_stays_alsoWhenTheUndoSetsTheShipsTypeBack() throws Exception {
    retypeAsClient();
    UUID created = createdLoadout(ship);
    sharing.share(member, created);

    assertSkipped(undo(), tuple("LOADOUT", "CHANGED_AFTERWARDS"));

    assertThat(typeOfTheShip()).isEqualTo(stage.type);
    assertThat(names()).containsExactly("New");
    assertThat(isShared(created)).isFalse();
  }

  @Test
  void aCreatedLoadoutAMissionHasChosen_stays_alsoWhenTheUndoSetsTheShipsTypeBack()
      throws Exception {
    retypeAsClient();
    UUID created = createdLoadout(ship);
    missionThatChose(created);

    assertSkipped(undo(), tuple("LOADOUT", "CHANGED_AFTERWARDS"));

    assertThat(typeOfTheShip()).isEqualTo(stage.type);
    assertThat(names()).containsExactly("New");
    assertThat(isChosen(created)).isTrue();
  }

  @Test
  void aCreatedShip_stays_whenTheMemberSharedALoadoutOnIt() throws Exception {
    ship = createdShip();
    UUID created = createdLoadout(ship);
    sharing.share(member, created);

    assertSkipped(
        undo(), tuple("LOADOUT", "CHANGED_AFTERWARDS"), tuple("SHIP", "HOLDS_OWN_LOADOUTS"));

    assertThat(names()).containsExactly("New");
    assertThat(isShared(created)).isTrue();
  }

  @Test
  void aCreatedLoadout_staysWhileAnUnfinishedMissionHasChosenIt_andGoesOnceItIsOver()
      throws Exception {
    UUID created = createdLoadout(ship);
    UUID mission = missionThatChose(created);

    assertSkipped(undo(), tuple("LOADOUT", "CHANGED_AFTERWARDS"));
    assertThat(names()).containsExactly("New");
    assertThat(isChosen(created)).isTrue();

    jdbc.update("UPDATE mission SET status = 'COMPLETED' WHERE id = ?", mission);
    assertThat(undo().skipped()).isEmpty();
    assertThat(names()).isEmpty();
  }

  @Test
  void aMemberWhoseClientOnlyShared_isInTheBulkUndosScope() throws Exception {
    shareAsClient(stored("Escort"));
    UUID registryId = client().getId();

    var everything = bulkUndoService.preview(registryId, request(null));
    var ships = bulkUndoService.preview(registryId, request(ExchangeResource.SHIP));

    assertThat(everything.members()).isEqualTo(1);
    assertThat(everything.entries()).isEqualTo(1);
    assertThat(ships.members()).isZero();
  }

  @Test
  void theConnectedApp_namesTheSharesItStarted() throws Exception {
    shareAsClient(stored("Escort"));
    sharing.share(member, stored("Cargo"));

    assertThat(connectedApps.list(member))
        .filteredOn(app -> app.clientId().equals(stage.client))
        .extracting("shares")
        .containsExactly(1L);
  }

  @Test
  void anUndoAndABan_doNotDeadlock() throws Exception {
    UUID escort = stored("Escort");
    shareAsClient(escort);
    try (LockRace race = new LockRace(transactions, jdbc)) {
      LockRace.Held<Void> ban =
          race.hold(
              null,
              () -> {
                bans.ban(member);
                return null;
              });
      Future<ExchangeUndoResultDto> undo = race.startWaiting(null, this::undo);
      assertThat(isShipFree()).isTrue();
      ban.commit();

      assertThat(LockRace.finish(undo).endedShares()).isZero();
    }

    assertThat(isShared(escort)).isFalse();
  }

  @Test
  void aShareTheMemberStartsBesideAnUndo_waitsForIt_andRuns() throws Exception {
    UUID escort = stored("Escort");
    UUID second = stored("Second");
    shareAsClient(escort);
    try (LockRace race = new LockRace(transactions, jdbc)) {
      LockRace.Held<ExchangeUndoResultDto> undo = race.hold(null, this::undo);
      Future<?> share = race.startWaiting(null, () -> sharing.share(member, second));

      assertThat(undo.commit().endedShares()).isEqualTo(1);
      LockRace.finish(share);
    }

    assertThat(isShared(escort)).isFalse();
    assertThat(isShared(second)).isTrue();
  }

  @Test
  void anUndoBesideAShareTheMemberStarts_waitsForIt_andLeavesItAlone() throws Exception {
    UUID escort = stored("Escort");
    UUID second = stored("Second");
    shareAsClient(escort);
    try (LockRace race = new LockRace(transactions, jdbc)) {
      LockRace.Held<?> share = race.hold(null, () -> sharing.share(member, second));
      Future<ExchangeUndoResultDto> undo = race.startWaiting(null, this::undo);
      share.commit();

      assertThat(LockRace.finish(undo).endedShares()).isEqualTo(1);
    }

    assertThat(isShared(escort)).isFalse();
    assertThat(isShared(second)).isTrue();
  }

  @Test
  void anUndoBesideAShareTheMemberEnds_waitsForIt_andEndsNothing() throws Exception {
    UUID escort = stored("Escort");
    shareAsClient(escort);
    try (LockRace race = new LockRace(transactions, jdbc)) {
      LockRace.Held<Void> end =
          race.hold(
              null,
              () -> {
                sharing.end(member, escort);
                return null;
              });
      Future<ExchangeUndoResultDto> undo = race.startWaiting(null, this::undo);
      end.commit();

      assertThat(LockRace.finish(undo).endedShares()).isZero();
    }

    assertThat(isShared(escort)).isFalse();
  }

  @Test
  void aShareTheMemberEndsBesideAnUndo_waitsForIt_andFindsItEnded() throws Exception {
    UUID escort = stored("Escort");
    shareAsClient(escort);
    try (LockRace race = new LockRace(transactions, jdbc)) {
      LockRace.Held<ExchangeUndoResultDto> undo = race.hold(null, this::undo);
      Future<?> end =
          race.startWaiting(
              null,
              () -> {
                sharing.end(member, escort);
                return null;
              });

      assertThat(undo.commit().endedShares()).isEqualTo(1);
      LockRace.finish(end);
    }

    assertThat(isShared(escort)).isFalse();
    assertThat(endings()).containsExactly("endedBy=UNDO");
  }

  @Test
  void anUndoWaitsForTheHierarchy_beforeItLocksAShip() throws Exception {
    UUID escort = stored("Escort");
    shareAsClient(escort);
    try (LockRace race = new LockRace(transactions, jdbc)) {
      LockRace.Held<Void> merge =
          race.hold(
              null,
              () -> {
                hierarchy.lockExclusively();
                return null;
              });
      Future<ExchangeUndoResultDto> undo = race.startWaiting(null, this::undo);
      assertThat(isShipFree()).isTrue();
      merge.commit();

      assertThat(LockRace.finish(undo).endedShares()).isEqualTo(1);
    }
  }

  private boolean isShipFree() throws SQLException {
    return new LockOrderProbe(context).isFree(LockOrderProbe.SHIP, ship);
  }

  private static void assertSkipped(
      @NotNull ExchangeUndoResultDto result, @NotNull Tuple... expected) {
    assertThat(result.skipped())
        .extracting(ExchangeUndoResultDto.Skipped::resource, ExchangeUndoResultDto.Skipped::reason)
        .containsExactly(expected);
  }

  private @NotNull ExchangeUndoResultDto undo() {
    return undoService.undo(member, stage.client, since());
  }

  private ExchangeUndoService.@NotNull Outcome undoWithin(
      @Nullable ExchangeResource resource, @Nullable String installation) {
    return Objects.requireNonNull(
        transactions.execute(_ ->
            undoService.undoWithinRun(
                member, client(), since(), installation, resource, UUID.randomUUID())));
  }

  private static @NotNull Instant since() {
    return Instant.now().minusSeconds(SPAN_SECONDS);
  }

  private static @NotNull ExchangeBulkUndoRequest request(@Nullable ExchangeResource resource) {
    return new ExchangeBulkUndoRequest(since(), null, resource == null ? null : resource.name());
  }

  private @NotNull ExchangeClient client() {
    return clients.findWithCapabilitiesByClientId(stage.client).orElseThrow();
  }

  private void shareAsClient(@NotNull UUID loadout) throws Exception {
    mockMvc
        .perform(stage.relayed(post(LOADOUTS + "/" + loadout + "/share"), member))
        .andExpect(status().isOk());
  }

  private @NotNull UUID stored(@NotNull String name) {
    UUID id = UUID.randomUUID();
    stage.loadout(id, ship, name);
    return id;
  }

  private @NotNull UUID createdLoadout(@NotNull UUID on) throws Exception {
    stage
        .changes(
            mockMvc,
            member,
            "{\"op\":\"create\",\"externalId\":\"new\",\"shipId\":\"%s\",\"name\":\"New\"}"
                .formatted(on),
            false)
        .andExpect(jsonPath("$.applied").value(1));
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT id FROM ship_loadout WHERE ship_id = ? AND name = 'New'", UUID.class, on));
  }

  private void retypeAsClient() throws Exception {
    UUID otherType = stage.shipType(List.of(ExchangeLoadoutStage.NOSE, ExchangeLoadoutStage.TAIL));
    Long version = jdbc.queryForObject("SELECT version FROM ship WHERE id = ?", Long.class, ship);
    stage.changeShip(
        mockMvc,
        member,
        ("{\"op\":\"upsert\",\"externalId\":\"vk-ship\",\"shipId\":\"%s\",\"version\":%d,"
                + "\"shipType\":{\"bt\":\"%s\"},\"insurance\":{\"kind\":\"LTI\"}}")
            .formatted(ship, version, otherType));
    assertThat(typeOfTheShip()).isEqualTo(otherType);
  }

  private @NotNull UUID typeOfTheShip() {
    return Objects.requireNonNull(
        jdbc.queryForObject("SELECT ship_type_id FROM ship WHERE id = ?", UUID.class, ship));
  }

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

  private @NotNull UUID missionThatChose(@NotNull UUID loadout) {
    Mission mission = new Mission();
    mission.setName("Chosen loadout");
    mission.setStatus("PLANNED");
    mission.setIsInternal(false);
    MissionUnit unit = new MissionUnit();
    unit.setName("Alpha");
    mission.addAssignedUnit(unit);
    MissionParticipant participant = new MissionParticipant();
    participant.setUser(users.findById(member).orElseThrow());
    mission.addParticipant(participant);
    Mission stored = missions.saveAndFlush(mission);
    UUID unitId = stored.getAssignedUnits().iterator().next().getId();
    jdbc.update("UPDATE mission_unit SET ship_id = ? WHERE id = ?", ship, unitId);
    jdbc.update(
        "INSERT INTO mission_unit_loadout_choice (mission_unit_id, ship_id, loadout_id)"
            + " VALUES (?, ?, ?)",
        unitId,
        ship,
        loadout);
    return committed.mission(stored.getId());
  }

  private boolean isChosen(@NotNull UUID loadout) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM mission_unit_loadout_choice WHERE loadout_id = ?)",
            Boolean.class,
            loadout));
  }

  private boolean isShared(@NotNull UUID loadout) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM share_code WHERE target_id = ?)",
            Boolean.class,
            loadout));
  }

  private @NotNull List<String> names() {
    return jdbc.queryForList("SELECT name FROM ship_loadout WHERE ship_id = ?", String.class, ship);
  }

  private @NotNull List<String> endings() {
    return jdbc.queryForList(
        "SELECT details FROM audit_event WHERE target_user_id = ?"
            + " AND event_type = 'LOADOUT_SHARE_ENDED'",
        String.class,
        member);
  }
}
