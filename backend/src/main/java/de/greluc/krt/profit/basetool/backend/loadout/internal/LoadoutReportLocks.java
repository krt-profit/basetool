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

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Takes the locks under which the reports on a shared loadout change: the owner's sharing lock,
 * which a merge and a deletion of the owner's account take first as well, then the loadout, which
 * orders the reports on it and their closing. Callers hold a transaction and no other lock.
 */
@Component
@RequiredArgsConstructor
class LoadoutReportLocks {

  private final ShareCodes shareCodes;
  private final LoadoutRepository loadouts;
  private final LoadoutShareReportRepository reports;

  /**
   * Locks for a new report.
   *
   * @param loadoutId the loadout
   * @return its owner, who stays the owner until the transaction ends
   * @throws NotFoundException when the loadout is gone
   */
  @NotNull
  UUID lockForReport(@NotNull UUID loadoutId) {
    Optional<UUID> owner = lockOwner(() -> loadouts.findOwnerOf(loadoutId));
    if (owner.isEmpty() || reports.lockLoadout(loadoutId).isEmpty()) {
      throw new NotFoundException(LoadoutService.LOADOUT_NOT_FOUND);
    }
    return owner.get();
  }

  /**
   * Locks for closing the open reports on a loadout, which may be gone.
   *
   * @param loadoutId the loadout
   */
  void lockForClosing(@NotNull UUID loadoutId) {
    lockOwner(() -> reports.findOwnersOfOpen(loadoutId).stream().findFirst());
    reports.lockLoadout(loadoutId);
  }

  /** Locks the owner and reads it again, until a merge that moved it meanwhile is caught up. */
  private @NotNull Optional<UUID> lockOwner(@NotNull Supplier<Optional<UUID>> current) {
    Optional<UUID> locked = Optional.empty();
    Optional<UUID> owner = current.get();
    while (owner.isPresent() && !owner.equals(locked)) {
      shareCodes.lockForShare(owner.get());
      locked = owner;
      owner = current.get();
    }
    return owner;
  }
}
