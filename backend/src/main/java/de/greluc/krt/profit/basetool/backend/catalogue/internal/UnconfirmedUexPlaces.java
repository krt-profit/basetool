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

import de.greluc.krt.profit.basetool.backend.kernel.ListPages;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The live UEX cities and space stations without a storage place (REQ-P4K-086): those an open
 * proposal stands for, and those that wait for a starmap object, because they link to none or to
 * one that is retired or hidden by an admin. One whose proposal an admin dismissed is neither.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UnconfirmedUexPlaces {

  /** The order of the waiting list: by star system, then by UEX name. */
  private static final Comparator<StarmapPlaceRow> ORDER =
      Comparator.comparing(
              StarmapPlaceRow::starSystem, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
          .thenComparing(
              StarmapPlaceRow::name, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));

  private final StarmapStorageProposals proposals;
  private final UexStoragePlaceRows uexPlaceRows;

  /**
   * How many places are unconfirmed and since when the longest waiting one is.
   *
   * @param proposed the places an open proposal stands for
   * @param waiting the places without a starmap object a storage place can stand for
   * @param oldestSince since when the longest waiting one is without a storage place, empty when
   *     none is unconfirmed
   */
  public record Unconfirmed(long proposed, long waiting, @NotNull Optional<Instant> oldestSince) {}

  /**
   * Pages the places that wait for a starmap object.
   *
   * @param pageable the page
   * @return the page of places, ordered by star system and name
   */
  @NotNull
  public Page<StarmapUexPlaceDto> waiting(@NotNull Pageable pageable) {
    List<StarmapPlaceRow> rows = waitingRows().stream().sorted(ORDER).toList();
    return ListPages.page(rows, pageable).map(StarmapUexPlaceDto::of);
  }

  /**
   * Counts the unconfirmed places.
   *
   * @return the counts and the age of the oldest
   */
  @NotNull
  public Unconfirmed current() {
    List<StarmapPlaceRow> proposed = proposals.proposedUexPlaces();
    List<StarmapPlaceRow> waiting = waitingRows();
    return new Unconfirmed(
        proposed.size(),
        waiting.size(),
        uexPlaceRows.missingSince(Stream.concat(proposed.stream(), waiting.stream()).toList()));
  }

  /**
   * Reads the places that wait for a starmap object.
   *
   * @return the UEX rows
   */
  @NotNull
  private List<StarmapPlaceRow> waitingRows() {
    return Stream.concat(
            uexPlaceRows.liveWithoutObject().stream(), proposals.unproposableUexPlaces().stream())
        .toList();
  }
}
