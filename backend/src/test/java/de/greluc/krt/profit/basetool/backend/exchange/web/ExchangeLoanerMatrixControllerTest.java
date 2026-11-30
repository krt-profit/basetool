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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixApplications;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFixture;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixParser;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixRevisions;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixTextRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerPairsService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerTextMappings;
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
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.EntityManager;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * The loaner matrix relayed from the ingest gateway (REQ-XCH-059): {@code items} holds the pairs
 * the Basetool grants, as members see them on {@code /ship-data}, and {@code possibleLoaners} every
 * resolved pair of the applied revision, both grouped by granting type and sorted by name. Runs in
 * a rolled-back transaction on a matrix of its own.
 */
@SpringBootTest
@Transactional
class ExchangeLoanerMatrixControllerTest {

  private static final String PATH = "/api/v1/exchange/loaner-matrix";
  private static final String SCHEMA = "loaner-matrix.schema.json";
  private static final String GATEWAY = "55555555-5555-5555-5555-555555555555";
  private static final String KEY = "Km9_" + "m".repeat(39);
  private static final String TAG = "Matrix" + UUID.randomUUID().toString().substring(0, 8);

  /** The longest name the catalogue stores for a ship type. */
  private static final int STORED_NAME = 255;

  /** The longest name the published {@code item-ref} schema allows. */
  private static final int PUBLISHED_NAME = 200;

  @Autowired private WebApplicationContext context;
  @Autowired private LoanerMatrixParser parser;
  @Autowired private LoanerMatrixRevisions revisions;
  @Autowired private LoanerMatrixTextRepository texts;
  @Autowired private LoanerTextMappings mappings;
  @Autowired private LoanerMatrixApplications applications;
  @Autowired private LoanerPairsService pairsService;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private ExchangeClientRepository clientRepository;
  @Autowired private ExchangeSettingsRepository settingsRepository;
  @Autowired private MeterRegistry meterRegistry;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;

  private MockMvc mockMvc;
  private LoanerMatrixFixture matrix;
  private UUID member;
  private String client;

  @BeforeEach
  void setUp() {
    jdbc.update("DELETE FROM loaner_pair_override");
    jdbc.update("DELETE FROM loaner_matrix_text");
    jdbc.update("DELETE FROM loaner_matrix_revision");
    mockMvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(context.getBean(FilterChainProxy.class))
            .build();
    matrix =
        new LoanerMatrixFixture(parser, revisions, texts, mappings, applications, entityManager);
    member = member().getId();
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
    settings.setEnabled(true);
    settingsRepository.saveAndFlush(settings);
  }

  @Test
  void itemsAreTheEffectivePairsAndPossibleLoanersEveryResolvedPairOfTheAppliedRevision()
      throws Exception {
    ShipType kraken = shipType("Kraken", false);
    ShipType hullE = shipType("Hull E", false);
    ShipType mustang = shipType("Mustang", true);
    ShipType polaris = shipType("Polaris", true);
    ShipType mole = shipType("Mole", true);
    ShipType arrow = shipType("Arrow", true);
    ShipType cutter = shipType("Cutter", true);
    ShipType carrack = shipType("Carrack", true);
    matrix.keep(
        new String[][] {{"Kraken", "Polaris, Mole"}, {"Hull E", "Arrow"}, {"Mustang", "Cutter"}});
    matrix.mapShip("Kraken", kraken);
    matrix.mapShip("Hull E", hullE);
    matrix.mapShip("Mustang", mustang);
    matrix.mapLoaner("Polaris", polaris);
    matrix.mapLoaner("Mole", mole);
    matrix.mapLoaner("Arrow", arrow);
    matrix.mapLoaner("Cutter", cutter);
    override(kraken, mole, "DO_NOT_GRANT");
    override(kraken, carrack, "GRANT");
    jdbc.update("UPDATE ship_type SET p4k_deleted_at = now() WHERE id = ?", arrow.getId());
    jdbc.update(
        "UPDATE ship_type SET hidden = TRUE WHERE id IN (?, ?)", kraken.getId(), polaris.getId());
    entityManager.clear();

    String body =
        read(relayed("exchange.hangar.read"))
            .andExpect(status().isOk())
            .andExpect(header().doesNotExist(HttpHeaders.ETAG))
            .andReturn()
            .getResponse()
            .getContentAsString();

    ExchangePublishedSchemas.assertMatches(SCHEMA, body, PATH);
    assertThat(JsonPath.<Map<String, Object>>read(body, "$"))
        .as("no stamp and no source per pair")
        .containsOnlyKeys("items", "possibleLoaners");
    assertThat(JsonPath.<List<String>>read(body, "$.items[*].shipType.bt"))
        .as("the switched-off, resting and flight-ready rows grant nothing; hidden types do")
        .containsExactly(kraken.getId().toString());
    assertThat(JsonPath.<List<String>>read(body, "$.items[0].loaners[*].bt"))
        .containsExactly(carrack.getId().toString(), polaris.getId().toString());
    assertThat(JsonPath.<String>read(body, "$.items[0].shipType.name")).isEqualTo(TAG + " Kraken");
    assertThat(JsonPath.<List<Map<String, Object>>>read(body, "$.items[*]"))
        .allSatisfy(entry -> assertThat(entry).containsOnlyKeys("shipType", "loaners"));
    assertThat(
            pairsService.shipDataPairs(false).stream()
                .map(pair -> pair.shipType().id() + ">" + pair.loanerType().id())
                .toList())
        .as("exactly the pairs a member sees on /ship-data")
        .containsExactlyInAnyOrder(
            kraken.getId() + ">" + carrack.getId(), kraken.getId() + ">" + polaris.getId());

    assertThat(JsonPath.<List<String>>read(body, "$.possibleLoaners[*].shipType.bt"))
        .as("every resolved pair, the flight-ready row included, no override applied")
        .containsExactly(
            hullE.getId().toString(), kraken.getId().toString(), mustang.getId().toString());
    assertThat(JsonPath.<List<String>>read(body, "$.possibleLoaners[0].loaners[*].bt"))
        .containsExactly(arrow.getId().toString());
    assertThat(JsonPath.<List<String>>read(body, "$.possibleLoaners[1].loaners[*].bt"))
        .containsExactly(mole.getId().toString(), polaris.getId().toString());
    assertThat(JsonPath.<List<String>>read(body, "$.possibleLoaners[2].loaners[*].bt"))
        .containsExactly(cutter.getId().toString());
  }

  @Test
  void bothLevelsAreSortedByNameIgnoringCase() throws Exception {
    ShipType kraken = shipType("Kraken", false);
    ShipType hull = shipType("hull e", false);
    ShipType gamma = shipType("Gamma", true);
    ShipType beta = shipType("beta", true);
    ShipType alpha = shipType("Alpha", true);
    matrix.keep(new String[][] {{"Kraken", "Gamma, beta, Alpha"}, {"Hull", "Gamma"}});
    matrix.mapShip("Kraken", kraken);
    matrix.mapShip("Hull", hull);
    matrix.mapLoaner("Gamma", gamma);
    matrix.mapLoaner("beta", beta);
    matrix.mapLoaner("Alpha", alpha);

    String body = answer();

    for (String list : List.of("items", "possibleLoaners")) {
      assertThat(JsonPath.<List<String>>read(body, "$." + list + "[*].shipType.bt"))
          .as(list)
          .containsExactly(hull.getId().toString(), kraken.getId().toString());
      assertThat(JsonPath.<List<String>>read(body, "$." + list + "[1].loaners[*].bt"))
          .as(list)
          .containsExactly(
              alpha.getId().toString(), beta.getId().toString(), gamma.getId().toString());
    }
  }

  @Test
  void aNameLongerThanTheContractAllowsIsCutToIt() throws Exception {
    int filler = STORED_NAME - TAG.length() - 1;
    ShipType granting = shipType("K".repeat(filler), false);
    ShipType loaner = shipType("P".repeat(filler), true);
    matrix.keep(new String[][] {{"Long", "Polaris"}});
    matrix.mapShip("Long", granting);
    matrix.mapLoaner("Polaris", loaner);

    String body = answer();

    ExchangePublishedSchemas.assertMatches(SCHEMA, body, PATH);
    assertThat(granting.getName()).hasSize(STORED_NAME);
    for (String list : List.of("items", "possibleLoaners")) {
      assertThat(JsonPath.<String>read(body, "$." + list + "[0].shipType.name"))
          .isEqualTo(TAG + " " + "K".repeat(PUBLISHED_NAME - TAG.length() - 1));
      assertThat(JsonPath.<String>read(body, "$." + list + "[0].loaners[0].name"))
          .isEqualTo(TAG + " " + "P".repeat(PUBLISHED_NAME - TAG.length() - 1));
    }
  }

  @Test
  void beforeTheFirstAppliedRevisionBothListsAreEmpty() throws Exception {
    String body = answer();

    ExchangePublishedSchemas.assertMatches(SCHEMA, body, PATH);
    assertThat(JsonPath.<List<Object>>read(body, "$.items")).isEmpty();
    assertThat(JsonPath.<List<Object>>read(body, "$.possibleLoaners")).isEmpty();
  }

  @Test
  void everyReadCountsAsAHangarReadOfTheMatrixRoute() throws Exception {
    double before = matrixReads();

    answer();
    answer();

    assertThat(matrixReads() - before).isEqualTo(2.0);
  }

  @Test
  void withoutTheHangarReadCapabilityTheMatrixIsRefused() throws Exception {
    read(relayed("exchange.connect,exchange.hangar.write")).andExpect(status().isForbidden());
  }

  /**
   * Reads the matrix with the hangar read capability.
   *
   * @return the answer's body
   * @throws Exception if the request fails
   */
  private @NotNull String answer() throws Exception {
    return read(relayed("exchange.hangar.read"))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  /**
   * Reads how many matrix reads the test's client was served.
   *
   * @return the count of {@code basetool_exchange_hangar_reads_total{route="loaner_matrix"}}
   */
  private double matrixReads() {
    Counter counter =
        meterRegistry
            .find(ExchangeMetricNames.EXCHANGE_HANGAR_READS)
            .tag(MetricNames.TAG_CLIENT_ID, client)
            .tag(ExchangeMetricNames.TAG_ROUTE, "loaner_matrix")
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
  private @NotNull ResultActions read(@NotNull MockHttpServletRequestBuilder request)
      throws Exception {
    return mockMvc.perform(request);
  }

  /**
   * Builds the gateway's relayed read of the matrix for the member.
   *
   * @param capabilities the relayed capabilities
   * @return the request
   */
  private @NotNull MockHttpServletRequestBuilder relayed(@NotNull String capabilities) {
    return get(PATH)
        .with(jwt().jwt(t -> t.subject(GATEWAY).claim("azp", "test-ingest-gateway")))
        .header(ActingMemberHeader.ON_BEHALF_OF_HEADER, member.toString())
        .header(ActingMemberHeader.EXCHANGE_CLIENT_HEADER, client)
        .header(ActingMemberHeader.EXCHANGE_CAPABILITIES_HEADER, capabilities)
        .header(ActingMemberHeader.EXCHANGE_INSTALLATION_HEADER, KEY);
  }

  /**
   * Stores an administrator's override of one pair.
   *
   * @param ship the granting type
   * @param loaner the loaner type
   * @param setting {@code GRANT} or {@code DO_NOT_GRANT}
   */
  private void override(@NotNull ShipType ship, @NotNull ShipType loaner, @NotNull String setting) {
    jdbc.update(
        "INSERT INTO loaner_pair_override (id, version, ship_type_id, loaner_type_id, setting)"
            + " VALUES (?, 0, ?, ?, ?)",
        UUID.randomUUID(),
        ship.getId(),
        loaner.getId(),
        setting);
  }

  /**
   * Seeds a ship type named after the test.
   *
   * @param name the name after the test's tag
   * @param withGuid whether it holds a P4K GUID, a flight-ready game type; without one, a type the
   *     matrix lists as granting is a concept ship
   * @return the type
   */
  private @NotNull ShipType shipType(@NotNull String name, boolean withGuid) {
    ShipType type = new ShipType();
    type.setName(TAG + " " + name);
    type.setP4kUuid(withGuid ? UUID.randomUUID() : null);
    return shipTypeRepository.saveAndFlush(type);
  }

  /**
   * Seeds the member the client acts for.
   *
   * @return the member
   */
  private @NotNull User member() {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername("matrix-member-" + UUID.randomUUID());
    user.setApprovalStatus(ApprovalStatus.ACTIVE);
    user.setInKeycloak(true);
    user.setRoles(new HashSet<>(Set.of(roleRepository.findByCode(Roles.KRT_MEMBER).orElseThrow())));
    return userRepository.saveAndFlush(user);
  }
}
