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

package de.greluc.krt.profit.basetool.testsupport.starmap;

import de.greluc.krt.profit.basetool.testsupport.starmap.SurfacePacks.Variant;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** One deliberate defect per synthetic document, with its expected consumer outcome. */
@RequiredArgsConstructor
public enum SurfaceFailure {
  BAD_VERSION(Category.VERSION, "\"formatVersion\":1", "\"formatVersion\":2"),
  BAD_PROJECTION(Category.SEMANTICS, "equirectangular-z-up-north-first-negative-x", "flat"),
  BAD_METHOD(Category.SEMANTICS, "stellarGranulation", "unknownMethod"),
  BAD_KIND(Category.SEMANTICS, "\"kind\":\"moon\"", "\"kind\":\"comet\""),
  DUPLICATE_KEY(Category.MALFORMED, "\"baseKm\":0", "\"baseKm\":0,\"baseKm\":1"),
  WRONG_TYPE(Category.MALFORMED, "\"width\":1024", "\"width\":\"1024\""),
  BAD_VECTOR(Category.MALFORMED, "[1,0.8,0.6]", "[1,0.8]"),
  MISSING_MARKER(Category.MALFORMED, "\"containsEncryptedSource\":false,", ""),
  MISSING_RADIUS(Category.MALFORMED, "\"radiusMetres\":null,", ""),
  NULL_NATIVE(
      Category.MALFORMED, "\"gasGiant\":false,", "\"gasGiant\":false,\"nativeColourPng\":null,"),
  NULL_ATMOSPHERE(
      Category.MALFORMED, "\"kind\":\"moon\",", "\"kind\":\"moon\",\"atmosphere\":null,"),
  STAR_GAS_FLAG(
      Category.COMBINATION, "\"kind\":\"star\",", "\"kind\":\"star\",\"gasGiant\":false,"),
  GAS_WITH_TERRAIN(Category.COMBINATION, "\"gasGiant\":false", "\"gasGiant\":true"),
  INCOMPLETE_RELIEF(Category.COMBINATION, SurfacePacks.HEIGHT_MAPPING, "null"),
  DUPLICATE_GUID(
      Category.AMBIGUOUS,
      "abcd1234-5000-4000-8000-000000000005",
      "ABCD1234-5000-4000-8000-000000000002"),
  UNKNOWN_CHANNEL(Category.UNVERIFIED, "\"channel\":\"LIVE\"", "\"channel\":null"),
  UNKNOWN_BUILD(Category.UNVERIFIED, SurfacePacks.BUILD, "null");

  /** Diagnostic-only inputs and rejected inputs are both ineligible for activation. */
  public enum Category {
    MALFORMED,
    VERSION,
    SEMANTICS,
    COMBINATION,
    AMBIGUOUS,
    UNVERIFIED
  }

  /** Expected primary diagnostic for the input. */
  @Getter private final Category category;

  private final String original;
  private final String replacement;

  /**
   * Changes the first occurrence of one fragment in a valid compact export.
   *
   * @return the unbindable JSON including any duplicate members
   * @throws IllegalStateException when the base fixture no longer contains the fragment
   */
  public @NotNull String json() {
    String base = SurfacePacks.json(Variant.COMPACT);
    int start = base.indexOf(original);
    if (start < 0) {
      throw new IllegalStateException("Missing synthetic fragment for " + name());
    }
    return base.substring(0, start) + replacement + base.substring(start + original.length());
  }
}
