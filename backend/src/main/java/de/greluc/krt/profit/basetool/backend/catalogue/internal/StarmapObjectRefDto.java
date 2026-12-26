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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Another starmap object, named so the admin starmap page can show a reference to it. The names are
 * game texts and reach admins only.
 *
 * @param id the object
 * @param guid the object's P4K GUID
 * @param className the Record name, or {@code null}
 * @param name the English P4K name, or {@code null}
 * @param nameDe the German P4K name, or {@code null}
 */
public record StarmapObjectRefDto(
    @NotNull UUID id,
    @NotNull UUID guid,
    @Nullable String className,
    @Nullable String name,
    @Nullable String nameDe) {

  /**
   * Names an object.
   *
   * @param object the stored object
   * @return the reference
   */
  @NotNull
  static StarmapObjectRefDto of(@NotNull StarmapObject object) {
    return new StarmapObjectRefDto(
        Objects.requireNonNull(object.getId()),
        object.getP4kUuid(),
        object.getClassName(),
        object.getName(),
        object.getNameDe());
  }
}
