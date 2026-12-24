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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobsUnavailableException;
import java.util.Collection;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Does the same for every computation again and again, and logs only when that begins to fail and
 * when it works again. Serves one thread.
 */
@Slf4j
@RequiredArgsConstructor
final class RunRounds {

  /** What a round does, for the log. */
  private final String name;

  private boolean failing;

  /**
   * Works on every computation; an unreachable store ends the round, and no failure of one
   * computation reaches the caller.
   *
   * @param runs the computations
   * @param work what is done for each
   */
  void round(@NotNull Collection<LocalRun> runs, @NotNull Consumer<LocalRun> work) {
    Throwable failure = null;
    for (LocalRun run : runs) {
      Throwable next = attempt(run, work);
      failure = failure == null ? next : failure;
      if (next instanceof RouteJobsUnavailableException) {
        break;
      }
    }
    if (failure != null && !failing) {
      log.warn("The {} of the route computations fails.", name, failure);
    } else if (failure == null && failing) {
      log.info("The {} of the route computations works again.", name);
    }
    failing = failure != null;
  }

  @Nullable
  private static Throwable attempt(@NotNull LocalRun run, @NotNull Consumer<LocalRun> work) {
    try {
      work.accept(run);
      return null;
    } catch (RuntimeException | Error e) {
      return e;
    }
  }
}
