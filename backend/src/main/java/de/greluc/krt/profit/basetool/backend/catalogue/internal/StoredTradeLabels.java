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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueLabels;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeMapLabel;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeTerminalLabel;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TradeLabelRepository.CommodityName;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TradeLabelRepository.TerminalNames;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serves the names of a route from the stored catalogue. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class StoredTradeLabels implements TradeCatalogueLabels {

  private final TradeLabelRepository labels;
  private final StarmapObjectRepository objects;
  private final StarmapVisibility visibility;
  private final TerminalPlaceObjects places;

  @NotNull
  @Unmodifiable
  @Override
  public Map<UUID, TradeTerminalLabel> terminalLabels(@NotNull Set<UUID> ids) {
    return labels.findTerminals(ids).stream()
        .collect(Collectors.toUnmodifiableMap(TerminalNames::getId, StoredTradeLabels::label));
  }

  @NotNull
  @Unmodifiable
  @Override
  public Map<UUID, UUID> visibleBodies(@NotNull Set<UUID> ids) {
    Map<UUID, UUID> bodies = places.bodiesOf(ids);
    Set<UUID> visible = visibleMapObjects(Set.copyOf(bodies.values())).keySet();
    return bodies.entrySet().stream()
        .filter(body -> visible.contains(body.getValue()))
        .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
  }

  @NotNull
  @Unmodifiable
  @Override
  public Map<UUID, String> commodityNames(@NotNull Set<UUID> ids) {
    return labels.findCommodities(ids).stream()
        .collect(Collectors.toUnmodifiableMap(CommodityName::getId, CommodityName::getName));
  }

  @NotNull
  @Unmodifiable
  @Override
  public Map<UUID, TradeMapLabel> visibleMapObjects(@NotNull Set<UUID> ids) {
    Set<String> liveSystems = visibility.liveSystems();
    return objects.findAllById(ids).stream()
        .filter(object -> StarmapVisibility.isVisible(object, liveSystems))
        .collect(
            Collectors.toUnmodifiableMap(
                StarmapObject::getId,
                object -> new TradeMapLabel(object.getName(), object.getNameDe())));
  }

  @NotNull
  private static TradeTerminalLabel label(@NotNull TerminalNames terminal) {
    return new TradeTerminalLabel(
        terminal.getName(),
        firstNamed(
            terminal.getSpaceStationName(), terminal.getCityName(), terminal.getOutpostName()),
        firstNamed(terminal.getMoonName(), terminal.getPlanetName()),
        firstNamed(terminal.getStarSystemName()));
  }

  @Nullable
  private static String firstNamed(@Nullable String... names) {
    return Arrays.stream(names)
        .filter(name -> name != null && !name.isBlank())
        .findFirst()
        .orElse(null);
  }
}
