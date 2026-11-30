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

import de.greluc.krt.profit.basetool.backend.kernel.ProblemCode;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;

/**
 * The problem codes of the catalogue (REQ-API-019, ADR-0235).
 *
 * <p>The code string equals the constant's name.
 */
@RequiredArgsConstructor
public enum CatalogueProblemCode implements ProblemCode {

  /** A squadron write named a storage place no picker offers (REQ-P4K-039). */
  LOCATION_NOT_OFFERED(HttpStatus.BAD_REQUEST),

  /** A write would set or keep a game item the P4K retired on an entry (REQ-P4K-013). */
  CATALOGUE_ITEM_RETIRED(HttpStatus.BAD_REQUEST),

  /**
   * A book-in would put a material that is invisible, retired or hidden as a commodity no game
   * source knows on a stock entry (REQ-P4K-013, REQ-P4K-075).
   */
  CATALOGUE_MATERIAL_RETIRED(HttpStatus.BAD_REQUEST),

  /** A write would set or keep a blueprint the P4K retired on an entry (REQ-P4K-013). */
  CATALOGUE_BLUEPRINT_RETIRED(HttpStatus.BAD_REQUEST),

  /**
   * A write would set a ship type no picker offers: one the game files do not list, a hidden or a
   * retired one (REQ-P4K-080).
   */
  CATALOGUE_SHIP_TYPE_NOT_OFFERED(HttpStatus.BAD_REQUEST),

  /**
   * A mapping of a loaner matrix text would name an unknown ship type, a loaner type that is no
   * flight-ready game type, or confirm a grouped text or one without a proposal by selection
   * (REQ-HANGAR-027, REQ-HANGAR-028).
   */
  CATALOGUE_LOANER_TEXT_MAPPING_REFUSED(HttpStatus.BAD_REQUEST),

  /**
   * A loaner pair override would grant a pair the applied revision names already, or a pair whose
   * granting type is no concept ship or whose loaner type is no flight-ready game type, or switch
   * off a pair the applied revision does not name (REQ-HANGAR-038).
   */
  CATALOGUE_LOANER_PAIR_OVERRIDE_REFUSED(HttpStatus.BAD_REQUEST),

  /** The P4K upload gate refused the catalogue (REQ-P4K-001, REQ-P4K-002). */
  P4K_UPLOAD_REJECTED(HttpStatus.BAD_REQUEST);

  /** The status the code is answered with. */
  private final HttpStatus status;

  /**
   * Returns the wire value, which is the constant's name.
   *
   * @return the code string
   */
  @NotNull
  @Override
  public String code() {
    return name();
  }

  /**
   * Returns the status the code is answered with.
   *
   * @return the HTTP status
   */
  @NotNull
  @Override
  public HttpStatus status() {
    return status;
  }
}
