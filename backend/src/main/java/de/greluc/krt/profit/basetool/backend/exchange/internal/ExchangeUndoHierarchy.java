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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyService;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Keeps the Profit hierarchy as it is while an undo writes rows a patch change locks too
 * (REQ-LXCH-008, REQ-PATCH-065).
 */
@Component
@RequiredArgsConstructor
class ExchangeUndoHierarchy {

  /** The resources whose rows are written under the hierarchy's shared lock. */
  private static final Set<ExchangeResource> UNDER_THE_HIERARCHY =
      Collections.unmodifiableSet(
          EnumSet.of(
              ExchangeResource.STOCK, ExchangeResource.ORG_STOCK, ExchangeResource.REFINERY_ORDER));

  private final ProfitHierarchyService profitHierarchy;

  /**
   * Takes the hierarchy's shared lock when the undo needs it. Call it right after the undo lock:
   * the member's sharing lock and the items come after it, as in every other write that takes them.
   *
   * @param endsShares whether the undo ends shares
   * @param groups the client's writes by entry
   */
  void lockFor(boolean endsShares, @NotNull Collection<List<ExchangeJournalEntry>> groups) {
    if (endsShares
        || groups.stream()
            .anyMatch(group -> UNDER_THE_HIERARCHY.contains(group.getFirst().getResource()))) {
      profitHierarchy.lockForOrderWrite();
    }
  }
}
