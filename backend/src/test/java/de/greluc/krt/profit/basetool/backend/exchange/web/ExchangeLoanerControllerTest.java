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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.exchange.ExchangePublishedSchemas;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeMetricNames;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCapability;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClient;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientStatus;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSettings;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSettingsRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.kernel.UuidArrayLiteral;
import de.greluc.krt.profit.basetool.backend.platform.api.ActingMemberHeader;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The member's loaners as a snapshot and a change feed, relayed from the ingest gateway
 * (REQ-XCH-058): the entry's shape, hidden loaners with their mark, another member's loaners never
 * served, and every write the change log sequences under {@code LOANER}. Writes commit, because the
 * feed reads only finished transactions.
 */
@SpringBootTest
class ExchangeLoanerControllerTest {

  private static final String PATH = "/api/v1/exchange/me/loaners";
  private static final String SHIPS = "/api/v1/exchange/me/ships";
  private static final String PAGE_SCHEMA = "page.schema.json#/$defs/loanerPage";
  private static final String GATEWAY = "55555555-5555-5555-5555-555555555555";
  private static final String KEY = "Kx9_" + "l".repeat(39);

  @Autowired private WebApplicationContext context;
  @Autowired private UserRepository userRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private ExchangeClientRepository clientRepository;
  @Autowired private ExchangeSettingsRepository settingsRepository;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private MeterRegistry meterRegistry;

  private MockMvc mockMvc;
  private UUID member;
  private UUID other;
  private String client;
  private boolean wasEnabled;
  private final List<UUID> shipTypes = new ArrayList<>();
  private final List<UUID> locations = new ArrayList<>();
  private final List<UUID> orgUnits = new ArrayList<>();

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    member = user("loaner-member").getId();
    other = user("loaner-other").getId();
    client = "vk-" + UUID.randomUUID().toString().substring(0, 8);
    ExchangeClient registered = new ExchangeClient();
    registered.setClientId(client);
    registered.setDisplayName("VerseKit");
    registered.setStatus(ExchangeClientStatus.ACTIVE);
    registered.setCapabilities(
        EnumSet.of(ExchangeCapability.CONNECT, ExchangeCapability.HANGAR_READ));
    clientRepository.saveAndFlush(registered);
    ExchangeSettings settings =
        settingsRepository.findById(ExchangeSettings.SINGLETON_ID).orElseThrow();
    wasEnabled = settings.isEnabled();
    settings.setEnabled(true);
    settingsRepository.saveAndFlush(settings);
  }

  @AfterEach
  void tearDown() {
    jdbc.update("DELETE FROM exchange_client WHERE client_id = ?", client);
    for (UUID id : List.of(member, other)) {
      jdbc.update("DELETE FROM hangar_loaner_hidden WHERE owner_id = ?", id);
      jdbc.update("DELETE FROM ship WHERE owner_id = ?", id);
      jdbc.update("DELETE FROM org_unit_membership WHERE user_id = ?", id);
      jdbc.update("DELETE FROM user_roles WHERE user_id = ?", id);
      jdbc.update("DELETE FROM app_user WHERE id = ?", id);
    }
    shipTypes.forEach(id -> jdbc.update("DELETE FROM ship_type WHERE id = ?", id));
    locations.forEach(id -> jdbc.update("DELETE FROM location WHERE id = ?", id));
    orgUnits.forEach(id -> jdbc.update("DELETE FROM org_unit WHERE id = ?", id));
    ExchangeSettings settings =
        settingsRepository.findById(ExchangeSettings.SINGLETON_ID).orElseThrow();
    settings.setEnabled(wasEnabled);
    settingsRepository.saveAndFlush(settings);
  }

  @Test
  void theSnapshotHoldsTheMembersLoanersInTheContractShapeHiddenOnesIncluded() throws Exception {
    UUID kraken = shipType("Kraken");
    UUID hullD = shipType("Hull D");
    UUID polaris = shipType("Polaris");
    UUID mole = shipType("Mole");
    UUID area18 = location("Area18 " + UUID.randomUUID());
    UUID unit = orgUnit();
    ship(member, kraken);
    ship(member, hullD);
    UUID shown = loaner(member, polaris, area18, List.of(kraken, hullD));
    jdbc.update(
        "UPDATE ship SET fitted = TRUE, owning_org_unit_id = ?, owning_org_unit_version = 3"
            + " WHERE id = ?",
        unit,
        shown);
    UUID hidden = loaner(member, mole, null, List.of(kraken));
    hide(member, mole);
    loaner(other, polaris, null, List.of(kraken));

    String body =
        read(relayed(get(PATH)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.removed.length()").value(0))
            .andExpect(jsonPath("$.hasMore").value(false))
            .andReturn()
            .getResponse()
            .getContentAsString();

    ExchangePublishedSchemas.assertMatches(PAGE_SCHEMA, body, PATH);
    String first = entry(shown);
    assertThat(JsonPath.<List<String>>read(body, first + ".shipType.bt"))
        .containsExactly(polaris.toString());
    assertThat(JsonPath.<List<String>>read(body, first + ".grantedBy[*].bt"))
        .as("the granting types sorted by name")
        .containsExactly(hullD.toString(), kraken.toString());
    assertThat(JsonPath.<List<Boolean>>read(body, first + ".fitted")).containsExactly(true);
    assertThat(JsonPath.<List<String>>read(body, first + ".location.name")).hasSize(1);
    assertThat(JsonPath.<List<String>>read(body, first + ".orgUnit.id"))
        .containsExactly(unit.toString());
    assertThat(JsonPath.<List<Integer>>read(body, first + ".orgUnitVersion")).containsExactly(3);
    assertThat(JsonPath.<List<Boolean>>read(body, first + ".hidden")).containsExactly(false);
    assertThat(JsonPath.<List<Integer>>read(body, first + ".version")).containsExactly(0);
    assertThat(JsonPath.<List<Map<String, Object>>>read(body, first))
        .singleElement()
        .satisfies(loaner ->
            assertThat(loaner)
                .doesNotContainKeys("name", "insurance", "origin", "shipId", "pledge"));

    String second = entry(hidden);
    assertThat(JsonPath.<List<Boolean>>read(body, second + ".hidden")).containsExactly(true);
    assertThat(JsonPath.<List<Object>>read(body, second + ".location")).isEmpty();
    assertThat(JsonPath.<List<Object>>read(body, second + ".orgUnit")).isEmpty();
  }

  @Test
  void aSnapshotPagesByLoanerAndEndsAtTheFeed() throws Exception {
    UUID kraken = shipType("Kraken");
    for (String name : List.of("Polaris", "Mole", "Hull C")) {
      loaner(member, shipType(name), null, List.of(kraken));
    }

    String first =
        read(relayed(get(PATH).param("limit", "2")))
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.hasMore").value(true))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String next = JsonPath.read(first, "$.nextCursor");

    String second =
        read(relayed(get(PATH).param("limit", "2").param("cursor", next)))
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.hasMore").value(false))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat((String) JsonPath.read(second, "$.nextCursor")).startsWith("f1.");
  }

  @Test
  void theFeedAnswersAnEditedLoanerAndATombstoneForOneNoLongerHeld() throws Exception {
    UUID kraken = shipType("Kraken");
    UUID kept = loaner(member, shipType("Polaris"), null, List.of(kraken));
    UUID ended = loaner(member, shipType("Mole"), null, List.of(kraken));
    String cursor = snapshotEnd(member);

    jdbc.update("UPDATE ship SET fitted = TRUE, version = 1 WHERE id = ?", kept);
    jdbc.update("DELETE FROM ship WHERE id = ?", ended);

    read(relayed(get(PATH).param("cursor", cursor)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].loanerId").value(kept.toString()))
        .andExpect(jsonPath("$.items[0].fitted").value(true))
        .andExpect(jsonPath("$.items[0].version").value(1))
        .andExpect(jsonPath("$.removed.length()").value(1))
        .andExpect(jsonPath("$.removed[0].key").value(ended.toString()))
        .andExpect(jsonPath("$.removed[0].removedBy.channel").value("system"));
  }

  @Test
  void aNewLoanerOfTheSameTypeIsANewEntryBesideTheTombstoneOfTheOldOne() throws Exception {
    UUID kraken = shipType("Kraken");
    UUID polaris = shipType("Polaris");
    UUID before = loaner(member, polaris, null, List.of(kraken));
    String cursor = snapshotEnd(member);

    jdbc.update("DELETE FROM ship WHERE id = ?", before);
    UUID after = loaner(member, polaris, null, List.of(kraken));

    read(relayed(get(PATH).param("cursor", cursor)))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].loanerId").value(after.toString()))
        .andExpect(jsonPath("$.removed.length()").value(1))
        .andExpect(jsonPath("$.removed[0].key").value(before.toString()));
  }

  @Test
  void renamingTheLoanersLocationOrUnitBringsItIntoTheFeed() throws Exception {
    UUID kraken = shipType("Kraken");
    UUID area18 = location("Area18 " + UUID.randomUUID());
    UUID unit = orgUnit();
    UUID atPlace = loaner(member, shipType("Polaris"), area18, List.of(kraken));
    UUID inUnit = loaner(member, shipType("Mole"), null, List.of(kraken));
    jdbc.update("UPDATE ship SET owning_org_unit_id = ? WHERE id = ?", unit, inUnit);
    String cursor = snapshotEnd(member);

    jdbc.update("UPDATE location SET name = ? WHERE id = ?", "Lorville " + area18, area18);
    String renamed = feedFrom(cursor);
    assertThat(JsonPath.<List<String>>read(renamed, "$.items[*].loanerId"))
        .containsExactly(atPlace.toString());
    assertThat(JsonPath.<String>read(renamed, "$.items[0].location.name")).startsWith("Lorville");

    jdbc.update("UPDATE org_unit SET shorthand = ? WHERE id = ?", "N" + unit.toString(), unit);
    String reshorted = feedFrom(JsonPath.read(renamed, "$.nextCursor"));
    assertThat(JsonPath.<List<String>>read(reshorted, "$.items[*].loanerId"))
        .containsExactly(inUnit.toString());
    assertThat(JsonPath.<String>read(reshorted, "$.items[0].orgUnit.shorthand"))
        .isEqualTo("N" + unit);
  }

  @Test
  void hidingAndShowingBringTheLoanerIntoTheFeedWithItsMark() throws Exception {
    UUID kraken = shipType("Kraken");
    UUID polaris = shipType("Polaris");
    UUID mole = shipType("Mole");
    UUID held = loaner(member, polaris, null, List.of(kraken));
    String cursor = snapshotEnd(member);

    hide(member, polaris);
    hide(member, mole);
    String hidden = feedFrom(cursor);
    assertThat(JsonPath.<List<String>>read(hidden, "$.items[*].loanerId"))
        .as("a mark on a type the member holds no loaner of announces nothing")
        .containsExactly(held.toString());
    assertThat(JsonPath.<Boolean>read(hidden, "$.items[0].hidden")).isTrue();

    jdbc.update(
        "DELETE FROM hangar_loaner_hidden WHERE owner_id = ? AND ship_type_id = ?",
        member,
        polaris);
    String shown = feedFrom(JsonPath.read(hidden, "$.nextCursor"));
    assertThat(JsonPath.<List<String>>read(shown, "$.items[*].loanerId"))
        .containsExactly(held.toString());
    assertThat(JsonPath.<Boolean>read(shown, "$.items[0].hidden")).isFalse();
  }

  @Test
  void aLoanerMovedToAnotherAccountIsATombstoneForOneAndAnEntryForTheOther() throws Exception {
    UUID kraken = shipType("Kraken");
    UUID moved = loaner(member, shipType("Polaris"), null, List.of(kraken));
    String memberCursor = snapshotEnd(member);
    String otherCursor = snapshotEnd(other);

    jdbc.update("UPDATE ship SET owner_id = ? WHERE id = ?", other, moved);

    read(relayed(get(PATH).param("cursor", memberCursor)))
        .andExpect(jsonPath("$.items.length()").value(0))
        .andExpect(jsonPath("$.removed[0].key").value(moved.toString()));
    read(relayedFor(get(PATH).param("cursor", otherCursor), other))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].loanerId").value(moved.toString()))
        .andExpect(jsonPath("$.removed.length()").value(0));
  }

  @Test
  void aLoanerCarriedOverByAShipTypeMergeArrivesWithTheSurvivorsType() throws Exception {
    UUID kraken = shipType("Kraken");
    UUID retired = shipType("Polaris (old)");
    UUID survivor = shipType("Polaris");
    UUID carried = loaner(member, retired, null, List.of(kraken));
    String cursor = snapshotEnd(member);

    jdbc.update("UPDATE ship SET ship_type_id = ? WHERE id = ?", survivor, carried);

    read(relayed(get(PATH).param("cursor", cursor)))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].loanerId").value(carried.toString()))
        .andExpect(jsonPath("$.items[0].shipType.bt").value(survivor.toString()));
  }

  @Test
  void newGrantingTypesBringTheLoanerIntoTheFeedWithThem() throws Exception {
    UUID kraken = shipType("Kraken");
    UUID hullD = shipType("Hull D");
    UUID regranted = loaner(member, shipType("Polaris"), null, List.of(kraken));
    String cursor = snapshotEnd(member);

    jdbc.update(
        "UPDATE ship SET loaner_granting_types = CAST(? AS uuid[]) WHERE id = ?",
        UuidArrayLiteral.of(List.of(hullD)),
        regranted);

    String body = feedFrom(cursor);
    assertThat(JsonPath.<List<String>>read(body, "$.items[*].loanerId"))
        .containsExactly(regranted.toString());
    assertThat(JsonPath.<List<String>>read(body, "$.items[0].grantedBy[*].bt"))
        .containsExactly(hullD.toString());
  }

  @Test
  void loanersStayOutOfTheShipFeedAndShipsOutOfTheLoanerFeed() throws Exception {
    UUID kraken = shipType("Kraken");
    String shipCursor = snapshotEnd(member, SHIPS);
    String loanerCursor = snapshotEnd(member);

    UUID own = ship(member, kraken);
    UUID held = loaner(member, shipType("Polaris"), null, List.of(kraken));

    read(relayed(get(SHIPS).param("cursor", shipCursor)))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].shipId").value(own.toString()));
    read(relayed(get(PATH).param("cursor", loanerCursor)))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].loanerId").value(held.toString()));
  }

  @Test
  void everyPageServedCountsAsAHangarReadOfTheLoanerRoute() throws Exception {
    loaner(member, shipType("Polaris"), null, List.of(shipType("Kraken")));
    double before = loanerReads();

    String cursor = snapshotEnd(member);
    read(relayed(get(PATH).param("cursor", cursor))).andExpect(status().isOk());

    assertThat(loanerReads() - before).isEqualTo(2.0);
  }

  @Test
  void withoutTheReadCapabilityTheFeedIsRefused() throws Exception {
    read(relayedWith(get(PATH), "exchange.connect", member)).andExpect(status().isForbidden());
  }

  /**
   * Builds the JSON path of one loaner's entry on a page.
   *
   * @param loaner the loaner
   * @return the filter path
   */
  private static @NotNull String entry(@NotNull UUID loaner) {
    return "$.items[?(@.loanerId == '" + loaner + "')]";
  }

  /**
   * Reads one member's loaner snapshot to its end.
   *
   * @param who the member
   * @return the feed cursor it ends with
   * @throws Exception if the request fails
   */
  private @NotNull String snapshotEnd(@NotNull UUID who) throws Exception {
    return snapshotEnd(who, PATH);
  }

  /**
   * Reads one member's snapshot of a feed to its end.
   *
   * @param who the member
   * @param path the feed
   * @return the feed cursor it ends with
   * @throws Exception if the request fails
   */
  private @NotNull String snapshotEnd(@NotNull UUID who, @NotNull String path) throws Exception {
    String body = read(relayedFor(get(path), who)).andReturn().getResponse().getContentAsString();
    return JsonPath.read(body, "$.nextCursor");
  }

  /**
   * Reads the member's loaner feed from a cursor.
   *
   * @param cursor the cursor
   * @return the page
   * @throws Exception if the request fails
   */
  private @NotNull String feedFrom(@NotNull String cursor) throws Exception {
    return read(relayed(get(PATH).param("cursor", cursor)))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  /**
   * Reads how many loaner-feed pages the test's client was served.
   *
   * @return the count of {@code basetool_exchange_hangar_reads_total{route="loaners"}}
   */
  private double loanerReads() {
    Counter counter =
        meterRegistry
            .find(ExchangeMetricNames.EXCHANGE_HANGAR_READS)
            .tag(MetricNames.TAG_CLIENT_ID, client)
            .tag(ExchangeMetricNames.TAG_ROUTE, "loaners")
            .counter();
    return counter == null ? 0 : counter.count();
  }

  /**
   * Performs a request.
   *
   * @param request the request
   * @return the result
   * @throws Exception if the request fails
   */
  private ResultActions read(@NotNull MockHttpServletRequestBuilder request) throws Exception {
    return mockMvc.perform(request);
  }

  /**
   * Inserts and commits an own ship.
   *
   * @param owner the owner
   * @param type the ship type
   * @return the ship's id
   */
  private @NotNull UUID ship(@NotNull UUID owner, @NotNull UUID type) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship (id, version, ship_type_id, insurance, fitted, owner_id)"
            + " VALUES (?, 0, ?, 'LTI', FALSE, ?)",
        id,
        type,
        owner);
    return id;
  }

  /**
   * Inserts and commits a loaner row with its granting types, as the reconciler writes one.
   *
   * @param owner the member holding it
   * @param type the loaner type
   * @param location the location, or {@code null}
   * @param grantingTypes the granting types
   * @return the loaner's id
   */
  private @NotNull UUID loaner(
      @NotNull UUID owner,
      @NotNull UUID type,
      @Nullable UUID location,
      @NotNull List<UUID> grantingTypes) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO ship (id, version, ship_type_id, location_id, fitted, owner_id, origin,
                          loaner_granting_types)
        VALUES (?, 0, ?, ?, FALSE, ?, 'LOANER', CAST(? AS uuid[]))
        """,
        id,
        type,
        location,
        owner,
        UuidArrayLiteral.of(grantingTypes));
    return id;
  }

  /**
   * Sets and commits a member's hide mark on a loaner type.
   *
   * @param owner the member
   * @param type the loaner type
   */
  private void hide(@NotNull UUID owner, @NotNull UUID type) {
    jdbc.update(
        "INSERT INTO hangar_loaner_hidden (owner_id, ship_type_id, hidden_at) VALUES (?, ?, now())",
        owner,
        type);
  }

  /**
   * Seeds an org unit.
   *
   * @return its id
   */
  private @NotNull UUID orgUnit() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO org_unit (id, kind, name, shorthand, active, is_profit_eligible)"
            + " VALUES (?, 'SPECIAL_COMMAND', ?, ?, TRUE, FALSE)",
        id,
        "Unit " + id,
        "U" + id.toString().substring(0, 8));
    orgUnits.add(id);
    return id;
  }

  /**
   * Seeds a ship type.
   *
   * @param name the name
   * @return its id
   */
  private @NotNull UUID shipType(@NotNull String name) {
    UUID id = UUID.randomUUID();
    jdbc.update("INSERT INTO ship_type (id, name) VALUES (?, ?)", id, name + " " + id);
    shipTypes.add(id);
    return id;
  }

  /**
   * Seeds a location.
   *
   * @param name the unique name
   * @return its id
   */
  private @NotNull UUID location(@NotNull String name) {
    UUID id = UUID.randomUUID();
    TestPlaces.insertLocation(jdbc, id, name);
    locations.add(id);
    return id;
  }

  /**
   * Seeds a member.
   *
   * @param username the username prefix
   * @return the member
   */
  private @NotNull User user(@NotNull String username) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(username + "-" + UUID.randomUUID());
    user.setApprovalStatus(ApprovalStatus.ACTIVE);
    user.setInKeycloak(true);
    user.setRoles(new HashSet<>(Set.of(roleRepository.findByCode(Roles.KRT_MEMBER).orElseThrow())));
    return userRepository.saveAndFlush(user);
  }

  /**
   * Adds the gateway's identity and the relay headers with the read capability for the member.
   *
   * @param request the request
   * @return the request
   */
  private @NotNull MockHttpServletRequestBuilder relayed(
      @NotNull MockHttpServletRequestBuilder request) {
    return relayedFor(request, member);
  }

  /**
   * Adds the gateway's identity and the relay headers with the read capability for one member.
   *
   * @param request the request
   * @param who the member the client acts for
   * @return the request
   */
  private @NotNull MockHttpServletRequestBuilder relayedFor(
      @NotNull MockHttpServletRequestBuilder request, @NotNull UUID who) {
    return relayedWith(request, "exchange.hangar.read", who);
  }

  /**
   * Adds the gateway's identity and the relay headers.
   *
   * @param request the request
   * @param capabilities the relayed capabilities
   * @param who the member the client acts for
   * @return the request
   */
  private @NotNull MockHttpServletRequestBuilder relayedWith(
      @NotNull MockHttpServletRequestBuilder request,
      @NotNull String capabilities,
      @NotNull UUID who) {
    return request
        .with(jwt().jwt(t -> t.subject(GATEWAY).claim("azp", "test-ingest-gateway")))
        .header(ActingMemberHeader.ON_BEHALF_OF_HEADER, who.toString())
        .header(ActingMemberHeader.EXCHANGE_CLIENT_HEADER, client)
        .header(ActingMemberHeader.EXCHANGE_CAPABILITIES_HEADER, capabilities)
        .header(ActingMemberHeader.EXCHANGE_INSTALLATION_HEADER, KEY);
  }
}
