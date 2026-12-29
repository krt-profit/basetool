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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueReconciliationBusyException;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemReassignmentParticipant;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemReferenceParticipant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reports the parts and paints loadouts name (REQ-P4K-056) and moves them onto the surviving item
 * when catalogue items converge (REQ-LOADOUT-020). Every loadout it touches gets a new equipment
 * counter, so a save that still names the retired item is refused as stale.
 *
 * <p>The merge holds the items here, and a transaction that writes several loadouts can hold one of
 * them and wait for such an item. The merge therefore never waits for a loadout.
 */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class LoadoutItemReassignment
    implements GameItemReassignmentParticipant, GameItemReferenceParticipant {

  private final LoadoutItemReassignmentRepository repository;

  @Override
  public @NotNull Set<UUID> referencedGameItems(@NotNull Collection<UUID> gameItemIds) {
    return gameItemIds.isEmpty() ? Set.of() : Set.copyOf(repository.referenced(gameItemIds));
  }

  /**
   * {@inheritDoc}
   *
   * @throws CatalogueReconciliationBusyException when another transaction holds a loadout that
   *     names the retired item
   */
  @Override
  public int reassignGameItem(@NotNull UUID retiredId, @NotNull UUID survivorId) {
    List<UUID> loadouts = repository.lockFreeNaming(retiredId);
    if (!Set.copyOf(loadouts).containsAll(repository.naming(retiredId))) {
      throw new CatalogueReconciliationBusyException();
    }
    if (loadouts.isEmpty()) {
      return 0;
    }
    repository.raiseVersions(loadouts);
    return repository.moveEntries(retiredId, survivorId)
        + repository.movePaints(retiredId, survivorId);
  }
}
