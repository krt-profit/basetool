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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import de.greluc.krt.profit.basetool.backend.admin.api.SystemSettings;
import de.greluc.krt.profit.basetool.backend.exchange.RouteToolSwitchRow;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCapability;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClient;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientStatus;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSettings;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSettingsRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.KnownExchangeClients;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.platform.api.ActingMemberHeader;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.traderoute.CommittedTradeMarket;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteLoadoutKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A committed exchange client with every capability, a member and the route tool switched on; the
 * rows are removed through the test's {@link CommittedRows}, the switches by {@link #close()}.
 */
final class ExchangeTradeRouteWorld implements AutoCloseable {

  static final String PATH = "/api/v1/exchange/trade-routes";
  static final String PLAN = "exchange.traderoutes.plan";
  static final String READ = "exchange.traderoutes.read";
  static final String WRITE = "exchange.traderoutes.write";
  static final String HANGAR = "exchange.hangar.read";
  static final String LOADOUTS = "exchange.loadouts.read";

  private static final String GATEWAY = "55555555-5555-5555-5555-555555555555";
  private static final String INSTALLATION = "Kx9_" + "t".repeat(39);
  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  private final WebApplicationContext context;
  private final CommittedRows committed;
  private final MockMvc mockMvc;
  private final boolean exchangeWasOn;
  private final RouteToolSwitchRow tool;
  private final String client;
  private final UUID member;
  private final UUID priceSync = UUID.randomUUID();

  ExchangeTradeRouteWorld(
      @NotNull WebApplicationContext context, @NotNull CommittedRows committed) {
    this.context = context;
    this.committed = committed;
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    client = client("tr-" + UUID.randomUUID().toString().substring(0, 8));
    member = member(Roles.KRT_MEMBER);
    exchangeWasOn = switchExchange(true);
    tool = new RouteToolSwitchRow(context.getBean(JdbcTemplate.class));
    switchTool(true);
  }

  /** Puts the switches of the tool and of the exchange back to what they were. */
  @Override
  public void close() {
    context
        .getBean(JdbcTemplate.class)
        .update("DELETE FROM external_sync_run WHERE id = ?", priceSync);
    tool.restore();
    switchExchange(exchangeWasOn);
  }

  @NotNull
  String client() {
    return client;
  }

  @NotNull
  UUID member() {
    return member;
  }

  /**
   * Records a price sync that finished later than any other, until the world closes.
   *
   * @return when it finished
   */
  @NotNull
  Instant syncPrices() {
    Instant finished = Instant.parse("2954-06-15T10:00:00Z");
    context
        .getBean(JdbcTemplate.class)
        .update(
            "INSERT INTO external_sync_run (id, version, source_system, aggregate, status,"
                + " started_at, finished_at, fetched, valid, applied, skipped,"
                + " failed, census_complete, sweep_outcome) VALUES (?, 0, 'UEX',"
                + " 'COMMODITY_PRICE', 'SUCCESS', ?, ?, 0, 0, 0, 0, 0, true, 'NOT_REQUIRED')",
            priceSync,
            Timestamp.from(finished),
            Timestamp.from(finished));
    return finished;
  }

  void switchTool(boolean on) {
    context
        .getBean(SystemSettings.class)
        .putSettingValue(RouteToolSwitchRow.KEY, Boolean.toString(on));
  }

  private boolean switchExchange(boolean on) {
    ExchangeSettingsRepository repository = context.getBean(ExchangeSettingsRepository.class);
    ExchangeSettings settings = repository.findById(ExchangeSettings.SINGLETON_ID).orElseThrow();
    boolean before = settings.isEnabled();
    settings.setEnabled(on);
    repository.saveAndFlush(settings);
    return before;
  }

  @NotNull
  String client(@NotNull String clientId) {
    ExchangeClient registered = new ExchangeClient();
    registered.setClientId(clientId);
    registered.setDisplayName("VerseKit");
    registered.setStatus(ExchangeClientStatus.ACTIVE);
    registered.setCapabilities(EnumSet.allOf(ExchangeCapability.class));
    committed.exchangeClient(
        context.getBean(ExchangeClientRepository.class).saveAndFlush(registered).getId());
    context.getBean(KnownExchangeClients.class).invalidate();
    return clientId;
  }

  @NotNull
  UUID member(@NotNull String role) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername("trade-exchange-" + UUID.randomUUID());
    user.setApprovalStatus(ApprovalStatus.ACTIVE);
    user.setInKeycloak(true);
    user.setRoles(
        new HashSet<>(
            Set.of(context.getBean(RoleRepository.class).findByCode(role).orElseThrow())));
    return committed.user(context.getBean(UserRepository.class).saveAndFlush(user).getId());
  }

  /**
   * Asks for a route with a hangar ship on its default loadout.
   *
   * @return the request
   */
  @NotNull
  static RouteRequest hangarRequest() {
    return JobsForSaving.REQUEST.withShips(
        List.of(
            new RouteShipEntry(
                null,
                null,
                UUID.randomUUID(),
                null,
                0,
                null,
                new RouteShipLoadout(RouteLoadoutKind.DEFAULT, null),
                null)));
  }

  /**
   * Describes the only ship of a request, a hangar ship without a stored loadout.
   *
   * @param request the request
   * @return the ship as a job counts with it
   */
  @NotNull
  static List<RouteJobShip> hangarShips(@NotNull RouteRequest request) {
    return List.of(
        new RouteJobShip(
            UUID.randomUUID(),
            request.ships().getFirst().hangarShipId(),
            64,
            new RouteShipValues(64, List.of(), false, null),
            null));
  }

  /**
   * Lists ships with values they were shared with: one with a drive of its own and a chosen one,
   * one with only its own, one with only a chosen one and one without any.
   *
   * @param type the ships' type
   * @param own the item of the drive they were shared with
   * @param chosen the item of the chosen drive
   * @return the entries, one ship each
   */
  @NotNull
  static List<RouteShipEntry> frozenShips(
      @NotNull UUID type, @NotNull UUID own, @NotNull UUID chosen) {
    return List.of(
        frozenShip(type, own, chosen),
        frozenShip(type, own, null),
        frozenShip(type, null, chosen),
        frozenShip(type, null, null));
  }

  @NotNull
  private static RouteShipEntry frozenShip(
      @NotNull UUID type, @Nullable UUID own, @Nullable UUID chosen) {
    RouteShipDrive drive =
        own == null
            ? null
            : new RouteShipDrive(
                own, DriveSource.LOADOUT, false, Set.of(), TestDrives.BEACON, null);
    return new RouteShipEntry(
        type, null, null, chosen, 0, null, null, new RouteShipValues(100, List.of(), false, drive));
  }

  /**
   * Checks the drives an answer names for {@link #frozenShips}.
   *
   * @param answer the answer with the shown request
   * @param own the item of the drive the ships were shared with
   * @param chosen the item of the chosen drive
   */
  static void assertNamesFlownDrives(
      @NotNull JsonNode answer, @NotNull UUID own, @NotNull UUID chosen) {
    assertThat(answer.path("frozenShipValues").asBoolean()).isTrue();
    assertThat(answer.at("/request/ships").valueStream())
        .extracting(ship -> ship.at("/quantumDrive/bt").asString(""))
        .containsExactly(chosen.toString(), own.toString(), chosen.toString(), "");
  }

  /**
   * Commits a ship type that can fly a route.
   *
   * @param scu its cargo hold
   * @return its id
   */
  @NotNull
  UUID shipType(int scu) {
    return CommittedTradeMarket.hauler(context, committed, scu);
  }

  @NotNull
  MockHttpServletResponse read(@NotNull String path, @NotNull String capabilities)
      throws Exception {
    return perform(get(PATH + path), member, client, capabilities);
  }

  @NotNull
  MockHttpServletResponse send(
      @NotNull String path, @NotNull String body, @NotNull String capabilities) throws Exception {
    return perform(
        post(PATH + path).contentType(MediaType.APPLICATION_JSON).content(body),
        member,
        client,
        capabilities);
  }

  /** Looks a share code up as the member does in the web. */
  @NotNull
  MockHttpServletResponse lookUpInTheWeb(@NotNull String code) throws Exception {
    return mockMvc
        .perform(
            post("/api/v1/share-codes/lookup")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + code + "\"}")
                .with(csrf())
                .with(
                    jwt()
                        .jwt(token -> token.subject(member.toString()))
                        .authorities(
                            new SimpleGrantedAuthority(Roles.authority(Roles.KRT_MEMBER)))))
        .andReturn()
        .getResponse();
  }

  @NotNull
  MockHttpServletResponse perform(
      @NotNull MockHttpServletRequestBuilder request,
      @NotNull UUID actor,
      @NotNull String clientId,
      @NotNull String capabilities)
      throws Exception {
    return mockMvc
        .perform(
            request
                .accept(MediaType.APPLICATION_JSON, MediaType.APPLICATION_PROBLEM_JSON)
                .with(jwt().jwt(t -> t.subject(GATEWAY).claim("azp", "test-ingest-gateway")))
                .header(ActingMemberHeader.ON_BEHALF_OF_HEADER, actor.toString())
                .header(ActingMemberHeader.EXCHANGE_CLIENT_HEADER, clientId)
                .header(ActingMemberHeader.EXCHANGE_CAPABILITIES_HEADER, capabilities)
                .header(ActingMemberHeader.EXCHANGE_INSTALLATION_HEADER, INSTALLATION))
        .andReturn()
        .getResponse();
  }

  @NotNull
  static JsonNode json(@NotNull MockHttpServletResponse response) throws Exception {
    return MAPPER.readTree(response.getContentAsString());
  }

  @NotNull
  static JsonNode assertAnswers(@NotNull MockHttpServletResponse response, int status)
      throws Exception {
    assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(status);
    return json(response);
  }

  @NotNull
  static JsonNode assertRefused(
      @NotNull MockHttpServletResponse response, int status, @NotNull String code)
      throws Exception {
    JsonNode problem = assertAnswers(response, status);
    assertThat(problem.path("code").asString()).isEqualTo(code);
    return problem;
  }
}
