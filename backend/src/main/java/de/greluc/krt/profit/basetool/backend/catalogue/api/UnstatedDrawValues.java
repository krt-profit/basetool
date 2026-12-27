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

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import org.jetbrains.annotations.NotNull;

/**
 * The resources an item draws although the catalogue does not state how much it draws while online
 * (REQ-P4K-119, REQ-LCALC-004); neither for an item that states each draw or draws nothing.
 *
 * @param power whether that holds for power
 * @param coolant whether that holds for coolant
 */
@Embeddable
public record UnstatedDrawValues(
    @Column(name = "power") @NotNull Boolean power,
    @Column(name = "coolant") @NotNull Boolean coolant) {}
