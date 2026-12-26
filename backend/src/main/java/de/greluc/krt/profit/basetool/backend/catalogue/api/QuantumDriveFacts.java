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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the catalogue holds of a quantum drive for the travel-time model (REQ-TRADE-011); a value
 * the game files do not state is {@code null}.
 *
 * @param gameItemId the item
 * @param subType the item's subtype, or {@code null}
 * @param size the item's size, or {@code null}
 * @param selectable whether a new reference may take the item
 * @param driveSpeed the cruise speed in m/s
 * @param engageSpeed the speed in m/s at which the second acceleration stage begins
 * @param stageOneAcceleration the first stage's acceleration in m/s²
 * @param stageTwoAcceleration the second stage's acceleration in m/s²
 * @param spoolUpSeconds the spool-up time in seconds
 * @param cooldownSeconds the cooldown in seconds
 */
public record QuantumDriveFacts(
    @NotNull UUID gameItemId,
    @Nullable String subType,
    @Nullable Integer size,
    boolean selectable,
    @Nullable Double driveSpeed,
    @Nullable Double engageSpeed,
    @Nullable Double stageOneAcceleration,
    @Nullable Double stageTwoAcceleration,
    @Nullable Double spoolUpSeconds,
    @Nullable Double cooldownSeconds) {}
