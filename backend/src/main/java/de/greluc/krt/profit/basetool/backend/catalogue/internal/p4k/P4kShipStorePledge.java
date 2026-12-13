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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One row of p4kx's curated {@code shipStorePledges} dataset: a ship RSI sells that players cannot
 * fly yet (REQ-P4K-087). The row carries no GUID; {@link #guid()} is a name-based UUID of its RSI
 * id, the key of its review cases and report rows.
 *
 * @param rsiId RSI's ship id
 * @param slug the last segment of the ship's RSI pledge URL
 * @param storeName RSI's short store name, which is also its Ship Matrix name
 * @param manufacturerCode RSI's manufacturer code, e.g. {@code AEGS}
 * @param productionStatus RSI's production status, e.g. {@code in-concept}
 */
public record P4kShipStorePledge(
    @Nullable Integer rsiId,
    @Nullable String slug,
    @Nullable String storeName,
    @Nullable String manufacturerCode,
    @Nullable String productionStatus)
    implements P4kRecord {

  /** The prefix of the key {@link #keyGuid(int)} derives the GUID from. */
  private static final String KEY_PREFIX = "rsi-pledge:";

  /**
   * Derives the GUID that stands for an RSI id in review cases and report rows.
   *
   * @param rsiId the RSI ship id
   * @return a name-based UUID of the id
   */
  @NotNull
  public static UUID keyGuid(int rsiId) {
    return UUID.nameUUIDFromBytes((KEY_PREFIX + rsiId).getBytes(StandardCharsets.UTF_8));
  }

  /**
   * Returns the name-based GUID of the row's RSI id.
   *
   * @return the GUID text, or {@code null} for a row without an RSI id
   */
  @Nullable
  @Override
  public String guid() {
    return rsiId == null ? null : keyGuid(rsiId).toString();
  }

  /**
   * Returns the slug, the row's technical name in the report.
   *
   * @return the slug, or {@code null}
   */
  @Nullable
  @Override
  public String className() {
    return slug;
  }

  /**
   * Returns no record path: the row is no game record.
   *
   * @return {@code null}
   */
  @Nullable
  @Override
  public String recordPath() {
    return null;
  }

  /**
   * Returns the store name as the row's English name.
   *
   * @return the name, or {@code null} without a store name
   */
  @Nullable
  @Override
  public P4kLocalisedText name() {
    return storeName == null ? null : P4kLocalisedText.unattested(null, storeName, null);
  }
}
