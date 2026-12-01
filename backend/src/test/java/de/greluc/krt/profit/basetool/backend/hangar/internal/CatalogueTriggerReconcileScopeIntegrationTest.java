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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFixture;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * The members a catalogue trigger reconciles against Postgres (REQ-HANGAR-036): the owners of a
 * ship of a concept type whose loaners the trigger changed, and nobody when it changed none. A
 * member the trigger leaves alone keeps even a drifted loaner, which only the daily repair run
 * ends.
 *
 * <p>Runs in a rolled-back transaction.
 */
@SpringBootTest
@Transactional
class CatalogueTriggerReconcileScopeIntegrationTest {

  private static final String TAG = "LnrScope" + UUID.randomUUID().toString().substring(0, 6);

  /** Two rows of concept ships and one of a game ship. */
  private static final String[][] MATRIX = {
    {"Kraken", "Polaris, Mole"}, {"Hull D, E", "Hull C"}, {"Mustang", "Arrow"}
  };

  @Autowired private ApplicationContext context;
  @Autowired private LoanerRowRepository loanerRows;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;

  private LoanerMatrixFixture matrix;
  private ShipType kraken;
  private ShipType hullD;
  private ShipType hullE;
  private ShipType mustang;
  private ShipType polaris;
  private ShipType mole;
  private ShipType hullC;
  private ShipType arrow;
  private User ada;
  private User bob;

  @BeforeEach
  void setUp() {
    matrix = LoanerMatrixFixture.reset(context);
    HangarFixtures seed = HangarFixtures.of(context).withTag(TAG);
    kraken = seed.shipType("Kraken", false);
    hullD = seed.shipType("Hull D", false);
    hullE = seed.shipType("Hull E", false);
    mustang = seed.shipType("Mustang", true);
    polaris = seed.shipType("Polaris", true);
    mole = seed.shipType("Mole", true);
    hullC = seed.shipType("Hull C", true);
    arrow = seed.shipType("Arrow", true);
    ada = seed.user("ada");
    seed.ship(ada, kraken);
    bob = seed.user("bob");
    seed.ship(bob, hullD);
    matrix.apply(
        MATRIX,
        Map.of(
            "Kraken", List.of(kraken),
            "Hull D, E", List.of(hullD, hullE),
            "Mustang", List.of(mustang),
            "Polaris", List.of(polaris),
            "Mole", List.of(mole),
            "Hull C", List.of(hullC),
            "Arrow", List.of(arrow)));
    assertThat(loanerTypes(ada)).containsExactlyInAnyOrder(polaris.getId(), mole.getId());
    assertThat(loanerTypes(bob)).containsExactly(hullC.getId());
  }

  @Test
  void aTriggerThatChangesOneConceptTypeReconcilesOnlyTheOwnersOfThatType() {
    drift(bob);

    matrix.ignoreLoaner("Polaris");

    assertThat(loanerTypes(ada))
        .as("the Kraken grants the Polaris no longer")
        .containsExactly(mole.getId());
    assertThat(loanerTypes(bob))
        .as("Bob holds no Kraken, so the mapping leaves his drifted Arrow to the repair run")
        .containsExactlyInAnyOrder(hullC.getId(), arrow.getId());
    assertThat(reconciledBy(bob, "MAPPING")).isZero();
  }

  @Test
  void aTriggerThatChangesNoConceptTypeReconcilesNobody() {
    drift(ada);

    matrix.mapLoaner("Arrow", mole);

    assertThat(loanerTypes(ada))
        .as("the Mustang is a game ship, so its row grants nothing either way")
        .containsExactlyInAnyOrder(polaris.getId(), mole.getId(), arrow.getId());
    assertThat(reconciledBy(ada, "MAPPING")).isZero();
  }

  /**
   * Gives the member an Arrow loaner no ship of theirs grants, a difference no trigger made.
   *
   * @param member the member
   */
  private void drift(@NotNull User member) {
    loanerRows.insertLoaner(
        UUID.randomUUID(), member.getId(), arrow.getId(), null, null, "{}", Instant.now());
    entityManager.flush();
    entityManager.clear();
  }

  private List<UUID> loanerTypes(@NotNull User member) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT ship_type_id FROM ship WHERE owner_id = ? AND origin = 'LOANER'",
        UUID.class,
        member.getId());
  }

  private int reconciledBy(@NotNull User member, @NotNull String trigger) {
    entityManager.flush();
    Integer count =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM audit_event WHERE event_type = 'HANGAR_LOANERS_RECONCILED'"
                + " AND target_user_id = ? AND details LIKE ?",
            Integer.class,
            member.getId(),
            "trigger=" + trigger + " %");
    return count == null ? 0 : count;
  }
}
