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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ReputationLadders;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ReputationScopeLadder;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.scope.api.RequestScopeResolver;
import de.greluc.krt.profit.basetool.backend.scope.api.ScopePredicate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Counts who in the caller's org units holds which standing (REQ-REP-007). The reach is the hangar
 * unit overview's (REQ-HANGAR-003): a pinned unit narrows to its members, an admin and an unpinned
 * OL member see every member, anyone else the members of the units they belong to or lead. A member
 * who shares their standings with every org unit is listed beyond that reach and marked as no unit
 * member (REQ-REP-008).
 */
@Service
@RequiredArgsConstructor
public class ReputationUnitOverviewService {

  private static final Comparator<ReputationUnitHolderDto> BY_NAME =
      Comparator.comparing(ReputationUnitHolderDto::name, String.CASE_INSENSITIVE_ORDER)
          .thenComparing(ReputationUnitHolderDto::name);

  private final MemberReputationRepository repository;
  private final ReputationLadders ladders;
  private final RequestScopeResolver scopeResolver;
  private final OrgUnitMembershipRepository membershipRepository;
  private final UserRepository userRepository;
  private final MemberReputationSharings sharings;

  /**
   * Returns every faction a member may rank, each scope with its whole ladder and the holders in
   * the caller's reach of every step, together with the members who share their standings.
   *
   * <p>A standing in a faction, scope or step the catalogue no longer shows is left out.
   *
   * @return the overview; every step without holders when the caller reaches no member and nobody
   *     shares
   */
  @Transactional(readOnly = true)
  public @NotNull ReputationUnitOverviewResponse overview() {
    Map<StepKey, List<ReputationUnitHolderDto>> holders = holdersByStep(reach());
    List<ReputationUnitFactionDto> factions =
        ladders.factions().stream()
            .map(faction ->
                new ReputationUnitFactionDto(
                    faction.id(),
                    faction.name(),
                    faction.nameDe(),
                    faction.scopes().stream()
                        .map(scope -> scope(faction.id(), scope, holders))
                        .toList()))
            .toList();
    return new ReputationUnitOverviewResponse(factions);
  }

  /**
   * Groups the holders by the step they hold, each named once and marked when outside the unit.
   *
   * @param reach the holdings shown and who of them belongs to the unit
   * @return the holders of every held step, unsorted; empty without holdings
   */
  private @NotNull Map<StepKey, List<ReputationUnitHolderDto>> holdersByStep(@NotNull Reach reach) {
    if (reach.holdings().isEmpty()) {
      return new HashMap<>();
    }
    Map<UUID, String> names = names(reach.holdings());
    Map<StepKey, List<ReputationUnitHolderDto>> holders = new HashMap<>();
    for (MemberReputationHolding holding : reach.holdings()) {
      String name = names.get(holding.userId());
      if (name != null) {
        holders
            .computeIfAbsent(StepKey.of(holding), _ -> new ArrayList<>())
            .add(new ReputationUnitHolderDto(name, reach.isUnitMember(holding.userId())));
      }
    }
    return holders;
  }

  /**
   * Reads the standings of the members in the caller's reach and of every member who shares them.
   *
   * @return the holdings and the unit members among their holders
   */
  private @NotNull Reach reach() {
    ScopePredicate scope = scopeResolver.currentUnitOverviewScope();
    if (scope.adminAllScope()) {
      return Reach.everyone(repository.findAllHoldings());
    }
    UUID pinned = scope.activeOrgUnitId();
    Collection<UUID> units = pinned != null ? Set.of(pinned) : scope.memberOrgUnitIds();
    Set<UUID> members =
        units.isEmpty() ? Set.of() : membershipRepository.findDistinctUserIdsByOrgUnitIdIn(units);
    Set<UUID> shown = new HashSet<>(members);
    shown.addAll(sharings.userIdsSharingGlobally());
    List<MemberReputationHolding> holdings =
        shown.isEmpty() ? List.of() : repository.findHoldingsByUserIdIn(shown);
    return new Reach(holdings, false, members);
  }

  /**
   * Reads the display names of the members holding a standing, in one query.
   *
   * @param holdings the holdings in reach
   * @return each holder's name, by {@code app_user.id}
   */
  private @NotNull Map<UUID, String> names(@NotNull List<MemberReputationHolding> holdings) {
    Set<UUID> userIds =
        holdings.stream().map(MemberReputationHolding::userId).collect(Collectors.toSet());
    return userRepository.findAllById(userIds).stream()
        .collect(Collectors.toMap(User::getId, User::getEffectiveName));
  }

  /**
   * Maps one scope's ladder with the holders of each step, sorted by name.
   *
   * @param factionId the faction's {@code faction_reputation.id}
   * @param scope the scope's ladder
   * @param holders the holders of every step in reach
   * @return the DTO, every step listed
   */
  private static @NotNull ReputationUnitScopeDto scope(
      @NotNull UUID factionId,
      @NotNull ReputationScopeLadder scope,
      @NotNull Map<StepKey, List<ReputationUnitHolderDto>> holders) {
    List<ReputationUnitStandingDto> standings =
        scope.standings().stream()
            .map(step -> {
              List<ReputationUnitHolderDto> onStep =
                  holders.getOrDefault(new StepKey(factionId, scope.id(), step.id()), List.of());
              return new ReputationUnitStandingDto(
                  MemberReputationStandingDto.of(step), onStep.stream().sorted(BY_NAME).toList());
            })
            .toList();
    return new ReputationUnitScopeDto(scope.id(), scope.name(), scope.nameDe(), standings);
  }

  /**
   * The holdings a caller sees and who of their holders belongs to the caller's unit.
   *
   * @param holdings the holdings shown
   * @param everyone whether every holder counts as a unit member, as in „Alle Org-Einheiten“
   * @param unitMembers the {@code app_user.id}s of the unit members when not everyone counts
   */
  private record Reach(
      @NotNull List<MemberReputationHolding> holdings,
      boolean everyone,
      @NotNull Set<UUID> unitMembers) {

    /**
     * Shows every holding with every holder as a unit member.
     *
     * @param holdings every stored holding
     * @return the reach
     */
    static @NotNull Reach everyone(@NotNull List<MemberReputationHolding> holdings) {
      return new Reach(holdings, true, Set.of());
    }

    /**
     * Tells whether a holder belongs to the caller's unit.
     *
     * @param userId the holder's {@code app_user.id}
     * @return {@code false} for a member listed only because they share their standings
     */
    boolean isUnitMember(@NotNull UUID userId) {
      return everyone || unitMembers.contains(userId);
    }
  }

  /**
   * One step of one scope's ladder of one faction, the key the holders are grouped by.
   *
   * @param factionId the {@code faction_reputation.id}
   * @param scopeId the {@code reputation_scope.id}
   * @param standingId the {@code reputation_standing.id}
   */
  private record StepKey(@NotNull UUID factionId, @NotNull UUID scopeId, @NotNull UUID standingId) {

    /**
     * Keys a holding by its step.
     *
     * @param holding the holding
     * @return its step's key
     */
    static @NotNull StepKey of(@NotNull MemberReputationHolding holding) {
      return new StepKey(holding.factionId(), holding.scopeId(), holding.standingId());
    }
  }
}
