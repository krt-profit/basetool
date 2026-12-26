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
import java.util.HashMap;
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

  /** The launcher multiplier of a stored fire mode, whose damage already carries it. */
  private static final double STORED_LAUNCHER_MULTIPLIER = 1.0d;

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

    /**
     * Sums some channels in channel-name order.
     *
     * @param channels the value per channel name
     * @return the channels with their total
     */
    @NotNull
    public static Channels of(@NotNull Map<String, Double> channels) {
      NavigableMap<String, Double> ordered = new TreeMap<>(channels);
      double total = 0.0d;
      for (double value : ordered.values()) {
        total += value;
      }
      return new Channels(ordered, total);
    }

    /**
     * Adds other channels channel by channel.
     *
     * @param other the other channels
     * @return the sums; a channel only one of the two states keeps its value
     */
    @NotNull
    public Channels plus(@NotNull Channels other) {
      NavigableMap<String, Double> sums = new TreeMap<>(channels);
      other.channels.forEach((channel, value) -> sums.merge(channel, value, Double::sum));
      return of(sums);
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
   * Derives alpha and the nominal damage per second of a stored fire mode.
   *
   * @param damagePerProjectile the direct-hit damage per channel with the launcher's multiplier, a
   *     value {@code null} when unstated
   * @param projectiles the projectiles per discharge, positive
   * @param rpm the discharges per minute, positive
   * @return the values with their outcomes, the flight distance without its inputs
   */
  @NotNull
  public static Values ofStored(
      @NotNull Map<String, Double> damagePerProjectile,
      @Nullable Integer projectiles,
      @Nullable Double rpm) {
    return of(damagePerProjectile, projectiles, STORED_LAUNCHER_MULTIPLIER, rpm, null, null);
  }

  /**
   * Derives the damage of one burst as p4kx formula version 2 does: alpha times the discharges of a
   * burst per channel. The cooldown between two bursts takes no part.
   *
   * @param alpha the damage of one discharge with its outcome
   * @param shotCount the discharges of one burst, positive
   * @return the damage per burst with its outcome
   */
  @NotNull
  public static Metric<Channels> perBurst(
      @NotNull Metric<Channels> alpha, @Nullable Integer shotCount) {
    Channels channels = alpha.value();
    if (channels == null) {
      return new Metric<>(alpha.state(), null);
    }
    if (shotCount == null) {
      return new Metric<>(MetricState.MISSING_INPUT, null);
    }
    if (shotCount <= 0) {
      return new Metric<>(MetricState.INVALID_INPUT, null);
    }
    int shots = shotCount;
    return perChannel(channels.channels(), a -> a * shots);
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
    Map<String, Double> out = new HashMap<>();
    inputs.forEach((channel, input) -> out.put(channel, operation.applyAsDouble(input)));
    Channels channels = Channels.of(out);
    return out.values().stream().allMatch(Double::isFinite) && Double.isFinite(channels.total())
        ? new Metric<>(MetricState.COMPLETE, channels)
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
