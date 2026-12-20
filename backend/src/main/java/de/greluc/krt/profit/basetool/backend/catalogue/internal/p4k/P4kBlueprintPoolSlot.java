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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import org.jetbrains.annotations.NotNull;

/**
 * One slot of a catalogue blueprint pool (REQ-P4K-106): the blueprint a contract may reward and its
 * weight in the draw.
 *
 * @param blueprintGuid the GUID of the blueprint, also when the catalogue lacks the blueprint; the
 *     absent value for a slot that names none
 * @param weight the slot's weight; the absent value when the catalogue states none
 * @param origin the strictest origin of the slot's cells, so a slot the catalogue states as empty
 *     keeps the origin of that statement (REQ-P4K-085)
 */
public record P4kBlueprintPoolSlot(
    @NotNull P4kSourced<String> blueprintGuid,
    @NotNull P4kSourced<Double> weight,
    @NotNull P4kValueOrigin origin) {}
