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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the one modifier of a gameplay property inside a slot of a blueprint and names its path
 * (REQ-P4K-098): every cost line of every tier is walked, a line whose slot matches without case
 * opens the slot for itself and the lines below it, and the path names a line by its slot where no
 * sibling shares it, else by its position.
 */
final class ScmdbModifierSearch {

  /** The slot, matched without case. */
  private final String slot;

  /** The GUIDs of the gameplay property. */
  private final Set<String> properties;

  /** The paths of the matching modifiers. */
  private final List<String> found = new ArrayList<>();

  /** Whether a matching modifier holds other than exactly one range. */
  private boolean unclear;

  /**
   * Starts a search.
   *
   * @param slot the slot
   * @param properties the property GUIDs
   */
  private ScmdbModifierSearch(@NotNull String slot, @NotNull Set<String> properties) {
    this.slot = slot;
    this.properties = properties;
  }

  /**
   * Finds the path of the one modifier of a property in a slot.
   *
   * @param blueprint the blueprint as the export lists it
   * @param slot the slot, matched without case
   * @param properties the GUIDs of the gameplay property
   * @return the path to the modifier, e.g. {@code tiers[0].mandatory.options[slot=SEGMENT
   *     PANELING].modifiers[propertyGuid=…]}; {@code null} when none or several match, or the match
   *     holds other than one range
   */
  @Nullable
  static String find(
      @NotNull P4kBlueprintDto blueprint, @NotNull String slot, @NotNull Set<String> properties) {
    ScmdbModifierSearch search = new ScmdbModifierSearch(slot, properties);
    List<P4kBlueprintDto.Tier> tiers = blueprint.tiers();
    if (tiers == null) {
      return null;
    }
    for (int t = 0; t < tiers.size(); t++) {
      P4kBlueprintDto.Tier tier = tiers.get(t);
      String prefix = "tiers[" + t + "]";
      P4kBlueprintDto.CostLine mandatory = tier.mandatory();
      if (mandatory != null) {
        search.walk(mandatory, prefix + ".mandatory", false);
      }
      search.walkAll(tier.optional(), prefix + ".optional", false);
    }
    return search.found.size() == 1 && !search.unclear ? search.found.getFirst() : null;
  }

  /**
   * Walks each line of a list the export gives.
   *
   * @param lines the lines, a line the export does not give {@code null}, or {@code null}
   * @param path the list's path
   * @param inSlot whether the list lies in the slot
   */
  private void walkAll(
      @Nullable List<P4kBlueprintDto.CostLine> lines, @NotNull String path, boolean inSlot) {
    if (lines == null) {
      return;
    }
    for (int i = 0; i < lines.size(); i++) {
      P4kBlueprintDto.CostLine line = lines.get(i);
      if (line != null) {
        walk(line, path + "[" + selector(lines, line, i) + "]", inSlot);
      }
    }
  }

  /**
   * Walks one line and the lines below it.
   *
   * @param line the line
   * @param path the line's path
   * @param inSlot whether the line lies in the slot
   */
  private void walk(@NotNull P4kBlueprintDto.CostLine line, @NotNull String path, boolean inSlot) {
    String own = line.slot();
    boolean slotted = inSlot || (own != null && own.equalsIgnoreCase(slot));
    List<P4kBlueprintDto.Modifier> modifiers = line.modifiers();
    if (slotted && modifiers != null) {
      for (P4kBlueprintDto.Modifier modifier : modifiers) {
        String property = modifier == null ? null : modifier.propertyGuid();
        if (property != null && properties.contains(property)) {
          List<P4kBlueprintDto.Range> ranges = modifier.ranges();
          found.add(path + ".modifiers[propertyGuid=" + property + "]");
          unclear |= ranges == null || ranges.size() != 1;
        }
      }
    }
    walkAll(line.options(), path + ".options", slotted);
  }

  /**
   * Names a line in its list: by its slot where no sibling shares it and the slot can stand in a
   * selector, else by its position.
   *
   * @param lines the list
   * @param line the line
   * @param index the line's position
   * @return the selector text
   */
  @NotNull
  private static String selector(
      @NotNull List<P4kBlueprintDto.CostLine> lines,
      @NotNull P4kBlueprintDto.CostLine line,
      int index) {
    String own = line.slot();
    if (own == null || own.isEmpty() || own.indexOf('[') >= 0 || own.indexOf(']') >= 0) {
      return Integer.toString(index);
    }
    for (int i = 0; i < lines.size(); i++) {
      P4kBlueprintDto.CostLine sibling = lines.get(i);
      if (i != index && sibling != null && own.equals(sibling.slot())) {
        return Integer.toString(index);
      }
    }
    return "slot=" + own;
  }
}
