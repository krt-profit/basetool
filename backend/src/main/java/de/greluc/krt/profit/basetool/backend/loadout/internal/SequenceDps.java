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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.NominalProjectile;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponDelayUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequenceMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The damage per second of a whole fire sequence by p4kx formula version 3, {@code
 * sequenceNominalDps}: the damage of every discharge over the time all delays take, the last one
 * included. The mode has to be known and adds no factor of its own.
 */
final class SequenceDps {

  private static final double SECONDS_PER_MINUTE = 60.0d;

  private SequenceDps() {}

  /**
   * One step of a sequence.
   *
   * @param alpha the damage of one discharge, or {@code null} when it has no known one
   * @param delay the delay after each discharge in {@code unit}, or {@code null}
   * @param unit the unit of the delay, or {@code null}
   * @param repetitions the discharges of the step, or {@code null}
   */
  record Step(
      @Nullable NominalProjectile.Channels alpha,
      @Nullable Double delay,
      @Nullable WeaponDelayUnit unit,
      @Nullable Integer repetitions) {

    /**
     * Converts the delay.
     *
     * @return the seconds after one discharge, or {@code null} without a unit and a positive,
     *     finite delay
     */
    private @Nullable Double seconds() {
      if (delay == null || unit == null) {
        return null;
      }
      // The game stores the delay as binary32; the contract computes with exactly that value.
      double stored = delay.floatValue();
      if (!Double.isFinite(stored) || stored <= 0) {
        return null;
      }
      return switch (unit) {
        case RPM -> SECONDS_PER_MINUTE / stored;
        case SECONDS -> stored;
      };
    }
  }

  /**
   * Computes the damage per second.
   *
   * @param mode what the trigger does to the sequence, or {@code null} when unknown
   * @param steps every step in the order of the sequence
   * @return the damage per second by type, or {@code null} without a known mode, without a step or
   *     when an input of any step is missing or invalid
   */
  static @Nullable NominalProjectile.Channels of(
      @Nullable WeaponSequenceMode mode, @NotNull List<Step> steps) {
    if (mode == null || steps.isEmpty()) {
      return null;
    }
    Map<String, Double> damage = new HashMap<>();
    double time = 0;
    for (Step step : steps) {
      NominalProjectile.Channels alpha = step.alpha();
      Double seconds = step.seconds();
      Integer repetitions = step.repetitions();
      if (alpha == null || seconds == null || repetitions == null || repetitions <= 0) {
        return null;
      }
      int shots = repetitions;
      alpha.channels().forEach((type, dealt) -> damage.merge(type, shots * dealt, Double::sum));
      time += shots * seconds;
    }
    double cycle = time;
    damage.replaceAll((_, dealt) -> dealt / cycle);
    NominalProjectile.Channels perSecond = NominalProjectile.Channels.of(damage);
    return Double.isFinite(perSecond.total()) ? perSecond : null;
  }
}
