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

package de.greluc.krt.profit.basetool.frontend.blueprint.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of the backend mining laser values: a crafted mining laser's throttle minimum and
 * modifiers, which ingredient quality does not change (REQ-P4K-105).
 *
 * @param throttleMinimum the share of its full power, from 0 to 1, the laser can be throttled down
 *     to
 * @param instability the change in percent of the rock's instability
 * @param optimalWindowSize the change in percent of the optimal charge window's size
 * @param optimalWindowRate the change in percent of the rate at which the optimal charge window
 *     fills
 * @param resistance the change in percent of the rock's resistance
 * @param shatterDamage the change in percent of the damage a shattering rock deals
 * @param clusterFactor the change in percent of the cluster factor
 * @param catastrophicWindowRate the change in percent of the rate at which the catastrophic charge
 *     window fills
 * @param inertMaterial the change in percent of the inert material the extraction gathers
 */
@DtoMirror
public record BlueprintMiningLaserDto(
    @Nullable Double throttleMinimum,
    @Nullable Double instability,
    @Nullable Double optimalWindowSize,
    @Nullable Double optimalWindowRate,
    @Nullable Double resistance,
    @Nullable Double shatterDamage,
    @Nullable Double clusterFactor,
    @Nullable Double catastrophicWindowRate,
    @Nullable Double inertMaterial) {}
