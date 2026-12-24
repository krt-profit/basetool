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

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Names the loadouts a member saved after an import judged them and before it committed, and
 * refreshes their owners' pages (REQ-LXCH-003). Such a save was read against the catalogue before
 * the import. It runs in a transaction of its own after the commit, so a failure is logged and
 * leaves the import alone.
 */
@Component
@RequiredArgsConstructor
class LoadoutImportWindow {

  private final LoadoutRepository loadouts;
  private final LoadoutStatusAnnouncer announcer;

  /**
   * Compares the loadouts with what the import judged.
   *
   * @param judged the loadouts the import saw
   */
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void importCommitted(@NotNull LoadoutsJudged judged) {
    Map<UUID, Long> seen = judged.equipmentVersions();
    announcer.announceToOwners(
        loadouts.findHeaders().stream()
            .filter(loadout ->
                !Objects.equals(seen.get(loadout.loadoutId()), loadout.equipmentVersion()))
            .toList());
  }
}
