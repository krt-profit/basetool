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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonValue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The answer to a {@code catalog/resolve} request, in the shape of the published {@code
 * resolve-response.schema.json} (REQ-XCH-012).
 *
 * @param results one result per reference, in request order
 * @param warnings what the server noticed but did not refuse, at most {@value #MAX_WARNINGS}, or
 *     {@code null} when there is none
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExchangeResolveResponse(List<Result> results, @Nullable List<Warning> warnings) {

  /** The most candidates an ambiguous result lists. */
  public static final int MAX_CANDIDATES = 10;

  /** The most warnings one response carries. */
  public static final int MAX_WARNINGS = 50;

  /**
   * The result for one reference.
   *
   * @param index the reference's position in the request
   * @param status how it resolved
   * @param ref the catalogue entry, when {@code status} is {@code resolved}
   * @param candidates the entries it could mean, when {@code status} is {@code ambiguous}
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record Result(
      int index, Status status, @Nullable Entry ref, @Nullable List<Entry> candidates) {}

  /**
   * A catalogue entry.
   *
   * @param guid a blueprint product's produced-item GUID, its key (REQ-INV-070), or {@code null}
   *     for every other entry
   * @param bt the Basetool's own key, deprecated for blueprints in favour of {@code guid}
   * @param name the entry's display name
   * @param holdable for a ship type whether a member may hold a ship of it, {@code null} for every
   *     other entry
   * @param typeStatus a ship type's status, {@code null} for every other entry
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record Entry(
      @Nullable UUID guid,
      String bt,
      String name,
      @Nullable Boolean holdable,
      @Nullable ShipTypeStatus typeStatus) {

    /**
     * Creates the entry of a blueprint product, an item or a material.
     *
     * @param guid a blueprint product's produced-item GUID, or {@code null}
     * @param bt the Basetool's own key
     * @param name the entry's display name
     */
    public Entry(@Nullable UUID guid, String bt, String name) {
      this(guid, bt, name, null, null);
    }

    /**
     * Creates an entry without a produced-item GUID: an item or a material, or a blueprint product
     * still keyed by its name.
     *
     * @param bt the Basetool's own key
     * @param name the entry's display name
     */
    public Entry(String bt, String name) {
      this(null, bt, name);
    }

    /**
     * Creates the entry of a ship type, which tells whether a member may hold it and its status
     * (REQ-XCH-012).
     *
     * @param bt the ship type's id
     * @param name its display name
     * @param holdable whether a member may hold a ship of it
     * @param typeStatus its status
     * @return the entry
     */
    public static @NotNull Entry shipType(
        @NotNull String bt,
        @NotNull String name,
        boolean holdable,
        @NotNull ShipTypeStatus typeStatus) {
      return new Entry(null, bt, name, holdable, typeStatus);
    }
  }

  /**
   * A warning about one field of the request.
   *
   * @param pointer the JSON Pointer to the field
   * @param code the warning code
   */
  public record Warning(String pointer, String code) {}

  /** How a reference resolved. */
  public enum Status {

    /** Exactly one catalogue entry. */
    RESOLVED,

    /** Several catalogue entries, or only fuzzy suggestions. */
    AMBIGUOUS,

    /** No catalogue entry. */
    UNMATCHED;

    /**
     * Returns the wire form of the status.
     *
     * @return the lower-case name
     */
    @JsonValue
    public String wire() {
      return name().toLowerCase(Locale.ROOT);
    }
  }
}
