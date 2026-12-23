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
 * The electromagnetic and infrared signature of an item's resource component by its state
 * (REQ-P4K-119); {@code null} for a state the component does not have.
 *
 * @param onlineEm the nominal electromagnetic signature while the component is online
 * @param onlineIr the nominal infrared signature while the component is online
 * @param travellingEm the nominal electromagnetic signature of a quantum drive while it travels
 * @param travellingIr the nominal infrared signature of a quantum drive while it travels
 */
@Embeddable
public record SignatureValues(
    @Column(name = "online_em") @Nullable Double onlineEm,
    @Column(name = "online_ir") @Nullable Double onlineIr,
    @Column(name = "travelling_em") @Nullable Double travellingEm,
    @Column(name = "travelling_ir") @Nullable Double travellingIr) {}
