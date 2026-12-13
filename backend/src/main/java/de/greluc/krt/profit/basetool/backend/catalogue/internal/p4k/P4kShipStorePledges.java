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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The curated p4kx dataset of the ships RSI sells that players cannot fly yet, {@code
 * shipStorePledges} of the reduced catalogue (REQ-P4K-085).
 *
 * @param snapshot the dataset's stamp, or {@code null} when the file states none
 * @param rows the rows in catalogue order
 */
public record P4kShipStorePledges(
    @Nullable P4kPledgeSnapshot snapshot, @NotNull @Unmodifiable List<P4kShipStorePledge> rows) {

  /** The dataset of a catalogue that holds none. */
  public static final P4kShipStorePledges ABSENT = new P4kShipStorePledges(null, List.of());

  /**
   * Copies the rows.
   *
   * @param snapshot the dataset's stamp
   * @param rows the rows
   */
  public P4kShipStorePledges {
    rows = List.copyOf(rows);
  }

  /**
   * Whether the catalogue holds the dataset at all.
   *
   * @return {@code true} when the file states its stamp
   */
  public boolean isPresent() {
    return snapshot != null;
  }

  /**
   * Whether the dataset lists every ship of its scope, so a ship it leaves out has left it: the
   * file states the dataset with the scope the import reads, and the export read every entry.
   *
   * @param exportComplete whether the export read every entry it asked for
   * @return {@code true} for a present and complete dataset
   */
  public boolean isComplete(boolean exportComplete) {
    return exportComplete && snapshot != null && snapshot.coversReviewedCandidates();
  }
}
