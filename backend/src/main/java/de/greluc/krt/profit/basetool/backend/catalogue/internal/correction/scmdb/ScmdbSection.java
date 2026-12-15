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

import java.util.Locale;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** A section of scmdb's corrections file (REQ-P4K-097). */
@Getter
@RequiredArgsConstructor
public enum ScmdbSection {

  /** Per blueprint GUID: a value of the blueprint, mapped onto a correction. */
  BLUEPRINT_RECORD("blueprintRecords", true),

  /** Per pool GUID: duplicate blueprint references; stored and counted, not applied. */
  BLUEPRINT_POOL("blueprintPools", false),

  /** Per entity-class GUID: a value of the item, mapped onto a correction. */
  ENTITY("entities", true),

  /** Per contract debug name: a value of the contract; stored and counted, not applied. */
  CONTRACT("contracts", false);

  /** The section's key in the file. */
  @NotNull private final String fileKey;

  /** Whether the Basetool maps the section's entries onto corrections. */
  private final boolean mapped;

  /**
   * The section's tag value on the entry gauge.
   *
   * @return the name in lower case
   */
  @NotNull
  public String tag() {
    return name().toLowerCase(Locale.ROOT);
  }
}
