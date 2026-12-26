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

/**
 * The travel module: distances, paths and flight times between starmap objects, which trade routes
 * and the starmap share (ADR-0481, rank 3). It knows no price, rating or stock.
 */
@ApplicationModule(
    allowedDependencies = {
      "audit::api",
      "catalogue::api",
      "kernel",
      "livesync::api",
      "notification::api",
      "platform::api"
    })
package de.greluc.krt.profit.basetool.backend.travel;

import org.springframework.modulith.ApplicationModule;
