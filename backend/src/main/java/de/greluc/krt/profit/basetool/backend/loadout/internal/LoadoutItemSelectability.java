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
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Announces the loadouts that hold an item the catalogue started or stopped offering outside an
 * import, and refreshes their owners' pages (REQ-LXCH-003). {@link LoadoutStatusRechecks} follows
 * up on what members save until that change commits.
 */
@Component
@RequiredArgsConstructor
public class LoadoutItemSelectability implements ItemSelectabilityObserver {

  private final LoadoutRepository loadouts;
  private final LoadoutStatusAnnouncer announcer;
  private final LoadoutStatusRechecks rechecks;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void selectabilityChanged(@NotNull @Unmodifiable Set<UUID> itemIds) {
    Collection<LoadoutHeader> naming = loadouts.findHeadersNamingAny(itemIds);
    announcer.announceToOwners(naming);
    rechecks.note(LoadoutsJudged.naming(itemIds, naming));
  }
}
