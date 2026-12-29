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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.uex;

import org.jetbrains.annotations.Nullable;

/**
 * Response of UEX Corp's {@code /game_versions}, whose payload is one object instead of rows.
 *
 * @param status the envelope's status, {@code "ok"} on success
 * @param data the versions UEX works with
 */
public record UexGameVersionsDto(@Nullable String status, @Nullable Versions data) {

  /**
   * The game versions UEX works with.
   *
   * @param live the version of the live servers
   */
  public record Versions(@Nullable String live) {}
}
