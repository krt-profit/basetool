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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tells each member once how many of their loadouts a P4K import made stale (REQ-LOADOUT-022). It
 * writes no loadout.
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
    Set<UUID> settled =
        conditions.all().stream()
            .filter(loadout -> loadout.stale() || loadout.dormant())
            .map(LoadoutCondition::loadoutId)
            .collect(Collectors.toUnmodifiableSet());
    return () -> announce(settled);
  }

  /**
   * Publishes one notice per member with a loadout that was fine before the import and is stale
   * now.
   *
   * @param settled the loadouts that were stale or dormant before the import; a dormant one may
   *     have been announced before it went dormant
   */
  private void announce(@NotNull Set<UUID> settled) {
    Map<UUID, List<LoadoutCondition>> byMember =
        conditions.all().stream()
            .filter(LoadoutCondition::stale)
            .filter(loadout -> !settled.contains(loadout.loadoutId()))
            .collect(Collectors.groupingBy(LoadoutCondition::ownerId));
    byMember.forEach((memberId, loadouts) -> {
      eventPublisher.publishEvent(
          LoadoutNotices.staleAfterImport(
              memberId,
              loadouts.stream().map(LoadoutCondition::shipId).distinct().count(),
              loadouts.size()));
      liveSync.loadoutsChanged(memberId);
    });
  }
}
