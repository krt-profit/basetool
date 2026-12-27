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

package de.greluc.krt.profit.basetool.backend.sharing.internal;

import de.greluc.krt.profit.basetool.backend.sharing.api.OpenedShare;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jetbrains.annotations.NotNull;

/**
 * What a code opens and the code in the form its links carry.
 *
 * @param kind the kind of share
 * @param code the ten characters in upper case, without hyphens
 */
public record ShareLookupDto(
    @NotNull ShareKind kind,
    @Schema(description = "The code without hyphens, as a link to the share carries it.") @NotNull
        String code) {

  /**
   * Builds the answer of a resolved code.
   *
   * @param share the resolved code
   * @return the answer
   */
  public static @NotNull ShareLookupDto of(@NotNull OpenedShare share) {
    return new ShareLookupDto(share.target().kind(), share.code().value());
  }

  /**
   * Names the kind without the code (REQ-TRADE-089).
   *
   * @return the kind only
   */
  @Override
  public @NotNull String toString() {
    return "ShareLookupDto[kind=" + kind + ", code=***]";
  }
}
