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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.SignatureValues;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPartDto;
import org.jetbrains.annotations.NotNull;

/**
 * The stored signature of one mounted part; no rule adds the parts up to that of the ship
 * (REQ-LCALC-003).
 *
 * @param part the part with its slot
 * @param signature its electromagnetic and infrared signature
 */
public record LoadoutSignatureDto(@NotNull SlotPartDto part, @NotNull SignatureValues signature) {}
