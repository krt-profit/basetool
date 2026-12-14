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
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ReputationFactionLadder;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ReputationLadderStep;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ReputationLadders;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ReputationScopeLadder;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.scope.api.RequestScopeResolver;
import de.greluc.krt.profit.basetool.backend.scope.api.ScopePredicate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * The unit reputation overview (REQ-REP-007): it reaches as far as the hangar unit overview, lists
 * every faction and scope with its whole ladder, and names the holders in reach of every step in
 * order; a member who shares their standings is listed beyond the reach and marked (REQ-REP-008).
 */
@ExtendWith(MockitoExtension.class)
class ReputationUnitOverviewServiceTest {

  private static final UUID UNIT = UUID.randomUUID();
  private static final UUID OTHER_UNIT = UUID.randomUUID();
  private static final UUID ADA = UUID.randomUUID();
  private static final UUID BOB = UUID.randomUUID();
  private static final UUID CYD = UUID.randomUUID();

  private static final ReputationLadderStep NEUTRAL = step("Neutral");
  private static final ReputationLadderStep FRIENDLY = step("Friendly");
  private static final ReputationLadderStep TRUSTED = step("Trusted");
  private static final ReputationScopeLadder SECURITY =
      scope("Security", NEUTRAL, FRIENDLY, TRUSTED);
  private static final ReputationScopeLadder HAULING = scope("Hauling", NEUTRAL, FRIENDLY);
  private static final ReputationFactionLadder CRUSADER =
      new ReputationFactionLadder(
          UUID.randomUUID(),
          UUID.randomUUID(),
          "Crusader",
          "Crusader DE",
          List.of(SECURITY, HAULING));
  private static final ReputationFactionLadder COVALEX =
      new ReputationFactionLadder(
          UUID.randomUUID(), UUID.randomUUID(), "Covalex", null, List.of(HAULING));

  @Mock private MemberReputationRepository repository;
  @Mock private ReputationLadders ladders;
  @Mock private RequestScopeResolver scopeResolver;
  @Mock private OrgUnitMembershipRepository membershipRepository;
  @Mock private UserRepository userRepository;
  @Mock private MemberReputationSharings sharings;

  private ReputationUnitOverviewService service;

  @BeforeEach
  void setUp() {
    service =
        new ReputationUnitOverviewService(
            repository, ladders, scopeResolver, membershipRepository, userRepository, sharings);
  }

  @Test
  void aPinnedUnit_listsEveryScopeWithItsWholeLadder_andTheHoldersSortedByName() {
    when(scopeResolver.currentUnitOverviewScope())
        .thenReturn(new ScopePredicate(false, UNIT, Set.of(UNIT, OTHER_UNIT)));
    when(membershipRepository.findDistinctUserIdsByOrgUnitIdIn(Set.of(UNIT)))
        .thenReturn(Set.of(ADA, BOB, CYD));
    when(repository.findHoldingsByUserIdIn(Set.of(ADA, BOB, CYD)))
        .thenReturn(
            List.of(
                holding(CYD, CRUSADER, SECURITY, FRIENDLY),
                holding(ADA, CRUSADER, SECURITY, FRIENDLY),
                holding(BOB, CRUSADER, SECURITY, TRUSTED)));
    when(userRepository.findAllById(anyCollection()))
        .thenReturn(
            List.of(user(ADA, "ada", null), user(BOB, "bob", "Bob"), user(CYD, "Cyd", null)));
    when(ladders.factions()).thenReturn(List.of(COVALEX, CRUSADER));

    ReputationUnitOverviewResponse overview = service.overview();

    assertThat(overview.factions())
        .extracting(ReputationUnitFactionDto::name)
        .containsExactly("Covalex", "Crusader");
    ReputationUnitFactionDto crusader = overview.factions().get(1);
    assertThat(crusader.nameDe()).isEqualTo("Crusader DE");
    assertThat(crusader.scopes())
        .extracting(ReputationUnitScopeDto::id)
        .containsExactly(SECURITY.id(), HAULING.id());
    List<ReputationUnitStandingDto> ladder = crusader.scopes().getFirst().standings();
    assertThat(ladder)
        .extracting(standing -> standing.standing().name())
        .containsExactly("Neutral", "Friendly", "Trusted");
    assertThat(ladder.get(0).holders()).isEmpty();
    assertThat(ladder.get(1).holders())
        .extracting(ReputationUnitHolderDto::name)
        .containsExactly("ada", "Cyd");
    assertThat(ladder.get(2).holders())
        .extracting(ReputationUnitHolderDto::name)
        .containsExactly("Bob");
    assertThat(holderNames(overview.factions().getFirst())).isEmpty();
  }

  @Test
  void anUnpinnedMember_reachesTheMembersOfEveryUnitTheyBelongToOrLead() {
    when(scopeResolver.currentUnitOverviewScope())
        .thenReturn(new ScopePredicate(false, null, Set.of(UNIT, OTHER_UNIT)));
    when(membershipRepository.findDistinctUserIdsByOrgUnitIdIn(Set.of(UNIT, OTHER_UNIT)))
        .thenReturn(Set.of(ADA));
    when(repository.findHoldingsByUserIdIn(Set.of(ADA)))
        .thenReturn(List.of(holding(ADA, COVALEX, HAULING, NEUTRAL)));
    when(userRepository.findAllById(anyCollection())).thenReturn(List.of(user(ADA, "ada", null)));
    when(ladders.factions()).thenReturn(List.of(COVALEX, CRUSADER));

    ReputationUnitOverviewResponse overview = service.overview();

    assertThat(holderNames(overview.factions().getFirst())).containsExactly("ada");
    assertThat(holderNames(overview.factions().get(1)))
        .as("the same scope under another faction is a standing of its own")
        .isEmpty();
  }

  @Test
  void theAdminAllScope_readsEveryStanding_withoutAMembershipLookup() {
    when(scopeResolver.currentUnitOverviewScope())
        .thenReturn(new ScopePredicate(true, null, Set.of()));
    when(repository.findAllHoldings())
        .thenReturn(List.of(holding(BOB, CRUSADER, HAULING, FRIENDLY)));
    when(userRepository.findAllById(anyCollection())).thenReturn(List.of(user(BOB, "bob", null)));
    when(ladders.factions()).thenReturn(List.of(CRUSADER));

    ReputationUnitOverviewResponse overview = service.overview();

    assertThat(holders(overview.factions().getFirst()))
        .extracting(ReputationUnitHolderDto::name, ReputationUnitHolderDto::unitMember)
        .containsExactly(tuple("bob", true));
    verifyNoInteractions(membershipRepository, sharings);
    verify(repository, never()).findHoldingsByUserIdIn(anyCollection());
  }

  @Test
  void aCallerWithoutAUnit_seesTheLaddersWithoutHolders_andNoStandingIsRead_whenNobodyShares() {
    when(scopeResolver.currentUnitOverviewScope())
        .thenReturn(new ScopePredicate(false, null, Set.of()));
    when(ladders.factions()).thenReturn(List.of(CRUSADER));

    ReputationUnitOverviewResponse overview = service.overview();

    assertThat(overview.factions())
        .extracting(ReputationUnitFactionDto::name)
        .containsExactly("Crusader");
    assertThat(holderNames(overview.factions().getFirst())).isEmpty();
    verifyNoInteractions(membershipRepository, userRepository);
    verify(repository, never()).findAllHoldings();
  }

  @Test
  void aStandingOffTheLadder_andAHolderWithoutAnAccount_areLeftOut() {
    when(scopeResolver.currentUnitOverviewScope())
        .thenReturn(new ScopePredicate(true, null, Set.of()));
    ReputationLadderStep retired = step("Retired");
    when(repository.findAllHoldings())
        .thenReturn(
            List.of(
                holding(ADA, CRUSADER, SECURITY, retired),
                holding(BOB, CRUSADER, HAULING, NEUTRAL)));
    when(userRepository.findAllById(any())).thenReturn(List.of(user(ADA, "ada", null)));
    when(ladders.factions()).thenReturn(List.of(CRUSADER));

    assertThat(holderNames(service.overview().factions().getFirst())).isEmpty();
  }

  @Test
  void aSharerOutsideTheReach_isListedAndMarked_whileASharingUnitMemberIsNot() {
    when(scopeResolver.currentUnitOverviewScope())
        .thenReturn(new ScopePredicate(false, UNIT, Set.of(UNIT)));
    when(membershipRepository.findDistinctUserIdsByOrgUnitIdIn(Set.of(UNIT)))
        .thenReturn(Set.of(ADA));
    when(sharings.userIdsSharingGlobally()).thenReturn(Set.of(ADA, BOB));
    when(repository.findHoldingsByUserIdIn(Set.of(ADA, BOB)))
        .thenReturn(
            List.of(
                holding(ADA, COVALEX, HAULING, NEUTRAL), holding(BOB, COVALEX, HAULING, NEUTRAL)));
    when(userRepository.findAllById(anyCollection()))
        .thenReturn(List.of(user(ADA, "ada", null), user(BOB, "bob", null)));
    when(ladders.factions()).thenReturn(List.of(COVALEX));

    ReputationUnitOverviewResponse overview = service.overview();

    assertThat(holders(overview.factions().getFirst()))
        .extracting(ReputationUnitHolderDto::name, ReputationUnitHolderDto::unitMember)
        .containsExactly(tuple("ada", true), tuple("bob", false));
  }

  @Test
  void aCallerWithoutAUnit_seesTheSharers_markedAsNoUnitMembers() {
    when(scopeResolver.currentUnitOverviewScope())
        .thenReturn(new ScopePredicate(false, null, Set.of()));
    when(sharings.userIdsSharingGlobally()).thenReturn(Set.of(CYD));
    when(repository.findHoldingsByUserIdIn(Set.of(CYD)))
        .thenReturn(List.of(holding(CYD, CRUSADER, SECURITY, TRUSTED)));
    when(userRepository.findAllById(anyCollection())).thenReturn(List.of(user(CYD, "Cyd", null)));
    when(ladders.factions()).thenReturn(List.of(CRUSADER));

    ReputationUnitOverviewResponse overview = service.overview();

    assertThat(holders(overview.factions().getFirst()))
        .extracting(ReputationUnitHolderDto::name, ReputationUnitHolderDto::unitMember)
        .containsExactly(tuple("Cyd", false));
    verifyNoInteractions(membershipRepository);
  }

  /**
   * Collects the holders of every step of a faction.
   *
   * @param faction the faction in the overview
   * @return the holders' names, scope by scope and step by step
   */
  private static @NotNull List<String> holderNames(@NotNull ReputationUnitFactionDto faction) {
    return holders(faction).stream().map(ReputationUnitHolderDto::name).toList();
  }

  /**
   * Collects the holders of every step of a faction, with their unit marks.
   *
   * @param faction the faction in the overview
   * @return the holders, scope by scope and step by step
   */
  private static @NotNull List<ReputationUnitHolderDto> holders(
      @NotNull ReputationUnitFactionDto faction) {
    return faction.scopes().stream()
        .flatMap(scope -> scope.standings().stream())
        .flatMap(standing -> standing.holders().stream())
        .toList();
  }

  /**
   * Builds a ladder step.
   *
   * @param name the English name
   * @return the step
   */
  private static @NotNull ReputationLadderStep step(@NotNull String name) {
    return new ReputationLadderStep(UUID.randomUUID(), UUID.randomUUID(), name, null, false);
  }

  /**
   * Builds a scope's ladder.
   *
   * @param name the English name
   * @param steps the ladder, lowest first
   * @return the scope
   */
  private static @NotNull ReputationScopeLadder scope(
      @NotNull String name, ReputationLadderStep @NotNull ... steps) {
    return new ReputationScopeLadder(
        UUID.randomUUID(), UUID.randomUUID(), name, null, List.of(steps));
  }

  /**
   * Builds a stored standing.
   *
   * @param userId the member
   * @param faction the faction
   * @param scope the scope
   * @param step the standing
   * @return the holding
   */
  private static @NotNull MemberReputationHolding holding(
      @NotNull UUID userId,
      @NotNull ReputationFactionLadder faction,
      @NotNull ReputationScopeLadder scope,
      @NotNull ReputationLadderStep step) {
    return new MemberReputationHolding(userId, faction.id(), scope.id(), step.id());
  }

  /**
   * Builds a member.
   *
   * @param id the member's id
   * @param username the username
   * @param displayName the display name, or {@code null} for none
   * @return the member
   */
  private static @NotNull User user(
      @NotNull UUID id, @NotNull String username, @Nullable String displayName) {
    User user = new User();
    user.setId(id);
    user.setUsername(username);
    user.setDisplayName(displayName);
    return user;
  }
}
