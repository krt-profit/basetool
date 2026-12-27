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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A stop of an edited route with what the member did to it.
 *
 * @param terminalId the terminal
 * @param pinned whether it keeps its position when the rest is optimised
 * @param inserted whether an edit brought it in
 */
public record EditedStop(@NotNull UUID terminalId, boolean pinned, boolean inserted) {}
