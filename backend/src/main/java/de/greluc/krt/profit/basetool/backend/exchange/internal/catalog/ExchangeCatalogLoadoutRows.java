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
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShipFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShipReader;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogLoadoutPortPublicDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRetiredDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogRow;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShipLoadoutDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeCatalogShipLoadoutPublicDto;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The rows of the catalogue domain {@code loadouts} (REQ-CATX-025): one row per ship type with a
 * stored default loadout, keyed by the ship type's ids; the member variant carries every port, the
 * public variant only the ports the unencrypted game data attests, without their flags, and only
 * for types an admin did not hide with at least one such port. A loadout carries no correction
 * markers, as the P4K corrections address no loadout port.
 */
@Component
@RequiredArgsConstructor
public class ExchangeCatalogLoadoutRows implements ExchangeCatalogRowSource {

  private final CatalogueShipReader reader;

  @NotNull
  @Override
  public ExchangeCatalogDomain domain() {
    return ExchangeCatalogDomain.LOADOUTS;
  }

  @NotNull
  @Override
  public Optional<CatalogueRedirectKind> redirectKind() {
    return Optional.of(CatalogueRedirectKind.SHIP_TYPE);
  }

  @NotNull
  @Override
  public List<? extends ExchangeCatalogRow> rows(@NotNull ExchangeCatalogVariant variant) {
    Map<UUID, List<CatalogueLoadoutPortFacts>> loadouts = reader.defaultLoadouts();
    List<Loadout> sorted =
        reader.allShips().stream()
            .sorted(ExchangeCatalogShipRows.BY_ID_TEXT)
            .map(ship -> new Loadout(ship, loadouts.getOrDefault(ship.id(), List.of())))
            .filter(loadout -> !loadout.ports().isEmpty())
            .toList();
    return switch (variant) {
      case MEMBER -> sorted.stream().map(ExchangeCatalogLoadoutRows::memberRow).toList();
      case PUBLIC ->
          sorted.stream()
              .map(ExchangeCatalogLoadoutRows::publicRow)
              .flatMap(Optional::stream)
              .toList();
    };
  }

  /**
   * Maps a ship type's loadout to its member row, every port whatever its origin.
   *
   * @param loadout the ship type with its ports
   * @return the member row
   */
  @NotNull
  private static ExchangeCatalogShipLoadoutDto memberRow(@NotNull Loadout loadout) {
    CatalogueShipFacts ship = loadout.ship();
    ExchangeCatalogRowState state = ExchangeCatalogShipRows.stateOf(ship);
    ExchangeCatalogRetiredDto retired = state.retired();
    return new ExchangeCatalogShipLoadoutDto(
        ship.id(),
        ship.p4kUuid(),
        retired,
        ship.shown() && retired == null,
        state.sources(),
        ExchangeCatalogLoadoutPorts.member(loadout.ports()),
        List.of());
  }

  /**
   * Maps a ship type's loadout to its public row: none for a type an admin or a review hid or a
   * source other than the P4K deletion retired, or for a loadout without a single attested port.
   *
   * @param loadout the ship type with its ports
   * @return the public row, or empty when the row is not public
   */
  @NotNull
  private static Optional<ExchangeCatalogShipLoadoutPublicDto> publicRow(@NotNull Loadout loadout) {
    CatalogueShipFacts ship = loadout.ship();
    ExchangeCatalogRowState state = ExchangeCatalogShipRows.stateOf(ship);
    if (!ship.shown() || state.withheldFromPublic()) {
      return Optional.empty();
    }
    List<ExchangeCatalogLoadoutPortPublicDto> ports =
        ExchangeCatalogLoadoutPorts.publicOf(loadout.ports());
    return ports.isEmpty()
        ? Optional.empty()
        : Optional.of(
            new ExchangeCatalogShipLoadoutPublicDto(
                ship.id(), ship.p4kUuid(), state.retired(), ports, List.of()));
  }

  /**
   * A ship type with its stored default loadout.
   *
   * @param ship the ship type
   * @param ports its ports, ordered by path
   */
  private record Loadout(
      @NotNull CatalogueShipFacts ship, @NotNull List<CatalogueLoadoutPortFacts> ports) {}
}
