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

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCapability;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClient;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientStatus;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSettings;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSettingsRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.KnownExchangeClients;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDraft;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import de.greluc.krt.profit.basetool.backend.platform.api.ActingMemberHeader;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * What the tests of the exchange's loadout routes share: a registered client with every loadout
 * capability, relayed requests, and a ship type whose slots take the seeded items. Every row is
 * committed and recorded for removal.
 */
final class ExchangeLoadoutStage {

  static final String LOADOUTS = "/api/v1/exchange/me/loadouts";
  static final String NOSE = "nose";
  static final String TAIL = "tail";
  private static final String GATEWAY = "55555555-5555-5555-5555-555555555555";

  /** The calling installation's key. */
  static final String KEY = "Kx9_" + "l".repeat(39);

  private static final EnumSet<ExchangeCapability> ALL =
      EnumSet.of(
          ExchangeCapability.CONNECT,
          ExchangeCapability.HANGAR_READ,
          ExchangeCapability.HANGAR_WRITE,
          ExchangeCapability.LOADOUTS_READ,
          ExchangeCapability.LOADOUTS_WRITE,
          ExchangeCapability.LOADOUTS_NOTES,
          ExchangeCapability.LOADOUTS_SHARE);

  private final JdbcTemplate jdbc;
  private final LoadoutCommands commands;
  private final ExchangeSettingsRepository settings;
  private final CommittedRows committed;
  private final boolean wasEnabled;

  /** The registered client's id. */
  final String client = "vk-" + UUID.randomUUID().toString().substring(0, 8);

  /** A ship type with the slots {@link #NOSE} and {@link #TAIL}, both for guns of size 2. */
  final UUID type;

  final UUID gun;
  final UUID otherGun;
  final UUID paint;

  /**
   * Registers the client, turns the exchange on and seeds the ship type and its items.
   *
   * @param context the test's application context
   * @param committed the rows the test removes afterwards
   */
  ExchangeLoadoutStage(@NotNull ApplicationContext context, @NotNull CommittedRows committed) {
    this.committed = committed;
    jdbc = context.getBean(JdbcTemplate.class);
    commands = context.getBean(LoadoutCommands.class);
    settings = context.getBean(ExchangeSettingsRepository.class);
    ExchangeClient registered = new ExchangeClient();
    registered.setClientId(client);
    registered.setDisplayName("VerseKit");
    registered.setStatus(ExchangeClientStatus.ACTIVE);
    EnumSet<ExchangeCapability> granted = EnumSet.copyOf(ALL);
    granted.add(ExchangeCapability.TRADE_ROUTES_PLAN);
    registered.setCapabilities(granted);
    committed.exchangeClient(
        context.getBean(ExchangeClientRepository.class).saveAndFlush(registered).getId());
    context.getBean(KnownExchangeClients.class).invalidate();
    wasEnabled = enable(true);
    gun = item("WeaponGun", 2);
    otherGun = item("WeaponGun", 2);
    paint = item("Paints", 1);
    type = shipType(List.of(NOSE, TAIL));
    jdbc.update(
        "INSERT INTO ship_type_paint (game_item_id, ship_type_id) VALUES (?, ?)", paint, type);
  }

  /** Puts the exchange's switch back. */
  void close() {
    enable(wasEnabled);
  }

  private boolean enable(boolean enabled) {
    ExchangeSettings stored = settings.findById(ExchangeSettings.SINGLETON_ID).orElseThrow();
    boolean before = stored.isEnabled();
    stored.setEnabled(enabled);
    settings.saveAndFlush(stored);
    return before;
  }

  /**
   * Stores a ship type with slots for guns of size 2.
   *
   * @param slots the slots' names; a type without any carries no loadouts
   * @return its id
   */
  @NotNull
  UUID shipType(@NotNull List<String> slots) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship_type (id, name, p4k_uuid, item_port_tags, required_item_tags)"
            + " VALUES (?, ?, ?, '{}', '{}')",
        id,
        "Exchange loadout " + id,
        UUID.randomUUID());
    committed.shipType(id);
    slots.forEach(slot -> port(id, slot, "WeaponGun"));
    return id;
  }

  /**
   * Gives the seeded ship type a port of size 2.
   *
   * @param name the port's name
   * @param portType what it takes, as the game files spell it
   */
  void port(@NotNull String name, @NotNull String portType) {
    port(type, name, portType);
  }

  private void port(@NotNull UUID shipType, @NotNull String name, @NotNull String portType) {
    jdbc.update(
        """
        INSERT INTO ship_type_loadout_port (id, ship_type_id, parent_id, position, name, min_size,
          max_size, types, flags, port_tags, required_tags, game_item_id)
        VALUES (?, ?, NULL, (SELECT count(*) FROM ship_type_loadout_port WHERE ship_type_id = ?), ?,
          2, 2, ARRAY[?], '{}', '{}', '{}', NULL)
        """,
        UUID.randomUUID(),
        shipType,
        shipType,
        name,
        portType);
  }

  /**
   * Gives the seeded ship type more slots for guns of size 2.
   *
   * @param names the slots' names
   */
  void slots(@NotNull List<String> names) {
    names.forEach(name -> port(name, "WeaponGun"));
  }

  /**
   * Stores an item the catalogue offers.
   *
   * @param type its type in the game files
   * @param size its size
   * @return its id
   */
  @NotNull
  UUID item(@NotNull String type, int size) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO game_item (id, version, name, kind, source_systems, p4k_type, p4k_size)"
            + " VALUES (?, 0, ?, 'GENERIC', 'P4K', ?, ?)",
        id,
        "Exchange loadout " + id,
        type,
        size);
    jdbc.update(
        "INSERT INTO game_item_tags (game_item_id, tags, required_tags) VALUES (?, '{}', '{}')",
        id);
    return committed.gameItem(id);
  }

  /**
   * Adds a ship or a loaner of the seeded type.
   *
   * @param owner the member
   * @param loaner whether it is a loaner
   * @return its id
   */
  @NotNull
  UUID ship(@NotNull UUID owner, boolean loaner) {
    UUID id = UUID.randomUUID();
    ship(id, owner, loaner);
    return id;
  }

  /**
   * Adds a ship or a loaner of the seeded type under an id of the test's choice.
   *
   * @param id its id
   * @param owner the member
   * @param loaner whether it is a loaner
   */
  void ship(@NotNull UUID id, @NotNull UUID owner, boolean loaner) {
    jdbc.update(
        "INSERT INTO ship (id, version, ship_type_id, insurance, fitted, owner_id, origin)"
            + " VALUES (?, 0, ?, ?, FALSE, ?, ?)",
        id,
        type,
        loaner ? null : "LTI",
        owner,
        loaner ? "LOANER" : "PLEDGE");
  }

  /**
   * Stores an empty loadout under an id of the test's choice, past the loadout module.
   *
   * @param id its id
   * @param ship the ship
   * @param name its name
   */
  void loadout(@NotNull UUID id, @NotNull UUID ship, @NotNull String name) {
    jdbc.update(
        "INSERT INTO ship_loadout (id, ship_id, place, name) VALUES (?, ?,"
            + " (SELECT count(*) + 1 FROM ship_loadout WHERE ship_id = ?), ?)",
        id,
        ship,
        ship,
        name);
  }

  /**
   * Creates a loadout as its owner.
   *
   * @param owner the member
   * @param ship the ship
   * @param name its name
   * @param gun the gun in its nose, or {@code null} for an empty loadout
   * @return its id
   */
  @NotNull
  UUID armed(@NotNull UUID owner, @NotNull UUID ship, @NotNull String name, @Nullable UUID gun) {
    List<SlotEntryRequest> entries =
        gun == null ? List.of() : List.of(new SlotEntryRequest(NOSE, gun, null, null, null));
    return commands
        .createFilled(
            owner,
            ship,
            new LoadoutDraft(new LoadoutCreateRequest(name, null), null, entries, List.of()))
        .id();
  }

  /**
   * Builds the op that sets the gun in the nose of a loadout as it is stored now.
   *
   * @param loadout the loadout
   * @param gun the gun, or {@code null} to reset the slot
   * @return the op
   */
  @NotNull
  String noseOp(@NotNull UUID loadout, @Nullable UUID gun) {
    return "{\"op\":\"slots\",\"loadoutId\":\"%s\",\"slotsVersion\":%d,\"slots\":[%s]}"
        .formatted(
            loadout,
            jdbc.queryForObject(
                "SELECT equipment_version FROM ship_loadout WHERE id = ?", Long.class, loadout),
            "{\"slot\":\"%s\",\"itemBt\":%s}"
                .formatted(NOSE, gun == null ? null : "\"" + gun + "\""));
  }

  /**
   * Lists the guns in the loadouts of a ship.
   *
   * @param ship the ship
   * @return the items, by the names of their loadouts
   */
  @NotNull
  List<UUID> guns(@NotNull UUID ship) {
    return jdbc.queryForList(
        "SELECT e.item_id FROM ship_loadout_entry e JOIN ship_loadout l ON l.id = e.loadout_id"
            + " WHERE l.ship_id = ? ORDER BY l.name",
        UUID.class,
        ship);
  }

  /**
   * Stores empty loadouts on a ship.
   *
   * @param ship the ship
   * @param count how many
   * @return their ids
   */
  @NotNull
  List<UUID> loadouts(@NotNull UUID ship, int count) {
    return IntStream.range(0, count)
        .mapToObj(number -> {
          UUID id = UUID.randomUUID();
          loadout(id, ship, "Loadout " + number);
          return id;
        })
        .toList();
  }

  /**
   * Records a patch change that lies before every other one.
   *
   * @return its id
   */
  @NotNull
  UUID patchChange() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO patch_change (id, version, label, kind, live_at, triggered_at,
          cancel_refinery_orders, currency_wipe, home_location_prompt)
        VALUES (?, 0, ?, 'REBUILD', to_timestamp(0), to_timestamp(0), FALSE, FALSE, FALSE)
        """,
        id,
        "0." + ThreadLocalRandom.current().nextInt(1, 1_000_000_000));
    return committed.patchChange(id);
  }

  /**
   * Relays a request with every loadout capability.
   *
   * @param request the request
   * @param member the member the client acts for
   * @return the same request, relayed
   */
  @NotNull
  MockHttpServletRequestBuilder relayed(
      @NotNull MockHttpServletRequestBuilder request, @NotNull UUID member) {
    return relayedWithout(request, member, null);
  }

  /**
   * Relays a request with every loadout capability but one.
   *
   * @param request the request
   * @param member the member the client acts for
   * @param missing the capability the token lacks, or {@code null} for none
   * @return the same request, relayed
   */
  @NotNull
  MockHttpServletRequestBuilder relayedWithout(
      @NotNull MockHttpServletRequestBuilder request,
      @NotNull UUID member,
      @Nullable ExchangeCapability missing) {
    EnumSet<ExchangeCapability> relayed = EnumSet.copyOf(ALL);
    if (missing != null) {
      relayed.remove(missing);
    }
    return relayedWith(request, member, relayed);
  }

  /**
   * Relays a request with some capabilities only.
   *
   * @param request the request
   * @param member the member the client acts for
   * @param capabilities the capabilities the token holds
   * @return the same request, relayed
   */
  @NotNull
  MockHttpServletRequestBuilder relayedWith(
      @NotNull MockHttpServletRequestBuilder request,
      @NotNull UUID member,
      @NotNull Set<ExchangeCapability> capabilities) {
    return request
        .with(jwt().jwt(token -> token.subject(GATEWAY).claim("azp", "test-ingest-gateway")))
        .header(ActingMemberHeader.ON_BEHALF_OF_HEADER, member.toString())
        .header(ActingMemberHeader.EXCHANGE_CLIENT_HEADER, client)
        .header(
            ActingMemberHeader.EXCHANGE_CAPABILITIES_HEADER,
            capabilities.stream()
                .map(ExchangeCapability::getScope)
                .collect(Collectors.joining(",")))
        .header(ActingMemberHeader.EXCHANGE_INSTALLATION_HEADER, KEY);
  }

  /**
   * Sends a change set of the member's loadouts with every loadout capability.
   *
   * @param mockMvc the running backend
   * @param member the member the client acts for
   * @param ops the ops, JSON objects separated by commas
   * @param dryRun whether the set only asks
   * @return the answer
   * @throws Exception when the request cannot be performed
   */
  @NotNull
  ResultActions changes(
      @NotNull MockMvc mockMvc, @NotNull UUID member, @NotNull String ops, boolean dryRun)
      throws Exception {
    return mockMvc.perform(
        relayed(
            post(LOADOUTS + "/changes")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"ops\":[" + ops + "],\"dryRun\":" + dryRun + "}"),
            member));
  }

  /**
   * Removes one of the member's ships through the client.
   *
   * @param mockMvc the running backend
   * @param member the member the client acts for
   * @param ship the ship, never changed since it was stored
   * @throws Exception when the request cannot be performed
   */
  void removeShip(@NotNull MockMvc mockMvc, @NotNull UUID member, @NotNull UUID ship)
      throws Exception {
    changeShip(
        mockMvc, member, "{\"op\":\"remove\",\"shipId\":\"%s\",\"version\":0}".formatted(ship));
  }

  /**
   * Applies one op to the member's ships through the client.
   *
   * @param mockMvc the running backend
   * @param member the member the client acts for
   * @param op the op, a JSON object
   * @throws Exception when the request cannot be performed
   */
  void changeShip(@NotNull MockMvc mockMvc, @NotNull UUID member, @NotNull String op)
      throws Exception {
    changeShips(mockMvc, member, List.of(op));
  }

  /**
   * Applies ops to the member's ships in one change set.
   *
   * @param mockMvc the running backend
   * @param member the member the client acts for
   * @param ops the ops, each a JSON object
   * @throws Exception when the request cannot be performed
   */
  void changeShips(@NotNull MockMvc mockMvc, @NotNull UUID member, @NotNull List<String> ops)
      throws Exception {
    mockMvc
        .perform(
            relayed(
                post("/api/v1/exchange/me/ships/changes")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"ops\":[" + String.join(",", ops) + "]}"),
                member))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(ops.size()));
  }

  /**
   * Links an id of the calling installation to a loadout.
   *
   * @param member the member
   * @param loadout the loadout
   * @param externalId the installation's id
   */
  void link(@NotNull UUID member, @NotNull UUID loadout, @NotNull String externalId) {
    linkAs(KEY, member, loadout, externalId);
  }

  /**
   * Links an id of another installation of the client to a loadout.
   *
   * @param member the member
   * @param loadout the loadout
   * @param externalId that installation's id
   */
  void linkElsewhere(@NotNull UUID member, @NotNull UUID loadout, @NotNull String externalId) {
    linkAs("Other_" + "k".repeat(37), member, loadout, externalId);
  }

  private void linkAs(
      @NotNull String key,
      @NotNull UUID member,
      @NotNull UUID loadout,
      @NotNull String externalId) {
    jdbc.update(
        "INSERT INTO exchange_loadout_link (id, user_id, client_id, installation_key, external_id,"
            + " loadout_id) VALUES (?, ?, ?, ?, ?, ?)",
        UUID.randomUUID(),
        member,
        client,
        key,
        externalId,
        loadout);
  }
}
