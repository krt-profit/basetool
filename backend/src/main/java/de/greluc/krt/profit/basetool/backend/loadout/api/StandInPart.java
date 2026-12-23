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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A slot on which the factory part counts instead of what the loadout sets (REQ-LOADOUT-017).
 *
 * @param slot the port names from the ship down, joined with {@code /}
 * @param kind the equipment the slot takes, or {@code null} when it is no longer one
 * @param reason why the factory part counts
 */
public record StandInPart(
    @NotNull String slot, @Nullable LoadoutSlotKind kind, @NotNull StandInReason reason) {}
