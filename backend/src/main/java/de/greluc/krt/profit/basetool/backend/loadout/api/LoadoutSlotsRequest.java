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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A change of single slots of a loadout (REQ-LOADOUT-025): whatever it does not name stays as it
 * is. Slots are compared ignoring case.
 *
 * @param equipmentVersion the counter of slots and paint the caller last saw
 * @param entries the slots to set or to leave explicitly empty, each at most once
 * @param resetEntries the slots that follow the default loadout again; one that does so already is
 *     no error
 * @param assignments who fires the top mounts to assign, each at most once
 * @param resetAssignments the top mounts the preset decides again
 * @param paint the paint to set, or {@code null} to leave it
 */
public record LoadoutSlotsRequest(
    @NotNull Long equipmentVersion,
    @NotNull List<SlotEntryRequest> entries,
    @NotNull List<String> resetEntries,
    @NotNull List<SlotAssignmentDto> assignments,
    @NotNull List<String> resetAssignments,
    @Nullable LoadoutPaintRequest paint) {}
