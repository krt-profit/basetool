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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/**
 * What the mass-change guard counts in sets of loadouts and notes, and that no two sets of one
 * member pass it side by side (REQ-LXCH-008). Writes commit.
 */
@SpringBootTest
class ExchangeLoadoutGuardTest {

  private static final String HELD = "MASS_CHANGE_CONFIRMATION_REQUIRED";

  /** As many deletes as hold a set of a member with as many entries back. */
  private static final int TOO_MANY = 5;

  private static final int PER_SHIP = 10;
  private static final int SHIPS = 5;

  /** As many deletes as pass alone but not twice, out of {@link #PER_SHIP} on each ship. */
  private static final int HALF = 8;

  @Autowired private WebApplicationContext context;
  @Autowired private LoadoutNoteCommands notes;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private TransactionTemplate transactions;

  @RegisterExtension final CommittedRows committed = new CommittedRows();

  private MockMvc mockMvc;
  private ExchangeLoadoutStage stage;
  private UUID member;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    member =
        HangarFixtures.of(context)
            .withTag("Lg" + UUID.randomUUID())
            .withCommitted(committed)
            .member("loadout-guarded")
            .getId();
    stage = new ExchangeLoadoutStage(context, committed);
    stage.slots(IntStream.range(0, PER_SHIP).mapToObj(ExchangeLoadoutGuardTest::slot).toList());
  }

  @AfterEach
  void restoreExchangeSwitch() {
    stage.close();
  }

  @Test
  void aDeleteBehindAChangeOfTheSameSet_counts() throws Exception {
    List<UUID> loadouts = stage.loadouts(stage.ship(member, false), TOO_MANY);

    held(changes(joined(loadouts, id -> rename(id, "Gone " + id) + "," + delete(id, 1))));

    assertThat(countOf("ship_loadout", loadouts)).isEqualTo(TOO_MANY);
  }

  @Test
  void aDeleteRepeatedWithOtherCounters_counts() throws Exception {
    List<UUID> loadouts = stage.loadouts(stage.ship(member, false), TOO_MANY);

    held(changes(joined(loadouts, id -> delete(id, 0) + "," + delete(id, 999))));

    assertThat(countOf("ship_loadout", loadouts)).isEqualTo(TOO_MANY);
  }

  @Test
  void aDeletedNoteBehindAChangeOfTheSameSet_counts() throws Exception {
    UUID loadout = stage.loadouts(stage.ship(member, false), 1).getFirst();
    List<UUID> written = notes(loadout, TOO_MANY);

    held(
        noteChanges(
            loadout,
            joined(
                written,
                id ->
                    "{\"op\":\"set\",\"noteId\":\"%s\",\"version\":0,\"text\":\"x\"}".formatted(id)
                        + ","
                        + deleteNote(id, 1))));

    assertThat(countOf("ship_loadout_note", written)).isEqualTo(TOO_MANY);
  }

  @Test
  void twoSetsOfDeletesAtOnce_doNotPassTogether() throws Exception {
    List<UUID> ships = ships();
    List<List<UUID>> loadouts = ships.stream().map(ship -> stage.loadouts(ship, PER_SHIP)).toList();

    List<String> answers =
        whileLocked(
            "SELECT id FROM ship WHERE owner_id = ? FOR UPDATE",
            () -> changes(joined(loadouts.getFirst().subList(0, HALF), id -> delete(id, 0))),
            () -> changes(joined(loadouts.getLast().subList(0, HALF), id -> delete(id, 0))));

    assertThat(answers).filteredOn(answer -> answer.contains(HELD)).hasSize(1);
    assertThat(countOf("ship_loadout", loadouts.stream().flatMap(List::stream).toList()))
        .isEqualTo((long) SHIPS * PER_SHIP - HALF);
  }

  @Test
  void twoSetsOfNoteDeletesAtOnce_doNotPassTogether() throws Exception {
    List<UUID> loadouts = ships().stream().map(ship -> stage.loadouts(ship, 1).getFirst()).toList();
    List<List<UUID>> written = loadouts.stream().map(id -> notes(id, PER_SHIP)).toList();

    List<String> answers =
        whileLocked(
            "SELECT id FROM ship WHERE owner_id = ? FOR UPDATE",
            () ->
                noteChanges(
                    loadouts.getFirst(),
                    joined(written.getFirst().subList(0, HALF), id -> deleteNote(id, 0))),
            () ->
                noteChanges(
                    loadouts.getLast(),
                    joined(written.getLast().subList(0, HALF), id -> deleteNote(id, 0))));

    assertThat(answers).filteredOn(answer -> answer.contains(HELD)).hasSize(1);
    assertThat(countOf("ship_loadout_note", written.stream().flatMap(List::stream).toList()))
        .isEqualTo((long) SHIPS * PER_SHIP - HALF);
  }

  @Test
  void twoCreatesOfOneExternalIdAtOnce_refuseOneOp_notItsSet() throws Exception {
    UUID one = stage.ship(member, false);
    UUID other = stage.ship(member, false);

    List<String> answers =
        whileLocked(
            "SELECT id FROM app_user WHERE id = ? FOR UPDATE",
            () -> changes(create(one)),
            () -> changes(create(other)));

    assertThat(answers).filteredOn(answer -> answer.contains("\"applied\":1")).hasSize(1);
    assertThat(answers).filteredOn(answer -> answer.contains("VERSION_CONFLICT")).hasSize(1);
  }

  /** A request whose answer's body is what counts. */
  @FunctionalInterface
  private interface Request {
    @NotNull
    ResultActions send() throws Exception;
  }

  /**
   * Sends two requests while rows they need are locked, so that both have read what they read
   * before their first lock when the rows come free.
   *
   * @param lock the query that locks the member's rows
   * @param first one request
   * @param second the other request
   * @return both bodies
   * @throws Exception when a request fails or does not wait
   */
  private @NotNull List<String> whileLocked(
      @NotNull String lock, @NotNull Request first, @NotNull Request second) throws Exception {
    try (LockRace holder = new LockRace(transactions, jdbc);
        LockRace race = new LockRace(transactions, jdbc)) {
      LockRace.Held<List<UUID>> held =
          holder.hold(null, () -> jdbc.queryForList(lock, UUID.class, member));
      Future<String> one = race.startWaiting(null, () -> body(first));
      Future<String> other = race.startWaiting(null, () -> body(second));
      held.commit();
      return List.of(LockRace.finish(one), LockRace.finish(other));
    }
  }

  private static @NotNull String body(@NotNull Request request) {
    try {
      return request.send().andReturn().getResponse().getContentAsString();
    } catch (Exception failed) {
      throw new IllegalStateException(failed);
    }
  }

  private static void held(@NotNull ResultActions answer) throws Exception {
    answer.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(HELD));
  }

  private @NotNull List<UUID> ships() {
    return Stream.generate(() -> stage.ship(member, false)).limit(SHIPS).toList();
  }

  private @NotNull List<UUID> notes(@NotNull UUID loadout, int count) {
    return IntStream.range(0, count)
        .mapToObj(number ->
            notes
                .create(
                    member, loadout, new LoadoutNoteCreateRequest(slot(number), "Note " + number))
                .id())
        .toList();
  }

  private static @NotNull String slot(int number) {
    return "hardpoint_" + number;
  }

  private @NotNull ResultActions changes(@NotNull String ops) throws Exception {
    return stage.changes(mockMvc, member, ops, false);
  }

  private @NotNull ResultActions noteChanges(@NotNull UUID loadout, @NotNull String ops)
      throws Exception {
    return mockMvc.perform(
        stage.relayed(
            post(LOADOUTS + "/" + loadout + "/notes/changes")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"ops\":[" + ops + "]}"),
            member));
  }

  private static @NotNull String joined(
      @NotNull List<UUID> ids, @NotNull Function<UUID, String> op) {
    return ids.stream().map(op).collect(Collectors.joining(","));
  }

  private static @NotNull String create(@NotNull UUID ship) {
    return "{\"op\":\"create\",\"externalId\":\"same\",\"shipId\":\"%s\",\"name\":\"New\"}"
        .formatted(ship);
  }

  private static @NotNull String rename(@NotNull UUID loadout, @NotNull String name) {
    return "{\"op\":\"update\",\"loadoutId\":\"%s\",\"version\":0,\"name\":\"%s\"}"
        .formatted(loadout, name);
  }

  private static @NotNull String delete(@NotNull UUID loadout, long version) {
    return "{\"op\":\"delete\",\"loadoutId\":\"%s\",\"version\":%d,\"slotsVersion\":0}"
        .formatted(loadout, version);
  }

  private static @NotNull String deleteNote(@NotNull UUID note, long version) {
    return "{\"op\":\"delete\",\"noteId\":\"%s\",\"version\":%d}".formatted(note, version);
  }

  private long countOf(@NotNull String table, @NotNull List<UUID> ids) {
    Long rows =
        jdbc.queryForObject(
            "SELECT count(*) FROM " + table + " WHERE id = ANY (?)",
            Long.class,
            (Object) ids.toArray(UUID[]::new));
    return rows == null ? 0 : rows;
  }
}
