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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoLoadingFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PriceRowAges;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCommodityFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeOfferFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeTerminalFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradingCategoryDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.UexKeyRef;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serves trade routes the terminals and commodities as the last syncs and imports left them. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class StoredTradeCatalogue implements TradeCatalogueReader {

  /** UEX's {@code 0/1} flags on a commodity: set. */
  private static final Integer SET = 1;

  private final TradeCatalogueRepository trade;
  private final TerminalPlaceObjects terminalPlaces;
  private final StarSystemRepository starSystems;
  private final MaterialCategoryRepository categories;
  private final TradingCategoryService tradingCategories;
  private final CatalogueCommodityFactsRepository commodityFacts;
  private final CargoLoadingRuleRepository loadingRules;
  private final ExternalSyncRunRepository syncRuns;

  @Nullable
  @Override
  public Instant pricesSyncedAt() {
    return syncRuns
        .findFirstBySourceSystemAndAggregateAndStatusInOrderByStartedAtDesc(
            SyncSourceSystem.UEX,
            SyncAggregate.COMMODITY_PRICE,
            List.of(SyncRunStatus.SUCCESS, SyncRunStatus.UNCHANGED))
        .map(ExternalSyncRun::getFinishedAt)
        .orElse(null);
  }

  @NotNull
  @Unmodifiable
  @Override
  public Set<UUID> liveStarSystemIds() {
    return starSystems.findLiveUexRefs().stream()
        .map(UexKeyRef::getId)
        .collect(Collectors.toUnmodifiableSet());
  }

  @NotNull
  @Unmodifiable
  @Override
  public Map<UUID, String> starSystemNames(@NotNull Set<UUID> ids) {
    return starSystems.findAllById(ids).stream()
        .collect(Collectors.toUnmodifiableMap(StarSystem::getId, StarSystem::getName));
  }

  @NotNull
  @Unmodifiable
  @Override
  public List<TradeTerminalFacts> terminals() {
    TradePlaces places =
        new TradePlaces(
            trade.findPlaces(),
            trade.findStarmapParents().stream()
                .collect(Collectors.toMap(StarmapParentRow::getId, StarmapParentRow::getParentId)));
    Map<UUID, UUID> objects = terminalPlaces.byTerminal();
    Map<UUID, UUID> placeObjects = terminalPlaces.placeByTerminal();
    return trade.findTerminals().stream()
        .map(terminal ->
            facts(
                terminal,
                placeObjects.get(terminal.getId()),
                places.placeOf(terminal, objects.get(terminal.getId()))))
        .toList();
  }

  @NotNull
  @Unmodifiable
  @Override
  public Set<UUID> knownTerminalIds(@NotNull Set<UUID> ids) {
    return Set.copyOf(trade.findTerminalIdsIn(ids));
  }

  @NotNull
  @Unmodifiable
  @Override
  public Set<UUID> knownCommodityIds(@NotNull Set<UUID> ids) {
    return Set.copyOf(trade.findCommodityIdsIn(ids));
  }

  @NotNull
  @Unmodifiable
  @Override
  public Set<UUID> resourceGroupIds() {
    return categories
        .findByP4kUuidIsNotNullAndP4kDeletedAtIsNullAndP4kHiddenAtIsNull(Sort.unsorted())
        .stream()
        .map(MaterialCategory::getId)
        .collect(Collectors.toUnmodifiableSet());
  }

  @NotNull
  @Unmodifiable
  @Override
  public List<TradingCategoryDto> tradingCategories() {
    return List.copyOf(tradingCategories.findOptions());
  }

  @NotNull
  @Unmodifiable
  @Override
  public List<TradeCommodityFacts> commodities() {
    Map<UUID, MaterialCategory> groups =
        commodityFacts.findAllResourceGroups().stream()
            .collect(Collectors.toMap(MaterialCategory::getId, Function.identity()));
    return trade.findCommodities().stream().map(commodity -> facts(commodity, groups)).toList();
  }

  @NotNull
  @Unmodifiable
  @Override
  public List<TradeOfferFacts> offers() {
    return List.copyOf(trade.findOffers());
  }

  @NotNull
  @Override
  public PriceRowAges priceRowAges(@NotNull Instant freshSince, @NotNull Instant staleSince) {
    return trade.countOffersByAge(freshSince, staleSince);
  }

  @NotNull
  @Override
  public CargoLoadingFacts cargoLoading() {
    List<CargoLoadingRule> rules =
        loadingRules.findByP4kDeletedAtIsNullAndP4kHiddenAtIsNullOrderByClassName();
    return new CargoLoadingFacts(
        stated(rules, CargoLoadingRule::getBaseLoadingSeconds),
        stated(rules, CargoLoadingRule::getBaseUnloadingSeconds),
        stated(rules, CargoLoadingRule::getBoxLoadingSeconds),
        stated(rules, CargoLoadingRule::getBoxUnloadingSeconds),
        stated(rules, CargoLoadingRule::getBaseFee),
        stated(rules, CargoLoadingRule::getBoxFees));
  }

  /** Returns the first value one of the records states. */
  @Nullable
  private static <V> V stated(
      @NotNull List<CargoLoadingRule> rules,
      @NotNull Function<CargoLoadingRule, @Nullable V> value) {
    return rules.stream().map(value).filter(Objects::nonNull).findFirst().orElse(null);
  }

  @NotNull
  private static TradeTerminalFacts facts(
      @NotNull TradeTerminalRow terminal,
      @Nullable UUID placeObjectId,
      TradePlaces.@NotNull Place place) {
    return new TradeTerminalFacts(
        terminal.getId(),
        terminal.getStarSystemId(),
        placeObjectId,
        place.kind(),
        UexValues.asSizeOrNull(terminal.getMaxContainerSize()),
        Boolean.TRUE.equals(terminal.getAutoLoad()),
        Boolean.TRUE.equals(terminal.getLoadingDock()),
        Boolean.TRUE.equals(terminal.getFreightElevator()),
        Boolean.TRUE.equals(terminal.getRefuelling()) || place.refuelling(),
        place.armistice(),
        place.monitored());
  }

  @NotNull
  private static TradeCommodityFacts facts(
      @NotNull Material commodity, @NotNull Map<UUID, MaterialCategory> groups) {
    UUID groupId = commodity.getCategory() == null ? null : commodity.getCategory().getId();
    return new TradeCommodityFacts(
        commodity.getId(),
        ResourceGroupTree.pathOf(groupId, groups).stream()
            .map(MaterialCategory::getId)
            .collect(Collectors.toUnmodifiableSet()),
        isSet(commodity.getIsIllegal()),
        isSet(commodity.getIsVolatileQt()),
        isSet(commodity.getIsVolatileTime()),
        isSet(commodity.getIsExplosive()),
        isSet(commodity.getIsBuggy()));
  }

  private static boolean isSet(@Nullable Integer flag) {
    return SET.equals(flag);
  }
}
