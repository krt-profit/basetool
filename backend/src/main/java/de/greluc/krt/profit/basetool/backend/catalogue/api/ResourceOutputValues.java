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
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import org.jetbrains.annotations.Nullable;

/**
 * What a component generates (REQ-P4K-119); an amount and its unit are stated together or not at
 * all.
 *
 * @param power the power generated, or {@code null} for none
 * @param powerUnit the unit of the power
 * @param coolant the coolant generated, or {@code null} for none
 * @param coolantUnit the unit of the coolant
 */
@Embeddable
public record ResourceOutputValues(
    @Column(name = "power") @Nullable Double power,
    @Enumerated(EnumType.STRING) @Column(name = "power_unit", length = 32) @Nullable
        ResourceFlowUnit powerUnit,
    @Column(name = "coolant") @Nullable Double coolant,
    @Enumerated(EnumType.STRING) @Column(name = "coolant_unit", length = 32) @Nullable
        ResourceFlowUnit coolantUnit) {}
