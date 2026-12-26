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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPledgeSnapshot;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledge;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledges;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads p4kx's curated {@code shipStorePledges} dataset (REQ-P4K-087): an object holding its {@code
 * snapshot} stamp and its {@code rows}.
 */
final class P4kReducedPledges {

  /** The dataset's rows. */
  static final String ROWS = "shipStorePledges";

  /** The dataset's stamp, read as one value. */
  static final String SNAPSHOT = P4kPledgeSnapshot.DATASET;

  /** The datasets this part reads. */
  static final Set<String> PATHS = Set.of(ROWS, SNAPSHOT);

  /** The objects this part reads as one row. */
  static final Set<String> VALUES = Set.of(SNAPSHOT);

  /** The field of RSI's ship id. */
  static final String RSI_ID = "rsiId";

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
                  rsiId(row),
                  P4kReducedCells.text(row.get(P4kShipStorePledge.SLUG)),
                  P4kReducedCells.text(row.get(P4kShipStorePledge.STORE_NAME)),
                  P4kReducedCells.text(row.get(P4kShipStorePledge.MANUFACTURER_CODE)),
                  P4kReducedCells.text(row.get(P4kShipStorePledge.PRODUCTION_STATUS)),
                  gaps(
                      row,
                      P4kShipStorePledge.SLUG,
                      P4kShipStorePledge.STORE_NAME,
                      P4kShipStorePledge.MANUFACTURER_CODE,
                      P4kShipStorePledge.PRODUCTION_STATUS)));
      case SNAPSHOT -> snapshot = P4kReducedCells.isNoObject(row) ? null : stamp(row);
      default -> throw new IllegalArgumentException("Not a pledge dataset: " + path);
    }
  }

  @NotNull
  private static P4kPledgeSnapshot stamp(@NotNull JsonNode row) {
    return new P4kPledgeSnapshot(
        P4kReducedCells.text(row.get("source")),
        P4kReducedCells.text(row.get("sourceRevision")),
        P4kReducedCells.text(row.get("captureDate")),
        P4kReducedCells.text(row.get("reviewedDate")),
        P4kReducedCells.integer(row.get("revision")),
        P4kReducedCells.text(row.get("scope")));
  }

  /**
   * Reads RSI's ship id of a row.
   *
   * @param row the row
   * @return the id, or {@code null} for anything but a positive whole number
   */
  @Nullable
  static Integer rsiId(@NotNull JsonNode row) {
    Integer id = P4kReducedCells.integer(row.get(RSI_ID));
    return id == null || id <= 0 ? null : id;
  }

  /**
   * Tells why texts of a row are missing.
   *
   * @param row the row
   * @param fields the fields of the texts
   * @return the gap of each text the row neither states nor leaves out
   */
  @NotNull
  static Map<String, P4kGap> gaps(@NotNull JsonNode row, @NotNull String... fields) {
    Map<String, P4kGap> gaps = new HashMap<>();
    for (String field : fields) {
      P4kSourced<String> text = P4kReducedCells.sourcedText(row.get(field));
      if (text.keepsStored()) {
        gaps.put(field, Objects.requireNonNull(text.gap()));
      }
    }
    return gaps;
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
