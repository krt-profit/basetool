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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A disabled scmdb address as the curator page shows it (REQ-P4K-099).
 *
 * @param id the disable
 * @param version the version an enable echoes
 * @param kind the record's kind
 * @param recordGuid the record's GUID
 * @param fieldPath the field path
 * @param expectedValue the value scmdb named when the address was disabled, as JSON
 * @param reason why the address is disabled
 * @param disabledAt when it was disabled
 */
public record ScmdbDisableDto(
    @NotNull UUID id,
    long version,
    @NotNull P4kKind kind,
    @NotNull UUID recordGuid,
    @NotNull String fieldPath,
    @NotNull String expectedValue,
    @NotNull String reason,
    @NotNull Instant disabledAt) {

  /**
   * Reads a disable.
   *
   * @param disable the disable
   * @return the DTO
   */
  @NotNull
  static ScmdbDisableDto of(@NotNull ScmdbDisable disable) {
    return new ScmdbDisableDto(
        disable.getId(),
        disable.getVersion(),
        disable.getKind(),
        disable.getRecordGuid(),
        disable.getFieldPath(),
        disable.getExpectedValue(),
        disable.getReason(),
        disable.getDisabledAt());
  }
}
