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

import java.util.Collections;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.DoubleUnaryOperator;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnmodifiableView;

/**
 * A projectile mode's nominal values as p4kx formula version 1 derives them per damage channel
 * (REQ-INV-074): {@code alpha = (d × n) × m}, {@code nominalDps = (alpha × r) / 60} and the flight
 * distance {@code speed × lifetime}.
 */
public final class NominalProjectile {

  private static final double SECONDS_PER_MINUTE = 60.0d;

  private NominalProjectile() {}

  /**
   * Values per damage channel and their total, summed in channel-name order.
   *
   * @param channels the value per channel name
   * @param total the sum of the channels
   */
  public record Channels(
      @NotNull @UnmodifiableView NavigableMap<String, Double> channels, double total) {

    /**
     * Copies the channels.
     *
     * @param channels the value per channel name
     * @param total the sum
     */
    public Channels {
      channels = Collections.unmodifiableNavigableMap(new TreeMap<>(channels));
    }
  }

  /**
   * A derived value with its outcome.
   *
   * @param state the outcome
   * @param value the value, {@code null} unless the state is {@link MetricState#COMPLETE}
   * @param <T> the value's type
   */
  public record Metric<T>(@NotNull MetricState state, @Nullable T value) {}

  /**
   * A mode's three nominal values.
   *
   * @param alpha the damage of one discharge
   * @param nominalDps the damage per second at the fire rate
   * @param flightDistance the metres a projectile flies
   */
  public record Values(
      @NotNull Metric<Channels> alpha,
      @NotNull Metric<Channels> nominalDps,
      @NotNull Metric<Double> flightDistance) {}

  /**
   * Derives the nominal values. A fire-rate error leaves alpha and the flight distance available.
   *
   * @param damagePerProjectile the direct-hit damage per channel, a value {@code null} when
   *     unstated
   * @param projectiles the projectiles per discharge, positive
   * @param launcherMultiplier the launcher's damage multiplier, nonnegative
   * @param rpm the discharges per minute, positive
   * @param speed the projectile speed in metres per second, nonnegative
   * @param lifetime the projectile lifetime in seconds, nonnegative
   * @return the values with their outcomes
   */
  @NotNull
  public static Values of(
      @NotNull Map<String, Double> damagePerProjectile,
      @Nullable Integer projectiles,
      @Nullable Double launcherMultiplier,
      @Nullable Double rpm,
      @Nullable Double speed,
      @Nullable Double lifetime) {
    Metric<Channels> alpha = alpha(damagePerProjectile, projectiles, launcherMultiplier);
    return new Values(alpha, nominalDps(alpha, rpm), flightDistance(speed, lifetime));
  }

  /**
   * Returns a per-channel value's total.
   *
   * @param metric the value with its outcome
   * @return the sum of its channels, or {@code null} unless it is complete
   */
  @Nullable
  public static Double total(@NotNull Metric<Channels> metric) {
    Channels channels = metric.value();
    return channels == null ? null : channels.total();
  }

  /**
   * Derives the damage of one discharge per channel.
   *
   * @param damage the damage per channel
   * @param projectiles the projectiles per discharge
   * @param multiplier the launcher multiplier
   * @return alpha with its outcome
   */
  @NotNull
  private static Metric<Channels> alpha(
      @NotNull Map<String, Double> damage,
      @Nullable Integer projectiles,
      @Nullable Double multiplier) {
    if (projectiles == null
        || multiplier == null
        || damage.values().stream().anyMatch(Objects::isNull)) {
      return new Metric<>(MetricState.MISSING_INPUT, null);
    }
    if (projectiles <= 0
        || !nonnegative(multiplier)
        || !damage.values().stream().allMatch(NominalProjectile::nonnegative)) {
      return new Metric<>(MetricState.INVALID_INPUT, null);
    }
    int count = projectiles;
    double launcher = multiplier;
    return perChannel(damage, d -> (d * count) * launcher);
  }

  /**
   * Derives the damage per second per channel from alpha.
   *
   * @param alpha alpha with its outcome
   * @param rpm the discharges per minute
   * @return the damage per second with its outcome
   */
  @NotNull
  private static Metric<Channels> nominalDps(
      @NotNull Metric<Channels> alpha, @Nullable Double rpm) {
    Channels channels = alpha.value();
    if (channels == null) {
      return new Metric<>(alpha.state(), null);
    }
    if (rpm == null) {
      return new Metric<>(MetricState.MISSING_INPUT, null);
    }
    if (!Double.isFinite(rpm) || rpm <= 0) {
      return new Metric<>(MetricState.INVALID_INPUT, null);
    }
    double rate = rpm;
    return perChannel(channels.channels(), a -> (a * rate) / SECONDS_PER_MINUTE);
  }

  /**
   * Derives the nominal flight distance.
   *
   * @param speed the speed in metres per second
   * @param lifetime the lifetime in seconds
   * @return the distance in metres with its outcome
   */
  @NotNull
  private static Metric<Double> flightDistance(@Nullable Double speed, @Nullable Double lifetime) {
    if (speed == null || lifetime == null) {
      return new Metric<>(MetricState.MISSING_INPUT, null);
    }
    if (!nonnegative(speed) || !nonnegative(lifetime)) {
      return new Metric<>(MetricState.INVALID_INPUT, null);
    }
    double distance = speed * lifetime;
    return Double.isFinite(distance)
        ? new Metric<>(MetricState.COMPLETE, distance)
        : new Metric<>(MetricState.INVALID_TARGET_VALUE, null);
  }

  /**
   * Applies an operation to every channel and sums the results in channel-name order.
   *
   * @param inputs the input per channel, every value stated
   * @param operation the per-channel operation
   * @return the channels, or {@link MetricState#INVALID_TARGET_VALUE} when a value is not finite
   */
  @NotNull
  private static Metric<Channels> perChannel(
      @NotNull Map<String, Double> inputs, @NotNull DoubleUnaryOperator operation) {
    NavigableMap<String, Double> out = new TreeMap<>();
    double total = 0.0d;
    for (Map.Entry<String, Double> entry : new TreeMap<>(inputs).entrySet()) {
      double value = operation.applyAsDouble(entry.getValue());
      out.put(entry.getKey(), value);
      total += value;
    }
    return out.values().stream().allMatch(Double::isFinite) && Double.isFinite(total)
        ? new Metric<>(MetricState.COMPLETE, new Channels(out, total))
        : new Metric<>(MetricState.INVALID_TARGET_VALUE, null);
  }

  /**
   * Tests whether a value is finite and not negative.
   *
   * @param value the value
   * @return {@code true} when it is
   */
  private static boolean nonnegative(@Nullable Double value) {
    return value != null && Double.isFinite(value) && value >= 0;
  }
}
