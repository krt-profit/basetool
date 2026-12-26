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

import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponDelayUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequence;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequenceMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequenceStep;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import tools.jackson.databind.JsonNode;

/**
 * Reads the steps of the fire modes of one row of {@code configurations.weaponActions} whose root
 * is a {@code sequence}: the delay, its unit and the repetitions of each step (REQ-P4K-119). What a
 * step fires is stated by the combat base of its action, so no step read here is a single shot yet.
 */
final class P4kReducedWeaponSequences {

  /** The node kind that fires its children one after another. */
  private static final String SEQUENCE = "sequence";

  /** The path of a sequence's payload in the evidence. */
  private static final String PAYLOAD = "weaponActions.actionNodes.kind.value.";

  /** The field of a sequence holding what the trigger does to it. */
  private static final String MODE = "mode";

  /** The field of a sequence holding its steps. */
  private static final String ENTRIES = "sequenceEntries";

  private final Map<Shot, WeaponSequence> steps = new HashMap<>();
  private final Set<String> unreadable = new HashSet<>();

  private P4kReducedWeaponSequences() {}

  /**
   * An action a fire mode's sequence fires.
   *
   * @param modeIndex the fire mode's slot
   * @param action the action's source ordinal
   */
  record Shot(int modeIndex, @NotNull String action) {}

  /**
   * The sequences of one row.
   *
   * @param steps the steps that fire each action
   * @param unreadable the paths of the values the row holds in a form the import does not know
   */
  record Read(
      @NotNull @Unmodifiable Map<Shot, WeaponSequence> steps,
      @NotNull @Unmodifiable Set<String> unreadable) {}

  /**
   * Reads the sequences of a row.
   *
   * @param row the {@code configurations.weaponActions} row
   * @return the steps; one that names no action is left out, so its sequence stays incomplete
   */
  @NotNull
  static Read read(@NotNull JsonNode row) {
    P4kReducedWeaponSequences sequences = new P4kReducedWeaponSequences();
    List<JsonNode> nodes = P4kReducedCells.list(row.get("actionNodes"));
    List<JsonNode> roots = P4kReducedCells.list(row.get("fireActions"));
    for (int slot = 0; slot < roots.size(); slot++) {
      Integer root = P4kReducedCells.integer(roots.get(slot));
      if (root != null && root >= 0 && root < nodes.size()) {
        JsonNode kind = P4kReducedCells.field(nodes.get(root), "kind");
        if (SEQUENCE.equals(P4kReducedCells.text(kind.get("type")))) {
          sequences.accept(slot, P4kReducedCells.value(kind.get("value")));
        }
      }
    }
    return new Read(Map.copyOf(sequences.steps), Set.copyOf(sequences.unreadable));
  }

  /**
   * Takes the steps of one sequence.
   *
   * @param slot the fire mode's slot
   * @param sequence the sequence node's payload
   */
  private void accept(int slot, @NotNull JsonNode sequence) {
    JsonNode modeCell = sequence.get(MODE);
    WeaponSequenceMode mode =
        known(WeaponSequenceMode.ofName(P4kReducedCells.text(modeCell)), modeCell, MODE);
    List<JsonNode> entries = P4kReducedCells.list(sequence.get(ENTRIES));
    for (int position = 0; position < entries.size(); position++) {
      JsonNode entry = entries.get(position);
      JsonNode delay = P4kReducedCells.child(entry, "delay");
      JsonNode unit = P4kReducedCells.child(entry, "unit");
      JsonNode repetitions = P4kReducedCells.child(entry, "repetitions");
      WeaponSequenceStep step =
          new WeaponSequenceStep(
              position,
              known(P4kReducedCells.number(delay), delay, ENTRIES + ".delay"),
              known(WeaponDelayUnit.ofName(P4kReducedCells.text(unit)), unit, ENTRIES + ".unit"),
              known(P4kReducedCells.integer(repetitions), repetitions, ENTRIES + ".repetitions"),
              false);
      String action =
          P4kReducedCells.text(P4kReducedCells.child(entry, "actionSourceValueOrdinal"));
      if (action != null) {
        steps.merge(
            new Shot(slot, action),
            new WeaponSequence(mode, entries.size(), List.of(step)),
            WeaponSequence::and);
      }
    }
  }

  /**
   * Notes a value the row holds in a form the import does not know.
   *
   * @param value the value read, or {@code null}
   * @param cell the cell it was read from, or {@code null}
   * @param field the cell's path below the sequence
   * @param <V> the value type
   * @return the value
   */
  @Nullable
  private <V> V known(@Nullable V value, @Nullable JsonNode cell, @NotNull String field) {
    if (value == null && P4kReducedCells.gap(cell) == P4kGap.UNREADABLE) {
      unreadable.add(PAYLOAD + field);
    }
    return value;
  }
}
