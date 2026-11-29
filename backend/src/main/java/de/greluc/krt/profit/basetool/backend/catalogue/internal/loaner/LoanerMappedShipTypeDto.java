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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A ship type a text maps to or is proposed for, as the page „Loaner-Matrix" shows it
 * (REQ-HANGAR-029).
 *
 * @param id the ship type
 * @param name the ship type's name
 * @param resting whether it is a loaner text's type that is no flight-ready game type, so the
 *     mapping to it grants nothing
 */
public record LoanerMappedShipTypeDto(@NotNull UUID id, @NotNull String name, boolean resting) {}
