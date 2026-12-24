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
 * The personal-inventory module: Mein Inventar, its admin view and the UEX location picker (plan
 * §5.1 rank 7).
 */
@ApplicationModule(
    allowedDependencies = {
      "admin::api",
      "audit::api",
      "catalogue::api",
      "identity::api",
      "kernel",
      "livesync::api",
      "notification::api",
      "orgunit::api",
      "platform::api",
      "scope::api",
      "sharing::api",
      "starmap::api",
      "travel::api"
    })
package de.greluc.krt.profit.basetool.backend.personalinventory;

import org.springframework.modulith.ApplicationModule;
