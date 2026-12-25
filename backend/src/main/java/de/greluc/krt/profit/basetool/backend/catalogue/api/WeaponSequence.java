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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The steps of a weapon's fire sequence that fire the shot of one fire-mode entry (REQ-P4K-119).
 *
 * @param mode what the trigger does to the sequence, or {@code null} when unstated
 * @param length how many steps the whole sequence has, those of other entries included
 * @param steps the steps that fire this entry's shot, in the order of the sequence
 */
public record WeaponSequence(
    @Nullable WeaponSequenceMode mode,
    int length,
    @NotNull @Unmodifiable List<WeaponSequenceStep> steps) {

  /**
   * Copies the steps.
   *
   * @param mode what the trigger does
   * @param length the number of steps of the whole sequence
   * @param steps the steps of this entry
   */
  public WeaponSequence {
    steps = List.copyOf(steps);
  }

  /**
   * Adds the steps of another entry of the same sequence.
   *
   * @param other the other entry's part of the sequence
   * @return the steps of both in the order of the sequence
   */
  @NotNull
  public WeaponSequence and(@NotNull WeaponSequence other) {
    return new WeaponSequence(
        mode,
        length,
        Stream.concat(steps.stream(), other.steps.stream())
            .sorted(Comparator.comparingInt(WeaponSequenceStep::position))
            .toList());
  }
}
