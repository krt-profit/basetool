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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import de.greluc.krt.profit.basetool.backend.platform.api.ActingMemberHeader;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The member's own ships as a snapshot and a change feed, relayed from the ingest gateway
 * (REQ-XCH-013, REQ-XCH-017). Writes commit, because the feed reads only finished transactions.
 */
@SpringBootTest
class ExchangeShipControllerTest {

  private static final String PATH = "/api/v1/exchange/me/ships";
  private static final String GATEWAY = "55555555-5555-5555-5555-555555555555";
  private static final String KEY = "Kx9_" + "h".repeat(39);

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
    member = user("ship-member").getId();
    other = user("ship-other").getId();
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
      jdbc.update("DELETE FROM ship WHERE owner_id = ?", id);
      jdbc.update("DELETE FROM notification WHERE recipient_user_id = ?", id);
      jdbc.update("DELETE FROM org_unit_membership WHERE user_id = ?", id);
      jdbc.update("DELETE FROM user_roles WHERE user_id = ?", id);
      jdbc.update("DELETE FROM app_user WHERE id = ?", id);
    }
    shipTypes.forEach(id -> jdbc.update("DELETE FROM ship_type WHERE id = ?", id));
    locations.forEach(id -> TestPlaces.deleteLocation(jdbc, id));
    orgUnits.forEach(id -> jdbc.update("DELETE FROM org_unit WHERE id = ?", id));
    ExchangeSettings settings =
        settingsRepository.findById(ExchangeSettings.SINGLETON_ID).orElseThrow();
    settings.setEnabled(wasEnabled);
    settingsRepository.saveAndFlush(settings);
  }

  @Test
  void theSnapshotHoldsTheMembersShipsInTheContractShape() throws Exception {
    UUID cutlass = shipType("Cutlass Black");
    UUID area18 = location("Area18 " + UUID.randomUUID());
    UUID named = ship(member, "Black Betty", cutlass, "LTI", area18, true);
    UUID unnamed = ship(member, null, cutlass, "6", null, false);
    ship(other, "Not mine", cutlass, "LTI", null, false);

    String body =
        read(relayed(get(PATH)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.removed.length()").value(0))
            .andExpect(jsonPath("$.hasMore").value(false))
            .andReturn()
            .getResponse()
            .getContentAsString();

    String first = "$.items[?(@.shipId == '" + named + "')]";
    assertThat(JsonPath.<List<String>>read(body, first + ".name")).containsExactly("Black Betty");
    assertThat(JsonPath.<List<String>>read(body, first + ".shipType.bt"))
        .containsExactly(cutlass.toString());
    assertThat(JsonPath.<List<String>>read(body, first + ".insurance.kind")).containsExactly("LTI");
    assertThat(JsonPath.<List<Object>>read(body, first + ".insurance.months")).isEmpty();
    assertThat(JsonPath.<List<Boolean>>read(body, first + ".fitted")).containsExactly(true);
    assertThat(JsonPath.<List<String>>read(body, first + ".location.name")).hasSize(1);
    assertThat(JsonPath.<List<Integer>>read(body, first + ".version")).containsExactly(0);

    String second = "$.items[?(@.shipId == '" + unnamed + "')]";
    assertThat(JsonPath.<List<Object>>read(body, second + ".name")).isEmpty();
    assertThat(JsonPath.<List<Object>>read(body, second + ".location")).isEmpty();
    assertThat(JsonPath.<List<String>>read(body, second + ".insurance.kind"))
        .containsExactly("MONTHS");
    assertThat(JsonPath.<List<Integer>>read(body, second + ".insurance.months")).containsExactly(6);
  }

  @Test
  void aShipReadsItsOriginAndALockedShipReadsPledgeWhileTheImportLockBringsItIntoTheFeed()
      throws Exception {
    UUID cutlass = shipType("Cutlass Black");
    UUID bought = ship(member, "Bought", cutlass, "LTI", null, false);
    UUID imported = ship(member, "Imported", cutlass, "LTI", null, false);
    jdbc.update("UPDATE ship SET origin = 'IN_GAME' WHERE id = ?", bought);
    String cursor = snapshotEnd();

    jdbc.update("UPDATE ship SET origin_locked = TRUE WHERE id = ?", imported);

    String body =
        read(relayed(get(PATH)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(JsonPath.<List<String>>read(body, "$.items[?(@.shipId == '" + bought + "')].origin"))
        .containsExactly("IN_GAME");
    assertThat(
            JsonPath.<List<String>>read(body, "$.items[?(@.shipId == '" + imported + "')].origin"))
        .containsExactly("PLEDGE");
    read(relayed(get(PATH).param("cursor", cursor)))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].shipId").value(imported.toString()))
        .andExpect(jsonPath("$.items[0].origin").value("PLEDGE"))
        .andExpect(jsonPath("$.items[0].version").value(0));
  }

  @Test
  void aSnapshotPagesByShipAndEndsAtTheFeed() throws Exception {
    UUID cutlass = shipType("Cutlass Black");
    for (int i = 0; i < 3; i++) {
      ship(member, "Ship " + i, cutlass, "LTI", null, false);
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
  void theFeedAnswersAnEditedShipAndATombstoneForOneGivenAway() throws Exception {
    UUID cutlass = shipType("Cutlass Black");
    UUID kept = ship(member, "Kept", cutlass, "LTI", null, false);
    UUID given = ship(member, "Given", cutlass, "LTI", null, false);
    String cursor = snapshotEnd();

    jdbc.update("UPDATE ship SET fitted = true, version = 1 WHERE id = ?", kept);
    jdbc.update("UPDATE ship SET owner_id = ? WHERE id = ?", other, given);

    read(relayed(get(PATH).param("cursor", cursor)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].shipId").value(kept.toString()))
        .andExpect(jsonPath("$.items[0].fitted").value(true))
        .andExpect(jsonPath("$.items[0].version").value(1))
        .andExpect(jsonPath("$.removed.length()").value(1))
        .andExpect(jsonPath("$.removed[0].key").value(given.toString()))
        .andExpect(jsonPath("$.removed[0].removedBy.channel").value("system"));
  }

  @Test
  void aShipCarriesItsOrgUnitAndItsCounterAndAShipWithoutOneCarriesNoUnit() throws Exception {
    UUID cutlass = shipType("Cutlass Black");
    UUID unit = orgUnit("SPECIAL_COMMAND");
    UUID assigned = ship(member, "Assigned", cutlass, "LTI", null, false);
    UUID unassigned = ship(member, "Unassigned", cutlass, "LTI", null, false);
    jdbc.update(
        "UPDATE ship SET owning_org_unit_id = ?, owning_org_unit_version = 2 WHERE id = ?",
        unit,
        assigned);

    String body =
        read(relayed(get(PATH)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    String first = "$.items[?(@.shipId == '" + assigned + "')]";
    assertThat(JsonPath.<List<String>>read(body, first + ".orgUnit.id"))
        .containsExactly(unit.toString());
    assertThat(JsonPath.<List<String>>read(body, first + ".orgUnit.name"))
        .containsExactly("Unit " + unit);
    assertThat(JsonPath.<List<String>>read(body, first + ".orgUnit.shorthand"))
        .containsExactly(shorthand(unit));
    assertThat(JsonPath.<List<String>>read(body, first + ".orgUnit.kind"))
        .containsExactly("SPECIAL_COMMAND");
    assertThat(JsonPath.<List<Integer>>read(body, first + ".orgUnitVersion")).containsExactly(2);

    String second = "$.items[?(@.shipId == '" + unassigned + "')]";
    assertThat(JsonPath.<List<Object>>read(body, second + ".orgUnit")).isEmpty();
    assertThat(JsonPath.<List<Integer>>read(body, second + ".orgUnitVersion")).containsExactly(0);
  }

  @Test
  void aUnitChangeInTheWebBringsTheShipIntoTheFeedWithTheNewUnitAndCounter() throws Exception {
    UUID cutlass = shipType("Cutlass Black");
    UUID unit = orgUnit("SQUADRON");
    jdbc.update(
        "INSERT INTO org_unit_membership (user_id, org_unit_id) VALUES (?, ?)", member, unit);
    UUID moved = ship(member, "Moved", cutlass, "LTI", null, false);
    ship(member, "Untouched", cutlass, "LTI", null, false);
    String cursor = snapshotEnd();

    mockMvc
        .perform(
            put("/api/v1/hangar/ships/" + moved + "/org-unit")
                .with(
                    jwt()
                        .jwt(t -> t.subject(member.toString()))
                        .authorities(new SimpleGrantedAuthority("HANGAR_WRITE")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orgUnitId\":\"" + unit + "\",\"owningOrgUnitVersion\":0}"))
        .andExpect(status().isOk());

    read(relayed(get(PATH).param("cursor", cursor)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].shipId").value(moved.toString()))
        .andExpect(jsonPath("$.items[0].version").value(0))
        .andExpect(jsonPath("$.items[0].orgUnit.id").value(unit.toString()))
        .andExpect(jsonPath("$.items[0].orgUnit.kind").value("SQUADRON"))
        .andExpect(jsonPath("$.items[0].orgUnitVersion").value(1));
  }

  @Test
  void renamingAUnitReannouncesItsShipsAndNoOthers() throws Exception {
    UUID cutlass = shipType("Cutlass Black");
    UUID renamed = orgUnit("SQUADRON");
    UUID kept = orgUnit("BEREICH");
    UUID first = ship(member, "First", cutlass, "LTI", null, false);
    UUID second = ship(member, "Second", cutlass, "LTI", null, false);
    UUID elsewhere = ship(member, "Elsewhere", cutlass, "LTI", null, false);
    UUID foreign = ship(other, "Foreign", cutlass, "LTI", null, false);
    jdbc.update(
        "UPDATE ship SET owning_org_unit_id = ? WHERE id IN (?, ?, ?)",
        renamed,
        first,
        second,
        foreign);
    jdbc.update("UPDATE ship SET owning_org_unit_id = ? WHERE id = ?", kept, elsewhere);
    String cursor = snapshotEnd();

    jdbc.update("UPDATE org_unit SET description = 'Unrelated' WHERE id = ?", renamed);
    jdbc.update(
        "UPDATE org_unit SET name = ?, shorthand = ? WHERE id = ?",
        "Renamed " + renamed,
        "R" + renamed.toString().substring(0, 8),
        renamed);

    String body =
        read(relayed(get(PATH).param("cursor", cursor)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.removed.length()").value(0))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(JsonPath.<List<String>>read(body, "$.items[*].shipId"))
        .containsExactlyInAnyOrder(first.toString(), second.toString());
    assertThat(JsonPath.<List<String>>read(body, "$.items[*].orgUnit.name"))
        .containsOnly("Renamed " + renamed);
    assertThat(JsonPath.<List<String>>read(body, "$.items[*].orgUnit.shorthand"))
        .containsOnly("R" + renamed.toString().substring(0, 8));
  }

  @Test
  void anEditOfAUnitThatChangesNeitherNameNorShorthandAnnouncesNoShip() throws Exception {
    UUID cutlass = shipType("Cutlass Black");
    UUID unit = orgUnit("SQUADRON");
    UUID ship = ship(member, "Assigned", cutlass, "LTI", null, false);
    jdbc.update("UPDATE ship SET owning_org_unit_id = ? WHERE id = ?", unit, ship);
    String cursor = snapshotEnd();

    jdbc.update("UPDATE org_unit SET description = 'Unrelated', name = name WHERE id = ?", unit);

    read(relayed(get(PATH).param("cursor", cursor)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(0))
        .andExpect(jsonPath("$.removed.length()").value(0));
  }

  @Test
  void everyShipCarriesTheStatusOfItsTypeWhetherTheTypeIsHiddenOrNot() throws Exception {
    UUID cutlass = shipType("Cutlass Black", UUID.randomUUID());
    UUID javelin = shipType("Javelin", UUID.randomUUID());
    jdbc.update("UPDATE ship_type SET concept_override = 'CONCEPT_SHIP' WHERE id = ?", javelin);
    UUID hullD = shipType("Hull D", null);
    jdbc.update(
        "UPDATE ship_type SET concept_override = 'CONCEPT_SHIP', hidden = TRUE WHERE id = ?",
        hullD);
    UUID prototype = shipType("Prototype", null);
    UUID flown = ship(member, "Flown", cutlass, "LTI", null, false);
    UUID held = ship(member, "Held", javelin, "LTI", null, false);
    UUID hidden = ship(member, "Hidden", hullD, "LTI", null, false);
    UUID listedNowhere = ship(member, "Listed nowhere", prototype, "LTI", null, false);

    String body =
        read(relayed(get(PATH)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(typeStatusOf(body, flown)).containsExactly("FLIGHT_READY");
    assertThat(typeStatusOf(body, held)).containsExactly("CONCEPT_SHIP");
    assertThat(typeStatusOf(body, hidden)).containsExactly("CONCEPT_SHIP");
    assertThat(typeStatusOf(body, listedNowhere)).containsExactly("NOT_IN_GAME");
    ExchangePublishedSchemas.assertMatches("page.schema.json#/$defs/shipPage", body, PATH);
  }

  @Test
  void aConceptMarkBringsEveryShipOfTheTypeOfEveryMemberIntoTheFeedAndLiftingItAgain()
      throws Exception {
    UUID javelin = shipType("Javelin", UUID.randomUUID());
    UUID cutlass = shipType("Cutlass Black", UUID.randomUUID());
    UUID bought = ship(member, "Bought", javelin, "LTI", null, false);
    jdbc.update("UPDATE ship SET origin = 'IN_GAME' WHERE id = ?", bought);
    UUID pledged = ship(member, "Pledged", javelin, "LTI", null, false);
    ship(member, "Other type", cutlass, "LTI", null, false);
    UUID foreign = ship(other, "Foreign", javelin, "LTI", null, false);
    jdbc.update("UPDATE ship SET origin = 'PLEDGE' WHERE id IN (?, ?)", pledged, foreign);
    String mine = snapshotEnd(member);
    String theirs = snapshotEnd(other);

    markConcept(javelin, "CONCEPT_SHIP", 0);

    String body =
        read(relayed(get(PATH).param("cursor", mine)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.removed.length()").value(0))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(JsonPath.<List<String>>read(body, "$.items[*].shipId"))
        .containsExactlyInAnyOrder(bought.toString(), pledged.toString());
    assertThat(JsonPath.<List<String>>read(body, "$.items[*].typeStatus"))
        .containsOnly("CONCEPT_SHIP");
    assertThat(JsonPath.<List<String>>read(body, "$.items[*].origin")).containsOnly("PLEDGE");
    read(relayedFor(get(PATH).param("cursor", theirs), other))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].shipId").value(foreign.toString()))
        .andExpect(jsonPath("$.items[0].typeStatus").value("CONCEPT_SHIP"));
    String afterMark = JsonPath.read(body, "$.nextCursor");

    markConcept(javelin, "AUTOMATIC", 1);

    String lifted =
        read(relayed(get(PATH).param("cursor", afterMark)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(JsonPath.<List<String>>read(lifted, "$.items[*].shipId"))
        .containsExactlyInAnyOrder(bought.toString(), pledged.toString());
    assertThat(JsonPath.<List<String>>read(lifted, "$.items[*].typeStatus"))
        .containsOnly("FLIGHT_READY");
  }

  @Test
  void aGuidArrivingOrLeavingBringsTheTypesShipsIntoTheFeedAndNoOtherTypeEditDoes()
      throws Exception {
    UUID newcomer = shipType("Newcomer", null);
    UUID ship = ship(member, "New", newcomer, "LTI", null, false);
    ship(member, "Elsewhere", shipType("Cutlass Black", UUID.randomUUID()), "LTI", null, false);
    String cursor = snapshotEnd(member);

    jdbc.update("UPDATE ship_type SET scu = 12, hidden = TRUE WHERE id = ?", newcomer);

    String unchanged = emptyFeedFrom(cursor);

    jdbc.update("UPDATE ship_type SET p4k_uuid = ? WHERE id = ?", UUID.randomUUID(), newcomer);

    String arrived =
        read(relayed(get(PATH).param("cursor", unchanged)))
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].shipId").value(ship.toString()))
            .andExpect(jsonPath("$.items[0].typeStatus").value("FLIGHT_READY"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    jdbc.update("UPDATE ship_type SET p4k_uuid = ? WHERE id = ?", UUID.randomUUID(), newcomer);

    String swapped = emptyFeedFrom(JsonPath.read(arrived, "$.nextCursor"));

    jdbc.update("UPDATE ship_type SET p4k_uuid = NULL WHERE id = ?", newcomer);

    read(relayed(get(PATH).param("cursor", swapped)))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].shipId").value(ship.toString()))
        .andExpect(jsonPath("$.items[0].typeStatus").value("NOT_IN_GAME"));
  }

  @Test
  void everyPageServedCountsAsAHangarReadOfTheClient() throws Exception {
    ship(member, "Counted", shipType("Cutlass Black", UUID.randomUUID()), "LTI", null, false);
    double before = hangarReads();

    String cursor = snapshotEnd(member);
    read(relayed(get(PATH).param("cursor", cursor))).andExpect(status().isOk());

    assertThat(hangarReads() - before).isEqualTo(2.0);
  }

  @Test
  void withoutTheReadCapabilityTheFeedIsRefused() throws Exception {
    read(relayedWith(get(PATH), "exchange.connect")).andExpect(status().isForbidden());
  }

  /**
   * Reads the snapshot to its end.
   *
   * @return the feed cursor it ends with
   * @throws Exception if the request fails
   */
  private @NotNull String snapshotEnd() throws Exception {
    return snapshotEnd(member);
  }

  /**
   * Reads one member's snapshot to its end.
   *
   * @param who the member
   * @return the feed cursor it ends with
   * @throws Exception if the request fails
   */
  private @NotNull String snapshotEnd(@NotNull UUID who) throws Exception {
    String body = read(relayedFor(get(PATH), who)).andReturn().getResponse().getContentAsString();
    return JsonPath.read(body, "$.nextCursor");
  }

  /**
   * Reads the member's feed from a cursor and checks that it holds no change.
   *
   * @param cursor the feed cursor an earlier page ended with
   * @return the cursor the empty page ends with
   * @throws Exception if the request fails
   */
  private @NotNull String emptyFeedFrom(@NotNull String cursor) throws Exception {
    String body =
        read(relayed(get(PATH).param("cursor", cursor)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(0))
            .andExpect(jsonPath("$.removed.length()").value(0))
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(body, "$.nextCursor");
  }

  /**
   * Reads the type status a page gives one ship.
   *
   * @param body the page
   * @param ship the ship's id
   * @return its {@code typeStatus}, once per entry of the ship
   */
  private static @NotNull List<String> typeStatusOf(@NotNull String body, @NotNull UUID ship) {
    return JsonPath.read(body, "$.items[?(@.shipId == '" + ship + "')].typeStatus");
  }

  /**
   * Sets a ship type's concept-ship override through the catalogue's own route, with {@link #other}
   * as the administrator.
   *
   * @param shipType the ship type's id
   * @param state the override wanted
   * @param version the override counter sent
   * @throws Exception if the request fails
   */
  private void markConcept(@NotNull UUID shipType, @NotNull String state, long version)
      throws Exception {
    mockMvc
        .perform(
            put("/api/v1/ship-types/{id}/concept-override", shipType)
                .with(
                    jwt()
                        .jwt(t -> t.subject(other.toString()))
                        .authorities(
                            new SimpleGrantedAuthority("ROLE_KRT_MEMBER"),
                            new SimpleGrantedAuthority("ROLE_ADMIN")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"state\":\"" + state + "\",\"version\":" + version + "}"))
        .andExpect(status().isOk());
  }

  /**
   * Reads how many ship-feed pages the test's client was served.
   *
   * @return the count of {@code basetool_exchange_hangar_reads_total{route="ships"}}
   */
  private double hangarReads() {
    Counter counter =
        meterRegistry
            .find(ExchangeMetricNames.EXCHANGE_HANGAR_READS)
            .tag(MetricNames.TAG_CLIENT_ID, client)
            .tag(ExchangeMetricNames.TAG_ROUTE, "ships")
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
   * Inserts and commits a ship.
   *
   * @param owner the owner
   * @param name the name, or {@code null}
   * @param type the ship type
   * @param insurance the stored insurance
   * @param location the location, or {@code null}
   * @param fitted whether it is fitted
   * @return the ship's id
   */
  private @NotNull UUID ship(
      @NotNull UUID owner,
      @Nullable String name,
      @NotNull UUID type,
      @NotNull String insurance,
      @Nullable UUID location,
      boolean fitted) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO ship (id, version, name, ship_type_id, insurance, location_id, fitted, owner_id)
        VALUES (?, 0, ?, ?, ?, ?, ?, ?)
        """,
        id,
        name,
        type,
        insurance,
        location,
        fitted,
        owner);
    return id;
  }

  /**
   * Seeds an org unit named {@code Unit <id>} with the shorthand {@link #shorthand(UUID)}.
   *
   * @param kind the unit's kind
   * @return its id
   */
  private @NotNull UUID orgUnit(@NotNull String kind) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO org_unit (id, kind, name, shorthand, active,"
            + " is_profit_eligible) VALUES (?, ?, ?, ?, TRUE, FALSE)",
        id,
        kind,
        "Unit " + id,
        shorthand(id));
    orgUnits.add(id);
    return id;
  }

  /**
   * Returns the shorthand {@link #orgUnit(String)} gives a unit.
   *
   * @param id the unit's id
   * @return the shorthand
   */
  private static @NotNull String shorthand(@NotNull UUID id) {
    return "U" + id.toString().substring(0, 8);
  }

  /**
   * Seeds a ship type.
   *
   * @param name the name
   * @return its id
   */
  private @NotNull UUID shipType(@NotNull String name) {
    return shipType(name, null);
  }

  /**
   * Seeds a ship type with or without a P4K GUID.
   *
   * @param name the name before the id that makes it unique
   * @param guid the P4K GUID, or {@code null} for a type the game files do not list
   * @return the new type's id
   */
  private @NotNull UUID shipType(@NotNull String name, @Nullable UUID guid) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship_type (id, name, p4k_uuid) VALUES (?, ?, ?)", id, name + " " + id, guid);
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
   * Adds the gateway's identity and the relay headers with the read capability.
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
   * @param request the request to relay
   * @param who the member the client acts for
   * @return the same request, relayed
   */
  private @NotNull MockHttpServletRequestBuilder relayedFor(
      @NotNull MockHttpServletRequestBuilder request, @NotNull UUID who) {
    return relayedWith(request, "exchange.hangar.read", who);
  }

  /**
   * Adds the gateway's identity and the relay headers for the member.
   *
   * @param request the request
   * @param capabilities the relayed capabilities
   * @return the request
   */
  private @NotNull MockHttpServletRequestBuilder relayedWith(
      @NotNull MockHttpServletRequestBuilder request, @NotNull String capabilities) {
    return relayedWith(request, capabilities, member);
  }

  /**
   * Adds the gateway's identity and the relay headers.
   *
   * @param request the request to relay
   * @param capabilities the relayed capabilities
   * @param who the member the client acts for
   * @return the same request, relayed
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
