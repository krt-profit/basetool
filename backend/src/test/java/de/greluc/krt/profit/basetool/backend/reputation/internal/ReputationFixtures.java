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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.FactionReputation;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.FactionReputationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ReputationContext;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ReputationContextRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ReputationScope;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ReputationScopeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ReputationStanding;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ReputationStandingRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationContext;

/** Seeds the catalogue rows and the members the reputation tests rank on. */
@RequiredArgsConstructor
final class ReputationFixtures {

  private final FactionReputationRepository factions;
  private final ReputationContextRepository contexts;
  private final ReputationScopeRepository scopes;
  private final ReputationStandingRepository standings;
  private final UserRepository users;

  /**
   * Builds the fixtures on the application's repositories.
   *
   * @param context the test's application context
   * @return the fixtures
   */
  static @NotNull ReputationFixtures of(@NotNull ApplicationContext context) {
    return new ReputationFixtures(
        context.getBean(FactionReputationRepository.class),
        context.getBean(ReputationContextRepository.class),
        context.getBean(ReputationScopeRepository.class),
        context.getBean(ReputationStandingRepository.class),
        context.getBean(UserRepository.class));
  }

  /**
   * Creates a standing.
   *
   * @param name the English name, or {@code null} for one the game does not localise
   * @return the saved standing
   */
  @NotNull
  ReputationStanding standing(@Nullable String name) {
    ReputationStanding standing = new ReputationStanding();
    standing.setP4kUuid(UUID.randomUUID());
    standing.setClassName("RepTestStanding" + UUID.randomUUID());
    standing.setName(name);
    standing.setGated(false);
    return standings.save(standing);
  }

  /**
   * Creates a named standing that begins at a reputation value.
   *
   * @param name the English name
   * @param minReputation the reputation at which it begins
   * @return the saved standing
   */
  @NotNull
  ReputationStanding standing(@NotNull String name, long minReputation) {
    ReputationStanding standing = standing(name);
    standing.setMinReputation(minReputation);
    return standings.save(standing);
  }

  /**
   * Creates a scope.
   *
   * @param name the English name
   * @param ladder the standings, in the game files' order
   * @return the saved scope
   */
  @NotNull
  ReputationScope scope(@NotNull String name, ReputationStanding @NotNull ... ladder) {
    ReputationScope scope = new ReputationScope();
    scope.setP4kUuid(UUID.randomUUID());
    scope.setClassName("RepTestScope" + UUID.randomUUID());
    scope.setName(name);
    scope.setStandingIds(
        new ArrayList<>(Stream.of(ladder).map(ReputationStanding::getId).toList()));
    return scopes.save(scope);
  }

  /**
   * Creates a reputation context.
   *
   * @param scopeIds the context's scopes, in order
   * @return the saved context
   */
  @NotNull
  ReputationContext context(@NotNull List<UUID> scopeIds) {
    ReputationContext context = new ReputationContext();
    context.setP4kUuid(UUID.randomUUID());
    context.setClassName("RepTestContext" + UUID.randomUUID());
    context.setScopeIds(new ArrayList<>(scopeIds));
    return contexts.save(context);
  }

  /**
   * Creates a faction reputation.
   *
   * @param name the English name, or {@code null}
   * @param context the reputation context
   * @param earnedScopeIds the scopes its contracts grant
   * @return the saved faction reputation
   */
  @NotNull
  FactionReputation faction(
      @Nullable String name,
      @NotNull ReputationContext context,
      @NotNull List<UUID> earnedScopeIds) {
    FactionReputation row = new FactionReputation();
    row.setP4kUuid(UUID.randomUUID());
    row.setClassName("RepTestFaction" + UUID.randomUUID());
    row.setName(name);
    row.setContextId(context.getId());
    row.setEarnedScopeIds(new ArrayList<>(earnedScopeIds));
    return factions.save(row);
  }

  /**
   * Creates the {@code app_user} row a member id points at, unless it exists.
   *
   * @param id the member's id
   */
  void user(@NotNull UUID id) {
    if (users.existsById(id)) {
      return;
    }
    User user = new User();
    user.setId(id);
    user.setUsername("rep-test-" + id);
    users.save(user);
  }
}
