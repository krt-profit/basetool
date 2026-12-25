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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemSelectabilityObserver;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Gatherers;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Announces the loadouts that hold an item the catalogue started or stopped offering outside an
 * import, and refreshes their owners' pages (REQ-LXCH-003). A loadout saved while that change was
 * open follows after its commit, in a transaction of its own.
 */
@Component
@RequiredArgsConstructor
public class LoadoutItemSelectability implements ItemSelectabilityObserver {

  /** How many items one query asks about. */
  private static final int CHUNK = 500;

  private final LoadoutRepository loadouts;
  private final LoadoutStatusAnnouncer announcer;
  private final ApplicationEventPublisher eventPublisher;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void selectabilityChanged(@NotNull @Unmodifiable Set<UUID> itemIds) {
    Collection<LoadoutHeader> naming = naming(itemIds);
    announcer.announceToOwners(naming);
    eventPublisher.publishEvent(
        new LoadoutItemsJudged(
            itemIds,
            naming.stream().map(LoadoutHeader::loadoutId).collect(Collectors.toUnmodifiableSet())));
  }

  /**
   * Announces the loadouts that hold the items and were not visible before the commit.
   *
   * @param judged the items and the loadouts announced already
   */
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void changeCommitted(@NotNull LoadoutItemsJudged judged) {
    announcer.announceToOwners(
        naming(judged.itemIds()).stream()
            .filter(loadout -> !judged.loadoutIds().contains(loadout.loadoutId()))
            .toList());
  }

  private @NotNull Collection<LoadoutHeader> naming(@NotNull Set<UUID> itemIds) {
    return new ArrayList<>(itemIds)
        .stream()
            .gather(Gatherers.windowFixed(CHUNK))
            .map(loadouts::findHeadersNaming)
            .flatMap(List::stream)
            .collect(
                Collectors.toMap(
                    LoadoutHeader::loadoutId, Function.identity(), (first, _) -> first))
            .values();
  }
}
