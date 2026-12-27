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

import de.greluc.krt.profit.basetool.backend.loadout.api.events.LoadoutStatusesChanged;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.stream.Gatherers;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Tells other modules which loadouts stand differently, in bounded events, and the open pages of
 * the shared ones (REQ-LXCH-003, REQ-LOADOUT-048).
 */
@Component
@RequiredArgsConstructor
class LoadoutStatusAnnouncer {

  private final ApplicationEventPublisher eventPublisher;
  private final LoadoutLiveSync liveSync;
  private final LoadoutShares shares;

  /**
   * Announces loadouts in the caller's transaction.
   *
   * @param loadoutIds the loadouts, each once
   */
  void announce(@NotNull List<UUID> loadoutIds) {
    loadoutIds.stream()
        .gather(Gatherers.windowFixed(LoadoutStatusesChanged.MAX_LOADOUTS))
        .forEach(window -> {
          eventPublisher.publishEvent(new LoadoutStatusesChanged(window));
          shares.changed(window);
        });
  }

  /**
   * Announces loadouts in the caller's transaction and refreshes their owners' open pages after its
   * commit.
   *
   * @param loadouts the loadouts, each once
   */
  void announceToOwners(@NotNull Collection<LoadoutHeader> loadouts) {
    announce(loadouts.stream().map(LoadoutHeader::loadoutId).toList());
    loadouts.stream().map(LoadoutHeader::ownerId).distinct().forEach(liveSync::loadoutsChanged);
  }
}
