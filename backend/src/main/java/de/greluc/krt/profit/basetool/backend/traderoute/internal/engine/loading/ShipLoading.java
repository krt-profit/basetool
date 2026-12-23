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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading;

import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopEstimate;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Loading and unloading one ship at one terminal (REQ-TRADE-015). Both are jobs of their own, which
 * add up at a stop that does both. An instance keeps its working memory and serves one thread.
 */
public final class ShipLoading {

  private final LoadingRules rules;
  private final LoadingMode[] modes;
  private final BoxSizes sizes;
  private final boolean sizesMissing;
  private final double[] loadingPerBox;
  private final double[] unloadingPerBox;
  private final double[] feePerBox;
  private final int[] boxes;

  /**
   * Prepares the jobs.
   *
   * @param rules the values to compute with
   * @param modes the modes that can be used, at least one
   * @param sizes the box sizes both sides take
   * @param sizesMissing whether nothing states which sizes the ship takes
   */
  ShipLoading(
      @NotNull LoadingRules rules,
      @NotNull Set<LoadingMode> modes,
      @NotNull BoxSizes sizes,
      boolean sizesMissing) {
    this.rules = rules;
    this.modes = modes.stream().sorted().toArray(LoadingMode[]::new);
    this.sizes = sizes;
    this.sizesMissing = sizesMissing;
    this.loadingPerBox = rules.loading().per(sizes);
    this.unloadingPerBox = rules.unloading().per(sizes);
    this.feePerBox = rules.fee().per(sizes);
    this.boxes = new int[sizes.count()];
  }

  /**
   * Lists the box sizes the fastest mode may pack, the largest first.
   *
   * @return the sizes in SCU
   */
  @NotNull
  @Unmodifiable
  public List<Integer> boxSizes() {
    return IntStream.range(0, sizes.count()).mapToObj(sizes::size).toList();
  }

  /**
   * Computes how long loading takes in the fastest mode.
   *
   * @param scuPerCommodity how much of each commodity comes aboard, at least one
   * @return the seconds
   */
  public double loadSeconds(int @NotNull ... scuPerCommodity) {
    pack(scuPerCommodity);
    return seconds(fastest(true), true);
  }

  /**
   * Computes how long unloading takes in the fastest mode.
   *
   * @param scuPerCommodity how much of each commodity leaves the ship, at least one
   * @return the seconds
   */
  public double unloadSeconds(int @NotNull ... scuPerCommodity) {
    pack(scuPerCommodity);
    return seconds(fastest(false), false);
  }

  /**
   * Describes loading in the fastest mode.
   *
   * @param scuPerCommodity how much of each commodity comes aboard, at least one
   * @return the job
   */
  @NotNull
  public LoadingJob load(int @NotNull ... scuPerCommodity) {
    return job(scuPerCommodity, true);
  }

  /**
   * Describes unloading in the fastest mode.
   *
   * @param scuPerCommodity how much of each commodity leaves the ship, at least one
   * @return the job
   */
  @NotNull
  public LoadingJob unload(int @NotNull ... scuPerCommodity) {
    return job(scuPerCommodity, false);
  }

  /**
   * Bounds the time of any loading or unloading from below.
   *
   * @param loading whether to bound loading rather than unloading
   * @return the bound
   */
  @NotNull
  public LoadingFloor floor(boolean loading) {
    double job = Double.POSITIVE_INFINITY;
    double perScu = Double.POSITIVE_INFINITY;
    for (LoadingMode mode : modes) {
      LoadingFloor floor = floor(mode, loading);
      job = Math.min(job, floor.job());
      perScu = Math.min(perScu, floor.perScu());
    }
    return new LoadingFloor(job, perScu);
  }

  @NotNull
  private LoadingFloor floor(@NotNull LoadingMode mode, boolean loading) {
    return switch (mode) {
      case AUTO_LOAD ->
          loading
              ? new LoadingFloor(rules.loading().base(), leastPerScu(loadingPerBox))
              : new LoadingFloor(rules.unloading().base(), leastPerScu(unloadingPerBox));
      case FREIGHT_ELEVATOR ->
          new LoadingFloor(0, (double) rules.elevatorSecondsPerBox() / sizes.size(0));
      case LOADING_DOCK -> new LoadingFloor(rules.dockSecondsPerTransfer(), 0);
    };
  }

  private double leastPerScu(double @NotNull [] perBox) {
    return IntStream.range(0, perBox.length)
        .mapToDouble(index -> perBox[index] / sizes.size(index))
        .min()
        .orElse(0);
  }

  private void pack(int @NotNull [] scuPerCommodity) {
    Arrays.fill(boxes, 0);
    for (int scu : scuPerCommodity) {
      sizes.pack(scu, boxes);
    }
  }

  /** Finds the mode with the shortest time, of equal ones the first in the enum's order. */
  @NotNull
  private LoadingMode fastest(boolean loading) {
    LoadingMode best = modes[0];
    for (LoadingMode mode : modes) {
      if (seconds(mode, loading) < seconds(best, loading)) {
        best = mode;
      }
    }
    return best;
  }

  private double seconds(@NotNull LoadingMode mode, boolean loading) {
    return switch (mode) {
      case AUTO_LOAD ->
          loading
              ? rules.loading().base() + sum(loadingPerBox)
              : rules.unloading().base() + sum(unloadingPerBox);
      case FREIGHT_ELEVATOR -> (double) Arrays.stream(boxes).sum() * rules.elevatorSecondsPerBox();
      case LOADING_DOCK -> rules.dockSecondsPerTransfer();
    };
  }

  private double sum(double @NotNull [] perBox) {
    double sum = 0;
    for (int index = 0; index < boxes.length; index++) {
      sum += boxes[index] * perBox[index];
    }
    return sum;
  }

  @NotNull
  private LoadingJob job(int @NotNull [] scuPerCommodity, boolean loading) {
    pack(scuPerCommodity);
    LoadingMode mode = fastest(loading);
    boolean automatic = mode == LoadingMode.AUTO_LOAD;
    Set<StopEstimate> estimates = EnumSet.noneOf(StopEstimate.class);
    if (automatic && rules.defaults()) {
      estimates.add(StopEstimate.DEFAULT_LOADING_VALUES);
    }
    if (sizesMissing && mode != LoadingMode.LOADING_DOCK) {
      estimates.add(StopEstimate.MISSING_BOX_SIZES);
    }
    return new LoadingJob(
        mode,
        sizes.mix(boxes),
        seconds(mode, loading),
        automatic ? rules.fee().base() + sum(feePerBox) : null,
        estimates);
  }
}
