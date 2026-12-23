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

package de.greluc.krt.profit.basetool.frontend.hangar.web;

import de.greluc.krt.profit.basetool.frontend.hangar.model.HangarEntryKind;
import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerVisibility;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipListQuery;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipOrigin;
import de.greluc.krt.profit.basetool.frontend.kernel.web.RelayParams;
import java.util.UUID;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * The list filters of a hangar tab (REQ-HANGAR-002, REQ-HANGAR-017, REQ-HANGAR-042, REQ-HANGAR-044,
 * REQ-HANGAR-045): the search term, the fitted flag, the origin, the kind of entry and the storage
 * place, each absent when it does not filter, and the switch that lists the hidden loaners too.
 * They travel together from the query into the backend reads, the model and the pagination links.
 *
 * @param search the trimmed ship-type/manufacturer term, or {@code null} for none
 * @param fitted the fitted flag to list, or {@code null} for both
 * @param origin the origin to list, or {@code null} for every origin
 * @param kind the kind of entry to list, or {@code null} for the own ships and the loaners
 * @param locationId the storage place the entries lie at, or {@code null} for every place
 * @param showHidden whether the hidden loaners are listed beside the shown entries
 */
record HangarListFilter(
    @Nullable String search,
    @Nullable Boolean fitted,
    @Nullable ShipOrigin origin,
    @Nullable HangarEntryKind kind,
    @Nullable UUID locationId,
    boolean showHidden) {

  /** No filter: every entry of the tab but the hidden loaners. */
  static final HangarListFilter NONE = new HangarListFilter(null, null, null, null, null, false);

  /**
   * Reads the filters from the raw query values leniently, so a crafted value filters nothing
   * instead of failing the page.
   *
   * @param search the raw search term; blank means none
   * @param fitted the raw fitted value; anything but {@code true} or {@code false} means both
   * @param origin the raw origin value; an unknown value means every origin
   * @param kind the raw kind value; an unknown value means every entry
   * @param locationId the raw storage place id; anything but a UUID means every place
   * @param hidden the raw switch value; {@code true} lists the hidden loaners too, anything else
   *     leaves them out
   * @return the filters
   */
  static @NotNull HangarListFilter of(
      @Nullable String search,
      @Nullable String fitted,
      @Nullable String origin,
      @Nullable String kind,
      @Nullable String locationId,
      @Nullable String hidden) {
    return new HangarListFilter(
        searchOf(search),
        fittedOf(fitted),
        ShipOrigin.parse(origin),
        HangarEntryKind.parse(kind),
        RelayParams.uuidOrNull(locationId),
        "true".equalsIgnoreCase(hidden));
  }

  /**
   * Reads a search term alone, for a tab without the other filters.
   *
   * @param search the raw search term; blank means none
   * @return the filter
   */
  static @NotNull HangarListFilter searchOnly(@Nullable String search) {
    return new HangarListFilter(searchOf(search), null, null, null, null, false);
  }

  /**
   * Tells whether the list departs from the tab's default, which decides between the empty hangar's
   * text and „Keine Treffer" with „Filter zurücksetzen".
   *
   * @return {@code true} while any filter is set or the switch lists the hidden loaners too
   */
  boolean active() {
    return search != null
        || fitted != null
        || origin != null
        || kind != null
        || locationId != null
        || showHidden;
  }

  /**
   * Returns which entries the hide marks let through the listed page.
   *
   * @return {@link LoanerVisibility#ALL} while the switch lists the hidden loaners, {@code null}
   *     for the backend's default of the own ships and the shown loaners
   */
  @Nullable
  LoanerVisibility visibility() {
    return showHidden ? LoanerVisibility.ALL : null;
  }

  /**
   * Returns the backend read of the listed page under these filters.
   *
   * @return the query with the search, the fitted state, the origin, the kind, the place and the
   *     hide marks
   */
  @NotNull
  ShipListQuery query() {
    return new ShipListQuery(fitted, origin, kind, visibility(), locationId, search);
  }

  /**
   * Renders the fitted filter as the page's filter control holds it.
   *
   * @return {@code true}, {@code false}, or an empty string for both
   */
  @NotNull
  String fittedParam() {
    return fitted == null ? "" : fitted.toString();
  }

  /**
   * Renders the origin filter as the page's filter control holds it.
   *
   * @return the origin's name, or an empty string for every origin
   */
  @NotNull
  String originParam() {
    return origin == null ? "" : origin.name();
  }

  /**
   * Renders the kind filter as the page's filter control holds it.
   *
   * @return the kind's name, or an empty string for every entry
   */
  @NotNull
  String kindParam() {
    return kind == null ? "" : kind.name();
  }

  /**
   * Builds a tab's pagination base URL keeping the active filters, so paging and the size picker
   * never drop them.
   *
   * @param path the tab's own path
   * @return the base URL without paging params
   */
  @NotNull
  String baseUrl(@NotNull String path) {
    if (!active()) {
      return path;
    }
    UriComponentsBuilder uri = UriComponentsBuilder.fromPath(path);
    if (search != null) {
      uri.queryParam("search", search);
    }
    if (fitted != null) {
      uri.queryParam("fitted", fitted);
    }
    if (origin != null) {
      uri.queryParam("origin", origin.name());
    }
    if (kind != null) {
      uri.queryParam("kind", kind.name());
    }
    if (locationId != null) {
      uri.queryParam("locationId", locationId);
    }
    if (showHidden) {
      uri.queryParam("hidden", true);
    }
    return uri.toUriString();
  }

  /**
   * Trims a search term.
   *
   * @param search the raw term
   * @return the trimmed term, or {@code null} for a blank one
   */
  private static @Nullable String searchOf(@Nullable String search) {
    return search == null || search.isBlank() ? null : search.trim();
  }

  /**
   * Reads the fitted filter.
   *
   * @param fitted the raw query value
   * @return {@code TRUE} or {@code FALSE} for {@code "true"} / {@code "false"}, otherwise {@code
   *     null}
   */
  @Contract("null -> null")
  private static @Nullable Boolean fittedOf(@Nullable String fitted) {
    if ("true".equalsIgnoreCase(fitted)) {
      return Boolean.TRUE;
    }
    if ("false".equalsIgnoreCase(fitted)) {
      return Boolean.FALSE;
    }
    return null;
  }
}
