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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueLabels;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeMapLabel;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeTerminalLabel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Names what reports rate. */
@Component
@RequiredArgsConstructor
class StopRatingNames {

  private final TradeCatalogueLabels labels;

  /**
   * Reads the names of some objects.
   *
   * @param objects the objects
   * @return their names
   */
  @NotNull
  Names of(@NotNull Collection<RatingObject> objects) {
    return new Names(
        labels.visibleMapObjects(ids(objects, RatingObject::placeId)),
        labels.terminalLabels(ids(objects, RatingObject::terminalId)),
        labels.commodityNames(ids(objects, RatingObject::commodityId)));
  }

  @NotNull
  private static Set<UUID> ids(
      @NotNull Collection<RatingObject> objects, @NotNull Function<RatingObject, UUID> id) {
    return objects.stream().map(id).filter(Objects::nonNull).collect(Collectors.toSet());
  }

  /**
   * The names of some objects.
   *
   * @param places the visible starmap objects by id
   * @param terminals the terminals by id
   * @param commodities the commodities by id
   */
  record Names(
      @NotNull Map<UUID, TradeMapLabel> places,
      @NotNull Map<UUID, TradeTerminalLabel> terminals,
      @NotNull Map<UUID, String> commodities) {

    /**
     * Names the place or terminal of an object.
     *
     * @param object the object
     * @param locale the language of a place's name
     * @return the name, or {@code null} for an unnamed or hidden one
     */
    @Nullable
    String objectOf(@NotNull RatingObject object, @NotNull Locale locale) {
      if (object.placeId() != null) {
        TradeMapLabel place = places.get(object.placeId());
        if (place == null) {
          return null;
        }
        boolean german = Locale.GERMAN.getLanguage().equals(locale.getLanguage());
        return german && place.nameDe() != null ? place.nameDe() : place.name();
      }
      TradeTerminalLabel terminal = terminals.get(object.terminalId());
      return terminal == null ? null : terminal.name();
    }

    /**
     * Names the commodity of an object.
     *
     * @param object the object
     * @return the name, or {@code null} without a commodity
     */
    @Nullable
    String commodityOf(@NotNull RatingObject object) {
      return object.commodityId() == null ? null : commodities.get(object.commodityId());
    }
  }
}
