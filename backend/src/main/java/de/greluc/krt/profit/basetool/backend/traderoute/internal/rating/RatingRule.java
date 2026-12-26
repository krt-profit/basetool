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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingScale;
import org.jetbrains.annotations.NotNull;

/**
 * How the reports of one scale count (REQ-TRADE-121, REQ-TRADE-125).
 *
 * @param scale the scale
 * @param halfLifeHours after how many hours a report weighs half
 * @param minimumMembers from how many members on there is an aggregate, shown or used by a
 *     threshold
 */
public record RatingRule(@NotNull RatingScale scale, long halfLifeHours, int minimumMembers) {}
