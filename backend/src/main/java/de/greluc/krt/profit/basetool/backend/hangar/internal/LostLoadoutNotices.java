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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.admin.api.events.HangarNotices;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import java.util.NavigableSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Tells a member once per transaction which ships took loadouts along (REQ-LOADOUT-055). It
 * collects the losses of the whole transaction and publishes one notice per member before the
 * commit, so ships that go in several steps, as a wiped ship and the loaner it granted do, share
 * it.
 */
@Component
@RequiredArgsConstructor
class LostLoadoutNotices {

  private final UserService userService;
  private final ApplicationEventPublisher publisher;

  /**
   * Notes the loadouts one ship takes along.
   *
   * @param notice whether its owner hears of it
   * @param owner the ship's owner
   * @param recipient who hears it, the owner or the account that takes the owner's place
   * @param shipType the name of the ship's type
   * @param loadouts how many loadouts go, at least one
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void lost(
      @NotNull LoadoutLossNotice notice,
      @NotNull UUID owner,
      @NotNull UUID recipient,
      @NotNull String shipType,
      long loadouts) {
    boolean told =
        switch (notice) {
          case ALWAYS -> true;
          case UNLESS_OWNER_ACTS -> !owner.equals(userService.currentActor().id());
          case NEVER -> false;
        };
    if (told) {
      batch().losses.computeIfAbsent(recipient, _ -> new Loss()).add(shipType, loadouts);
    }
  }

  private @NotNull Batch batch() {
    for (TransactionSynchronization synchronization :
        TransactionSynchronizationManager.getSynchronizations()) {
      if (synchronization instanceof Batch batch) {
        return batch;
      }
    }
    Batch batch = new Batch();
    TransactionSynchronizationManager.registerSynchronization(batch);
    return batch;
  }

  /** What one member lost. */
  private static final class Loss {

    /** The types of the ships, each once, in name order. */
    private final NavigableSet<String> shipTypes = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

    /** How many loadouts went with them. */
    private long loadouts;

    private void add(@NotNull String shipType, long lost) {
      shipTypes.add(shipType);
      loadouts += lost;
    }
  }

  /** The losses of one transaction, dropped when it rolls back. */
  final class Batch implements TransactionSynchronization {

    /** What each member lost, by member. */
    private final TreeMap<UUID, Loss> losses = new TreeMap<>();

    @Override
    public void beforeCommit(boolean readOnly) {
      losses.forEach((member, loss) ->
          publisher.publishEvent(
              HangarNotices.loadoutsLost(member, loss.shipTypes, loss.loadouts)));
    }
  }
}
