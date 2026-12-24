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
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipCommands;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipPatchWipe;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/**
 * Covers who hears that ships took loadouts along (REQ-LOADOUT-055). The merges are covered beside
 * their loaners.
 *
 * <p>Runs in a rolled-back transaction, so the notices are asserted as published events.
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class LostLoadoutNoticesTest {

  /** The live time of the patch wipe here, before every other test's dated ships. */
  private static final Instant WIPE_LIVE_AT = Instant.parse("2000-01-01T00:00:00Z");

  @Autowired private HangarService hangarService;
  @Autowired private ShipCommands shipCommands;
  @Autowired private HangarImportService importService;
  @Autowired private HangarUserErasure erasure;
  @Autowired private ShipPatchWipe patchWipe;
  @Autowired private LoanerRepairRun repairRun;
  @Autowired private LoanerHoldings loanerHoldings;
  @Autowired private LoanerRowRepository loanerRows;
  @Autowired private ApplicationContext context;
  @Autowired private ApplicationEvents events;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private HangarFixtures hangar;
  private ShipType gladius;
  private ShipType arrow;
  private ShipType kraken;
  private User member;

  @BeforeEach
  void seed() {
    hangar = HangarFixtures.of(context).withTag("Lost" + UUID.randomUUID());
    gladius = hangar.shipType("Gladius", true);
    arrow = hangar.shipType("Arrow", true);
    kraken = hangar.shipType("Kraken", false);
    member = hangar.user("member");
  }

  @AfterEach
  void signOut() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void aWipe_sendsOneNoticeWithEveryTypeOnce_andNoneToAMemberWhoLostNoLoadout() {
    wipeable(member, gladius, 2);
    wipeable(member, gladius, 1);
    wipeable(member, arrow, 1);
    wipeable(member, hangar.shipType("Bare", true), 0);
    User other = hangar.user("other");
    wipeable(other, arrow, 0);

    LostLoadouts.announcedAtCommit(this::wipe);

    assertThat(LostLoadouts.told(events))
        .containsExactly(
            LostLoadouts.notice(member.getId(), arrow.getName() + ", " + gladius.getName(), 4));
  }

  @Test
  void aWipedShip_andTheLoanerItGranted_shareOneNotice() {
    grantArrowForKraken();
    wipeable(member, kraken, 1);
    loanerHoldings.reconcile(List.of(member.getId()), LoanerTrigger.REVISION);
    LostLoadouts.give(jdbc, loanerOf(member), 1);

    LostLoadouts.announcedAtCommit(this::wipe);

    assertThat(LostLoadouts.told(events))
        .containsExactly(
            LostLoadouts.notice(member.getId(), arrow.getName() + ", " + kraken.getName(), 2));
  }

  @Test
  void theMembersOwnDelete_isSilent_theLoanerItEndsIncluded() {
    grantArrowForKraken();
    Ship granting = ship(member, kraken, 1);
    loanerHoldings.reconcile(List.of(member.getId()), LoanerTrigger.REVISION);
    LostLoadouts.give(jdbc, loanerOf(member), 1);
    actAs(member);

    LostLoadouts.announcedAtCommit(
        () -> hangarService.deleteShip(member.getId(), granting.getId()));
    ship(member, gladius, 1);
    LostLoadouts.announcedAtCommit(() -> hangarService.deleteAllShipsForUser(member.getId()));

    assertThat(loadoutsOf(member)).isZero();
    assertThat(LostLoadouts.told(events)).isEmpty();
  }

  @Test
  void anAdminsDelete_isAnnounced_theLoanerItEndsIncluded_butNotInTheAdminsOwnHangar() {
    grantArrowForKraken();
    Ship granting = ship(member, kraken, 0);
    loanerHoldings.reconcile(List.of(member.getId()), LoanerTrigger.REVISION);
    LostLoadouts.give(jdbc, loanerOf(member), 1);
    Ship second = ship(member, gladius, 2);
    User admin = hangar.user("admin");
    Ship adminsOwn = ship(admin, gladius, 1);
    actAs(admin);

    LostLoadouts.announcedAtCommit(() -> {
      hangarService.deleteShipByAdmin(member.getId(), granting.getId());
      hangarService.deleteShipByAdmin(member.getId(), second.getId());
      hangarService.deleteShipByAdmin(admin.getId(), adminsOwn.getId());
    });

    assertThat(LostLoadouts.told(events))
        .containsExactly(
            LostLoadouts.notice(member.getId(), arrow.getName() + ", " + gladius.getName(), 3));
  }

  @Test
  void aConnectedApplication_actsForTheMember_andIsSilent() {
    grantArrowForKraken();
    Ship granting = ship(member, kraken, 1);
    loanerHoldings.reconcile(List.of(member.getId()), LoanerTrigger.REVISION);
    LostLoadouts.give(jdbc, loanerOf(member), 1);

    LostLoadouts.announcedAtCommit(() -> {
      shipCommands.lockLoaners(member.getId());
      shipCommands.deleteShip(member.getId(), granting.getId());
      shipCommands.settleLoaners(member.getId());
    });

    assertThat(loadoutsOf(member)).isZero();
    assertThat(LostLoadouts.told(events)).isEmpty();
  }

  @Test
  void theMembersImport_isSilent_aboutTheLoanerItEnds() {
    LoanerMatrixFixture.reset(context);
    LostLoadouts.give(jdbc, strayLoaner(member), 1);
    byte[] export =
        "[{\"name\":\"%s\",\"shipname\":\"\",\"type\":\"ship\"}]"
            .formatted(gladius.getName())
            .getBytes(StandardCharsets.UTF_8);
    actAs(member);

    LostLoadouts.announcedAtCommit(() ->
        importService.importShips(
            member.getId(),
            new MockMultipartFile("file", "ships.json", "application/json", export),
            HangarImportChoicesDto.NONE));

    assertThat(loadoutsOf(member)).isZero();
    assertThat(LostLoadouts.told(events)).isEmpty();
  }

  @Test
  void anErasure_isSilent() {
    ship(member, gladius, 2);

    LostLoadouts.announcedAtCommit(() -> erasure.erase(member.getId(), UUID.randomUUID()));

    assertThat(loadoutsOf(member)).isZero();
    assertThat(LostLoadouts.told(events)).isEmpty();
  }

  @Test
  void aLoanerTheCatalogueEnds_isAnnounced_evenToTheMemberWhoStartedTheChange() {
    LoanerMatrixFixture.reset(context);
    LostLoadouts.give(jdbc, strayLoaner(member), 1);
    actAs(member);

    LostLoadouts.announcedAtCommit(
        () -> loanerHoldings.reconcile(List.of(member.getId()), LoanerTrigger.REVISION));

    assertThat(LostLoadouts.told(events))
        .containsExactly(LostLoadouts.notice(member.getId(), arrow.getName(), 1));
  }

  @Test
  void aLoanerTheRepairRunEnds_isAnnounced() {
    // Loaner rows other test classes committed would be repaired too.
    jdbc.update("DELETE FROM ship WHERE origin = 'LOANER'");
    LoanerMatrixFixture.reset(context);
    LostLoadouts.give(jdbc, strayLoaner(member), 2);

    LostLoadouts.announcedAtCommit(repairRun::repairAll);

    assertThat(LostLoadouts.told(events))
        .containsExactly(LostLoadouts.notice(member.getId(), arrow.getName(), 2));
  }

  private void wipe() {
    patchWipe.wipe(WIPE_LIVE_AT, UUID.randomUUID(), "0.1");
  }

  private void wipeable(@NotNull User owner, @NotNull ShipType type, int loadouts) {
    Ship ship = ship(owner, type, loadouts);
    jdbc.update(
        "UPDATE ship SET origin = ?, origin_locked = FALSE, created_at = ? WHERE id = ?",
        ShipOrigin.IN_GAME.name(),
        Timestamp.from(WIPE_LIVE_AT.minusSeconds(1)),
        ship.getId());
    entityManager.clear();
  }

  private @NotNull Ship ship(@NotNull User owner, @NotNull ShipType type, int loadouts) {
    Ship ship = hangar.ship(owner, type);
    entityManager.flush();
    LostLoadouts.give(jdbc, ship.getId(), loadouts);
    return ship;
  }

  private void grantArrowForKraken() {
    LoanerMatrixFixture.reset(context)
        .apply(
            new String[][] {{"Kraken", "Arrow"}},
            Map.of("Kraken", List.of(kraken), "Arrow", List.of(arrow)));
  }

  private @NotNull UUID strayLoaner(@NotNull User owner) {
    UUID id = UUID.randomUUID();
    loanerRows.insertLoaner(id, owner.getId(), arrow.getId(), null, null, "{}", Instant.now());
    return id;
  }

  private @NotNull UUID loanerOf(@NotNull User owner) {
    entityManager.flush();
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT id FROM ship WHERE owner_id = ? AND origin = 'LOANER'",
            UUID.class,
            owner.getId()));
  }

  private int loadoutsOf(@NotNull User owner) {
    entityManager.flush();
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM ship_loadout l JOIN ship s ON s.id = l.ship_id"
                + " WHERE s.owner_id = ?",
            Integer.class,
            owner.getId()));
  }

  private static void actAs(@NotNull User user) {
    SecurityContextHolder.getContext()
        .setAuthentication(
            new JwtAuthenticationToken(
                Jwt.withTokenValue("token")
                    .header("alg", "none")
                    .subject(user.getId().toString())
                    .build()));
  }
}
