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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrants;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeItemRefDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoanerDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoanerMatrixDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeShipDto;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * The loaner family of the sandbox seed against the migrated schema (REQ-XCH-029, REQ-XCH-058,
 * REQ-XCH-059): the applied revision grants Sandbox Loaner Fighter through Sandbox Concept Cruiser
 * and nothing through the flight-ready Sandbox Hauler, whose row the loaner matrix lists as a
 * possible loaner only, and {@code sandbox-member} holds the loaner in the loaner feed, granted by
 * the concept type and never in the ship feed, as the scenarios of the sandbox page say. The seed
 * runs in the test's transaction and is rolled back afterwards.
 */
@SpringBootTest
@Transactional
class SandboxSeedLoanerTest {

  private static final UUID MEMBER = UUID.fromString("5a4d0000-0000-4000-8000-000000000001");
  private static final String LOANER = "5a4d0000-0000-4000-8000-000000002104";
  private static final UUID CONCEPT_TYPE = UUID.fromString("5a4d0000-0000-4000-8000-000000001303");
  private static final UUID HAULER_TYPE = UUID.fromString("5a4d0000-0000-4000-8000-000000001301");
  private static final UUID LOANER_TYPE = UUID.fromString("5a4d0000-0000-4000-8000-000000001304");
  private static final ExchangeCaller CALLER =
      new ExchangeCaller(MEMBER, "sandbox-client", "sandbox-seed-test");

  @Autowired private JdbcTemplate jdbc;
  @Autowired private LoanerGrants grants;
  @Autowired private ExchangeLoanerFeedService loanerFeed;
  @Autowired private ExchangeShipFeedService shipFeed;
  @Autowired private ExchangeLoanerMatrixService loanerMatrix;

  @BeforeEach
  void applySeed() throws IOException {
    SandboxSeedScript.apply(jdbc);
  }

  @Test
  void theAppliedRevisionGrantsTheLoanerThroughTheConceptTypeOnly() {
    assertThat(grants.grantedBy(List.of(CONCEPT_TYPE)))
        .containsExactly(new LoanerPair(CONCEPT_TYPE, LOANER_TYPE));
    assertThat(grants.grantedBy(List.of(HAULER_TYPE)))
        .as("a row of a flight-ready ship grants nothing")
        .isEmpty();
  }

  @Test
  void theMemberHoldsTheLoanerInTheLoanerFeedGrantedByTheConceptType() {
    List<ExchangeLoanerDto> loaners = loanerFeed.page(CALLER, null, 50).items();

    assertThat(loaners)
        .singleElement()
        .satisfies(loaner -> {
          assertThat(loaner.loanerId()).isEqualTo(LOANER);
          assertThat(loaner.shipType().bt()).isEqualTo(LOANER_TYPE.toString());
          assertThat(loaner.shipType().name()).isEqualTo("Sandbox Loaner Fighter");
          assertThat(loaner.grantedBy())
              .extracting(ExchangeItemRefDto::name)
              .containsExactly("Sandbox Concept Cruiser");
          assertThat(loaner.hidden()).isFalse();
          assertThat(loaner.orgUnit()).isNotNull();
        });
    assertThat(shipFeed.page(CALLER, null, 50).items())
        .extracting(ExchangeShipDto::shipId)
        .doesNotContain(LOANER);
  }

  @Test
  void theMatrixGrantsThroughTheConceptTypeAndListsTheHaulerRowAsAPossibleLoanerOnly() {
    ExchangeLoanerMatrixDto matrix = loanerMatrix.matrix(CALLER);

    assertThat(matrix.items())
        .singleElement()
        .satisfies(entry -> {
          assertThat(entry.shipType().name()).isEqualTo("Sandbox Concept Cruiser");
          assertThat(entry.loaners())
              .extracting(ExchangeItemRefDto::name)
              .containsExactly("Sandbox Loaner Fighter");
        });
    assertThat(matrix.possibleLoaners())
        .extracting(entry -> entry.shipType().name())
        .containsExactly("Sandbox Concept Cruiser", "Sandbox Hauler");
    assertThat(matrix.possibleLoaners())
        .allSatisfy(entry ->
            assertThat(entry.loaners())
                .extracting(ExchangeItemRefDto::bt)
                .containsExactly(LOANER_TYPE.toString()));
  }

  @Test
  void withTheConceptMarkLiftedTheMatrixGrantsNothingAndKeepsItsPossibleLoaners() {
    jdbc.update(
        "UPDATE ship_type SET concept_override = 'FLIGHT_READY' WHERE id = ?", CONCEPT_TYPE);

    ExchangeLoanerMatrixDto matrix = loanerMatrix.matrix(CALLER);

    assertThat(matrix.items()).isEmpty();
    assertThat(matrix.possibleLoaners()).hasSize(2);
  }

  @Test
  void aSecondRunOfTheSeedChangesNothing() throws IOException {
    SandboxSeedScript.apply(jdbc);

    assertThat(loanerFeed.page(CALLER, null, 50).items()).hasSize(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM loaner_matrix_application WHERE revision_id = ?",
                Integer.class,
                UUID.fromString("5a4d0000-0000-4000-8000-000000002401")))
        .isEqualTo(1);
  }
}
