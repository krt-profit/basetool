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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Which loadout of a ship is active (REQ-LOADOUT-002).
 *
 * @param loadoutId the active loadout, or {@code null} while the default loadout counts
 * @param markedAt when it was marked, or {@code null} while none is active
 * @param activeVersion the ship's counter of the mark, echoed by {@code ActiveLoadoutRequest}
 */
@DtoMirror
public record ActiveLoadoutDto(
    @Nullable UUID loadoutId, @Nullable Instant markedAt, long activeVersion) {}
