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

import static de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeOps.AMBIGUOUS;
import static de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeOps.UNMATCHED;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogKind;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeItemRef;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolveRequest;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolveResponse;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Resolves the ship types a ship change set's upserts name, in one resolver call, and decides which
 * a ship may take and with which origin (REQ-XCH-017, REQ-P4K-080). Both come from the resolver's
 * own {@code holdable} and {@code typeStatus}, so a change set plans a type exactly as {@code
 * catalog/resolve} answers it.
 */
@Component
@RequiredArgsConstructor
class ExchangeShipTypeResolution {

  /** The refusal of a create or retype naming a ship type no member may hold (REQ-P4K-080). */
  static final String SHIP_TYPE_NOT_HOLDABLE = "SHIP_TYPE_NOT_HOLDABLE";

  /**
   * The refusal of another origin than {@code PLEDGE} for a ship of a concept type, which the type
   * fixes to {@code PLEDGE} (REQ-HANGAR-017); it wins over the import lock's {@code ORIGIN_LOCKED}.
   */
  static final String ORIGIN_SET_BY_TYPE = "ORIGIN_SET_BY_TYPE";

  private final ExchangeResolveService resolveService;

  /**
   * Resolves ship-type references.
   *
   * @param refs the references, one per upsert
   * @return the match of each reference, by its index in {@code refs}
   */
  @NotNull
  Map<Integer, Match> resolve(@NotNull List<ExchangeItemRef> refs) {
    Map<Integer, Match> byRef = new HashMap<>();
    if (refs.isEmpty()) {
      return byRef;
    }
    ExchangeResolveResponse response =
        resolveService.resolve(new ExchangeResolveRequest(ExchangeCatalogKind.SHIP_TYPE, refs));
    for (ExchangeResolveResponse.Result result : response.results()) {
      byRef.put(
          result.index(),
          switch (result.status()) {
            case RESOLVED -> resolved(Objects.requireNonNull(result.ref()));
            case AMBIGUOUS -> new Match(null, false, false, AMBIGUOUS, ExchangeReasons.AMBIGUOUS);
            case UNMATCHED -> new Match(null, false, false, UNMATCHED, ExchangeReasons.UNMATCHED);
          });
    }
    return byRef;
  }

  /**
   * Reads the ship type a resolved result names, with what the resolver says of it.
   *
   * @param ref the resolved entry
   * @return the match
   */
  @NotNull
  private static Match resolved(@NotNull ExchangeResolveResponse.Entry ref) {
    ShipTypeStatus status = ref.typeStatus();
    return new Match(
        UUID.fromString(ref.bt()),
        Boolean.TRUE.equals(ref.holdable()),
        status != null && status.isConceptShip(),
        null,
        null);
  }

  /**
   * A resolved ship type, or the result that ends the op.
   *
   * @param shipTypeId the ship type, or {@code null}
   * @param holdable whether a member may hold a ship of the type
   * @param conceptShip whether the type is a concept ship, whose ships are always {@code PLEDGE}
   *     and never fitted
   * @param result the result that ends the op, or {@code null}
   * @param reason the reason of that result, or {@code null}
   */
  record Match(
      @Nullable UUID shipTypeId,
      boolean holdable,
      boolean conceptShip,
      @Nullable String result,
      @Nullable String reason) {

    /**
     * Returns the reason an upsert may not set the resolved ship type on a ship with the origin it
     * names: the type rule is decided before the import lock (REQ-P4K-080, REQ-HANGAR-017).
     *
     * @param current the ship as it is, or {@code null} for a new one
     * @param requested the origin the upsert names, or {@code null} when it names none
     * @return {@link #SHIP_TYPE_NOT_HOLDABLE} for a type no member may hold that is not the ship's
     *     current one, {@link #ORIGIN_SET_BY_TYPE} for another origin than {@code PLEDGE} on a
     *     concept type, or {@code null} when the upsert may go on
     */
    @Nullable
    String refusal(@Nullable Ship current, @Nullable ShipOrigin requested) {
      boolean currentType =
          current != null && Objects.equals(current.getShipType().getId(), shipTypeId);
      if (!holdable && !currentType) {
        return SHIP_TYPE_NOT_HOLDABLE;
      }
      if (conceptShip && requested != null && requested != ShipOrigin.PLEDGE) {
        return ORIGIN_SET_BY_TYPE;
      }
      return null;
    }
  }
}
