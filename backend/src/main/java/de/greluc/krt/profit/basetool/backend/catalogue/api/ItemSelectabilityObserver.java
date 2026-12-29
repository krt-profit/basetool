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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import de.greluc.krt.profit.basetool.backend.platform.api.ObserverSpi;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Reacts to the items a write outside a P4K import started or stopped offering ({@link
 * GameItem#isSelectable()}): an admin's hide, a review, a merge, an SC Wiki or a UEX sync
 * (REQ-LXCH-003). It runs inside the write's transaction; every implementation joins it ({@code
 * MANDATORY}). An import reports through {@link CatalogueApplyObserver}.
 */
@ObserverSpi
public interface ItemSelectabilityObserver {

  /**
   * The given items are offered now and were not before, or the other way round.
   *
   * @param itemIds the items, never empty
   */
  void selectabilityChanged(@NotNull @Unmodifiable Set<UUID> itemIds);
}
