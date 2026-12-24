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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.kernel.CanonicalDigest;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutEntryStatus;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * How everything a loadout sets stands against the current Build (REQ-LXCH-003).
 *
 * @param entries the status of each entry by the key of its slot, in the order of the keys
 * @param paint the status of the paint, or {@code null} for the factory one
 */
record LoadoutStatuses(
    @NotNull @Unmodifiable Map<String, LoadoutEntryStatus> entries,
    @Nullable LoadoutEntryStatus paint) {

  /** Stands for a dormant loadout, which nothing judges. */
  static final LoadoutStatuses NONE = new LoadoutStatuses(Map.of(), null);

  /**
   * Copies the statuses.
   *
   * @param entries the status of each entry
   * @param paint the status of the paint
   */
  LoadoutStatuses {
    entries = Collections.unmodifiableMap(new TreeMap<>(entries));
  }

  /**
   * Reads the statuses off a resolved loadout.
   *
   * @param resolved the resolved loadout
   * @return the statuses of all its entries, those without a slot included
   */
  static @NotNull LoadoutStatuses of(@NotNull ResolvedLoadout resolved) {
    Map<String, LoadoutEntryStatus> entries = new TreeMap<>();
    resolved.placedByKey().forEach((key, placed) -> entries.put(key, status(placed.judged())));
    resolved.withoutSlot().forEach(entry -> entries.put(entry.key(), LoadoutEntryStatus.SLOT_GONE));
    return new LoadoutStatuses(entries, status(resolved.paint()));
  }

  /**
   * Returns the status of an entry.
   *
   * @param entry an entry of the loadout
   * @return its status, or {@code null} in a dormant loadout
   */
  @Nullable
  LoadoutEntryStatus of(@NotNull SlotEntry entry) {
    return entries.get(entry.key());
  }

  /**
   * Computes a short text that differs when a status does, for comparing many loadouts without
   * keeping their entries.
   *
   * @return the digest
   */
  @NotNull
  String digest() {
    List<Object> facts = new ArrayList<>();
    facts.add(paint);
    entries.forEach((key, status) -> {
      facts.add(key);
      facts.add(Objects.requireNonNull(status));
    });
    return HexFormat.of().formatHex(CanonicalDigest.of(facts));
  }

  private static @NotNull LoadoutEntryStatus status(@NotNull JudgedEntry judged) {
    if (judged.retired()) {
      return LoadoutEntryStatus.ITEM_RETIRED;
    }
    return switch (judged.fit().verdict()) {
      case FITS -> LoadoutEntryStatus.FITS;
      case UNVERIFIED -> LoadoutEntryStatus.UNVERIFIED;
      case DOES_NOT_FIT -> LoadoutEntryStatus.NO_LONGER_FITS;
    };
  }

  private static @Nullable LoadoutEntryStatus status(@Nullable ResolvedPaint paint) {
    if (paint == null) {
      return null;
    }
    if (!paint.item().selectable()) {
      return LoadoutEntryStatus.ITEM_RETIRED;
    }
    return paint.ofShipType() ? LoadoutEntryStatus.FITS : LoadoutEntryStatus.NO_LONGER_FITS;
  }
}
