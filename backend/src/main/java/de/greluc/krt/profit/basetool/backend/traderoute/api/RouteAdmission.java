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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a caller lets a stored route be opened as.
 *
 * @param contentVersion the counter of the content the caller checked, or {@code null} for any
 * @param check looks at what counts in the job before it starts; what it throws reaches the caller,
 *     and nothing is started or stored
 */
public record RouteAdmission(
    @Nullable Long contentVersion, @NotNull Consumer<MemberHoldings> check) {

  /** Lets every route pass. */
  public static final RouteAdmission ANY = new RouteAdmission(null, _ -> {});
}
