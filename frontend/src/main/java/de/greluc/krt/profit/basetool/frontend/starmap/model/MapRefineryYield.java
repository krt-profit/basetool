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

package de.greluc.krt.profit.basetool.frontend.starmap.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of the backend {@code MapRefineryYield}: the yield bonus of one material at a
 * refinery in percent.
 *
 * @param materialId the material
 * @param name its English name
 * @param nameDe its German game name, or {@code null}
 * @param percent the current bonus
 * @param weekAveragePercent the 7-day average, or {@code null}
 * @param monthAveragePercent the 30-day average, or {@code null}
 */
@DtoMirror
public record MapRefineryYield(
    UUID materialId,
    String name,
    @Nullable String nameDe,
    int percent,
    @Nullable Integer weekAveragePercent,
    @Nullable Integer monthAveragePercent) {}
