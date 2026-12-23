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
import org.jetbrains.annotations.NotNull;

/**
 * Compares the catalogue before and after an applied P4K import, inside the import's transaction
 * (REQ-LOADOUT-022). A preview calls no observer. Every implementation joins the caller's
 * transaction ({@code MANDATORY}).
 */
@ObserverSpi
public interface CatalogueApplyObserver {

  /**
   * An import is about to write the catalogue; the observer reads what it has to compare.
   *
   * @return what runs once the import has written everything; it is not run when the import fails
   */
  @NotNull
  CatalogueApplied beforeApply();
}
