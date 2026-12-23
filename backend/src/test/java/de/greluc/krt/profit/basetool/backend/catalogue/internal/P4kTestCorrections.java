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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Builds the unsaved corrections the import tests lay over a catalogue. */
final class P4kTestCorrections {

  /** The curator every correction of a test is made by. */
  static final UUID CURATOR = UUID.fromString("00000000-0000-0000-0000-00000000c0de");

  /** Non-instantiable holder of static helpers. */
  private P4kTestCorrections() {}

  /**
   * Builds a live correction by a curator.
   *
   * @param kind the kind
   * @param guid the record GUID
   * @param path the field path
   * @param index the list index, or {@code null}
   * @param value the corrected value as JSON
   * @return the unsaved correction
   */
  @NotNull
  static P4kCorrection curators(
      @NotNull P4kKind kind,
      @NotNull UUID guid,
      @NotNull String path,
      @Nullable Integer index,
      @NotNull String value) {
    P4kCorrection correction = new P4kCorrection();
    correction.setKind(kind);
    correction.setRecordGuid(guid);
    correction.setFieldPath(path);
    correction.setListIndex(index);
    correction.setSource(P4kCorrectionSource.CURATOR);
    correction.setCorrectedValue(value);
    correction.setCreatedBy(CURATOR);
    correction.setReasonDe("Der Spielwert ist falsch.");
    correction.setReasonEn("The game value is wrong.");
    return correction;
  }
}
