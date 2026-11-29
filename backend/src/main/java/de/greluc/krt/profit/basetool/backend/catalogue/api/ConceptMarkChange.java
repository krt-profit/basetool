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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * One ship type whose concept-ship mark moved in a catalogue trigger (REQ-P4K-081), as {@link
 * ConceptMarkObserver} hears it.
 *
 * @param shipTypeId the ship type
 * @param shipTypeName its name, the only text a notice names
 * @param conceptShip {@code true} when the type became a concept ship, {@code false} when it lost
 *     the mark
 */
public record ConceptMarkChange(
    @NotNull UUID shipTypeId, @NotNull String shipTypeName, boolean conceptShip) {}
