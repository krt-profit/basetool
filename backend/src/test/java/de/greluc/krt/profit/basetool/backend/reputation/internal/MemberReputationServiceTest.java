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

package de.greluc.krt.profit.basetool.backend.reputation.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.FactionReputation;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ReputationContext;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ReputationScope;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ReputationStanding;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;

/** Covers the reading and writing of the standings members record (REQ-REP-001…004). */
@SpringBootTest
@Transactional
class MemberReputationServiceTest {

  private static final UUID MEMBER = UUID.fromString("7e5b0000-0000-4000-8000-0000000000a1");
  private static final UUID OTHER = UUID.fromString("7e5b0000-0000-4000-8000-0000000000a2");

  @Autowired private MemberReputationService service;
  @Autowired private MemberReputationRepository repository;
  @Autowired private ApplicationContext context;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private ReputationFixtures fixtures;
  private ReputationStanding neutral;
  private ReputationStanding friendly;
  private ReputationScope primary;
  private ReputationScope partlyNamed;
  private ReputationScope earned;
  private FactionReputation faction;
  private FactionReputation stamped;
  private FactionReputation unnamed;

  @BeforeEach
  void seed() {
    fixtures = ReputationFixtures.of(context);
    fixtures.user(MEMBER);
    fixtures.user(OTHER);
    neutral = fixtures.standing("Neutral");
    friendly = fixtures.standing("Friendly");
    ReputationStanding placeholder = fixtures.standing(null);
    primary = fixtures.scope("Rep Test Primary", neutral, friendly);
    partlyNamed = fixtures.scope("Rep Test Partly Named", neutral, placeholder);
    earned = fixtures.scope("Rep Test Earned", neutral, friendly);
    ReputationContext reputationContext =
        fixtures.context(List.of(primary.getId(), partlyNamed.getId()));
    faction =
        fixtures.faction(
            "Rep Test Guild", reputationContext, List.of(earned.getId(), primary.getId()));
    stamped = fixtures.faction("Rep Test Stamped", reputationContext, List.of());
    stamped.setP4kDeletedAt(Instant.now());
    unnamed = fixtures.faction(null, reputationContext, List.of());
    entityManager.flush();
  }

  @Test
  void view_showsAFactionsContextScopesThenItsEarnedOnes_andLeavesOutIncompleteLadders() {
    MemberReputationResponse view = service.view(MEMBER);

    List<UUID> listed = view.factions().stream().map(MemberReputationFactionDto::id).toList();
    assertThat(listed).contains(faction.getId()).doesNotContain(stamped.getId(), unnamed.getId());
    MemberReputationFactionDto guild = shown(view, faction.getId());
    assertThat(guild.scopes())
        .extracting(MemberReputationScopeDto::id)
        .containsExactly(primary.getId(), earned.getId());
    assertThat(guild.scopes().getFirst().standings())
        .extracting(MemberReputationStandingDto::name)
        .containsExactly("Neutral", "Friendly");
    assertThat(guild.scopes()).allSatisfy(scope -> assertThat(scope.entry()).isNull());
  }

  @Test
  void view_listsALadderLowestFirst_whenTheGameListsItHighestFirst() {
    ReputationStanding best = fixtures.standing("Very Best Customer", 999);
    ReputationStanding good = fixtures.standing("Very Good Customer", 340);
    ReputationStanding fresh = fixtures.standing("New Customer", 0);
    ReputationScope barter = fixtures.scope("Rep Test Barter", best, good, fresh);
    FactionReputation emporium =
        fixtures.faction("Rep Test Emporium", fixtures.context(List.of(barter.getId())), List.of());
    entityManager.flush();

    MemberReputationScopeDto scope =
        shown(service.view(MEMBER), emporium.getId()).scopes().getFirst();

    assertThat(scope.standings())
        .extracting(MemberReputationStandingDto::name)
        .containsExactly("New Customer", "Very Good Customer", "Very Best Customer");
  }

  @Test
  void set_storesTheStanding_whichTheMembersViewShowsWithItsVersionAndTime() {
    MemberReputationEntryDto stored = set(MEMBER, primary, friendly, null);

    MemberReputationScopeDto shown =
        shown(service.view(MEMBER), faction.getId()).scopes().getFirst();
    assertThat(shown.entry()).isEqualTo(stored);
    assertThat(stored.standingId()).isEqualTo(friendly.getId());
    assertThat(stored.updatedAt()).isNotNull();
    assertThat(shown(service.view(OTHER), faction.getId()).scopes().getFirst().entry()).isNull();
  }

  @Test
  void set_changesTheStanding_withTheVersionLastSeen_andAuditsBothWrites() {
    MemberReputationEntryDto first = set(MEMBER, primary, neutral, null);

    MemberReputationEntryDto second = set(MEMBER, primary, friendly, first.version());

    assertThat(second.version()).isGreaterThan(first.version());
    UUID rowId = onlyRow(MEMBER).getId();
    entityManager.flush();
    List<Map<String, Object>> audits =
        jdbc.queryForList(
            "SELECT event_type, target_user_id, details FROM audit_event WHERE subject_id = ?",
            rowId);
    assertThat(audits)
        .extracting(row -> row.get("event_type"))
        .containsExactly("REPUTATION_STANDING_SET", "REPUTATION_STANDING_SET");
    assertThat(audits).allSatisfy(row -> assertThat(row.get("target_user_id")).isEqualTo(MEMBER));
    assertThat(audits)
        .anySatisfy(row ->
            assertThat(row.get("details").toString())
                .contains("standing=" + friendly.getId(), "previous=" + neutral.getId()));
  }

  @Test
  void set_keepingTheStanding_changesNothing() {
    MemberReputationEntryDto first = set(MEMBER, primary, neutral, null);

    MemberReputationEntryDto again = set(MEMBER, primary, neutral, first.version());

    assertThat(again).isEqualTo(first);
    assertThat(auditCount(onlyRow(MEMBER).getId())).isEqualTo(1);
  }

  @Test
  void set_withAStaleVersion_orWithoutOneOverAStoredStanding_orWithOneOverNone_conflicts() {
    MemberReputationEntryDto first = set(MEMBER, primary, neutral, null);
    set(MEMBER, primary, friendly, first.version());

    assertThatThrownBy(() -> set(MEMBER, primary, neutral, first.version()))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThatThrownBy(() -> set(MEMBER, primary, neutral, null))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThatThrownBy(() -> set(MEMBER, earned, neutral, 0L))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
  }

  @Test
  void standingsInTwoScopes_areWrittenIndependently() {
    MemberReputationEntryDto inPrimary = set(MEMBER, primary, neutral, null);
    set(MEMBER, earned, friendly, null);

    set(MEMBER, primary, friendly, inPrimary.version());

    assertThat(repository.findByUserId(MEMBER))
        .extracting(MemberReputation::getStandingId)
        .containsOnly(friendly.getId());
  }

  @Test
  void set_refusesAStandingOffTheLadder_aScopeTheFactionDoesNotShow_andAFactionNotShown() {
    ReputationStanding foreign = fixtures.standing("Revered");

    assertThatThrownBy(() -> set(MEMBER, primary, foreign, null))
        .isInstanceOf(BadRequestException.class);
    assertThatThrownBy(() -> set(MEMBER, partlyNamed, neutral, null))
        .isInstanceOf(NotFoundException.class);
    assertThatThrownBy(() ->
            service.set(
                MEMBER,
                stamped.getId(),
                primary.getId(),
                new MemberReputationSetRequest(neutral.getId(), null)))
        .isInstanceOf(NotFoundException.class);
    assertThat(repository.findByUserId(MEMBER)).isEmpty();
  }

  @Test
  void clear_removesTheStanding_andAuditsIt_whileAStaleVersionConflicts() {
    MemberReputationEntryDto first = set(MEMBER, primary, neutral, null);
    MemberReputationEntryDto second = set(MEMBER, primary, friendly, first.version());
    UUID rowId = onlyRow(MEMBER).getId();

    assertThatThrownBy(
            () -> service.clear(MEMBER, faction.getId(), primary.getId(), first.version()))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    service.clear(MEMBER, faction.getId(), primary.getId(), second.version());
    entityManager.flush();

    assertThat(repository.findByUserId(MEMBER)).isEmpty();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM audit_event WHERE subject_id = ? AND event_type = ?",
                Integer.class,
                rowId,
                "REPUTATION_STANDING_CLEARED"))
        .isEqualTo(1);
    assertThatThrownBy(
            () -> service.clear(MEMBER, faction.getId(), primary.getId(), second.version()))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
  }

  @Test
  void aStandingInAScopeTheCatalogueStopsShowing_isKeptHidden_andCanStillBeCleared() {
    MemberReputationEntryDto stored = set(MEMBER, primary, neutral, null);
    primary.setP4kDeletedAt(Instant.now());
    entityManager.flush();

    MemberReputationFactionDto guild = shown(service.view(MEMBER), faction.getId());

    assertThat(guild.scopes())
        .extracting(MemberReputationScopeDto::id)
        .containsExactly(earned.getId());
    assertThat(repository.findByUserId(MEMBER)).hasSize(1);
    service.clear(MEMBER, faction.getId(), primary.getId(), stored.version());
    assertThat(repository.findByUserId(MEMBER)).isEmpty();
  }

  /**
   * Sets a standing of the guild through the service.
   *
   * @param userId the member
   * @param scope the scope
   * @param standing the standing
   * @param version the version last seen, or {@code null}
   * @return the stored standing
   */
  private MemberReputationEntryDto set(
      @NotNull UUID userId,
      @NotNull ReputationScope scope,
      @NotNull ReputationStanding standing,
      @Nullable Long version) {
    return service.set(
        userId,
        faction.getId(),
        scope.getId(),
        new MemberReputationSetRequest(standing.getId(), version));
  }

  /**
   * Returns the member's only stored standing.
   *
   * @param userId the member
   * @return the row
   */
  private MemberReputation onlyRow(@NotNull UUID userId) {
    List<MemberReputation> rows = repository.findByUserId(userId);
    assertThat(rows).hasSize(1);
    return rows.getFirst();
  }

  /**
   * Counts the audit rows about one subject.
   *
   * @param subjectId the subject
   * @return the count
   */
  private int auditCount(@NotNull UUID subjectId) {
    entityManager.flush();
    Integer count =
        jdbc.queryForObject(
            "SELECT count(*) FROM audit_event WHERE subject_id = ?", Integer.class, subjectId);
    return count == null ? 0 : count;
  }

  /**
   * Finds a faction in a view.
   *
   * @param view the view
   * @param factionId the faction
   * @return the faction's DTO
   */
  private static MemberReputationFactionDto shown(
      @NotNull MemberReputationResponse view, @NotNull UUID factionId) {
    return view.factions().stream()
        .filter(shown -> shown.id().equals(factionId))
        .findFirst()
        .orElseThrow();
  }
}
