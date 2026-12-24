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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import de.greluc.krt.profit.basetool.backend.kernel.CanonicalDigest;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The origins of the values the P4K import stored in a row's columns, each bound to the value it
 * describes by a digest (REQ-P4K-085, ADR-0448). A column holds an origin only while it still holds
 * the value the import attested; a value another writer stored, or one the import left unattested,
 * has none.
 *
 * @param columns the attestation of each attested column, by column name
 */
public record P4kValueOrigins(@JsonValue @NotNull @Unmodifiable Map<String, Attestation> columns) {

  /** A row without any attested column. */
  public static final P4kValueOrigins NONE = new P4kValueOrigins(Map.of());

  /** How many leading bytes of the value's SHA-256 a digest keeps. */
  private static final int DIGEST_BYTES = 16;

  /**
   * Copies the attestations.
   *
   * @param columns the attestation of each attested column, by column name
   */
  public P4kValueOrigins {
    columns = Map.copyOf(columns);
  }

  /**
   * Reads the stored form.
   *
   * @param columns the attestation of each attested column, by column name
   * @return the origins
   */
  @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
  @NotNull
  public static P4kValueOrigins of(@NotNull Map<String, Attestation> columns) {
    return columns.isEmpty() ? NONE : new P4kValueOrigins(columns);
  }

  /**
   * Returns the origin of a column's stored value.
   *
   * @param column the column name, e.g. {@code mass}
   * @param stored the column's stored value; an entity counts by its id
   * @return the attested origin, or {@code null} when the column has no attestation or holds
   *     another value than the attested one
   */
  @Nullable
  public P4kValueOrigin originOf(@NotNull String column, @Nullable Object stored) {
    Attestation attestation = columns.get(column);
    Object canonical = canonical(stored);
    return attestation == null
            || canonical == null
            || !attestation.digest().equals(digestOf(canonical))
        ? null
        : attestation.origin();
  }

  /**
   * Attests the origin of a column's stored value when it is the value the P4K states, and removes
   * the column's attestation otherwise.
   *
   * @param column the column name
   * @param stored the column's stored value; an entity counts by its id
   * @param stated the value the P4K states for the column; an entity counts by its id
   * @param origin the origin of the stated value
   * @return the origins with the column attested; without its attestation when either value is
   *     {@code null}, they differ, or an entity has no id yet
   */
  @NotNull
  public P4kValueOrigins confirm(
      @NotNull String column,
      @Nullable Object stored,
      @Nullable Object stated,
      @NotNull P4kValueOrigin origin) {
    Object canonical = canonical(stored);
    if (canonical == null || !canonical.equals(canonical(stated))) {
      return withdraw(column);
    }
    Attestation attestation = new Attestation(origin, digestOf(canonical));
    if (attestation.equals(columns.get(column))) {
      return this;
    }
    Map<String, Attestation> next = new HashMap<>(columns);
    next.put(column, attestation);
    return new P4kValueOrigins(next);
  }

  /**
   * Removes a column's attestation.
   *
   * @param column the column name
   * @return the origins without it
   */
  @NotNull
  public P4kValueOrigins withdraw(@NotNull String column) {
    if (!columns.containsKey(column)) {
      return this;
    }
    Map<String, Attestation> next = new HashMap<>(columns);
    next.remove(column);
    return of(next);
  }

  /**
   * Reduces a stored value to what its digest covers.
   *
   * @param value the value
   * @return the id of an entity, else the value itself
   */
  @Nullable
  private static Object canonical(@Nullable Object value) {
    return value instanceof AbstractEntity<?> entity ? entity.getId() : value;
  }

  /**
   * Computes the digest an attestation keeps of a value.
   *
   * @param canonical the value; an entity is given by its id
   * @return the leading {@value #DIGEST_BYTES} bytes of the SHA-256 of its canonical encoding
   *     (ADR-0447), URL-safe Base64 without padding
   */
  @NotNull
  public static String digestOf(@NotNull Object canonical) {
    byte[] sha256 = CanonicalDigest.of(canonical);
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(Arrays.copyOf(sha256, DIGEST_BYTES));
  }

  /**
   * The origin of one column's value and the digest of that value.
   *
   * @param origin the value's origin
   * @param digest the digest of the value the origin describes
   */
  public record Attestation(@NotNull P4kValueOrigin origin, @NotNull String digest) {}
}
