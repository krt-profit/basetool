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

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.time.Instant;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of the backend {@code MapStockRow}: a row of a stock section (REQ-MAP-020).
 *
 * @param name what lies there, by its English name
 * @param nameDe its German game name, or {@code null}
 * @param detail what tells it apart from others of that name, or {@code null}
 * @param amount how much there is, or {@code null} for a row that stands for itself
 * @param unit what the amount counts, or {@code null} without one
 * @param ownAmount how much of a unit's amount is the caller's own, or {@code null} for none
 * @param orgUnit the shorthand of the org unit that holds it, or {@code null} for own stock
 * @param state how far it is, or {@code null} for what is no refinery order
 * @param dueAt when it is done, or {@code null} when it has no known end
 */
@DtoMirror
public record MapStockRow(
    String name,
    @Nullable String nameDe,
    @Nullable String detail,
    @Nullable Double amount,
    @Nullable @BackendEnumAsString String unit,
    @Nullable Double ownAmount,
    @Nullable String orgUnit,
    @Nullable @BackendEnumAsString String state,
    @Nullable Instant dueAt) {}
