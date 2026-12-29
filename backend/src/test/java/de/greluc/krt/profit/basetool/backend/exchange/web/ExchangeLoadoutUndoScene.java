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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClient;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeResource;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoService;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDraft;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutSharing;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/**
 * One ship whose loadouts a member and a client write in turn, each with the counters they find,
 * and the undo of the client's runs. Writes commit.
 */
final class ExchangeLoadoutUndoScene {

  private static final Duration HALF_A_RUN = Duration.ofMinutes(30);

  /** The time the runs of a scene take at most, which ends well before the present. */
  private static final Duration LONGEST_SCENE = Duration.ofDays(5);

  /** The start of the first run lies this long ago, within the span an undo reaches. */
  private static final Duration AGO = Duration.ofDays(10);

  private final MockMvc mockMvc;
  private final LoadoutCommands commands;
  private final LoadoutSharing sharing;
  private final ExchangeUndoService undoService;
  private final ExchangeClientRepository clients;
  private final TransactionTemplate transactions;
  private final JdbcTemplate jdbc;
  private final ExchangeLoadoutStage stage;

  private final Instant firstStart = Instant.now().minus(AGO).truncatedTo(ChronoUnit.MILLIS);
  private Instant lastStart = firstStart;

  /** The member the ship belongs to. */
  final UUID member;

  /** The ship. */
  final UUID ship;

  /**
   * Gives a member a ship without loadouts.
   *
   * @param context the test's application context
   * @param stage the client and the ship type
   * @param member the member
   */
  ExchangeLoadoutUndoScene(
      @NotNull WebApplicationContext context,
      @NotNull ExchangeLoadoutStage stage,
      @NotNull UUID member) {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    commands = context.getBean(LoadoutCommands.class);
    sharing = context.getBean(LoadoutSharing.class);
    undoService = context.getBean(ExchangeUndoService.class);
    clients = context.getBean(ExchangeClientRepository.class);
    transactions = context.getBean(TransactionTemplate.class);
    jdbc = context.getBean(JdbcTemplate.class);
    this.stage = stage;
    this.member = member;
    ship = stage.ship(member, false);
  }

  /**
   * Starts the next run. The writes journaled and the shares started since the last call move to an
   * hour of their own in the past, so a step of the database's clock never puts one on the wrong
   * side of a run's start.
   *
   * @return a time after every write so far and before the next one
   */
  @NotNull
  Instant now() {
    for (String update :
        List.of(
            "UPDATE exchange_journal SET recorded_at = ? WHERE user_id = ? AND recorded_at > ?",
            "UPDATE exchange_share_origin SET created_at = ?"
                + " WHERE user_id = ? AND created_at > ?")) {
      jdbc.update(
          update,
          Timestamp.from(lastStart.plus(HALF_A_RUN)),
          member,
          Timestamp.from(firstStart.plus(LONGEST_SCENE)));
    }
    lastStart = lastStart.plus(HALF_A_RUN).plus(HALF_A_RUN);
    return lastStart;
  }

  /**
   * Lets the member create a loadout.
   *
   * @param name its name
   * @return its id
   */
  @NotNull
  UUID memberCreates(@NotNull String name) {
    return commands.create(member, ship, new LoadoutCreateRequest(name, null)).id();
  }

  /**
   * Lets the member create a loadout with one gun.
   *
   * @param name its name
   * @param gun the item in the slot {@link ExchangeLoadoutStage#NOSE}
   * @return its id
   */
  @NotNull
  UUID memberCreates(@NotNull String name, @NotNull UUID gun) {
    return commands
        .createFilled(
            member,
            ship,
            new LoadoutDraft(
                new LoadoutCreateRequest(name, null),
                null,
                List.of(new SlotEntryRequest(ExchangeLoadoutStage.NOSE, gun, null, null, null)),
                List.of()))
        .id();
  }

  /**
   * Lets the member rename a loadout.
   *
   * @param loadout the loadout
   * @param name its new name
   */
  void memberRenames(@NotNull UUID loadout, @NotNull String name) {
    commands.changeLabel(
        member, loadout, new LoadoutLabelRequest(name, null, counter(loadout, "label_version")));
  }

  /**
   * Lets the member delete a loadout.
   *
   * @param loadout the loadout
   */
  void memberDeletes(@NotNull UUID loadout) {
    commands.delete(member, loadout);
  }

  /**
   * Lets the member mark a loadout active.
   *
   * @param loadout the loadout, or {@code null} for none
   */
  void memberMarks(@Nullable UUID loadout) {
    commands.changeActive(member, ship, new ActiveLoadoutRequest(loadout, markVersion()));
  }

  /**
   * Lets the member share a loadout.
   *
   * @param loadout the loadout
   */
  void memberShares(@NotNull UUID loadout) {
    sharing.share(member, loadout);
  }

  /**
   * Lets the member end the share of a loadout.
   *
   * @param loadout the loadout
   */
  void memberEndsShare(@NotNull UUID loadout) {
    sharing.end(member, loadout);
  }

  /**
   * Lets a client share a loadout.
   *
   * @param by the client's stage
   * @param loadout the loadout
   * @throws Exception when the request cannot be performed
   */
  void clientShares(@NotNull ExchangeLoadoutStage by, @NotNull UUID loadout) throws Exception {
    clientPosts(by, loadout, "/share");
  }

  /**
   * Lets a client end the share of a loadout.
   *
   * @param by the client's stage
   * @param loadout the loadout
   * @throws Exception when the request cannot be performed
   */
  void clientEndsShare(@NotNull ExchangeLoadoutStage by, @NotNull UUID loadout) throws Exception {
    clientPosts(by, loadout, "/share/end");
  }

  private void clientPosts(
      @NotNull ExchangeLoadoutStage by, @NotNull UUID loadout, @NotNull String route)
      throws Exception {
    mockMvc
        .perform(by.relayed(post(LOADOUTS + "/" + loadout + route), member))
        .andExpect(status().isOk());
  }

  /**
   * Reads which of the ship's loadouts are shared.
   *
   * @return their names, sorted
   */
  @NotNull
  List<String> sharedNames() {
    return jdbc.queryForList(
        "SELECT l.name FROM ship_loadout l JOIN share_code s ON s.target_id = l.id"
            + " WHERE l.ship_id = ? ORDER BY l.name",
        String.class,
        ship);
  }

  /**
   * Starts a change set of a client.
   *
   * @param by the client's stage
   * @return the empty set
   */
  @NotNull
  ExchangeLoadoutChangeSet changes(@NotNull ExchangeLoadoutStage by) {
    return new ExchangeLoadoutChangeSet(this, by);
  }

  /**
   * Lets the client create a loadout.
   *
   * @param name its name
   * @return its id
   * @throws Exception when the request cannot be performed
   */
  @NotNull
  UUID clientCreates(@NotNull String name) throws Exception {
    changes(stage).create(name, null).send();
    return named(name);
  }

  /**
   * Lets the client delete a loadout.
   *
   * @param loadout the loadout
   * @throws Exception when the request cannot be performed
   */
  void clientDeletes(@NotNull UUID loadout) throws Exception {
    changes(stage).delete(loadout).send();
  }

  /**
   * Lets the client mark a loadout active.
   *
   * @param loadout the loadout, or {@code null} for none
   * @throws Exception when the request cannot be performed
   */
  void clientMarks(@Nullable UUID loadout) throws Exception {
    clientMarks(stage, loadout);
  }

  /**
   * Lets a client mark a loadout active.
   *
   * @param by the client's stage
   * @param loadout the loadout, or {@code null} for none
   * @throws Exception when the request cannot be performed
   */
  void clientMarks(@NotNull ExchangeLoadoutStage by, @Nullable UUID loadout) throws Exception {
    changes(by).mark(loadout).send();
  }

  /**
   * Lets a client give the ship another type.
   *
   * @param by the client's stage
   * @param type the type
   * @throws Exception when the request cannot be performed
   */
  void clientRetypes(@NotNull ExchangeLoadoutStage by, @NotNull UUID type) throws Exception {
    Long version = jdbc.queryForObject("SELECT version FROM ship WHERE id = ?", Long.class, ship);
    by.changeShip(
        mockMvc,
        member,
        ("{\"op\":\"upsert\",\"externalId\":\"vk-ship\",\"shipId\":\"%s\",\"version\":%d,"
                + "\"shipType\":{\"bt\":\"%s\"},\"insurance\":{\"kind\":\"LTI\"}}")
            .formatted(ship, version, type));
  }

  /**
   * Lets the member undo what the client wrote since a point in time.
   *
   * @param since the point in time
   * @return the answer
   */
  @NotNull
  ExchangeUndoResultDto undo(@NotNull Instant since) {
    return undo(stage, since);
  }

  /**
   * Lets the member undo what a client wrote since a point in time.
   *
   * @param by the client's stage
   * @param since the point in time
   * @return the answer
   */
  @NotNull
  ExchangeUndoResultDto undo(@NotNull ExchangeLoadoutStage by, @NotNull Instant since) {
    return undoService.undo(member, by.client, since);
  }

  /**
   * Lets an administrator undo what a client wrote to the member's entries since a point in time.
   *
   * @param by the client's stage
   * @param since the point in time
   * @param resource the one resource to undo, or {@code null} for all
   * @return what the undo did
   */
  @NotNull
  ExchangeUndoService.Outcome undoAsAdministrator(
      @NotNull ExchangeLoadoutStage by,
      @NotNull Instant since,
      @Nullable ExchangeResource resource) {
    ExchangeClient client = clients.findWithCapabilitiesByClientId(by.client).orElseThrow();
    return Objects.requireNonNull(
        transactions.execute(_ ->
            undoService.undoWithinRun(member, client, since, null, resource, UUID.randomUUID())));
  }

  /**
   * Reads the active loadout.
   *
   * @return its id, or {@code null} for none
   */
  @Nullable
  UUID active() {
    return jdbc
        .queryForList(
            "SELECT loadout_id FROM ship_active_loadout WHERE ship_id = ?", UUID.class, ship)
        .stream()
        .filter(Objects::nonNull)
        .findFirst()
        .orElse(null);
  }

  /**
   * Reads the ship's loadouts.
   *
   * @return their ids by name
   */
  @NotNull
  Map<String, UUID> loadouts() {
    return jdbc
        .query(
            "SELECT name, id FROM ship_loadout WHERE ship_id = ?",
            (row, _) -> Map.entry(row.getString(1), row.getObject(2, UUID.class)),
            ship)
        .stream()
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
  }

  /**
   * Reads which item each of the ship's loadouts has.
   *
   * @return the items by the loadout's name
   */
  @NotNull
  Map<String, UUID> guns() {
    return jdbc
        .query(
            "SELECT l.name, e.item_id FROM ship_loadout l"
                + " JOIN ship_loadout_entry e ON e.loadout_id = l.id WHERE l.ship_id = ?",
            (row, _) -> Map.entry(row.getString(1), row.getObject(2, UUID.class)),
            ship)
        .stream()
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
  }

  /**
   * Finds a loadout of the ship.
   *
   * @param name its name
   * @return its id
   */
  @NotNull
  UUID named(@NotNull String name) {
    return Objects.requireNonNull(loadouts().get(name));
  }

  /**
   * Sends a client's change set and expects every op of it to be applied.
   *
   * @param by the client's stage
   * @param ops the ops, JSON objects
   * @throws Exception when the request cannot be performed
   */
  void apply(@NotNull ExchangeLoadoutStage by, @NotNull List<String> ops) throws Exception {
    by.changes(mockMvc, member, String.join(",", ops), false)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(ops.size()));
  }

  /**
   * Reads a counter of a loadout.
   *
   * @param loadout the loadout
   * @param column the counter's column
   * @return its value
   */
  long counter(@NotNull UUID loadout, @NotNull String column) {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT " + column + " FROM ship_loadout WHERE id = ?", Long.class, loadout));
  }

  /**
   * Reads the counter of the ship's mark.
   *
   * @return its value
   */
  long markVersion() {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT COALESCE(MAX(mark_version), 0) FROM ship_active_loadout WHERE ship_id = ?",
            Long.class,
            ship));
  }
}
