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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueLoadoutPortFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogLoadoutPortDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogLoadoutPortPublicDto;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * Maps the ports of a default loadout to their wire forms, the item's own loadout and a ship type's
 * alike (REQ-CATX-013, REQ-CATX-025).
 */
final class ExchangeCatalogLoadoutPorts {

  /** Non-instantiable holder of static helpers. */
  private ExchangeCatalogLoadoutPorts() {}

  /**
   * Maps every port to its member form.
   *
   * @param ports the ports, ordered
   * @return their wire forms with the flags, in the same order
   */
  @NotNull
  static List<ExchangeCatalogLoadoutPortDto> member(
      @NotNull List<CatalogueLoadoutPortFacts> ports) {
    return ports.stream()
        .map(port ->
            new ExchangeCatalogLoadoutPortDto(
                port.path(),
                port.minSize(),
                port.maxSize(),
                port.types(),
                port.flags(),
                port.itemId(),
                port.itemGuid(),
                port.slotKind()))
        .toList();
  }

  /**
   * Maps the ports the unencrypted game data attests to their public form.
   *
   * @param ports the ports, ordered
   * @return the attested ports' wire forms without the flags, in the same order
   */
  @NotNull
  static List<ExchangeCatalogLoadoutPortPublicDto> publicOf(
      @NotNull List<CatalogueLoadoutPortFacts> ports) {
    return ports.stream()
        .filter(port -> port.origin() == P4kValueOrigin.UNENCRYPTED)
        .map(port ->
            new ExchangeCatalogLoadoutPortPublicDto(
                port.path(),
                port.minSize(),
                port.maxSize(),
                port.types(),
                port.itemId(),
                port.itemGuid()))
        .toList();
  }
}
