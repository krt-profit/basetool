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
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * The column „Loaner" of {@code /ship-data} against Postgres (REQ-ADMIN-001): a member reads the
 * pairs that grant now, in both directions and without marks; an administrator reads every pair of
 * the tab „Paare" with its mark; hidden types count, and no article text leaves the backend.
 */
@SpringBootTest
@Transactional
class ShipDataLoanerPairsIntegrationTest {

  private static final String ROUTE = "/api/v1/ship-types/loaner-pairs";

  private static final String TAG = "ShipData" + UUID.randomUUID().toString().substring(0, 8);

  /** Two concept ships with their loaners, as the article writes them. */
  private static final String[][] ARTICLE = {{"Kraken", "Polaris, Mole"}, {"Hull E", "Arrow"}};

  @Autowired private WebApplicationContext context;
  @Autowired private LoanerMatrixParser parser;
  @Autowired private LoanerMatrixRevisions revisions;
  @Autowired private LoanerMatrixTextRepository texts;
  @Autowired private LoanerTextMappings mappings;
  @Autowired private LoanerMatrixApplications applications;
  @Autowired private LoanerPairsService pairs;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;

  private MockMvc mockMvc;
  private ShipType kraken;
  private ShipType hullE;
  private ShipType polaris;
  private ShipType mole;
  private ShipType arrow;
  private ShipType carrack;

  @BeforeEach
  void setUp() {
    jdbc.update("DELETE FROM loaner_pair_override");
    jdbc.update("DELETE FROM loaner_matrix_text");
    jdbc.update("DELETE FROM loaner_matrix_revision");
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    kraken = shipType("Kraken", false, false);
    hullE = shipType("Hull E", false, false);
    polaris = shipType("Polaris", true, true);
    mole = shipType("Mole", true, false);
    arrow = shipType("Arrow", true, false);
    carrack = shipType("Carrack", true, false);
    LoanerMatrixFixture matrix =
        new LoanerMatrixFixture(parser, revisions, texts, mappings, applications, entityManager);
    matrix.keep(ARTICLE);
    matrix.mapShip("Kraken", kraken);
    matrix.mapShip("Hull E", hullE);
    matrix.mapLoaner("Polaris", polaris);
    matrix.mapLoaner("Mole", mole);
    matrix.mapLoaner("Arrow", arrow);
    override(kraken, mole, LoanerPairSetting.DO_NOT_GRANT);
    override(kraken, carrack, LoanerPairSetting.GRANT);
    forceConcept(arrow);
  }

  @Test
  void aMemberReadsOnlyThePairsThatGrantNow_hiddenTypesIncluded_withoutMarks() {
    assertThat(tagged(pairs.shipDataPairs(false)))
        .extracting(
            pair -> pair.shipType().id(),
            pair -> pair.loanerType().id(),
            ShipTypeLoanerPairDto::mark)
        .containsExactlyInAnyOrder(
            tuple(kraken.getId(), polaris.getId(), null),
            tuple(kraken.getId(), carrack.getId(), null));
  }

  @Test
  void anAdministratorReadsEveryPairOfTheTabPaare_eachWithItsMark() {
    assertThat(tagged(pairs.shipDataPairs(true)))
        .extracting(
            pair -> pair.shipType().id(),
            pair -> pair.loanerType().id(),
            ShipTypeLoanerPairDto::mark)
        .containsExactlyInAnyOrder(
            tuple(kraken.getId(), polaris.getId(), LoanerPairMark.ARTICLE),
            tuple(kraken.getId(), carrack.getId(), LoanerPairMark.OWN_ENTRY),
            tuple(kraken.getId(), mole.getId(), LoanerPairMark.SWITCHED_OFF),
            tuple(hullE.getId(), arrow.getId(), LoanerPairMark.RESTING));
  }

  @Test
  void theRouteShapesTheReadByTheCallersRole_andCarriesNoArticleText() throws Exception {
    mockMvc
        .perform(get(ROUTE).with(as("ROLE_KRT_MEMBER")))
        .andExpect(status().isOk())
        .andExpect(jsonPath(byLoaner(mole)).value(empty()))
        .andExpect(jsonPath(byLoaner(polaris) + ".mark").value(contains(Matchers.nullValue())))
        .andExpect(jsonPath(byLoaner(polaris) + ".shipType.name").value(contains(kraken.getName())))
        .andExpect(content().string(Matchers.not(Matchers.containsString("\"Polaris, Mole\""))));
    mockMvc
        .perform(get(ROUTE).with(as("ROLE_ADMIN")))
        .andExpect(status().isOk())
        .andExpect(jsonPath(byLoaner(mole) + ".mark").value(contains("SWITCHED_OFF")))
        .andExpect(jsonPath(byLoaner(arrow) + ".mark").value(contains("RESTING")));
  }

  /**
   * Keeps the pairs of this test's own ship types.
   *
   * @param read the pairs the service read
   * @return those whose granting type is one of this test's
   */
  private static List<ShipTypeLoanerPairDto> tagged(@NotNull List<ShipTypeLoanerPairDto> read) {
    return read.stream().filter(pair -> pair.shipType().name().startsWith(TAG)).toList();
  }

  private static String byLoaner(@NotNull ShipType loaner) {
    return "$[?(@.loanerType.id == '" + loaner.getId() + "')]";
  }

  private static RequestPostProcessor as(@NotNull String role) {
    return jwt()
        .jwt(builder -> builder.subject(UUID.randomUUID().toString()))
        .authorities(
            new SimpleGrantedAuthority("ROLE_KRT_MEMBER"), new SimpleGrantedAuthority(role));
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

  private void forceConcept(@NotNull ShipType type) {
    shipTypeRepository.changeConceptOverrideIfVersionMatches(
        type.getId(), ConceptOverride.CONCEPT_SHIP, 0L);
    entityManager.flush();
    entityManager.clear();
  }

  private ShipType shipType(@NotNull String name, boolean withGuid, boolean hidden) {
    ShipType type = new ShipType();
    type.setName(TAG + " " + name);
    type.setP4kUuid(withGuid ? UUID.randomUUID() : null);
    type.setHidden(hidden);
    return shipTypeRepository.saveAndFlush(type);
  }
}
