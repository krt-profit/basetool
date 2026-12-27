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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.LockWaitBound;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Holds the items a loadout is about to name against a merge until the transaction ends
 * (REQ-LOADOUT-020). Call it before a loadout's row is written, because a merge locks its items
 * first.
 */
@Component
@RequiredArgsConstructor
class LoadoutItemHold {

  private final GameItemRepository items;
  private final LockWaitBound waitBound;

  /**
   * Holds some items and waits for a merge under way up to the general lock timeout: for a restore
   * in an undo, or for a new loadout of a change set, which held them before.
   *
   * @param named the items
   * @return the ones that still exist
   */
  @NotNull
  @Unmodifiable
  @Transactional(propagation = Propagation.MANDATORY)
  public Set<UUID> hold(@NotNull Set<UUID> named) {
    return named.isEmpty() ? Set.of() : Set.copyOf(items.holdAgainstMerge(named));
  }

  /**
   * Holds the items of several writes of one member, whose ships are locked already. It waits for
   * an item at most {@link LockWaitBound#MEMBER_WRITE}, because the ships stay locked meanwhile.
   *
   * @param named the items; one that no longer exists is passed over
   * @throws org.springframework.dao.PessimisticLockingFailureException when another transaction
   *     held an item past the bound; the transaction can only roll back
   */
  public void holdForBatch(@NotNull Set<UUID> named) {
    if (!named.isEmpty()) {
      waitBound.reading(LockWaitBound.MEMBER_WRITE, () -> items.holdAgainstMerge(named));
    }
  }

  /**
   * Holds every item a member's write of a loadout names. The write waits for its ship and its
   * items together at most {@link LockWaitBound#MEMBER_WRITE}, so it is refused while its sender
   * still listens.
   *
   * @param named the items
   * @param loadoutId the loadout they were read from
   * @throws ObjectOptimisticLockingFailureException when a merge retired one of them since; the
   *     transaction can go on without this write
   * @throws org.springframework.dao.PessimisticLockingFailureException when another transaction
   *     held an item past the bound; the transaction can only roll back
   */
  public void holdAll(@NotNull Set<UUID> named, @NotNull UUID loadoutId) {
    if (named.isEmpty()) {
      return;
    }
    List<UUID> held =
        waitBound.readingSinceStart(
            LockWaitBound.MEMBER_WRITE, () -> items.holdAgainstMerge(named));
    if (held.size() != named.size()) {
      throw new ObjectOptimisticLockingFailureException(Loadout.class, loadoutId);
    }
  }
}
