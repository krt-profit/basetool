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

import lombok.With;
import org.jetbrains.annotations.Nullable;

/**
 * One step of a weapon's fire sequence as the catalogue states it (REQ-P4K-119).
 *
 * @param position the step's place in the sequence, counted from zero
 * @param delay the delay after each discharge in {@code unit}, or {@code null} when unstated
 * @param unit the unit of the delay, or {@code null} when unstated
 * @param repetitions the discharges of the step, the first one included, or {@code null} when
 *     unstated
 * @param singleShot whether each discharge is one shot of a single or rapid action; {@code false}
 *     for a burst, whose own timing the step does not carry
 */
public record WeaponSequenceStep(
    int position,
    @Nullable Double delay,
    @Nullable WeaponDelayUnit unit,
    @Nullable Integer repetitions,
    @With boolean singleShot) {}
