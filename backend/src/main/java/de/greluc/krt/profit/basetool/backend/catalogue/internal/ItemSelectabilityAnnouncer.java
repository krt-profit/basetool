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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemSelectabilityObserver;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Hands the items a write started or stopped offering to every {@link ItemSelectabilityObserver},
 * inside the write's transaction (REQ-LXCH-003). A write of single items compares the items, a bulk
 * update the ids before and after it.
 */
@Component
@RequiredArgsConstructor
public class ItemSelectabilityAnnouncer {

  private final ItemSelectabilityRepository items;
  private final List<ItemSelectabilityObserver> observers;

  /**
   * Announces what a write changed on single items.
   *
   * @param before the items before the write
   */
  void announceChanges(@NotNull ItemSelectability before) {
    announce(before.changed());
  }

  /**
   * Reads the items that are not offered, before a bulk update.
   *
   * @return their ids, for {@link #announceChangesSince}
   */
  @NotNull
  @Unmodifiable
  Set<UUID> unselectable() {
    return Set.copyOf(items.findUnselectableIds());
  }

  /**
   * Announces what a bulk update changed.
   *
   * @param before the items that were not offered before it
   */
  void announceChangesSince(@NotNull Set<UUID> before) {
    Set<UUID> after = unselectable();
    Set<UUID> changed = new HashSet<>(before);
    changed.removeAll(after);
    after.stream().filter(item -> !before.contains(item)).forEach(changed::add);
    announce(Set.copyOf(changed));
  }

  private void announce(@NotNull @Unmodifiable Set<UUID> changed) {
    if (!changed.isEmpty()) {
      observers.forEach(observer -> observer.selectabilityChanged(changed));
    }
  }
}
