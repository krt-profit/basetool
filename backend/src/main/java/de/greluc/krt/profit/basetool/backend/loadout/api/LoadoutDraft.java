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
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A new loadout with what it sets (REQ-LXCH-006). A slot that is not named follows the default
 * loadout.
 *
 * @param label the name and the optional Erkul link
 * @param paintItemId the paint, or {@code null} for the factory one
 * @param entries the slots to set or to leave explicitly empty, each at most once
 * @param assignments who fires the top mounts to assign, each at most once
 */
public record LoadoutDraft(
    @NotNull LoadoutCreateRequest label,
    @Nullable UUID paintItemId,
    @NotNull List<SlotEntryRequest> entries,
    @NotNull List<SlotAssignmentDto> assignments) {}
