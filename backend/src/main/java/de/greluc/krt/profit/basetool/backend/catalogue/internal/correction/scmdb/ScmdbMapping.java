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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionPath;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the scmdb set means for one export (REQ-P4K-098): the values its entries name for the
 * export's records, and the entries about a record of the export that map onto nothing.
 *
 * @param targets the values to correct, in entry order
 * @param unmapped the entries that map onto no correctable value, in entry order
 */
public record ScmdbMapping(
    @NotNull @Unmodifiable List<Target> targets, @NotNull @Unmodifiable List<Unmapped> unmapped) {

  /**
   * Copies the lists.
   *
   * @param targets the targets
   * @param unmapped the unmapped entries
   */
  public ScmdbMapping {
    targets = List.copyOf(targets);
    unmapped = List.copyOf(unmapped);
  }

  /**
   * A value an scmdb entry names for an address of the export, other than the export's own.
   *
   * @param entry the entry
   * @param kind the record's kind
   * @param record the record as the export lists it
   * @param recordGuid the record's GUID
   * @param path the field path within the record
   * @param value the value as canonical JSON
   */
  public record Target(
      @NotNull ScmdbEntry entry,
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull UUID recordGuid,
      @NotNull P4kCorrectionPath path,
      @NotNull String value) {}

  /**
   * An scmdb entry about a record of the export that maps onto no correctable value.
   *
   * @param entry the entry
   * @param kind the record's kind
   * @param record the record as the export lists it
   */
  public record Unmapped(
      @NotNull ScmdbEntry entry, @NotNull P4kKind kind, @NotNull P4kRecord record) {}
}
