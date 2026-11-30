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
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeMetricNames;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCapability;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClient;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientStatus;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeJournalEntry;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeJournalRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSettings;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSettingsRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.KnownExchangeClients;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.kernel.UuidArrayLiteral;
import de.greluc.krt.profit.basetool.backend.livesync.api.LivesyncMetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.ActingMemberHeader;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.support.TestPlaces;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * A client's loaner changes, relayed from the ingest gateway (REQ-XCH-060): an {@code update} of
 * the location, fitted mark and unit through the Hangar's loaner edit, a {@code hide} or {@code
 * show} of the member's mark, the refusals by what an id names, the mass-change guard counting
 * hides, the journal and the member's undo. Writes commit, because the undo judges the change log
 * of finished transactions.
 */
@SpringBootTest
class ExchangeLoanerWriteControllerTest {

  private static final String PATH = "/api/v1/exchange/me/loaners/changes";
  private static final String GATEWAY = "55555555-5555-5555-5555-555555555555";
  private static final String KEY = "Lw9_" + "w".repeat(39);

  @Autowired private WebApplicationContext context;
  @Autowired private UserRepository userRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private ExchangeClientRepository clientRepository;
  @Autowired private ExchangeSettingsRepository settingsRepository;
  @Autowired private ExchangeJournalRepository journalRepository;
  @Autowired private KnownExchangeClients knownClients;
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
  private final List<UUID> missions = new ArrayList<>();

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    member = user("loaner-writer").getId();
    other = user("loaner-other").getId();
    client = "vk-" + UUID.randomUUID().toString().substring(0, 8);
    ExchangeClient registered = new ExchangeClient();
    registered.setClientId(client);
    registered.setDisplayName("VerseKit");
    registered.setStatus(ExchangeClientStatus.ACTIVE);
    registered.setCapabilities(
        EnumSet.of(
            ExchangeCapability.CONNECT,
            ExchangeCapability.HANGAR_READ,
            ExchangeCapability.HANGAR_WRITE));
    clientRepository.saveAndFlush(registered);
    knownClients.invalidate();
    ExchangeSettings settings =
        settingsRepository.findById(ExchangeSettings.SINGLETON_ID).orElseThrow();
    wasEnabled = settings.isEnabled();
    settings.setEnabled(true);
    settingsRepository.saveAndFlush(settings);
  }

  @AfterEach
  void tearDown() {
    jdbc.update("DELETE FROM exchange_client WHERE client_id = ?", client);
    missions.forEach(id -> jdbc.update("DELETE FROM mission_unit WHERE mission_id = ?", id));
    missions.forEach(id -> jdbc.update("DELETE FROM mission WHERE id = ?", id));
    for (UUID id : List.of(member, other)) {
      jdbc.update("DELETE FROM hangar_loaner_hidden WHERE owner_id = ?", id);
      jdbc.update("DELETE FROM ship WHERE owner_id = ?", id);
      jdbc.update("DELETE FROM user_roles WHERE user_id = ?", id);
      jdbc.update("DELETE FROM app_user WHERE id = ?", id);
    }
    orgUnits.forEach(
        id -> jdbc.update("DELETE FROM org_unit_membership WHERE org_unit_id = ?", id));
    orgUnits.forEach(id -> jdbc.update("DELETE FROM org_unit WHERE id = ?", id));
    shipTypes.forEach(id -> jdbc.update("DELETE FROM ship_type WHERE id = ?", id));
    locations.forEach(id -> TestPlaces.deleteLocation(jdbc, id));
    ExchangeSettings settings =
        settingsRepository.findById(ExchangeSettings.SINGLETON_ID).orElseThrow();
    settings.setEnabled(wasEnabled);
    settingsRepository.saveAndFlush(settings);
  }

  @Test
  void anUpdateWritesTheLocationAsSentAndKeepsAnAbsentFittedMark() throws Exception {
    UUID area18 = location("Area18");
    UUID lorville = location("Lorville");
    UUID loaner = loaner(member, shipType("Polaris"), area18, true);
    double framesBefore = frames();

    change(ops(update(loaner, 0, "{\"name\":\"" + name(lorville) + "\"}", null)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(1))
        .andExpect(jsonPath("$.detachedFromMissions").value(0))
        .andExpect(jsonPath("$.loanersAdded").doesNotExist());

    assertThat(locationOf(loaner)).isEqualTo(lorville);
    assertThat(column("fitted", loaner, Boolean.class)).isTrue();
    assertThat(column("version", loaner, Long.class)).isEqualTo(1L);
    assertThat(audit("HANGAR_SHIP_UPDATED", loaner))
        .containsExactly("changed=location loaner=true");
    assertThat(frames()).isEqualTo(framesBefore + 1);

    change(ops(update(loaner, 1, null, null))).andExpect(jsonPath("$.applied").value(1));
    assertThat(locationOf(loaner)).as("an absent location clears it").isNull();

    change(ops(update(loaner, 2, null, false))).andExpect(jsonPath("$.applied").value(1));
    change(ops(update(loaner, 3, null, false))).andExpect(jsonPath("$.unchanged").value(1));
    assertThat(column("fitted", loaner, Boolean.class)).isFalse();
    assertThat(journal())
        .extracting(entry -> entry.getAction().name() + " " + entry.isRemoval())
        .containsExactly("LOANER_UPDATE false", "LOANER_UPDATE false", "LOANER_UPDATE false");
  }

  @Test
  void anUpdateMovesTheUnitBehindItsCounterWithoutMovingTheVersion() throws Exception {
    UUID squadron = orgUnit();
    UUID foreign = orgUnit();
    joins(squadron);
    UUID loaner = loaner(member, shipType("Polaris"), null, false);
    UUID second = loaner(member, shipType("Mole"), null, false);
    jdbc.update("UPDATE ship SET owning_org_unit_version = 2 WHERE id = ?", second);

    change(
            ops(
                inUnit(update(loaner, 0, null, null), "\"" + foreign + "\"", 0L),
                inUnit(update(second, 0, null, null), "\"" + squadron + "\"", 1L),
                inUnit(update(loaner, 0, null, null), "\"" + squadron + "\"", 0L)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(1))
        .andExpect(jsonPath("$.results[0].reason").value("ORG_UNIT_NOT_ALLOWED"))
        .andExpect(jsonPath("$.results[1].reason").value("ORG_UNIT_VERSION_CONFLICT"));

    assertThat(column("owning_org_unit_id", loaner, UUID.class)).isEqualTo(squadron);
    assertThat(column("owning_org_unit_version", loaner, Long.class)).isEqualTo(1L);
    assertThat(column("version", loaner, Long.class)).isZero();
    assertThat(audit("HANGAR_SHIP_ORG_UNIT_CHANGED", loaner)).hasSize(1);

    change(ops(inUnit(update(loaner, 0, null, null), "\"" + squadron + "\"", 1L)))
        .andExpect(jsonPath("$.unchanged").value(1));
  }

  @Test
  void aStaleVersionAnUnknownPlaceAndASecondOpOnTheSameLoanerAreRejected() throws Exception {
    UUID loaner = loaner(member, shipType("Polaris"), null, false);
    UUID mole = loaner(member, shipType("Mole"), null, false);

    change(
            ops(
                update(loaner, 4, null, true),
                update(mole, 0, "{\"name\":\"Nowhere " + UUID.randomUUID() + "\"}", null),
                hide(mole),
                update(mole, 0, null, true),
                show(mole)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(1))
        .andExpect(jsonPath("$.results[0].reason").value("VERSION_CONFLICT"))
        .andExpect(jsonPath("$.results[1].reason").value("LOCATION_UNKNOWN"))
        .andExpect(jsonPath("$.results[2].index").value(3))
        .andExpect(jsonPath("$.results[2].reason").value("VERSION_CONFLICT"))
        .andExpect(jsonPath("$.results[3].index").value(4))
        .andExpect(jsonPath("$.results[3].reason").value("VERSION_CONFLICT"));

    assertThat(column("fitted", loaner, Boolean.class)).isFalse();
    assertThat(column("fitted", mole, Boolean.class)).isFalse();
    assertThat(hiddenTypes())
        .as("the hide applied, the later ops on the loaner did not")
        .hasSize(1);
  }

  @Test
  void anUpdateWithoutItsVersionIsABadRequest() throws Exception {
    UUID loaner = loaner(member, shipType("Polaris"), null, false);

    change(ops("{\"op\":\"update\",\"loanerId\":\"" + loaner + "\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void hideAndShowSetAndClearTheMarkAndAnUnchangedMarkWritesNothing() throws Exception {
    UUID polaris = shipType("Polaris");
    UUID loaner = loaner(member, polaris, null, false);

    change(ops(hide(loaner))).andExpect(jsonPath("$.applied").value(1));
    change(ops(hide(loaner))).andExpect(jsonPath("$.unchanged").value(1));
    assertThat(hiddenTypes()).containsExactly(polaris);
    assertThat(audit("HANGAR_LOANER_VISIBILITY_CHANGED", polaris))
        .containsExactly("hidden=true detachedUnits=0");

    change(ops(show(loaner))).andExpect(jsonPath("$.applied").value(1));
    change(ops(show(loaner))).andExpect(jsonPath("$.unchanged").value(1));
    assertThat(hiddenTypes()).isEmpty();
    assertThat(journal())
        .extracting(entry -> entry.getAction().name() + " " + entry.isRemoval())
        .containsExactly("LOANER_HIDE true", "LOANER_SHOW false");
  }

  @Test
  void hidingAnAssignedLoanerReleasesItsUnitAndADryRunReportsNone() throws Exception {
    UUID loaner = loaner(member, shipType("Polaris"), null, false);
    UUID unit = missionUnit(mission(), loaner);

    change("{\"dryRun\":true,\"ops\":[" + hide(loaner) + "]}")
        .andExpect(jsonPath("$.applied").value(1))
        .andExpect(jsonPath("$.detachedFromMissions").value(0));
    assertThat(shipOfUnit(unit)).isEqualTo(loaner);
    assertThat(hiddenTypes()).isEmpty();
    assertThat(journal()).isEmpty();

    change(ops(hide(loaner)))
        .andExpect(jsonPath("$.applied").value(1))
        .andExpect(jsonPath("$.detachedFromMissions").value(1));
    assertThat(shipOfUnit(unit)).isNull();
  }

  @Test
  void anIdThatNamesNoHeldLoanerIsRefusedByWhatItNames() throws Exception {
    UUID polaris = shipType("Polaris");
    UUID own = ship(member, polaris);
    UUID theirs = loaner(other, polaris, null, false);
    UUID ended = loaner(member, shipType("Mole"), null, false);
    jdbc.update("DELETE FROM ship WHERE id = ?", ended);

    change(
            ops(
                hide(own),
                hide(theirs),
                update(UUID.randomUUID(), 0, null, true),
                "{\"op\":\"show\",\"loanerId\":\"not-a-loaner\"}",
                update(ended, 0, null, true),
                "{\"op\":\"show\",\"loanerId\":\"" + ended + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(0))
        .andExpect(jsonPath("$.results[0].result").value("rejected"))
        .andExpect(jsonPath("$.results[0].reason").value("IS_SHIP"))
        .andExpect(jsonPath("$.results[1].result").value("unmatched"))
        .andExpect(jsonPath("$.results[1].reason").value("UNMATCHED"))
        .andExpect(jsonPath("$.results[2].result").value("unmatched"))
        .andExpect(jsonPath("$.results[3].result").value("unmatched"))
        .andExpect(jsonPath("$.results[4].result").value("rejected"))
        .andExpect(jsonPath("$.results[4].reason").value("REMOVED_ELSEWHERE"))
        .andExpect(jsonPath("$.results[5].reason").value("REMOVED_ELSEWHERE"));

    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM hangar_loaner_hidden WHERE owner_id IN (?, ?)",
                Integer.class,
                member,
                other))
        .isZero();
  }

  @Test
  void theGuardCountsHidesAgainstTheShownLoanersAndNeverAnUpdate() throws Exception {
    List<UUID> loaners =
        IntStream.range(0, 6)
            .mapToObj(i -> loaner(member, shipType("Loaner " + i), null, false))
            .toList();
    String hides =
        loaners.subList(0, 5).stream()
            .map(ExchangeLoanerWriteControllerTest::hide)
            .collect(Collectors.joining(","));
    String updates =
        loaners.subList(0, 5).stream()
            .map(id -> update(id, 0, null, true))
            .collect(Collectors.joining(","));

    change("{\"ops\":[" + hides + "]}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("MASS_CHANGE_CONFIRMATION_REQUIRED"));
    assertThat(hiddenTypes()).isEmpty();

    change("{\"ops\":[" + updates + "]}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(5));
    assertThat(writes("held")).isEqualTo(1.0);
    assertThat(writes("applied")).isEqualTo(5.0);
  }

  @Test
  void theUndoPutsALoanerBackAndSkipsOneChangedAfterwardsOrNoLongerHeld() throws Exception {
    UUID area18 = location("Area18");
    UUID lorville = location("Lorville");
    UUID squadron = orgUnit();
    joins(squadron);
    UUID edited = loaner(member, shipType("Polaris"), area18, true);
    UUID hidden = loaner(member, shipType("Mole"), null, false);
    UUID touchedInWeb = loaner(member, shipType("Hull C"), null, false);
    UUID ended = loaner(member, shipType("Vulture"), null, false);
    change(
            ops(
                inUnit(
                    update(edited, 0, "{\"name\":\"" + name(lorville) + "\"}", false),
                    "\"" + squadron + "\"",
                    0L),
                hide(hidden),
                update(touchedInWeb, 0, null, true),
                hide(ended)))
        .andExpect(jsonPath("$.applied").value(4));
    jdbc.update("UPDATE ship SET fitted = FALSE, version = version + 1 WHERE id = ?", touchedInWeb);
    jdbc.update("DELETE FROM ship WHERE id = ?", ended);

    undo()
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.restored").value(2))
        .andExpect(jsonPath("$.skipped.length()").value(2))
        .andExpect(
            jsonPath("$.skipped[?(@.label =~ /Hull C.*/)].reason").value("CHANGED_AFTERWARDS"))
        .andExpect(jsonPath("$.skipped[?(@.label =~ /Vulture.*/)].reason").value("GONE"))
        .andExpect(jsonPath("$.skipped[*].resource").value(everyItem(is("LOANER"))));

    assertThat(locationOf(edited)).isEqualTo(area18);
    assertThat(column("fitted", edited, Boolean.class)).isTrue();
    assertThat(column("owning_org_unit_id", edited, UUID.class)).isNull();
    assertThat(hiddenTypes())
        .as("the hidden loaner is shown, the ended one's mark stays")
        .hasSize(1);
    assertThat(column("fitted", touchedInWeb, Boolean.class)).isFalse();
  }

  @Test
  void aRewriteOfTheGrantingTypesLeavesTheUndoPossible() throws Exception {
    UUID loaner = loaner(member, shipType("Polaris"), null, false);
    change(ops(hide(loaner))).andExpect(jsonPath("$.applied").value(1));
    jdbc.update(
        "UPDATE ship SET loaner_granting_types = CAST(? AS uuid[]) WHERE id = ?",
        UuidArrayLiteral.of(List.of(shipType("Kraken"))),
        loaner);

    undo()
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.restored").value(1))
        .andExpect(jsonPath("$.skipped.length()").value(0));

    assertThat(hiddenTypes()).isEmpty();
  }

  @Test
  void withoutTheWriteCapabilityTheChangeIsRefused() throws Exception {
    UUID loaner = loaner(member, shipType("Polaris"), null, false);

    mockMvc
        .perform(
            relayed(post(PATH), "exchange.hangar.read")
                .contentType(MediaType.APPLICATION_JSON)
                .content(ops(hide(loaner))))
        .andExpect(status().isForbidden());
  }

  private static @NotNull String ops(@NotNull String... ops) {
    return "{\"ops\":[" + String.join(",", ops) + "]}";
  }

  /**
   * Builds one update op.
   *
   * @param loaner the loaner
   * @param version the version
   * @param location the location as JSON, or {@code null} to leave it out
   * @param fitted the fitted mark, or {@code null} to leave it out
   * @return the op as JSON
   */
  private static @NotNull String update(
      @NotNull UUID loaner, long version, @Nullable String location, @Nullable Boolean fitted) {
    StringBuilder op =
        new StringBuilder("{\"op\":\"update\",\"loanerId\":\"" + loaner + "\",\"version\":")
            .append(version);
    if (location != null) {
      op.append(",\"location\":").append(location);
    }
    if (fitted != null) {
      op.append(",\"fitted\":").append(fitted);
    }
    return op.append('}').toString();
  }

  private static @NotNull String hide(@NotNull UUID loaner) {
    return "{\"op\":\"hide\",\"loanerId\":\"" + loaner + "\"}";
  }

  private static @NotNull String show(@NotNull UUID loaner) {
    return "{\"op\":\"show\",\"loanerId\":\"" + loaner + "\"}";
  }

  /**
   * Adds an org unit and its counter to an update op.
   *
   * @param op the update as JSON
   * @param orgUnit the unit as JSON
   * @param orgUnitVersion the counter
   * @return the op as JSON
   */
  private static @NotNull String inUnit(
      @NotNull String op, @NotNull String orgUnit, long orgUnitVersion) {
    return op.substring(0, op.length() - 1)
        + ",\"orgUnit\":"
        + orgUnit
        + ",\"orgUnitVersion\":"
        + orgUnitVersion
        + "}";
  }

  private ResultActions change(@NotNull String json) throws Exception {
    return mockMvc.perform(
        relayed(post(PATH), "exchange.hangar.write")
            .contentType(MediaType.APPLICATION_JSON)
            .content(json));
  }

  /**
   * Adds the gateway's identity and the relay headers.
   *
   * @param request the request
   * @param capabilities the relayed capabilities
   * @return the request
   */
  private @NotNull MockHttpServletRequestBuilder relayed(
      @NotNull MockHttpServletRequestBuilder request, @NotNull String capabilities) {
    return request
        .with(jwt().jwt(t -> t.subject(GATEWAY).claim("azp", "test-ingest-gateway")))
        .header(ActingMemberHeader.ON_BEHALF_OF_HEADER, member.toString())
        .header(ActingMemberHeader.EXCHANGE_CLIENT_HEADER, client)
        .header(ActingMemberHeader.EXCHANGE_CAPABILITIES_HEADER, capabilities)
        .header(ActingMemberHeader.EXCHANGE_INSTALLATION_HEADER, KEY);
  }

  /**
   * Undoes the member's writes of the client of the last hour from „Verbundene Anwendungen".
   *
   * @return the undo's response
   * @throws Exception when the request cannot be performed
   */
  private ResultActions undo() throws Exception {
    return mockMvc.perform(
        post("/api/v1/connected-apps/" + client + "/undo")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"since\":\"" + Instant.now().minus(1, ChronoUnit.HOURS) + "\"}")
            .with(jwt().jwt(t -> t.subject(member.toString()).claim("azp", "basetool-frontend"))));
  }

  private @NotNull List<ExchangeJournalEntry> journal() {
    return journalRepository.findAllByUserIdOrderByRecordedAtAsc(member);
  }

  private @NotNull List<UUID> hiddenTypes() {
    return jdbc.queryForList(
        "SELECT ship_type_id FROM hangar_loaner_hidden WHERE owner_id = ?", UUID.class, member);
  }

  /**
   * Reads the details of the audit events of a type about a subject.
   *
   * @param type the event type
   * @param subject the subject
   * @return each event's details as {@code key=value} pairs in stored order
   */
  private @NotNull List<String> audit(@NotNull String type, @NotNull UUID subject) {
    return jdbc
        .queryForList(
            "SELECT details FROM audit_event WHERE event_type = ? AND subject_id = ?"
                + " ORDER BY occurred_at",
            String.class,
            type,
            subject)
        .stream()
        .map(details -> details == null ? "" : details)
        .toList();
  }

  private @Nullable UUID locationOf(@NotNull UUID ship) {
    return column("location_id", ship, UUID.class);
  }

  private <T> @Nullable T column(@NotNull String name, @NotNull UUID ship, @NotNull Class<T> type) {
    return jdbc.queryForObject("SELECT " + name + " FROM ship WHERE id = ?", type, ship);
  }

  private @Nullable UUID shipOfUnit(@NotNull UUID unit) {
    return jdbc.queryForObject("SELECT ship_id FROM mission_unit WHERE id = ?", UUID.class, unit);
  }

  private double frames() {
    Counter counter =
        meterRegistry
            .find(LivesyncMetricNames.LIVESYNC_PUBLISH_ACCEPTED)
            .tag(LivesyncMetricNames.TAG_TOPIC_CLASS, "hangar_own")
            .counter();
    return counter == null ? 0 : counter.count();
  }

  private double writes(@NotNull String outcome) {
    Counter counter =
        meterRegistry
            .find(ExchangeMetricNames.EXCHANGE_WRITES)
            .tag(MetricNames.TAG_CLIENT_ID, client)
            .tag(ExchangeMetricNames.TAG_RESOURCE, "loaner")
            .tag(MetricNames.TAG_OUTCOME, outcome)
            .counter();
    return counter == null ? 0 : counter.count();
  }

  private @NotNull User user(@NotNull String prefix) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(prefix + "-" + UUID.randomUUID());
    user.setApprovalStatus(ApprovalStatus.ACTIVE);
    user.setInKeycloak(true);
    user.setRoles(new HashSet<>(Set.of(roleRepository.findByCode(Roles.KRT_MEMBER).orElseThrow())));
    return userRepository.saveAndFlush(user);
  }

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
   * Inserts a loaner row, as the reconciler keeps one.
   *
   * @param owner the member holding it
   * @param type the loaner type
   * @param location the location, or {@code null}
   * @param fitted whether it is fitted
   * @return its id
   */
  private @NotNull UUID loaner(
      @NotNull UUID owner, @NotNull UUID type, @Nullable UUID location, boolean fitted) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship (id, version, ship_type_id, location_id, fitted, owner_id,"
            + " owning_org_unit_version, origin, origin_locked)"
            + " VALUES (?, 0, ?, ?, ?, ?, 0, 'LOANER', FALSE)",
        id,
        type,
        location,
        fitted,
        owner);
    return id;
  }

  private @NotNull UUID shipType(@NotNull String name) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship_type (id, name, p4k_uuid) VALUES (?, ?, ?)",
        id,
        name + " " + id,
        UUID.randomUUID());
    shipTypes.add(id);
    return id;
  }

  private @NotNull UUID location(@NotNull String name) {
    UUID id = UUID.randomUUID();
    TestPlaces.insertLocation(jdbc, id, name + " " + id);
    locations.add(id);
    return id;
  }

  private @NotNull String name(@NotNull UUID location) {
    return Objects.requireNonNull(
        jdbc.queryForObject("SELECT name FROM location WHERE id = ?", String.class, location));
  }

  private @NotNull UUID orgUnit() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO org_unit (id, kind, name, shorthand, active, is_profit_eligible)"
            + " VALUES (?, 'SQUADRON', ?, ?, TRUE, FALSE)",
        id,
        "Unit " + id,
        "U" + id.toString().substring(0, 6));
    orgUnits.add(id);
    return id;
  }

  private void joins(@NotNull UUID orgUnit) {
    jdbc.update(
        "INSERT INTO org_unit_membership (user_id, org_unit_id) VALUES (?, ?)", member, orgUnit);
  }

  private @NotNull UUID mission() {
    UUID id = UUID.randomUUID();
    jdbc.update("INSERT INTO mission (id, name, version) VALUES (?, ?, 0)", id, "Op " + id);
    missions.add(id);
    return id;
  }

  private @NotNull UUID missionUnit(@NotNull UUID mission, @NotNull UUID ship) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO mission_unit (id, mission_id, ship_id, name, high_value_unit, version)"
            + " VALUES (?, ?, ?, 'Alpha', false, 0)",
        id,
        mission,
        ship);
    return id;
  }
}
