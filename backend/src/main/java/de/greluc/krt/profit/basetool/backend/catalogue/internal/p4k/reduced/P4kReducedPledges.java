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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPledgeSnapshot;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledge;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledges;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads p4kx's curated {@code shipStorePledges} dataset (REQ-P4K-085): an object holding its {@code
 * snapshot} stamp and its {@code rows}.
 */
final class P4kReducedPledges {

  /** The dataset's rows. */
  static final String ROWS = "shipStorePledges";

  /** The dataset's stamp, read as one value. */
  static final String SNAPSHOT = "shipStorePledges.snapshot";

  /** The datasets this part reads. */
  static final Set<String> PATHS = Set.of(ROWS, SNAPSHOT);

  /** The objects this part reads as one row. */
  static final Set<String> VALUES = Set.of(SNAPSHOT);

  private final List<P4kShipStorePledge> rows = new ArrayList<>();

  @Nullable private P4kPledgeSnapshot snapshot;

  /**
   * Takes one row, or the snapshot.
   *
   * @param path one of {@link #PATHS}
   * @param row the row, or the snapshot object
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    switch (path) {
      case ROWS ->
          rows.add(
              new P4kShipStorePledge(
                  P4kReducedCells.integer(row.get("rsiId")),
                  P4kReducedCells.text(row.get("slug")),
                  P4kReducedCells.text(row.get("storeName")),
                  P4kReducedCells.text(row.get("manufacturerCode")),
                  P4kReducedCells.text(row.get("productionStatus"))));
      case SNAPSHOT ->
          snapshot =
              new P4kPledgeSnapshot(
                  P4kReducedCells.text(row.get("source")),
                  P4kReducedCells.text(row.get("sourceRevision")),
                  P4kReducedCells.text(row.get("captureDate")),
                  P4kReducedCells.text(row.get("reviewedDate")),
                  P4kReducedCells.integer(row.get("revision")),
                  P4kReducedCells.text(row.get("scope")));
      default -> throw new IllegalArgumentException("Not a pledge dataset: " + path);
    }
  }

  /**
   * Returns the dataset as read.
   *
   * @return the dataset, {@link P4kShipStorePledges#ABSENT} when the file states no snapshot
   */
  @NotNull
  P4kShipStorePledges build() {
    P4kPledgeSnapshot read = snapshot;
    return read == null ? P4kShipStorePledges.ABSENT : new P4kShipStorePledges(read, rows);
  }
}
