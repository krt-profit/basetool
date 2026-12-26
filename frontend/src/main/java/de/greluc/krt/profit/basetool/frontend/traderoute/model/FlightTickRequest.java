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
import java.math.BigDecimal;

/**
 * Frontend mirror of the backend {@code FlightTickRequest}: ticks or unticks a loading job
 * (REQ-TRADE-139).
 *
 * @param ticked whether the job is done
 * @param scu what was traded, or {@code null} for the planned quantity; ignored when unticking
 * @param price the aUEC per SCU, or {@code null} for the planned price; ignored when unticking
 * @param version the version of the job the caller sees
 */
@DtoMirror
public record FlightTickRequest(Boolean ticked, Integer scu, BigDecimal price, Long version) {}
