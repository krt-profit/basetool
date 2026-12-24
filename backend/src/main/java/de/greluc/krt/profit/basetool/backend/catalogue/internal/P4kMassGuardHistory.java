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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Reads from the report of the newest applied run what the mass guard still holds back
 * (REQ-P4K-012): each run reports the holds it leaves, an earlier run's included.
 */
@Component
@RequiredArgsConstructor
class P4kMassGuardHistory {

  /** The report's reasons of a removal the guard held back. */
  private static final List<String> HELD =
      List.of(
          P4kSweepOutcome.SKIPPED_MASS_GUARD.name(),
          P4kMassGuard.HELD_BASE,
          P4kMassGuard.HOLD_STANDS);

  private final P4kImportChangeRepository changeRepository;
  private final EntityManager entityManager;

  /**
   * Returns the guard of the next run; call it before that run is stored or writes a row.
   *
   * @param released what the admin's box releases; empty without the box and in a preview
   * @return the guard with the holds that stand
   */
  @NotNull
  P4kMassGuard guard(@NotNull Set<P4kMassGuard.Guarded> released) {
    Map<P4kMassGuard.Guarded, Integer> bases = new HashMap<>();
    for (P4kImportChange hold :
        changeRepository.findNewestRunsChanges(P4kChangeType.SWEEP_SKIPPED, HELD)) {
      if (hold.getClassName() != null || hold.getKind().isSwept()) {
        bases.put(
            new P4kMassGuard.Guarded(hold.getKind(), hold.getClassName()),
            Integer.valueOf(Objects.requireNonNull(hold.getOldValue())));
      }
    }
    return new P4kMassGuard(liveRows(), bases, released);
  }

  @NotNull
  private Map<P4kKind, Integer> liveRows() {
    Map<P4kKind, Integer> live = new EnumMap<>(P4kKind.class);
    for (P4kSweepTarget target : P4kSweepTarget.values()) {
      Long rows =
          entityManager.createQuery(target.liveRowsCountQuery(), Long.class).getSingleResult();
      live.put(target.getKind(), Math.toIntExact(rows));
    }
    return live;
  }
}
