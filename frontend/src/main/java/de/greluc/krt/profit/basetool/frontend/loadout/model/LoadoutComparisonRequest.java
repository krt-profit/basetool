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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Asks for the values a loadout on view is compared with (REQ-LCALC-008).
 *
 * @param basis what it is compared with
 * @param loadoutId the stored loadout, exactly for {@link LoadoutBasis#LOADOUT}
 * @param entries the slots the loadout on view sets, unsaved ones included
 * @param assignments who fires its assigned top mounts, which holds for the basis as well
 */
@DtoMirror
public record LoadoutComparisonRequest(
    @NotNull LoadoutBasis basis,
    @Nullable UUID loadoutId,
    @NotNull @Unmodifiable List<SlotEntryRequest> entries,
    @NotNull @Unmodifiable List<SlotAssignmentDto> assignments) {

  /**
   * Copies the lists.
   *
   * @param basis what it is compared with
   * @param loadoutId the stored loadout
   * @param entries the slots the loadout on view sets
   * @param assignments who fires its assigned top mounts
   */
  public LoadoutComparisonRequest {
    entries = List.copyOf(entries);
    assignments = List.copyOf(assignments);
  }
}
