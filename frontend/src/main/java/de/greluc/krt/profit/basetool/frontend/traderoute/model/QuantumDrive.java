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

package de.greluc.krt.profit.basetool.frontend.traderoute.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;

/**
 * Frontend mirror of the backend {@code QuantumDrive}: the values of a quantum drive the travel
 * time follows from (REQ-TRADE-011).
 *
 * @param driveSpeed the cruise speed in m/s
 * @param engageSpeed the speed in m/s at which the second acceleration stage begins
 * @param stageOneAcceleration the constant acceleration of the first stage in m/s²
 * @param stageTwoAcceleration the acceleration in m/s² the second stage reaches at cruise speed
 * @param spoolUpSeconds how long the drive spools before a jump, in seconds
 * @param cooldownSeconds how long the drive cools down after a jump, in seconds
 */
@DtoMirror
public record QuantumDrive(
    double driveSpeed,
    double engageSpeed,
    double stageOneAcceleration,
    double stageTwoAcceleration,
    double spoolUpSeconds,
    double cooldownSeconds) {}
