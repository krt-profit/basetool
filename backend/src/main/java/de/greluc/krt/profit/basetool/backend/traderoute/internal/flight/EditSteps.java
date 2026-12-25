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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The routes a flight had since its last tick (REQ-TRADE-147). The rows hold every route but the
 * current one, whose place is the flight's cursor: the lower ones can be undone to, the higher ones
 * repeated.
 */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class EditSteps {

  /** How many edits can be undone at most. */
  static final int MOST_STEPS = 50;

  private final EarlierPlanRepository plans;

  /**
   * Keeps the current route before an edit replaces it; what was undone can no longer be repeated.
   */
  void keep(@NotNull Flight flight) {
    int cursor = flight.getEditCursor();
    List<EarlierPlan> steps = stepsOf(flight);
    List<EarlierPlan> undone = steps.stream().filter(step -> stepOf(step) > cursor).toList();
    List<EarlierPlan> before = steps.stream().filter(step -> stepOf(step) < cursor).toList();
    plans.deleteAll(undone);
    plans.deleteAll(before.subList(0, Math.max(0, before.size() + 1 - MOST_STEPS)));
    plans.save(EarlierPlan.ofStep(flight, cursor));
    flight.setEditCursor(cursor + 1);
  }

  /** Takes the route before the last edit and keeps the current one to be repeated. */
  @NotNull
  Optional<FlightPlan> undo(@NotNull Flight flight) {
    return swap(
        flight,
        stepsOf(flight).stream()
            .filter(step -> stepOf(step) < flight.getEditCursor())
            .reduce((_, later) -> later));
  }

  /** Takes the route an undo left and keeps the current one to be undone again. */
  @NotNull
  Optional<FlightPlan> redo(@NotNull Flight flight) {
    return swap(
        flight,
        stepsOf(flight).stream().filter(step -> stepOf(step) > flight.getEditCursor()).findFirst());
  }

  @NotNull
  private Optional<FlightPlan> swap(@NotNull Flight flight, @NotNull Optional<EarlierPlan> target) {
    return target.map(step -> {
      plans.save(EarlierPlan.ofStep(flight, flight.getEditCursor()));
      plans.delete(step);
      flight.setEditCursor(stepOf(step));
      return step.getPlan();
    });
  }

  /** Forgets every step. */
  void clear(@NotNull Flight flight) {
    plans.deleteAll(stepsOf(flight));
    flight.setEditCursor(0);
  }

  /** Forgets the steps whose done stops are not those of the flight, and what lies behind them. */
  void dropOutrun(@NotNull LoadedFlight loaded) {
    int cursor = loaded.flight().getEditCursor();
    List<EarlierPlan> steps = stepsOf(loaded.flight());
    int nearest = (int) steps.stream().filter(step -> stepOf(step) < cursor).count();
    int first =
        IntStream.iterate(nearest - 1, index -> index >= 0, index -> index - 1)
            .filter(index -> !fits(loaded, steps.get(index)))
            .findFirst()
            .orElse(-1);
    int last =
        IntStream.range(nearest, steps.size())
            .filter(index -> !fits(loaded, steps.get(index)))
            .findFirst()
            .orElse(steps.size());
    plans.deleteAll(steps.subList(0, first + 1));
    plans.deleteAll(steps.subList(last, steps.size()));
  }

  private static boolean fits(@NotNull LoadedFlight loaded, @NotNull EarlierPlan step) {
    return loaded.agreesUpToHere(LoadedFlight.terminalsOf(step.getPlan()));
  }

  /** Counts the edits that can be undone. */
  int undoable(@NotNull Flight flight) {
    return (int)
        stepsOf(flight).stream().filter(step -> stepOf(step) < flight.getEditCursor()).count();
  }

  /** Counts the undone edits that can be repeated. */
  int repeatable(@NotNull Flight flight) {
    return (int)
        stepsOf(flight).stream().filter(step -> stepOf(step) > flight.getEditCursor()).count();
  }

  @NotNull
  private List<EarlierPlan> stepsOf(@NotNull Flight flight) {
    return plans.findByFlightIdAndEditStepNotNullOrderByEditStep(flight.getId());
  }

  private static int stepOf(@NotNull EarlierPlan plan) {
    Integer step = plan.getEditStep();
    return step == null ? 0 : step;
  }
}
