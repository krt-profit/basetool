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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutNoteChangeSet.Op;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * A change set of private notes together with the loadout they belong to: what the gateway stages
 * while the member's confirmation is open, since a staged set has no path (REQ-LXCH-007).
 *
 * @param loadoutId the loadout
 * @param ops the ops, applied in order
 * @param dryRun whether to report what would happen without writing
 */
public record ExchangeLoadoutNotesChange(
    @NotNull UUID loadoutId,
    @NotNull @Size(min = 1, max = ExchangeLoadoutNoteChangeSet.MAX_OPS)
        List<@NotNull @Valid Op> ops,
    boolean dryRun)
    implements ExchangeOpSet<Op> {

  @Override
  public boolean removes(@org.jetbrains.annotations.NotNull Op op) {
    return op.deletes();
  }
}
