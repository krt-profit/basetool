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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrants;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.PersonalDataExportSection;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * The administrators' per-pair overrides end to end against Postgres (REQ-HANGAR-038,
 * REQ-HANGAR-040, REQ-DATA-042): the effective pairs, each entry check, the flags a later revision
 * raises, the pair's own counter, the audit events, the members' loaners following at once, and the
 * ship-type merge rule.
 */
@SpringBootTest
@Transactional
class LoanerPairOverridesIntegrationTest {

  private static final String BASE = "/api/v1/catalog/admin/loaner-matrix";

  private static final String TAG = "Pairs" + UUID.randomUUID().toString().substring(0, 8);

  /** Two concept ships with their loaners. */
  private static final String[][] FIRST = {{"Kraken", "Polaris, Mole"}, {"Hull E", "Arrow"}};

  @Autowired private WebApplicationContext context;
  @Autowired private LoanerPairsService pairs;
  @Autowired private LoanerMatrixOverviewService overviews;
  @Autowired private LoanerPairOverrideShipTypeReferences mergeReferences;
  @Autowired private LoanerGrants grants;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShipRepository shipRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private List<PersonalDataExportSection> exportSections;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private NamedParameterJdbcTemplate namedJdbc;
  @Autowired private EntityManager entityManager;

  private MockMvc mockMvc;
  private LoanerMatrixFixture matrix;
  private User admin;
  private ShipType kraken;
  private ShipType hullE;
  private ShipType polaris;
  private ShipType mole;
  private ShipType arrow;
  private ShipType carrack;

  @BeforeEach
  void setUp() {
    jdbc.update("DELETE FROM loaner_pair_override");
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    matrix = LoanerMatrixFixture.reset(context);
    admin = user("pairs-admin");
    kraken = shipType("Kraken", false);
    hullE = shipType("Hull E", false);
    polaris = shipType("Polaris", true);
    mole = shipType("Mole", true);
    arrow = shipType("Arrow", true);
    carrack = shipType("Carrack", true);
  }

  @Test
  void theEffectivePairsAreTheArticlesWithoutDoNotGrantPlusGrant_andTheMembersFollowAtOnce()
      throws Exception {
    User ada = user("pairs-ada");
    ship(ada, kraken);
    applyFirst();
    assertThat(loanerTypes(ada)).containsExactlyInAnyOrder(polaris.getId(), mole.getId());

    set(kraken, mole, "DO_NOT_GRANT", null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.setting").value("DO_NOT_GRANT"))
        .andExpect(jsonPath("$.version").value(0))
        .andExpect(jsonPath("$.effect.members").value(1))
        .andExpect(jsonPath("$.effect.loanersAdded").value(0))
        .andExpect(jsonPath("$.effect.loanersRemoved").value(1));
    set(kraken, carrack, "GRANT", null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.effect.loanersAdded").value(1));

    assertThat(grants.grantedBy(List.of(kraken.getId(), hullE.getId())))
        .containsExactlyInAnyOrder(
            pair(kraken, polaris), pair(kraken, carrack), pair(hullE, arrow));
    assertThat(loanerTypes(ada)).containsExactlyInAnyOrder(polaris.getId(), carrack.getId());
    assertThat(grantedBy(ada)).containsEntry(carrack.getName(), kraken.getName());
    assertThat(auditOf("CATALOGUE_LOANER_PAIR_OVERRIDE_SET"))
        .hasSize(2)
        .first()
        .satisfies(row -> {
          assertThat(row.get("subject_label"))
              .isEqualTo(kraken.getName() + " \u2192 " + mole.getName());
          assertThat(row.get("actor_user_id")).isEqualTo(admin.getId());
          assertThat(row.get("details").toString())
              .isEqualTo(
                  "shipType="
                      + kraken.getId()
                      + " loanerType="
                      + mole.getId()
                      + " from=AUTOMATIC to=DO_NOT_GRANT members=1 loanersAdded=0"
                      + " loanersRemoved=1");
        });

    set(kraken, mole, "AUTOMATIC", 0L)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.setting").value("AUTOMATIC"))
        .andExpect(jsonPath("$.version").value(1));

    assertThat(loanerTypes(ada))
        .containsExactlyInAnyOrder(polaris.getId(), mole.getId(), carrack.getId());
    assertThat(auditOf("CATALOGUE_LOANER_PAIR_OVERRIDE_CLEARED"))
        .singleElement()
        .satisfies(row ->
            assertThat(row.get("details").toString())
                .endsWith(
                    "from=DO_NOT_GRANT to=AUTOMATIC members=1 loanersAdded=1 loanersRemoved=0"));
  }

  @Test
  void eachEntryCheckRefusesItsWrite_andAWriteThatChangesNothingRecordsNothing() throws Exception {
    applyFirst();

    refused(set(kraken, polaris, "GRANT", null), "the article grants the pair already");
    refused(set(carrack, arrow, "GRANT", null), "a flight-ready ship grants nothing");
    refused(set(kraken, hullE, "GRANT", null), "a concept ship is no loaner");
    refused(set(kraken, carrack, "DO_NOT_GRANT", null), "the article does not grant the pair");
    refused(set(kraken, kraken, "GRANT", null), "a type is no loaner of itself");
    refused(
        put(BASE + "/pairs")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body(kraken.getId(), UUID.randomUUID(), "GRANT", null)),
        "an unknown type");
    set(kraken, carrack, "AUTOMATIC", null).andExpect(status().isOk());

    assertThat(overrides()).isEmpty();
    assertThat(auditOf("CATALOGUE_LOANER_PAIR_OVERRIDE_SET")).isEmpty();
    assertThat(auditOf("CATALOGUE_LOANER_PAIR_OVERRIDE_CLEARED")).isEmpty();
  }

  @Test
  void aStaleCounterIsRefusedOnTheSamePairOnly() throws Exception {
    applyFirst();
    set(kraken, carrack, "GRANT", null).andExpect(status().isOk());

    set(kraken, carrack, "AUTOMATIC", null).andExpect(status().isConflict());
    set(kraken, carrack, "AUTOMATIC", 7L).andExpect(status().isConflict());
    set(kraken, arrow, "GRANT", null).andExpect(status().isOk());
    set(kraken, carrack, "AUTOMATIC", 0L).andExpect(status().isOk());

    assertThat(grants.grantedBy(List.of(kraken.getId())))
        .containsExactlyInAnyOrder(pair(kraken, polaris), pair(kraken, mole), pair(kraken, arrow));
  }

  @Test
  void aLaterRevisionFlagsTheOverrides_whichStay() throws Exception {
    applyFirst();
    set(hullE, carrack, "GRANT", null).andExpect(status().isOk());
    set(kraken, mole, "DO_NOT_GRANT", null).andExpect(status().isOk());

    UUID second = matrix.keep(new String[][] {{"Kraken", "Polaris"}, {"Hull E", "Arrow, Carrack"}});

    assertThat(pairOf(kraken, mole).flags())
        .containsExactly(LoanerPairFlag.NO_LONGER_APPLIES_AFTER_WAITING);
    assertThat(pairOf(hullE, carrack).flags()).isEmpty();

    matrix.mapLoaner("Carrack", carrack);
    matrix.applyPastThreshold(second);

    LoanerPairDto covered = pairOf(hullE, carrack);
    assertThat(covered.setting()).isEqualTo(LoanerPairSetting.GRANT);
    assertThat(covered.source()).isEqualTo(LoanerPairSource.OWN_ENTRY);
    assertThat(covered.flags()).containsExactly(LoanerPairFlag.COVERED_BY_ARTICLE);
    LoanerPairDto lapsed = pairOf(kraken, mole);
    assertThat(lapsed.setting()).isEqualTo(LoanerPairSetting.DO_NOT_GRANT);
    assertThat(lapsed.source()).isEqualTo(LoanerPairSource.SWITCHED_OFF);
    assertThat(lapsed.flags()).containsExactly(LoanerPairFlag.NO_LONGER_APPLIES);
    assertThat(granting(kraken).flagged()).isTrue();
    assertThat(granting(kraken).effectiveLoaners()).isEqualTo(1);
  }

  @Test
  void anOpenTextOfTheWaitingRevisionFlagsNoSwitchedOffPairItMayStillName() throws Exception {
    applyFirst();
    set(kraken, mole, "DO_NOT_GRANT", null).andExpect(status().isOk());

    matrix.keep(new String[][] {{"Kraken", "Polaris, Mole Mk II"}, {"Hull E", "Arrow"}});

    assertThat(pairOf(kraken, mole).flags())
        .as("the open Mole Mk II may still be confirmed to the Mole")
        .isEmpty();

    matrix.keep(new String[][] {{"Kraken", "Polaris"}, {"Hull E", "Arrow, Mole Mk II"}});

    assertThat(pairOf(kraken, mole).flags())
        .as("an open text of another type's row cannot name the pair")
        .containsExactly(LoanerPairFlag.NO_LONGER_APPLIES_AFTER_WAITING);
  }

  @Test
  void theWaitingRevisionsDiffNamesBesideEachRowTheOverridesItAffects() throws Exception {
    applyFirst();
    set(kraken, mole, "DO_NOT_GRANT", null).andExpect(status().isOk());
    set(hullE, carrack, "GRANT", null).andExpect(status().isOk());
    set(kraken, carrack, "GRANT", null).andExpect(status().isOk());

    matrix.keep(new String[][] {{"Kraken", "Polaris"}, {"Hull E", "Arrow, Carrack"}});
    matrix.mapLoaner("Carrack", carrack);

    LoanerMatrixPendingDto pending = Objects.requireNonNull(overviews.overview().pending());
    assertThat(pending.waiting().reason()).isEqualTo(LoanerWaitingReason.ROW_THRESHOLD);
    assertThat(affected(pending.added()))
        .as("a new row covers the Hull E's own Carrack entry, not the Kraken's")
        .containsExactly(
            Map.entry("Kraken", List.of()),
            Map.entry("Hull E", List.of(named(hullE, carrack, LoanerPairSetting.GRANT))));
    assertThat(affected(pending.dropped()))
        .as("the dropped Kraken row takes the switched-off Mole with it")
        .containsExactly(
            Map.entry("Kraken", List.of(named(kraken, mole, LoanerPairSetting.DO_NOT_GRANT))),
            Map.entry("Hull E", List.of()));
    assertThat(pending.added().get(1).overrides().getFirst().shipType().name())
        .isEqualTo(hullE.getName());
    assertThat(pending.added().get(1).overrides().getFirst().loanerType().name())
        .isEqualTo(carrack.getName());
  }

  @Test
  void aWaitingRevisionThatTouchesNoOverridesPairNamesNone() throws Exception {
    applyFirst();
    set(kraken, mole, "DO_NOT_GRANT", null).andExpect(status().isOk());
    set(kraken, carrack, "GRANT", null).andExpect(status().isOk());

    matrix.keep(new String[][] {{"Kraken", "Polaris, Mole Mk II"}, {"Hull E", "Arrow"}});

    LoanerMatrixPendingDto pending = Objects.requireNonNull(overviews.overview().pending());
    assertThat(pending.waiting().reason()).isEqualTo(LoanerWaitingReason.OPEN_TEXTS);
    assertThat(affected(pending.added()))
        .as("the new Kraken row does not name the Carrack")
        .containsExactly(Map.entry("Kraken", List.of()));
    assertThat(affected(pending.dropped()))
        .as("the open Mole Mk II may still be confirmed to the switched-off Mole")
        .containsExactly(Map.entry("Kraken", List.of()));
  }

  @Test
  void aPairWhoseLoanerStopsBeingFlightReadyRests() throws Exception {
    applyFirst();
    set(kraken, carrack, "GRANT", null).andExpect(status().isOk());

    forceConcept(carrack);
    forceConcept(arrow);

    LoanerPairDto own = pairOf(kraken, carrack);
    assertThat(own.grants()).isFalse();
    assertThat(own.flags()).containsExactly(LoanerPairFlag.LOANER_NOT_FLIGHT_READY);
    LoanerPairDto article = pairOf(hullE, arrow);
    assertThat(article.source()).isEqualTo(LoanerPairSource.ARTICLE);
    assertThat(article.setting()).isEqualTo(LoanerPairSetting.AUTOMATIC);
    assertThat(article.version()).isNull();
    assertThat(article.flags()).containsExactly(LoanerPairFlag.LOANER_NOT_FLIGHT_READY);
    assertThat(granting(hullE).effectiveLoaners()).isZero();
    assertThat(grants.grantedBy(List.of(kraken.getId(), hullE.getId())))
        .containsExactlyInAnyOrder(pair(kraken, polaris), pair(kraken, mole));
  }

  @Test
  void theTabListsEveryConceptShip_andTheTypesAnOverrideNamesAsGranting() throws Exception {
    ShipType javelin = shipType("Javelin", true);
    applyFirst();
    forceConcept(javelin);
    set(kraken, carrack, "GRANT", null).andExpect(status().isOk());

    LoanerPairsDto tab = pairs.pairs();

    assertThat(tab.grantingTypes())
        .filteredOn(entry -> entry.shipType().name().startsWith(TAG))
        .extracting(entry -> entry.shipType().id())
        .containsExactly(hullE.getId(), javelin.getId(), kraken.getId());
    assertThat(granting(javelin).pairs()).isEmpty();
    assertThat(granting(kraken).pairs())
        .extracting(entry -> entry.loanerType().id())
        .containsExactly(carrack.getId(), mole.getId(), polaris.getId());
    assertThat(pairs.grantingTypeCount()).isEqualTo(tab.grantingTypes().size());
    mockMvc
        .perform(get(BASE + "/pairs").with(asAdmin()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.grantingTypes.length()").value(tab.grantingTypes().size()));
  }

  @Test
  void aMergeMovesTheRetiredTypesOverrides_andTheSurvivorsStateWinsOnASharedPair() {
    ShipType krakenTwin = shipType("Kraken twin", false);
    ShipType retaliator = shipType("Retaliator", true);
    override(krakenTwin, carrack, LoanerPairSetting.GRANT);
    override(kraken, carrack, LoanerPairSetting.DO_NOT_GRANT);
    override(krakenTwin, arrow, LoanerPairSetting.GRANT);
    override(kraken, retaliator, LoanerPairSetting.AUTOMATIC);
    override(krakenTwin, retaliator, LoanerPairSetting.GRANT);
    override(hullE, krakenTwin, LoanerPairSetting.GRANT);
    override(krakenTwin, kraken, LoanerPairSetting.GRANT);

    assertThat(mergeReferences.referencedShipTypes(List.of(krakenTwin.getId(), mole.getId())))
        .containsExactly(krakenTwin.getId());
    int moved = mergeReferences.reassignShipType(krakenTwin.getId(), kraken.getId());
    entityManager.flush();

    assertThat(moved).isEqualTo(5);
    assertThat(overrides())
        .containsOnly(
            Map.entry(kraken.getName() + ">" + carrack.getName(), "DO_NOT_GRANT"),
            Map.entry(kraken.getName() + ">" + arrow.getName(), "GRANT"),
            Map.entry(kraken.getName() + ">" + retaliator.getName(), "GRANT"),
            Map.entry(hullE.getName() + ">" + kraken.getName(), "GRANT"));
  }

  /** Keeps the first revision and resolves every text of it, so it applies. */
  private void applyFirst() {
    matrix.keep(FIRST);
    matrix.mapShip("Kraken", kraken);
    matrix.mapShip("Hull E", hullE);
    matrix.mapLoaner("Polaris", polaris);
    matrix.mapLoaner("Mole", mole);
    matrix.mapLoaner("Arrow", arrow);
  }

  private ResultActions set(
      @NotNull ShipType ship,
      @NotNull ShipType loaner,
      @NotNull String setting,
      @Nullable Long version)
      throws Exception {
    ResultActions result =
        mockMvc.perform(
            put(BASE + "/pairs")
                .with(asAdmin())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(ship.getId(), loaner.getId(), setting, version)));
    entityManager.flush();
    entityManager.clear();
    return result;
  }

  private void refused(@NotNull ResultActions result, @NotNull String why) throws Exception {
    result
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("CATALOGUE_LOANER_PAIR_OVERRIDE_REFUSED"));
    assertThat(why).isNotBlank();
  }

  private void refused(@NotNull MockHttpServletRequestBuilder request, @NotNull String why)
      throws Exception {
    refused(mockMvc.perform(request.with(asAdmin())), why);
  }

  private static String body(
      @NotNull UUID ship, @NotNull UUID loaner, @NotNull String setting, @Nullable Long version) {
    return "{\"shipTypeId\":\""
        + ship
        + "\",\"loanerTypeId\":\""
        + loaner
        + "\",\"setting\":\""
        + setting
        + "\",\"version\":"
        + version
        + "}";
  }

  private RequestPostProcessor asAdmin() {
    return jwt()
        .jwt(builder -> builder.subject(admin.getId().toString()))
        .authorities(
            new SimpleGrantedAuthority("ROLE_KRT_MEMBER"),
            new SimpleGrantedAuthority("ROLE_ADMIN"));
  }

  private LoanerGrantingTypeDto granting(@NotNull ShipType type) {
    return pairs.pairs().grantingTypes().stream()
        .filter(entry -> entry.shipType().id().equals(type.getId()))
        .findFirst()
        .orElseThrow();
  }

  private LoanerPairDto pairOf(@NotNull ShipType ship, @NotNull ShipType loaner) {
    return granting(ship).pairs().stream()
        .filter(entry -> entry.loanerType().id().equals(loaner.getId()))
        .findFirst()
        .orElseThrow();
  }

  private void override(
      @NotNull ShipType ship, @NotNull ShipType loaner, @NotNull LoanerPairSetting setting) {
    jdbc.update(
        "INSERT INTO loaner_pair_override (id, version, ship_type_id, loaner_type_id, setting)"
            + " VALUES (?, 0, ?, ?, ?)",
        UUID.randomUUID(),
        ship.getId(),
        loaner.getId(),
        setting.name());
  }

  private Map<String, String> overrides() {
    return jdbc
        .queryForList(
            "SELECT s.name AS ship, l.name AS loaner, o.setting FROM loaner_pair_override o"
                + " JOIN ship_type s ON s.id = o.ship_type_id"
                + " JOIN ship_type l ON l.id = o.loaner_type_id WHERE s.name LIKE ?",
            TAG + " %")
        .stream()
        .collect(
            Collectors.toMap(
                row -> row.get("ship") + ">" + row.get("loaner"),
                row -> String.valueOf(row.get("setting"))));
  }

  private void forceConcept(@NotNull ShipType type) {
    shipTypeRepository.changeConceptOverrideIfVersionMatches(
        type.getId(), ConceptOverride.CONCEPT_SHIP, 0L);
    entityManager.flush();
    entityManager.clear();
  }

  private List<UUID> loanerTypes(@NotNull User owner) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT ship_type_id FROM ship WHERE owner_id = ? AND origin = 'LOANER'",
        UUID.class,
        owner.getId());
  }

  private Map<Object, Object> grantedBy(@NotNull User owner) {
    String sql =
        exportSections.stream()
            .flatMap(source -> source.sections().stream())
            .filter(section -> section.key().equals("hangarLoaners"))
            .findFirst()
            .orElseThrow()
            .sql();
    return namedJdbc.queryForList(sql, Map.of("userId", owner.getId())).stream()
        .collect(
            Collectors.toMap(
                row -> row.get("loaner_type"),
                row -> Objects.requireNonNullElse(row.get("granted_by"), "")));
  }

  private List<Map<String, Object>> auditOf(@NotNull String type) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT subject_id, subject_label, actor_user_id, details FROM audit_event"
            + " WHERE event_type = ? AND subject_label LIKE ? ORDER BY occurred_at",
        type,
        TAG + "%");
  }

  private static LoanerPair pair(@NotNull ShipType ship, @NotNull ShipType loaner) {
    return new LoanerPair(ship.getId(), loaner.getId());
  }

  /**
   * Reads each row of one side of the diff box as its ship text with the overrides named beside it.
   *
   * @param rows the added or the dropped rows
   * @return the ship texts in order, each with its overrides as granting type, loaner type, setting
   */
  private static List<Map.Entry<String, List<String>>> affected(
      @NotNull List<LoanerDiffRowDto> rows) {
    return rows.stream()
        .map(row ->
            Map.entry(
                row.text().shipText(),
                row.overrides().stream()
                    .map(entry ->
                        entry.shipType().id()
                            + ">"
                            + entry.loanerType().id()
                            + ":"
                            + entry.setting())
                    .toList()))
        .toList();
  }

  private static String named(
      @NotNull ShipType ship, @NotNull ShipType loaner, @NotNull LoanerPairSetting setting) {
    return ship.getId() + ">" + loaner.getId() + ":" + setting;
  }

  private User user(@NotNull String name) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(name + "-" + UUID.randomUUID());
    return userRepository.saveAndFlush(user);
  }

  private ShipType shipType(@NotNull String name, boolean withGuid) {
    ShipType type = new ShipType();
    type.setName(TAG + " " + name);
    type.setP4kUuid(withGuid ? UUID.randomUUID() : null);
    return shipTypeRepository.saveAndFlush(type);
  }

  private Ship ship(@NotNull User owner, @NotNull ShipType type) {
    Ship ship = new Ship();
    ship.setName("Private name " + UUID.randomUUID());
    ship.setShipType(type);
    ship.setInsurance("LTI");
    ship.setOwner(owner);
    ship.setOrigin(ShipOrigin.PLEDGE);
    return shipRepository.saveAndFlush(ship);
  }
}
