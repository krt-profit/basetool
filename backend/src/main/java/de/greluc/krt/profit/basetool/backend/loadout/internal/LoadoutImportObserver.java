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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueApplied;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueApplyObserver;
import de.greluc.krt.profit.basetool.backend.loadout.api.events.LoadoutNotices;
import de.greluc.krt.profit.basetool.backend.loadout.api.events.LoadoutStatusesChanged;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Gatherers;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tells each member once how many of their loadouts a P4K import made stale (REQ-LOADOUT-022),
 * their open pages about every loadout whose condition it changed, and other modules which loadouts
 * have a changed status (REQ-LXCH-003). It writes no loadout.
 */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class LoadoutImportObserver implements CatalogueApplyObserver {

  private final LoadoutConditions conditions;
  private final ApplicationEventPublisher eventPublisher;
  private final LoadoutLiveSync liveSync;

  @Override
  public @NotNull CatalogueApplied beforeApply() {
    Map<UUID, LoadoutCondition> before = byLoadout(conditions.all());
    return () -> {
      List<LoadoutCondition> after = conditions.all();
      notifyOwners(before, after);
      refreshPages(before, after);
      announceStatuses(before, after);
    };
  }

  /**
   * Publishes one notice per member with a loadout that was fine before the import and is stale
   * now.
   *
   * @param before the conditions before the import; a loadout that was dormant then may have been
   *     announced before it went dormant
   * @param after the conditions now
   */
  private void notifyOwners(
      @NotNull Map<UUID, LoadoutCondition> before, @NotNull List<LoadoutCondition> after) {
    Map<UUID, List<LoadoutCondition>> byMember =
        after.stream()
            .filter(LoadoutCondition::stale)
            .filter(loadout -> !settled(before.get(loadout.loadoutId())))
            .collect(Collectors.groupingBy(LoadoutCondition::ownerId));
    byMember.forEach((memberId, loadouts) ->
        eventPublisher.publishEvent(
            LoadoutNotices.staleAfterImport(
                memberId,
                loadouts.stream().map(LoadoutCondition::shipId).distinct().count(),
                loadouts.size())));
  }

  private static boolean settled(@Nullable LoadoutCondition before) {
    return before != null && (before.stale() || before.dormant());
  }

  private void refreshPages(
      @NotNull Map<UUID, LoadoutCondition> before, @NotNull List<LoadoutCondition> after) {
    after.stream()
        .filter(loadout -> !loadout.equals(before.get(loadout.loadoutId())))
        .map(LoadoutCondition::ownerId)
        .distinct()
        .forEach(liveSync::loadoutsChanged);
  }

  /**
   * Publishes the loadouts of which an entry, the paint or being dormant stands differently.
   *
   * @param before the conditions before the import
   * @param after the conditions now
   */
  private void announceStatuses(
      @NotNull Map<UUID, LoadoutCondition> before, @NotNull List<LoadoutCondition> after) {
    after.stream()
        .filter(loadout -> {
          LoadoutCondition earlier = before.get(loadout.loadoutId());
          return earlier != null && loadout.statusesDiffer(earlier);
        })
        .map(LoadoutCondition::loadoutId)
        .gather(Gatherers.windowFixed(LoadoutStatusesChanged.MAX_LOADOUTS))
        .map(LoadoutStatusesChanged::new)
        .forEach(eventPublisher::publishEvent);
  }

  private static @NotNull @Unmodifiable Map<UUID, LoadoutCondition> byLoadout(
      @NotNull List<LoadoutCondition> loadouts) {
    return loadouts.stream()
        .collect(Collectors.toUnmodifiableMap(LoadoutCondition::loadoutId, loadout -> loadout));
  }
}
