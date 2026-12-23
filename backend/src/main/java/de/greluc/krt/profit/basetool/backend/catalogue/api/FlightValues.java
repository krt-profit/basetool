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

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import org.jetbrains.annotations.Nullable;

/**
 * The speed and rotation limits of a flight controller (REQ-P4K-119); {@code null} for a limit that
 * is not stated.
 *
 * @param scmSpeed the highest speed in metres per second in the {@code SCM} mode
 * @param maxSpeed the highest speed in metres per second, that of the {@code NAV} mode
 * @param boostSpeedForward the highest speed in metres per second while boosting forward
 * @param boostSpeedBackward the highest speed in metres per second while boosting backward
 * @param angularVelocityX the highest pitch rate in degrees per second, about the X axis
 * @param angularVelocityY the highest roll rate in degrees per second, about the Y axis
 * @param angularVelocityZ the highest yaw rate in degrees per second, about the Z axis
 */
@Embeddable
public record FlightValues(
    @Column(name = "scm_speed") @Nullable Double scmSpeed,
    @Column(name = "max_speed") @Nullable Double maxSpeed,
    @Column(name = "boost_speed_forward") @Nullable Double boostSpeedForward,
    @Column(name = "boost_speed_backward") @Nullable Double boostSpeedBackward,
    @Column(name = "angular_velocity_x") @Nullable Double angularVelocityX,
    @Column(name = "angular_velocity_y") @Nullable Double angularVelocityY,
    @Column(name = "angular_velocity_z") @Nullable Double angularVelocityZ) {}
