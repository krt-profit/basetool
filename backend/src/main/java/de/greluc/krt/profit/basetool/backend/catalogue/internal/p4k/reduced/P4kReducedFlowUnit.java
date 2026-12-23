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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceFlowUnit;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/** An amount union of a resource flow, named by its {@code kind}. */
@Getter
@RequiredArgsConstructor
enum P4kReducedFlowUnit {
  /** Whole power segments. */
  SEGMENTS("powerSegmentResourceUnit", "units", ResourceFlowUnit.POWER_SEGMENT),
  /** Standard resource units per second. */
  STANDARD("standardResourceUnit", "standardResourceUnits", ResourceFlowUnit.SRU_PER_SECOND),
  /** Hundredths of a standard resource unit per second. */
  CENTI("centiResourceUnit", "centiResourceUnits", ResourceFlowUnit.CENTI_SRU_PER_SECOND),
  /** Millionths of a standard resource unit per second. */
  MICRO("microResourceUnit", "microResourceUnits", ResourceFlowUnit.MICRO_SRU_PER_SECOND);

  /** The union's {@code kind}. */
  @NotNull private final String kind;

  /** The union's field holding the amount. */
  @NotNull private final String amount;

  /** The unit the amount is stored in. */
  @NotNull private final ResourceFlowUnit unit;

  /**
   * Names the unit of an amount union.
   *
   * @param union the union, or {@code null}
   * @return the unit, or {@code null} for a kind the import does not know
   */
  @Nullable
  static P4kReducedFlowUnit of(@Nullable JsonNode union) {
    String kind = P4kReducedCells.text(P4kReducedCells.child(union, "kind"));
    for (P4kReducedFlowUnit unit : values()) {
      if (unit.kind.equals(kind)) {
        return unit;
      }
    }
    return null;
  }
}
