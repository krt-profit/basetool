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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A storage place's starmap object as the change report and a review case name it: the object's
 * identity with the name of its place, which is curated and no game text.
 *
 * @param object the object
 * @param place the place's name
 * @param rows what the object holds within the run
 */
record P4kStoragePlaceRecord(
    @NotNull StarmapObject object, @NotNull String place, @NotNull P4kRunRows rows)
    implements P4kRecord {

  @Override
  public @NotNull String guid() {
    return String.valueOf(rows.p4kUuid(object));
  }

  @Override
  public @Nullable String className() {
    return rows.className(object);
  }

  @Override
  public @Nullable String recordPath() {
    return rows.recordPath(object);
  }

  @Override
  public @NotNull P4kLocalisedText name() {
    return P4kLocalisedText.unattested(null, place, null);
  }
}
