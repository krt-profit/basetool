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

import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A kind's rules for a stored row that a class-name or name step of {@link P4kRowMatcher} found for
 * a record of another GUID, and the key the SC Wiki holds for a record; the defaults cover no
 * record, consider every row and take the record's GUID as its Wiki key.
 *
 * @param <T> the row type
 */
public interface P4kMatchRules<T> {

  /**
   * Returns the default rules.
   *
   * @param <T> the row type
   * @return rules that cover nothing and refuse no row
   */
  @NotNull
  static <T> P4kMatchRules<T> none() {
    return new P4kMatchRules<>() {};
  }

  /**
   * Tells whether a found row already stands for the record of a GUID it does not hold, so the
   * record needs neither a row of its own nor a case (REQ-P4K-050).
   *
   * @param guid the record's GUID
   * @param row the found row
   * @return {@code true} when the row covers the record
   */
  default boolean covers(@NotNull UUID guid, @NotNull T row) {
    return false;
  }

  /**
   * Tells whether a found row may still stand for the record of a GUID; a refused row neither
   * matches nor opens a case (REQ-P4K-054).
   *
   * @param guid the record's GUID
   * @param row the found row
   * @return {@code true} when the row stays a candidate
   */
  default boolean isCandidate(@NotNull UUID guid, @NotNull T row) {
    return true;
  }

  /**
   * Returns the UUID the SC Wiki keys the record of a GUID by; the Wiki step of the match looks it
   * up, and a row holding it reports no {@code IDENTITY_MISMATCH} (REQ-P4K-070).
   *
   * @param guid the record's GUID
   * @return the Wiki key, the GUID itself unless the kind keys its records otherwise
   */
  @NotNull
  default UUID wikiKey(@NotNull UUID guid) {
    return guid;
  }

  /**
   * Returns the GUID of another record that a row's own facts name in place of the GUID it holds;
   * the row then takes that GUID, and the GUID it holds no longer finds it (REQ-P4K-055).
   *
   * @param row a stored row
   * @return the GUID the row follows, or {@code null} when it keeps the one it holds
   */
  @Nullable
  default UUID followedGuid(@NotNull T row) {
    return null;
  }

  /**
   * Finds a row that follows a GUID it does not hold and that no other step of the match would find
   * for that GUID (REQ-P4K-058).
   *
   * @param guid the record's GUID
   * @return the following row, empty when there is none
   */
  @NotNull
  default Optional<T> follower(@NotNull UUID guid) {
    return Optional.empty();
  }

  /**
   * Finds the row holding an RSI identity the catalogue binds to the record of a GUID; the match
   * takes it after the GUID and Wiki steps (REQ-P4K-086).
   *
   * @param guid the record's GUID
   * @return the bound row, empty when there is none
   */
  @NotNull
  default Optional<T> rsiBound(@NotNull UUID guid) {
    return Optional.empty();
  }
}
