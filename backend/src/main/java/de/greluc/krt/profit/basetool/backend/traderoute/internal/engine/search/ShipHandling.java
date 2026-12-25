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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search;

import de.greluc.krt.profit.basetool.backend.traderoute.api.StopEstimate;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingJob;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What one ship does at a stop. Its two jobs follow each other.
 *
 * @param unloading the unloading, or {@code null} when it sells nothing
 * @param loading the loading, or {@code null} when it buys nothing
 */
public record ShipHandling(@Nullable LoadingJob unloading, @Nullable LoadingJob loading) {

  /**
   * Adds up the jobs.
   *
   * @return the seconds, zero when the ship only passes through
   */
  public double seconds() {
    return (unloading == null ? 0 : unloading.seconds())
        + (loading == null ? 0 : loading.seconds());
  }

  /**
   * Lists the jobs.
   *
   * @return the unloading, then the loading, as far as there are any
   */
  @NotNull
  public Stream<LoadingJob> jobs() {
    return Stream.of(unloading, loading).filter(Objects::nonNull);
  }

  /**
   * Collects why the time of the jobs is an estimate.
   *
   * @return the reasons, empty when it is none
   */
  @NotNull
  @Unmodifiable
  public Set<StopEstimate> estimates() {
    return jobs().flatMap(job -> job.estimates().stream()).collect(Collectors.toUnmodifiableSet());
  }
}
