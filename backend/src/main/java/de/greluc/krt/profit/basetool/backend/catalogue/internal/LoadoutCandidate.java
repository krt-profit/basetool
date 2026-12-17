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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The facts of a catalogue item the fit rule reads (REQ-P4K-103); its tags are read apart.
 *
 * @param id the catalogue item
 * @param name the item's name
 * @param nameDe the item's German name, or {@code null}
 * @param type the item's type in the game files, or {@code null}
 * @param subType the item's subtype in the game files, or {@code null}
 * @param size the item's size in the game files, or {@code null}
 */
public record LoadoutCandidate(
    @NotNull UUID id,
    @NotNull String name,
    @Nullable String nameDe,
    @Nullable String type,
    @Nullable String subType,
    @Nullable Integer size) {}
