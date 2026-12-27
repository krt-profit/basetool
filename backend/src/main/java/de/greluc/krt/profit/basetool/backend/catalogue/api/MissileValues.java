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
import jakarta.persistence.Embedded;
import org.jetbrains.annotations.Nullable;

/**
 * What a missile, torpedo or bomb deals when it explodes (REQ-P4K-119).
 *
 * @param damage the damage, or {@code null} when no type is stated
 * @param minRadius the radius in metres up to which it deals its full damage, or {@code null}
 * @param maxRadius the radius in metres at which its damage ends, or {@code null}
 */
@Embeddable
public record MissileValues(
    @Embedded @Nullable DamageByType damage,
    @Column(name = "min_radius") @Nullable Double minRadius,
    @Column(name = "max_radius") @Nullable Double maxRadius) {}
