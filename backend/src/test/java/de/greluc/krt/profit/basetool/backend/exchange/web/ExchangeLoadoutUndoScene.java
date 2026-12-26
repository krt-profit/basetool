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

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClient;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeUndoService;
import de.greluc.krt.profit.basetool.backend.loadout.api.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import java.time.Instant;
import java.time.OffsetDateTime;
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

  private final MockMvc mockMvc;
  private final LoadoutCommands commands;
  private final ExchangeUndoService undoService;
  private final ExchangeClientRepository clients;
  private final TransactionTemplate transactions;
  private final JdbcTemplate jdbc;
  private final ExchangeLoadoutStage stage;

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
    undoService = context.getBean(ExchangeUndoService.class);
    clients = context.getBean(ExchangeClientRepository.class);
    transactions = context.getBean(TransactionTemplate.class);
    jdbc = context.getBean(JdbcTemplate.class);
    this.stage = stage;
    this.member = member;
    ship = stage.ship(member, false);
  }

  /**
   * Reads the database's clock, which stamps the client's writes.
   *
   * @return the time, after every write so far and before the next one
   */
  @NotNull
  Instant now() {
    return Objects.requireNonNull(
            jdbc.queryForObject("SELECT clock_timestamp()", OffsetDateTime.class))
        .toInstant();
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
   * Lets the client create a loadout.
   *
   * @param name its name
   * @return its id
   * @throws Exception when the request cannot be performed
   */
  @NotNull
  UUID clientCreates(@NotNull String name) throws Exception {
    return clientCreates(stage, name);
  }

  /**
   * Lets a client create a loadout.
   *
   * @param by the client's stage
   * @param name its name
   * @return its id
   * @throws Exception when the request cannot be performed
   */
  @NotNull
  UUID clientCreates(@NotNull ExchangeLoadoutStage by, @NotNull String name) throws Exception {
    applied(
        by,
        "{\"op\":\"create\",\"externalId\":\"%s\",\"shipId\":\"%s\",\"name\":\"%s\"}"
            .formatted(UUID.randomUUID(), ship, name));
    return named(name);
  }

  /**
   * Lets a client rename a loadout.
   *
   * @param by the client's stage
   * @param loadout the loadout
   * @param name its new name
   * @throws Exception when the request cannot be performed
   */
  void clientRenames(@NotNull ExchangeLoadoutStage by, @NotNull UUID loadout, @NotNull String name)
      throws Exception {
    applied(
        by,
        "{\"op\":\"update\",\"loadoutId\":\"%s\",\"version\":%d,\"name\":\"%s\"}"
            .formatted(loadout, counter(loadout, "label_version"), name));
  }

  /**
   * Lets the client delete a loadout.
   *
   * @param loadout the loadout
   * @throws Exception when the request cannot be performed
   */
  void clientDeletes(@NotNull UUID loadout) throws Exception {
    clientDeletes(stage, loadout);
  }

  /**
   * Lets a client delete a loadout.
   *
   * @param by the client's stage
   * @param loadout the loadout
   * @throws Exception when the request cannot be performed
   */
  void clientDeletes(@NotNull ExchangeLoadoutStage by, @NotNull UUID loadout) throws Exception {
    applied(
        by,
        "{\"op\":\"delete\",\"loadoutId\":\"%s\",\"version\":%d,\"slotsVersion\":%d}"
            .formatted(
                loadout, counter(loadout, "label_version"), counter(loadout, "equipment_version")));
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
    applied(
        by,
        "{\"op\":\"activate\",\"shipId\":\"%s\",\"loadoutId\":%s,\"activeVersion\":%d}"
            .formatted(ship, loadout == null ? null : "\"" + loadout + "\"", markVersion()));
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
   * @return what the undo did
   */
  @NotNull
  ExchangeUndoService.Outcome undoAsAdministrator(
      @NotNull ExchangeLoadoutStage by, @NotNull Instant since) {
    ExchangeClient client = clients.findWithCapabilitiesByClientId(by.client).orElseThrow();
    return Objects.requireNonNull(
        transactions.execute(
            _ -> undoService.undoWithinRun(member, client, since, null, null, UUID.randomUUID())));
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
   * Finds a loadout of the ship.
   *
   * @param name its name
   * @return its id
   */
  @NotNull
  UUID named(@NotNull String name) {
    return Objects.requireNonNull(loadouts().get(name));
  }

  private void applied(@NotNull ExchangeLoadoutStage by, @NotNull String op) throws Exception {
    by.changes(mockMvc, member, op, false)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(1));
  }

  private long counter(@NotNull UUID loadout, @NotNull String column) {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT " + column + " FROM ship_loadout WHERE id = ?", Long.class, loadout));
  }

  private long markVersion() {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT COALESCE(MAX(mark_version), 0) FROM ship_active_loadout WHERE ship_id = ?",
            Long.class,
            ship));
  }
}
