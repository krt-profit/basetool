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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ReputationFactionLadder;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ReputationLadderStep;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ReputationLadders;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ReputationScopeLadder;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SequencedSet;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Builds the reputation ladders from the imported P4K reputation records (REQ-REP-001). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReputationLadderService implements ReputationLadders {

  private final FactionReputationRepository factionReputations;
  private final ReputationContextRepository contexts;
  private final ReputationScopeRepository scopes;
  private final ReputationStandingRepository standings;

  @Override
  public @NotNull @Unmodifiable List<ReputationFactionLadder> factions() {
    Map<UUID, ReputationStanding> listedStandings = new HashMap<>();
    for (ReputationStanding standing : standings.findAll()) {
      if (listed(standing.getP4kDeletedAt(), standing.getP4kHiddenAt())
          && standing.getName() != null) {
        listedStandings.put(standing.getId(), standing);
      }
    }
    Map<UUID, ReputationScopeLadder> ladders = new HashMap<>();
    for (ReputationScope scope : scopes.findAll()) {
      ReputationScopeLadder ladder = ladder(scope, listedStandings);
      if (ladder != null) {
        ladders.put(scope.getId(), ladder);
      }
    }
    Map<UUID, ReputationContext> listedContexts = new HashMap<>();
    for (ReputationContext context : contexts.findAll()) {
      if (listed(context.getP4kDeletedAt(), context.getP4kHiddenAt())) {
        listedContexts.put(context.getId(), context);
      }
    }
    List<ReputationFactionLadder> result = new ArrayList<>();
    for (FactionReputation faction : factionReputations.findAll()) {
      String name = faction.getName();
      if (name == null || !listed(faction.getP4kDeletedAt(), faction.getP4kHiddenAt())) {
        continue;
      }
      List<ReputationScopeLadder> shown = shownScopes(faction, listedContexts, ladders);
      if (!shown.isEmpty()) {
        result.add(
            new ReputationFactionLadder(
                faction.getId(), faction.getP4kUuid(), name, faction.getNameDe(), shown));
      }
    }
    result.sort(Comparator.comparing(ReputationFactionLadder::name, String.CASE_INSENSITIVE_ORDER));
    return List.copyOf(result);
  }

  /**
   * Lists the scopes a faction shows: its context's scopes, then the scopes its contracts grant,
   * each once, keeping only those with a complete ladder.
   *
   * @param faction the faction reputation
   * @param listedContexts the contexts neither stamped nor hidden, by id
   * @param ladders the shown scopes, by id
   * @return the faction's shown scopes, in order
   */
  private static @NotNull List<ReputationScopeLadder> shownScopes(
      @NotNull FactionReputation faction,
      @NotNull Map<UUID, ReputationContext> listedContexts,
      @NotNull Map<UUID, ReputationScopeLadder> ladders) {
    SequencedSet<UUID> scopeIds = new LinkedHashSet<>();
    UUID contextId = faction.getContextId();
    ReputationContext context = contextId == null ? null : listedContexts.get(contextId);
    if (context != null) {
      scopeIds.addAll(context.getScopeIds());
    }
    scopeIds.addAll(faction.getEarnedScopeIds());
    return scopeIds.stream().map(ladders::get).filter(Objects::nonNull).toList();
  }

  /**
   * Builds a scope's ladder, lowest standing first, when the scope is shown.
   *
   * @param scope the scope
   * @param listedStandings the listed, named standings, by id
   * @return the ladder, or {@code null} when the scope is stamped, hidden, unnamed, without
   *     standings or holds a standing that is not listed or not named
   */
  private static @Nullable ReputationScopeLadder ladder(
      @NotNull ReputationScope scope, @NotNull Map<UUID, ReputationStanding> listedStandings) {
    String name = scope.getName();
    if (name == null
        || !listed(scope.getP4kDeletedAt(), scope.getP4kHiddenAt())
        || scope.getStandingIds().isEmpty()) {
      return null;
    }
    List<ReputationStanding> ladder = new ArrayList<>();
    for (UUID standingId : scope.getStandingIds()) {
      ReputationStanding standing = listedStandings.get(standingId);
      if (standing == null) {
        return null;
      }
      ladder.add(standing);
    }
    ladder.sort(ReputationStanding.LOWEST_FIRST);
    return new ReputationScopeLadder(
        scope.getId(),
        scope.getP4kUuid(),
        name,
        scope.getNameDe(),
        ladder.stream().map(ReputationLadderService::step).toList());
  }

  /**
   * Maps a listed, named standing.
   *
   * @param standing the standing, whose English name is set
   * @return the ladder step
   */
  private static @NotNull ReputationLadderStep step(@NotNull ReputationStanding standing) {
    return new ReputationLadderStep(
        standing.getId(),
        standing.getP4kUuid(),
        Objects.requireNonNull(standing.getName()),
        standing.getNameDe(),
        Boolean.TRUE.equals(standing.getGated()));
  }

  /**
   * Whether a P4K row is listed: the sweep has not stamped it and no admin hid it.
   *
   * @param deletedAt the sweep stamp, or {@code null}
   * @param hiddenAt the hide stamp, or {@code null}
   * @return {@code true} when both are absent
   */
  private static boolean listed(@Nullable Instant deletedAt, @Nullable Instant hiddenAt) {
    return deletedAt == null && hiddenAt == null;
  }
}
