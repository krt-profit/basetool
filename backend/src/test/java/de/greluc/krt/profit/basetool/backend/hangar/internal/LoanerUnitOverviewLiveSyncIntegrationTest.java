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

import static de.greluc.krt.profit.basetool.backend.support.HangarFixtures.ownedBy;
import static de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures.persistedSquadron;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.LoanerCatalogueSnapshot;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kLoanerSettlement;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kLoanerSettlementFixtures;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixFixture;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * The rooms a catalogue trigger refreshes against Postgres (REQ-HANGAR-013, REQ-HANGAR-042): for
 * the unit overview the room of every unit where a loaner came or went, of every unit holding a
 * concept ship whose grants the trigger changed, which its box „Nicht flugbereit" names, and the
 * all-units room, while a unit the trigger leaves alone hears nothing; and the own hangar of a
 * member whose kept loaner changed its granting types. The daily repair run, which makes up for a
 * failed settlement, refreshes the units of a repaired member's concept ships.
 *
 * <p>Runs in a rolled-back transaction, so the frames are asserted as they are handed to the
 * publisher for the commit.
 */
@SpringBootTest
@Transactional
class LoanerUnitOverviewLiveSyncIntegrationTest {

  private static final String TAG = "LnrRooms" + UUID.randomUUID().toString().substring(0, 6);

  /** A concept ship granting two loaners, a grouped concept ship granting one, a game ship. */
  private static final String[][] MATRIX = {
    {"Kraken", "Polaris, Mole"}, {"Hull D, E", "Hull C"}, {"Mustang", "Arrow"}
  };

  @Autowired private ApplicationContext context;
  @Autowired private SquadronRepository squadronRepository;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private P4kLoanerSettlement settlement;
  @Autowired private LoanerRepairRun repairRun;

  @MockitoSpyBean private LiveSyncPublisher publisher;

  private LoanerMatrixFixture matrix;
  private HangarFixtures seed;
  private ShipType kraken;
  private ShipType hullD;
  private ShipType hullE;
  private ShipType mustang;
  private ShipType polaris;
  private ShipType mole;
  private ShipType hullC;
  private ShipType arrow;
  private ShipType odin;
  private OrgUnit krakenUnit;
  private OrgUnit hullUnit;
  private OrgUnit odinUnit;
  private OrgUnit arrowUnit;
  private User ada;
  private User bob;

  @BeforeEach
  void setUp() {
    matrix = LoanerMatrixFixture.reset(context);
    seed = HangarFixtures.of(context).withTag(TAG);
    kraken = seed.shipType("Kraken", false);
    hullD = seed.shipType("Hull D", false);
    hullE = seed.shipType("Hull E", false);
    mustang = seed.shipType("Mustang", true);
    polaris = seed.shipType("Polaris", true);
    mole = seed.shipType("Mole", true);
    hullC = seed.shipType("Hull C", true);
    arrow = seed.shipType("Arrow", true);
    odin = seed.shipType("Odin", false);
    jdbc.update(
        "UPDATE ship_type SET concept_override = 'CONCEPT_SHIP' WHERE id = ?", odin.getId());
    krakenUnit = persistedSquadron(squadronRepository, TAG + "-K", null);
    hullUnit = persistedSquadron(squadronRepository, TAG + "-H", null);
    odinUnit = persistedSquadron(squadronRepository, TAG + "-O", null);
    arrowUnit = persistedSquadron(squadronRepository, TAG + "-A", null);
    ada = seed.user("ada");
    seed.ship(ada, kraken, ownedBy(krakenUnit));
    bob = seed.user("bob");
    seed.ship(bob, hullD, ownedBy(hullUnit));
    seed.ship(seed.user("carol"), odin, ownedBy(odinUnit));
    seed.ship(seed.user("dave"), arrow, ownedBy(arrowUnit));
  }

  @Test
  void aRevisionAppliedRefreshesTheUnitsOfItsLoanersAndOfTheConceptShipsItRegrants() {
    applyMatrix();

    assertThat(rooms())
        .contains(
            room(krakenUnit),
            room(hullUnit),
            LiveSyncTopic.global(LiveSyncTopicClass.HANGAR_UNITS).canonical())
        .as("a unit holding neither a concept ship nor a changed loaner")
        .doesNotContain(room(arrowUnit))
        .as("the Odin, a concept ship by its override, grants nothing before and after")
        .doesNotContain(room(odinUnit));
  }

  @Test
  void aMappingThatEndsALoanerRefreshesTheLoanersOwnUnit() {
    applyMatrix();
    entityManager.flush();
    jdbc.update(
        "UPDATE ship SET owning_org_unit_id = ? WHERE owner_id = ? AND origin = 'LOANER'",
        arrowUnit.getId(),
        bob.getId());
    entityManager.clear();
    clearInvocations(publisher);

    matrix.ignoreLoaner("Hull C");

    assertThat(rooms())
        .as("Bob's Hull C left the unit it was moved to")
        .contains(room(arrowUnit), room(hullUnit))
        .as("the Odin's grants stay as they were")
        .doesNotContain(room(odinUnit));
  }

  @Test
  void aMappingThatChangesWhatAHeldConceptShipGrantsRefreshesItsUnitBeyondItsLoaners() {
    OrgUnit pairUnit = persistedSquadron(squadronRepository, TAG + "-P", null);
    User frank = seed.user("frank");
    seed.ship(frank, hullE, ownedBy(pairUnit));
    applyMatrix();
    entityManager.flush();
    jdbc.update(
        "UPDATE ship SET owning_org_unit_id = NULL WHERE owner_id = ? AND origin = 'LOANER'",
        frank.getId());
    entityManager.clear();
    clearInvocations(publisher);

    matrix.ignoreLoaner("Hull C");

    assertThat(rooms())
        .as("Frank's Hull E grants the Hull C no longer; his ended loaner was in no unit")
        .contains(room(pairUnit));
  }

  @Test
  void aMappingThatChangesNoGrantRefreshesNoUnitOverview() {
    applyMatrix();
    entityManager.flush();
    entityManager.clear();
    clearInvocations(publisher);

    matrix.mapLoaner("Arrow", mole);

    assertThat(rooms())
        .as("the Mustang is a game ship, so its row grants nothing either way")
        .doesNotContain(room(krakenUnit), room(hullUnit), room(odinUnit), room(arrowUnit));
  }

  @Test
  void aRepairAfterAFailedSettlementRefreshesTheUnitsOfTheRepairedMembersConceptShips() {
    applyMatrix();
    entityManager.flush();
    jdbc.update(
        "UPDATE ship SET owning_org_unit_id = NULL WHERE owner_id = ? AND origin = 'LOANER'",
        ada.getId());
    LoanerCatalogueSnapshot before = settlement.beforeApply();
    jdbc.update("UPDATE ship_type SET p4k_deleted_at = now() WHERE id = ?", polaris.getId());
    entityManager.clear();
    P4kLoanerSettlementFixtures.failing(context).afterApply(UUID.randomUUID(), TAG, before);
    clearInvocations(publisher);

    repairRun.repairAll();

    assertThat(rooms())
        .as("Ada's Kraken grants the Polaris no longer; her ended loaner was in no unit")
        .contains(room(krakenUnit));
  }

  @Test
  void aTriggerThatOnlyChangesWhichTypesGrantAKeptLoanerRefreshesTheMembersHangar() {
    User erin = seed.user("erin");
    seed.ship(erin, kraken, ownedBy(krakenUnit));
    seed.ship(erin, hullE, ownedBy(hullUnit));
    applyMatrix();
    entityManager.flush();
    entityManager.clear();
    clearInvocations(publisher);

    matrix.mapShip("Hull D, E", hullD, hullE, kraken);

    assertThat(rooms())
        .as("Erin keeps her Hull C, now granted by the Kraken as well")
        .contains(LiveSyncTopic.of(LiveSyncTopicClass.HANGAR_OWN, erin.getId()).canonical());
  }

  /** Keeps the revision and resolves every text of it, so it applies. */
  private void applyMatrix() {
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
  }

  /**
   * Reads the canonical rooms the publisher was handed the section {@code ships} for.
   *
   * @return the rooms, in order and with repeats
   */
  private List<String> rooms() {
    ArgumentCaptor<LiveSyncTopic> topics = ArgumentCaptor.forClass(LiveSyncTopic.class);
    verify(publisher, atLeast(0))
        .publishAfterCommit(topics.capture(), eq(List.of(HangarUnitLiveSync.SHIPS)));
    return topics.getAllValues().stream().map(LiveSyncTopic::canonical).toList();
  }

  private static String room(@NotNull OrgUnit unit) {
    return "hangar-unit:" + unit.getId();
  }
}
