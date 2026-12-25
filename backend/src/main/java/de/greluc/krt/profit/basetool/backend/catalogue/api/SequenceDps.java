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

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The damage per second of a whole fire sequence by p4kx formula version 3, {@code
 * sequenceNominalDps}: the damage of every discharge over the time all delays take, the last one
 * included. The mode has to be known and adds no factor of its own. The value rests on {@link
 * ValueAssumption#SEQUENCE_TIMING}.
 */
public final class SequenceDps {

  private static final double SECONDS_PER_MINUTE = 60.0d;

  private SequenceDps() {}

  /**
   * What one step of a sequence adds.
   *
   * @param alpha the damage of one discharge
   * @param seconds the seconds after each discharge
   * @param shots the discharges of the step
   */
  private record Discharges(@NotNull NominalProjectile.Channels alpha, double seconds, int shots) {}

  /**
   * Computes the damage per second of a fire mode from the entries that hold its steps.
   *
   * @param weapon the entries of the weapon, those of the fire mode complete
   * @param modeIndex the fire mode's slot
   * @param damageAtQuality what the crafting quality makes of the damage of one type; it gives
   *     {@code null} for a change that is unknown
   * @return the damage per second by type, or {@code null} unless the fire mode is a sequence, its
   *     entries hold every step exactly once, what the trigger does is known and no input of a step
   *     is missing or invalid
   */
  public static @Nullable NominalProjectile.Channels of(
      @NotNull List<WeaponFireMode> weapon,
      int modeIndex,
      @NotNull Function<Double, Double> damageAtQuality) {
    List<WeaponFireMode> entries =
        weapon.stream()
            .filter(entry ->
                entry.modeIndex() == modeIndex && entry.kind() == WeaponFireModeKind.SEQUENCE)
            .toList();
    WeaponSequence whole = entries.isEmpty() ? null : entries.getFirst().statedDetails().sequence();
    if (whole == null || whole.mode() == null) {
      return null;
    }
    NavigableMap<Integer, Discharges> steps = new TreeMap<>();
    for (WeaponFireMode entry : entries) {
      WeaponSequence part = entry.statedDetails().sequence();
      if (part == null || part.mode() != whole.mode() || part.length() != whole.length()) {
        return null;
      }
      NominalProjectile.Channels alpha = alpha(entry, damageAtQuality);
      for (WeaponSequenceStep step : part.steps()) {
        Discharges discharges = discharges(alpha, step);
        if (discharges == null || steps.putIfAbsent(step.position(), discharges) != null) {
          return null;
        }
      }
    }
    return steps.isEmpty() || steps.size() != whole.length() ? null : perSecond(steps.values());
  }

  /**
   * Computes the damage of one discharge of the shot an entry stands for.
   *
   * @param entry the entry
   * @param damageAtQuality what the crafting quality makes of the damage
   * @return the damage, or {@code null} when it is unknown
   */
  private static @Nullable NominalProjectile.Channels alpha(
      @NotNull WeaponFireMode entry, @NotNull Function<Double, Double> damageAtQuality) {
    DamageByType stated = entry.statedDetails().damagePerPellet();
    Map<String, Double> damage = stated == null ? null : stated.channels(damageAtQuality);
    return damage == null
        ? null
        : NominalProjectile.ofStored(damage, entry.pellets(), null).alpha().value();
  }

  /**
   * Checks the inputs of one step.
   *
   * @param alpha the damage of one discharge, or {@code null}
   * @param step the step
   * @return what the step adds, or {@code null} when an input is missing or invalid and for a step
   *     that fires no single shot, which the formula does not cover
   */
  private static @Nullable Discharges discharges(
      @Nullable NominalProjectile.Channels alpha, @NotNull WeaponSequenceStep step) {
    Double seconds = seconds(step);
    Integer repetitions = step.repetitions();
    return !step.singleShot()
            || alpha == null
            || seconds == null
            || repetitions == null
            || repetitions <= 0
        ? null
        : new Discharges(alpha, seconds, repetitions);
  }

  /**
   * Converts the delay of a step.
   *
   * @param step the step
   * @return the seconds after one discharge, or {@code null} without a unit and a positive, finite
   *     delay
   */
  private static @Nullable Double seconds(@NotNull WeaponSequenceStep step) {
    Double delay = step.delay();
    WeaponDelayUnit unit = step.unit();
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

  /**
   * Divides the damage of all steps by the time they take.
   *
   * @param steps the steps in the order of the sequence, at least one
   * @return the damage per second, or {@code null} when it is not finite
   */
  private static @Nullable NominalProjectile.Channels perSecond(
      @NotNull Collection<Discharges> steps) {
    Map<String, Double> damage = new HashMap<>();
    double time = 0;
    for (Discharges step : steps) {
      step.alpha()
          .channels()
          .forEach((type, dealt) -> damage.merge(type, step.shots() * dealt, Double::sum));
      time += step.shots() * step.seconds();
    }
    double cycle = time;
    damage.replaceAll((_, dealt) -> dealt / cycle);
    NominalProjectile.Channels perSecond = NominalProjectile.Channels.of(damage);
    return Double.isFinite(perSecond.total()) ? perSecond : null;
  }
}
