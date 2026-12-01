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

package de.greluc.krt.profit.basetool.frontend.hangar.model;

import java.util.Arrays;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of the backend {@code HangarEntryKind}: the filter „Alle · Schiffe · Loaner" of
 * „Meine Schiffe" (REQ-HANGAR-042).
 */
public enum HangarEntryKind {
  /** A ship the member owns. */
  SHIP,
  /** A loaner the member's ships grant. */
  LOANER;

  /**
   * Reads a kind from a query value leniently, so a crafted value filters nothing.
   *
   * @param raw the query value, or {@code null}
   * @return the kind, or {@code null} for every entry
   */
  public static @Nullable HangarEntryKind parse(@Nullable String raw) {
    return raw == null
        ? null
        : Arrays.stream(values()).filter(k -> k.name().equals(raw)).findFirst().orElse(null);
  }
}
