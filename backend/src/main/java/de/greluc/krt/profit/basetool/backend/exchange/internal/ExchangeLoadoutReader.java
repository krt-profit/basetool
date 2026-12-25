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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import org.jetbrains.annotations.NotNull;

/**
 * Who reads loadouts, and what the client may learn beside them (REQ-LXCH-002).
 *
 * @param caller the client, installation and member
 * @param notes whether the client may know about the private notes
 * @param codes whether the client may see share codes
 */
public record ExchangeLoadoutReader(
    @NotNull ExchangeCaller caller, @NotNull NotesAccess notes, boolean codes) {}
