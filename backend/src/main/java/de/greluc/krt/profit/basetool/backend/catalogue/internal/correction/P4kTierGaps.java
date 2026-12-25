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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto.CostLine;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Finds what the import leaves out of a tier's costs without holding the recipe back: a kind it
 * does not know, and a line without its quantity or its options. The catalogue may state such a
 * line; a correction that adds one would drop an ingredient unseen (REQ-P4K-092).
 */
final class P4kTierGaps {

  /**
   * One occurrence of a gap.
   *
   * @param what the value left out
   * @param occurrence its number among equal ones in the tier, from 1
   */
  record Gap(@NotNull String what, int occurrence) {}

  private final Map<String, Integer> found = new HashMap<>();
  private final Set<Gap> gaps = new HashSet<>();

  private P4kTierGaps() {}

  /**
   * Finds the gaps of a tier.
   *
   * @param tier the tier
   * @return the gaps, equal ones numbered, so a set holds as many as the tier
   */
  @NotNull
  @Unmodifiable
  static Set<Gap> of(@NotNull P4kBlueprintDto.Tier tier) {
    P4kTierGaps gaps = new P4kTierGaps();
    if (tier.mandatory() != null) {
      gaps.line(tier.mandatory());
    }
    gaps.lines(tier.optional());
    return Set.copyOf(gaps.gaps);
  }

  private void add(@NotNull String what) {
    gaps.add(new Gap(what, found.merge(what, 1, Integer::sum)));
  }

  private void lines(@Nullable List<CostLine> lines) {
    if (lines != null) {
      lines.stream().filter(Objects::nonNull).forEach(this::line);
    }
  }

  private void line(@NotNull CostLine line) {
    boolean given =
        switch (line.kind()) {
          case CostLine.SELECT -> line.options() != null;
          case CostLine.RESOURCE -> line.quantityScu() != null;
          case CostLine.ITEM -> line.quantityUnits() != null;
          case null, default -> false;
        };
    if (!given) {
      add("kind " + line.kind());
    }
    if (line.position() != null
        && !P4kBlueprintDto.Position.MANDATORY.equals(line.position().root())
        && !P4kBlueprintDto.Position.OPTIONAL.equals(line.position().root())) {
      add("root " + line.position().root());
    }
    if (line.modifiers() != null) {
      line.modifiers().stream().filter(Objects::nonNull).forEach(this::modifier);
    }
    lines(line.options());
  }

  private void modifier(@NotNull P4kBlueprintDto.Modifier modifier) {
    if (modifier.ranges() == null) {
      return;
    }
    for (P4kBlueprintDto.Range range : modifier.ranges()) {
      if (range != null
          && !P4kBlueprintDto.Range.MULTIPLIER.equals(range.kind())
          && !P4kBlueprintDto.Range.ADDITIVE.equals(range.kind())) {
        add("range " + range.kind());
      }
    }
  }
}
