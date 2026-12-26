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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLimits;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotAssignmentDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Asks for the values a loadout on view is compared with (REQ-LCALC-008).
 *
 * @param basis what it is compared with
 * @param loadoutId the stored loadout, exactly for {@link LoadoutBasis#LOADOUT}
 * @param entries the slots the loadout on view sets, unsaved ones included
 * @param assignments who fires its assigned top mounts, which holds for the basis as well
 */
public record LoadoutComparisonRequest(
    @NotNull LoadoutBasis basis,
    @Nullable UUID loadoutId,
    @NotNull @Size(max = LoadoutLimits.MAX_ENTRIES) List<@NotNull @Valid SlotEntryRequest> entries,
    @NotNull @Size(max = LoadoutLimits.MAX_ENTRIES)
        List<@NotNull @Valid SlotAssignmentDto> assignments) {

  /**
   * Checks that a loadout is named exactly when one is compared with.
   *
   * @return whether basis and loadout fit together
   */
  @Schema(hidden = true)
  @AssertTrue(message = "Exactly the basis LOADOUT names a loadout")
  public boolean isLoadoutNamedAsNeeded() {
    return (basis == LoadoutBasis.LOADOUT) == (loadoutId != null);
  }
}
