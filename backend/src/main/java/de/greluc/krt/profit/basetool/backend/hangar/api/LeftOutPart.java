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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * An item a restored loadout named and did not get back, because the catalogue no longer holds it
 * (REQ-LOADOUT-019).
 *
 * @param loadoutId the restored loadout
 * @param loadout its name, member free text
 * @param slot the path of the slot the part was in, or {@code null} for the loadout's paint
 * @param name what the item was called, or {@code null} when the capture kept no name
 * @param nameDe its German name, or {@code null}
 */
public record LeftOutPart(
    @NotNull UUID loadoutId,
    @NotNull String loadout,
    @Nullable String slot,
    @Nullable String name,
    @Nullable String nameDe) {}
