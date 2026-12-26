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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCommodityDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the commodity join knows a record by: its {@code subtypeGuid}, its English name and its
 * {@code typeGuid}, each the stored one of its material where the catalogue does not tell it
 * (REQ-P4K-003, REQ-P4K-071).
 *
 * @param subtype the {@code subtypeGuid}, or {@code null} without one
 * @param isSubtypeKnown whether the catalogue or a stored material tells the {@code subtypeGuid}
 * @param name the English name, folded, or {@code null} without one
 * @param isNameKnown whether the catalogue or a stored material tells the name
 * @param group the {@code typeGuid}, or {@code null} without one
 * @param isGroupKnown whether the catalogue or a stored material tells the {@code typeGuid}
 */
record P4kCommodityIdentity(
    @Nullable UUID subtype,
    boolean isSubtypeKnown,
    @Nullable String name,
    boolean isNameKnown,
    @Nullable UUID group,
    boolean isGroupKnown) {

  /**
   * What makes records packagings of one commodity.
   *
   * @param subtype the shared {@code subtypeGuid}
   * @param name the shared English name, folded
   * @param group the shared {@code typeGuid}, or {@code null}
   */
  record Packaging(@NotNull UUID subtype, @NotNull String name, @Nullable UUID group) {}

  /**
   * Reads what a record is known by.
   *
   * @param record the record
   * @param stored finds the stored material of a GUID
   * @param rows what the stored rows hold within the run
   * @return its identity
   */
  @NotNull
  static P4kCommodityIdentity of(
      @NotNull P4kCommodityDto record,
      @NotNull Function<UUID, @Nullable Material> stored,
      @NotNull P4kRunRows rows) {
    boolean subtypeTold = !record.subtypeGuid().keepsStored();
    boolean nameTold = record.name() != null && !P4kLocalisedText.isUnreadable(record.name());
    boolean groupTold = !record.typeGuid().keepsStored();
    UUID guid = record.parsedGuid();
    Material row =
        guid == null || (subtypeTold && nameTold && groupTold) ? null : stored.apply(guid);
    MaterialCategory category = row == null ? null : row.getCategory();
    UUID storedSubtype = row == null ? null : row.getP4kSubtypeUuid();
    String storedName = row == null ? null : rows.name(row);
    UUID storedGroup = category == null ? null : rows.p4kUuid(category);
    return new P4kCommodityIdentity(
        subtypeTold ? P4kGuids.parse(record.subtypeGuid().value()) : storedSubtype,
        subtypeTold || storedSubtype != null,
        P4kMatchKeys.fold(nameTold ? record.nameEn() : storedName),
        nameTold || row != null,
        groupTold ? P4kGuids.parse(record.typeGuid().value()) : storedGroup,
        groupTold || row != null);
  }

  /**
   * Returns what the record shares with the packagings of its commodity.
   *
   * @return the shared values, or {@code null} without a {@code subtypeGuid} or an English name and
   *     for a record of which nobody knows them all
   */
  @Nullable
  Packaging packaging() {
    return subtype == null || name == null || name.isEmpty() || !isNameKnown || !isGroupKnown
        ? null
        : new Packaging(subtype, name, group);
  }

  /**
   * Finds the commodity a record of which nobody knows the name or the {@code typeGuid} is a
   * packaging of.
   *
   * @param packagings the packagings of the other records
   * @return the only one that shares what is known of the record, or {@code null} when none or
   *     several do or everything is known
   */
  @Nullable
  Packaging onlyOneOf(@NotNull Set<Packaging> packagings) {
    if (isNameKnown && isGroupKnown) {
      return null;
    }
    List<Packaging> possible =
        packagings.stream()
            .filter(packaging -> packaging.subtype().equals(subtype))
            .filter(packaging -> !isNameKnown || packaging.name().equals(name))
            .filter(packaging -> !isGroupKnown || Objects.equals(packaging.group(), group))
            .toList();
    return possible.size() == 1 ? possible.getFirst() : null;
  }
}
