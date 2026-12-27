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

package de.greluc.krt.profit.basetool.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverrideFixtures;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialPrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeNotOfferedException;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialPriceRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ProfitCalculationDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ProfitCalculationService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TradingCategoryService;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProfitCalculationServiceTest {

  @Mock private MaterialPriceRepository materialPriceRepository;

  @Mock private ShipTypeRepository shipTypeRepository;

  @Mock private TradingCategoryService tradingCategoryService;

  @InjectMocks private ProfitCalculationService profitCalculationService;

  @Test
  void shouldCalculateProfitAndSortByMaterialName() {
    UUID shipId = UUID.randomUUID();
    ShipType ship = new ShipType();
    ship.setId(shipId);
    ship.setP4kUuid(UUID.randomUUID());
    ship.setName("C2 Hercules");
    ship.setScu(new BigDecimal("696"));

    Material m1 = new Material();
    m1.setId(UUID.randomUUID());
    m1.setName("Laranite");

    Material m2 = new Material();
    m2.setId(UUID.randomUUID());
    m2.setName("Agricium");

    Material m3 = new Material();
    m3.setId(UUID.randomUUID());
    m3.setName("Zeyneh");

    Terminal t = new Terminal();
    t.setIsAutoLoad(true);
    t.setStarSystemName("Stanton");

    MaterialPrice p1 = new MaterialPrice();
    p1.setMaterial(m1);
    p1.setTerminal(t);
    p1.setPriceBuy(BigDecimal.valueOf(20));
    p1.setPriceSell(BigDecimal.valueOf(30));

    MaterialPrice p2 = new MaterialPrice();
    p2.setMaterial(m2);
    p2.setTerminal(t);
    p2.setPriceBuy(BigDecimal.valueOf(10));
    p2.setPriceSell(BigDecimal.valueOf(15));

    MaterialPrice p3 = new MaterialPrice();
    p3.setMaterial(m3);
    p3.setTerminal(t);
    p3.setPriceBuy(BigDecimal.valueOf(5));
    p3.setPriceSell(BigDecimal.valueOf(20));

    when(shipTypeRepository.findById(shipId)).thenReturn(Optional.of(ship));
    when(materialPriceRepository.findAllAutoLoadPrices()).thenReturn(List.of(p1, p2, p3));

    List<ProfitCalculationDto> result =
        profitCalculationService.calculateProfit(shipId, null, null);

    assertNotNull(result);
    assertEquals(3, result.size());

    assertEquals("Agricium", result.get(0).materialName());
    assertEquals("Laranite", result.get(1).materialName());
    assertEquals("Zeyneh", result.get(2).materialName());
  }

  @Test
  void shouldThrowIllegalArgument_whenShipTypeDoesNotExist() {
    UUID shipId = UUID.randomUUID();
    when(shipTypeRepository.findById(shipId)).thenReturn(Optional.empty());

    assertThrows(
        IllegalArgumentException.class,
        () -> profitCalculationService.calculateProfit(shipId, null, null));
    verify(materialPriceRepository, never()).findAllAutoLoadPrices();
  }

  /** A chosen group keeps its own and its subgroups' commodities (REQ-TRADE-047). */
  @Test
  void aChosenCategory_keepsItsAndItsSubgroupsCommodities_andEachRowNamesItsGroup() {
    UUID shipId = UUID.randomUUID();
    MaterialCategory metal = newCategory("Metal");
    MaterialCategory alloy = newCategory("Alloy");
    Material gold = newMaterial("Gold");
    gold.setCategory(metal);
    Material steel = newMaterial("Steel");
    steel.setCategory(alloy);
    Material hydrogen = newMaterial("Hydrogen");
    hydrogen.setCategory(newCategory("Gas"));
    Material scrap = newMaterial("Scrap");
    Terminal terminal = newTerminal(true);
    when(shipTypeRepository.findById(shipId)).thenReturn(Optional.of(newShip(shipId, "C2", 696)));
    when(materialPriceRepository.findAllAutoLoadPrices())
        .thenReturn(
            List.of(
                newPrice(gold, terminal, 10, 20),
                newPrice(steel, terminal, 10, 20),
                newPrice(hydrogen, terminal, 10, 20),
                newPrice(scrap, terminal, 10, 20)));
    when(tradingCategoryService.withSubgroups(metal.getId()))
        .thenReturn(Set.of(metal.getId(), alloy.getId()));

    List<ProfitCalculationDto> filtered =
        profitCalculationService.calculateProfit(shipId, null, metal.getId());
    List<ProfitCalculationDto> all = profitCalculationService.calculateProfit(shipId, null, null);

    assertEquals(
        List.of("Gold", "Steel"),
        filtered.stream().map(ProfitCalculationDto::materialName).toList());
    assertEquals(
        List.of("Metal", "Alloy"),
        filtered.stream().map(ProfitCalculationDto::categoryName).toList());
    assertEquals(
        List.of(metal.getId(), alloy.getId()),
        filtered.stream().map(ProfitCalculationDto::categoryId).toList());
    assertEquals(4, all.size());
    assertNull(all.get(2).categoryName(), "Scrap has no category");
    assertNull(all.get(2).categoryId(), "Scrap has no category");
  }

  @Test
  void refusesAConceptShip_asItRefusesATypeThePickerDoesNotOffer() {
    UUID conceptId = UUID.randomUUID();
    UUID droppedId = UUID.randomUUID();
    ShipType javelin =
        ConceptOverrideFixtures.withOverride(
            newShip(conceptId, "Javelin", 5400), ConceptOverride.CONCEPT_SHIP);
    ShipType dropped = newShip(droppedId, "Aurora CL", 6);
    dropped.setP4kUuid(null);
    when(shipTypeRepository.findById(conceptId)).thenReturn(Optional.of(javelin));
    when(shipTypeRepository.findById(droppedId)).thenReturn(Optional.of(dropped));

    assertThrows(
        ShipTypeNotOfferedException.class,
        () -> profitCalculationService.calculateProfit(conceptId, null, null));
    assertThrows(
        ShipTypeNotOfferedException.class,
        () -> profitCalculationService.calculateProfit(droppedId, null, null));
    verify(materialPriceRepository, never()).findAllAutoLoadPrices();
  }

  @Test
  void shouldUseTheExactFractionalCapacity_atThePriceScale() {
    UUID shipId = UUID.randomUUID();
    ShipType ship = newShip(shipId, "ATLS GEO", null);
    ship.setScu(new BigDecimal("0.800"));
    MaterialPrice price = newPrice(newMaterial("Quantanium"), newTerminal(true), 10, 20);
    when(shipTypeRepository.findById(shipId)).thenReturn(Optional.of(ship));
    when(materialPriceRepository.findAllAutoLoadPrices()).thenReturn(List.of(price));

    ProfitCalculationDto row = profitCalculationService.calculateProfit(shipId, null, null).get(0);

    assertEquals(new BigDecimal("8"), row.fullLoadCost(), "10 aUEC × 0.8 SCU at the price's scale");
    assertEquals(new BigDecimal("8"), row.maxProfitFullLoad());
  }

  @Test
  void leavesTheFullLoadOpen_whenOnlyTheInstalledTotalIsKnown() {
    UUID shipId = UUID.randomUUID();
    ShipType ship = newShip(shipId, "Clipper", 14);
    ship.setInstalledScu(new BigDecimal("14"));
    ship.setFreightComplete(false);
    MaterialPrice price = newPrice(newMaterial("Quantanium"), newTerminal(true), 10, 20);
    when(shipTypeRepository.findById(shipId)).thenReturn(Optional.of(ship));
    when(materialPriceRepository.findAllAutoLoadPrices()).thenReturn(List.of(price));

    ProfitCalculationDto row = profitCalculationService.calculateProfit(shipId, null, null).get(0);

    assertNull(row.fullLoadCost());
    assertNull(row.maxProfitFullLoad());
  }

  @Test
  void leavesTheFullLoadOpen_whenShipScuIsNull() {
    UUID shipId = UUID.randomUUID();
    ShipType ship = newShip(shipId, "Aurora", null);

    Material material = newMaterial("Quantanium");
    Terminal terminal = newTerminal(true);
    MaterialPrice price = newPrice(material, terminal, 10, 20);

    when(shipTypeRepository.findById(shipId)).thenReturn(Optional.of(ship));
    when(materialPriceRepository.findAllAutoLoadPrices()).thenReturn(List.of(price));

    List<ProfitCalculationDto> result =
        profitCalculationService.calculateProfit(shipId, null, null);

    assertEquals(1, result.size());
    assertNull(result.get(0).fullLoadCost());
    assertNull(result.get(0).maxProfitFullLoad());
    assertEquals(0, BigDecimal.valueOf(10).compareTo(result.get(0).profitPerScu()));
  }

  @Test
  void emptyStarSystemList_shouldHitGlobalQuery() {
    UUID shipId = UUID.randomUUID();
    when(shipTypeRepository.findById(shipId))
        .thenReturn(Optional.of(newShip(shipId, "Cutlass", 46)));
    when(materialPriceRepository.findAllAutoLoadPrices()).thenReturn(List.of());

    profitCalculationService.calculateProfit(shipId, Collections.emptyList(), null);

    verify(materialPriceRepository).findAllAutoLoadPrices();
    verify(materialPriceRepository, never()).findAllAutoLoadPricesInSystems(any());
  }

  @Test
  void nonEmptyStarSystemList_shouldHitFilteredQuery() {
    UUID shipId = UUID.randomUUID();
    when(shipTypeRepository.findById(shipId))
        .thenReturn(Optional.of(newShip(shipId, "Cutlass", 46)));
    when(materialPriceRepository.findAllAutoLoadPricesInSystems(List.of("Stanton")))
        .thenReturn(List.of());

    profitCalculationService.calculateProfit(shipId, List.of("Stanton"), null);

    verify(materialPriceRepository).findAllAutoLoadPricesInSystems(List.of("Stanton"));
    verify(materialPriceRepository, never()).findAllAutoLoadPrices();
  }

  @Test
  void hullC_keepsOnlyTerminalsWithLoadingDock() {
    UUID shipId = UUID.randomUUID();
    ShipType hullC = newShip(shipId, "Hull C", 4608);

    Material material = newMaterial("Quantanium");
    MaterialPrice atDock = newPrice(material, newTerminal(true), 10, 20);
    MaterialPrice atOutpost = newPrice(material, newTerminal(false), 5, 25);
    MaterialPrice atUnknown = newPrice(material, newTerminal(null), 3, 30);

    when(shipTypeRepository.findById(shipId)).thenReturn(Optional.of(hullC));
    when(materialPriceRepository.findAllAutoLoadPrices())
        .thenReturn(List.of(atDock, atOutpost, atUnknown));

    List<ProfitCalculationDto> result =
        profitCalculationService.calculateProfit(shipId, null, null);

    assertEquals(1, result.size());
    assertEquals(0, BigDecimal.valueOf(10).compareTo(result.get(0).minBuyPrice()));
    assertEquals(0, BigDecimal.valueOf(20).compareTo(result.get(0).maxSellPrice()));
  }

  @Test
  void caseInsensitiveHullCMatch() {
    UUID shipId = UUID.randomUUID();
    ShipType hullC = newShip(shipId, "RSI HULL c MERCHANT", 4608);

    Material material = newMaterial("Quantanium");
    MaterialPrice atDock = newPrice(material, newTerminal(true), 10, 20);
    MaterialPrice atOutpost = newPrice(material, newTerminal(false), 5, 25);

    when(shipTypeRepository.findById(shipId)).thenReturn(Optional.of(hullC));
    when(materialPriceRepository.findAllAutoLoadPrices()).thenReturn(List.of(atDock, atOutpost));

    List<ProfitCalculationDto> result =
        profitCalculationService.calculateProfit(shipId, null, null);

    assertEquals(
        1,
        result.size(),
        "case-insensitive substring match must still recognise the Hull C constraint");
    assertEquals(0, BigDecimal.valueOf(10).compareTo(result.get(0).minBuyPrice()));
  }

  @Test
  void shipWithNullName_doesNotTriggerHullCFilter() {
    UUID shipId = UUID.randomUUID();
    ShipType ship = newShip(shipId, null, 50);

    Material material = newMaterial("Quantanium");
    MaterialPrice anywhere = newPrice(material, newTerminal(false), 10, 20);

    when(shipTypeRepository.findById(shipId)).thenReturn(Optional.of(ship));
    when(materialPriceRepository.findAllAutoLoadPrices()).thenReturn(List.of(anywhere));

    List<ProfitCalculationDto> result =
        profitCalculationService.calculateProfit(shipId, null, null);

    assertEquals(1, result.size());
  }

  @Test
  void priceWithNullBuy_isSkipped() {
    UUID shipId = UUID.randomUUID();
    ShipType ship = newShip(shipId, "Cutlass", 46);

    Material material = newMaterial("Quantanium");
    MaterialPrice nullBuy = new MaterialPrice();
    nullBuy.setMaterial(material);
    nullBuy.setTerminal(newTerminal(true));
    nullBuy.setPriceBuy(null);
    nullBuy.setPriceSell(BigDecimal.valueOf(20));

    when(shipTypeRepository.findById(shipId)).thenReturn(Optional.of(ship));
    when(materialPriceRepository.findAllAutoLoadPrices()).thenReturn(List.of(nullBuy));

    List<ProfitCalculationDto> result =
        profitCalculationService.calculateProfit(shipId, null, null);

    assertTrue(
        result.isEmpty(), "material with no positive buy price must NOT appear in the result");
  }

  @Test
  void priceWithZeroBuy_isSkipped() {
    UUID shipId = UUID.randomUUID();
    ShipType ship = newShip(shipId, "Cutlass", 46);

    Material material = newMaterial("Quantanium");
    MaterialPrice zeroBuy = new MaterialPrice();
    zeroBuy.setMaterial(material);
    zeroBuy.setTerminal(newTerminal(true));
    zeroBuy.setPriceBuy(BigDecimal.ZERO);
    zeroBuy.setPriceSell(BigDecimal.valueOf(20));

    when(shipTypeRepository.findById(shipId)).thenReturn(Optional.of(ship));
    when(materialPriceRepository.findAllAutoLoadPrices()).thenReturn(List.of(zeroBuy));

    assertTrue(
        profitCalculationService.calculateProfit(shipId, null, null).isEmpty(),
        "zero buy price means the material is not actually available — must skip");
  }

  @Test
  void priceWithNullSell_isSkipped() {
    UUID shipId = UUID.randomUUID();
    ShipType ship = newShip(shipId, "Cutlass", 46);

    Material material = newMaterial("Quantanium");
    MaterialPrice nullSell = new MaterialPrice();
    nullSell.setMaterial(material);
    nullSell.setTerminal(newTerminal(true));
    nullSell.setPriceBuy(BigDecimal.valueOf(10));
    nullSell.setPriceSell(null);

    when(shipTypeRepository.findById(shipId)).thenReturn(Optional.of(ship));
    when(materialPriceRepository.findAllAutoLoadPrices()).thenReturn(List.of(nullSell));

    assertTrue(profitCalculationService.calculateProfit(shipId, null, null).isEmpty());
  }

  @Test
  void priceWithZeroSell_isSkipped() {
    UUID shipId = UUID.randomUUID();
    ShipType ship = newShip(shipId, "Cutlass", 46);

    Material material = newMaterial("Quantanium");
    MaterialPrice zeroSell = new MaterialPrice();
    zeroSell.setMaterial(material);
    zeroSell.setTerminal(newTerminal(true));
    zeroSell.setPriceBuy(BigDecimal.valueOf(10));
    zeroSell.setPriceSell(BigDecimal.ZERO);

    when(shipTypeRepository.findById(shipId)).thenReturn(Optional.of(ship));
    when(materialPriceRepository.findAllAutoLoadPrices()).thenReturn(List.of(zeroSell));

    assertTrue(profitCalculationService.calculateProfit(shipId, null, null).isEmpty());
  }

  @Test
  void mixedTerminalsForOneMaterial_useMinBuyAndMaxSell() {
    UUID shipId = UUID.randomUUID();
    ShipType ship = newShip(shipId, "Cutlass", 100);

    Material material = newMaterial("Quantanium");

    MaterialPrice cheapBuy = newPrice(material, newTerminal(true), 5, 12);
    MaterialPrice midBuy = newPrice(material, newTerminal(true), 8, 15);
    MaterialPrice bestSell = newPrice(material, newTerminal(true), 9, 30);

    when(shipTypeRepository.findById(shipId)).thenReturn(Optional.of(ship));
    when(materialPriceRepository.findAllAutoLoadPrices())
        .thenReturn(List.of(cheapBuy, midBuy, bestSell));

    List<ProfitCalculationDto> result =
        profitCalculationService.calculateProfit(shipId, null, null);

    assertEquals(1, result.size());
    ProfitCalculationDto row = result.get(0);
    assertEquals(
        0,
        BigDecimal.valueOf(5).compareTo(row.minBuyPrice()),
        "minBuy must be 5 (the cheapest of 5/8/9)");
    assertEquals(
        0,
        BigDecimal.valueOf(30).compareTo(row.maxSellPrice()),
        "maxSell must be 30 (the most expensive of 12/15/30)");
    assertEquals(0, BigDecimal.valueOf(25).compareTo(row.profitPerScu()));
    assertEquals(0, BigDecimal.valueOf(500).compareTo(row.fullLoadCost()));
    assertEquals(0, BigDecimal.valueOf(2500).compareTo(row.maxProfitFullLoad()));
  }

  @Test
  void marginPercent_isComputedAsBuyPercentage() {
    UUID shipId = UUID.randomUUID();
    ShipType ship = newShip(shipId, "Cutlass", 1);

    Material material = newMaterial("Quantanium");
    MaterialPrice price = newPrice(material, newTerminal(true), 10, 30);

    when(shipTypeRepository.findById(shipId)).thenReturn(Optional.of(ship));
    when(materialPriceRepository.findAllAutoLoadPrices()).thenReturn(List.of(price));

    List<ProfitCalculationDto> result =
        profitCalculationService.calculateProfit(shipId, null, null);

    BigDecimal margin = result.get(0).marginPercent();
    assertEquals(
        0,
        new BigDecimal("200.0000").compareTo(margin),
        "margin must be 200% with the HALF_UP rounding at 4 decimal places");
  }

  @Test
  void smallMargin_isRoundedHalfUpAtFourDecimals() {
    UUID shipId = UUID.randomUUID();
    ShipType ship = newShip(shipId, "Cutlass", 1);

    Material material = newMaterial("Quantanium");
    MaterialPrice price = newPrice(material, newTerminal(true), 3, 4);

    when(shipTypeRepository.findById(shipId)).thenReturn(Optional.of(ship));
    when(materialPriceRepository.findAllAutoLoadPrices()).thenReturn(List.of(price));

    BigDecimal margin =
        profitCalculationService.calculateProfit(shipId, null, null).get(0).marginPercent();

    assertEquals(
        0,
        new BigDecimal("33.3333").compareTo(margin),
        "margin must be 33.3333% — multiply-before-divide preserves 4 fractional digits");
  }

  @Test
  void negativeMargin_materialIsStillIncludedWithNegativeProfit() {
    UUID shipId = UUID.randomUUID();
    ShipType ship = newShip(shipId, "Cutlass", 100);

    Material material = newMaterial("Quantanium");
    MaterialPrice price = newPrice(material, newTerminal(true), 30, 20);

    when(shipTypeRepository.findById(shipId)).thenReturn(Optional.of(ship));
    when(materialPriceRepository.findAllAutoLoadPrices()).thenReturn(List.of(price));

    List<ProfitCalculationDto> result =
        profitCalculationService.calculateProfit(shipId, null, null);

    assertEquals(
        1, result.size(), "a loss-making material must NOT be dropped — loss rows are shown");
    ProfitCalculationDto row = result.get(0);
    assertEquals(
        0,
        BigDecimal.valueOf(-10).compareTo(row.profitPerScu()),
        "profitPerScu must be the negative maxSell - minBuy (20 - 30)");
    assertEquals(
        0,
        new BigDecimal("-33.3333").compareTo(row.marginPercent()),
        "margin must be signed and negative — no abs() around the loss");
    assertEquals(
        0,
        BigDecimal.valueOf(-1000).compareTo(row.maxProfitFullLoad()),
        "full-load profit scales the per-SCU loss by the ship's SCU (-10 * 100)");
    assertTrue(
        row.maxProfitFullLoad().compareTo(BigDecimal.ZERO) < 0,
        "a loss ship-load must surface as a negative full-load profit");
  }

  @Test
  void route_namesTheBuyAndTheSellTerminalWithTheirLocation() {
    UUID shipId = UUID.randomUUID();
    when(shipTypeRepository.findById(shipId))
        .thenReturn(Optional.of(newShip(shipId, "Cutlass", 46)));

    Material material = newMaterial("Laranite");
    Terminal buyAt = namedTerminal("TDD Lorville", "Stanton", "Hurston", "Lorville", null, null);
    Terminal sellAt = namedTerminal("Admin - ARC-L1", "Stanton", null, null, "ARC-L1", null);
    Terminal elsewhere =
        namedTerminal("Admin - Everus", "Stanton", "Hurston", null, "Everus", null);

    when(materialPriceRepository.findAllAutoLoadPrices())
        .thenReturn(
            List.of(
                newPrice(material, elsewhere, 25, 28),
                newPrice(material, buyAt, 20, 22),
                newPrice(material, sellAt, 0, 31)));

    ProfitCalculationDto row = profitCalculationService.calculateProfit(shipId, null, null).get(0);

    assertEquals("TDD Lorville", row.buyTerminalName());
    assertEquals("Hurston · Lorville", row.buyTerminalLocation());
    assertEquals("Admin - ARC-L1", row.sellTerminalName());
    assertEquals(
        "Stanton · ARC-L1",
        row.sellTerminalLocation(),
        "a station with no planet falls back to the star system as the region");
    assertEquals(0, BigDecimal.valueOf(20).compareTo(row.minBuyPrice()));
    assertEquals(0, BigDecimal.valueOf(31).compareTo(row.maxSellPrice()));
  }

  @Test
  void route_tiedPrices_pickTheTerminalFirstByName() {
    UUID shipId = UUID.randomUUID();
    when(shipTypeRepository.findById(shipId))
        .thenReturn(Optional.of(newShip(shipId, "Cutlass", 46)));

    Material material = newMaterial("Laranite");
    Terminal zulu = namedTerminal("zulu", "Stanton", "microTech", null, null, null);
    Terminal alpha = namedTerminal("Alpha", "Stanton", "microTech", null, null, null);
    Terminal nameless = namedTerminal(null, "Stanton", "microTech", null, null, null);

    when(materialPriceRepository.findAllAutoLoadPrices())
        .thenReturn(
            List.of(
                newPrice(material, nameless, 10, 30),
                newPrice(material, zulu, 10, 30),
                newPrice(material, alpha, 10, 30)));

    ProfitCalculationDto row = profitCalculationService.calculateProfit(shipId, null, null).get(0);

    assertEquals("Alpha", row.buyTerminalName(), "ties break by name, case-insensitively");
    assertEquals("Alpha", row.sellTerminalName(), "a nameless terminal never wins a tie");
  }

  @Test
  void route_locationCollapsesARepeatedPlaceAndMayBeAbsent() {
    UUID shipId = UUID.randomUUID();
    when(shipTypeRepository.findById(shipId))
        .thenReturn(Optional.of(newShip(shipId, "Cutlass", 46)));

    Material material = newMaterial("Laranite");
    Terminal samePlace = namedTerminal("Pyro Gateway", "Pyro", null, null, "pyro", null);
    Terminal nowhere = namedTerminal("Lost", null, " ", null, null, null);

    when(materialPriceRepository.findAllAutoLoadPrices())
        .thenReturn(
            List.of(newPrice(material, samePlace, 10, 0), newPrice(material, nowhere, 0, 30)));

    ProfitCalculationDto row = profitCalculationService.calculateProfit(shipId, null, null).get(0);

    assertEquals("Pyro", row.buyTerminalLocation());
    assertEquals("Lost", row.sellTerminalName());
    assertNull(row.sellTerminalLocation());
  }

  @Test
  void route_outpostWithoutRegionIsTheWholeLocation() {
    UUID shipId = UUID.randomUUID();
    when(shipTypeRepository.findById(shipId))
        .thenReturn(Optional.of(newShip(shipId, "Cutlass", 46)));

    Material material = newMaterial("Laranite");
    Terminal outpost = namedTerminal("Shubin SAL-2", null, null, null, null, "Shubin SAL-2");

    when(materialPriceRepository.findAllAutoLoadPrices())
        .thenReturn(List.of(newPrice(material, outpost, 10, 30)));

    ProfitCalculationDto row = profitCalculationService.calculateProfit(shipId, null, null).get(0);

    assertEquals("Shubin SAL-2", row.buyTerminalLocation());
    assertEquals("Shubin SAL-2", row.sellTerminalLocation());
  }

  @Test
  void hullC_routeNamesOnlyTerminalsWithLoadingDock() {
    UUID shipId = UUID.randomUUID();
    when(shipTypeRepository.findById(shipId))
        .thenReturn(Optional.of(newShip(shipId, "Hull C", 4608)));

    Material material = newMaterial("Quantanium");
    Terminal dock = namedTerminal("Dock", "Stanton", "Hurston", "Lorville", null, null);
    dock.setHasLoadingDock(true);
    Terminal outpost = namedTerminal("Outpost", "Stanton", "Hurston", null, null, "HDMS");
    outpost.setHasLoadingDock(false);

    when(materialPriceRepository.findAllAutoLoadPrices())
        .thenReturn(List.of(newPrice(material, dock, 10, 20), newPrice(material, outpost, 5, 25)));

    ProfitCalculationDto row = profitCalculationService.calculateProfit(shipId, null, null).get(0);

    assertEquals("Dock", row.buyTerminalName());
    assertEquals("Dock", row.sellTerminalName());
  }

  /** The terminals and the profit follow UEX's averages, not the last reports (REQ-DATA-030). */
  @Test
  void route_isChosenAndPricedByTheUexAverages() {
    UUID shipId = UUID.randomUUID();
    when(shipTypeRepository.findById(shipId))
        .thenReturn(Optional.of(newShip(shipId, "Cutlass", 100)));

    Material material = newMaterial("Laranite");
    Terminal steady = namedTerminal("Steady", "Stanton", null, null, null, null);
    Terminal spike = namedTerminal("Spike", "Stanton", null, null, null, null);

    when(materialPriceRepository.findAllAutoLoadPrices())
        .thenReturn(
            List.of(
                newPrice(material, spike, 10, 60, 25, 45),
                newPrice(material, steady, 22, 50, 20, 52)));

    ProfitCalculationDto row = profitCalculationService.calculateProfit(shipId, null, null).get(0);

    assertEquals("Steady", row.buyTerminalName());
    assertEquals("Steady", row.sellTerminalName());
    assertEquals(BigDecimal.valueOf(20), row.minBuyPrice());
    assertEquals(BigDecimal.valueOf(52), row.maxSellPrice());
    assertEquals(BigDecimal.valueOf(32), row.profitPerScu());
    assertEquals(BigDecimal.valueOf(2000), row.fullLoadCost());
    assertEquals(BigDecimal.valueOf(3200), row.maxProfitFullLoad());
    assertEquals(new BigDecimal("160.0000"), row.marginPercent());
  }

  /** A zero average is no data, and a stored average does not revive a side without a price. */
  @Test
  void route_withoutAnAverageUsesTheLastPrice_andAnUntradedSideStaysOut() {
    UUID shipId = UUID.randomUUID();
    when(shipTypeRepository.findById(shipId))
        .thenReturn(Optional.of(newShip(shipId, "Cutlass", 100)));

    Material material = newMaterial("Laranite");
    Terminal open = namedTerminal("Open", "Stanton", null, null, null, null);
    Terminal closed = namedTerminal("Closed", "Stanton", null, null, null, null);

    when(materialPriceRepository.findAllAutoLoadPrices())
        .thenReturn(
            List.of(
                newPrice(material, open, 10, 30, 0, 0), newPrice(material, closed, 0, 0, 5, 90)));

    ProfitCalculationDto row = profitCalculationService.calculateProfit(shipId, null, null).get(0);

    assertEquals("Open", row.buyTerminalName());
    assertEquals("Open", row.sellTerminalName());
    assertEquals(BigDecimal.valueOf(10), row.minBuyPrice());
    assertEquals(BigDecimal.valueOf(30), row.maxSellPrice());
  }

  /** Equal averages tie by terminal name, whatever was reported last. */
  @Test
  void route_tiedAverages_pickTheTerminalFirstByName() {
    UUID shipId = UUID.randomUUID();
    when(shipTypeRepository.findById(shipId))
        .thenReturn(Optional.of(newShip(shipId, "Cutlass", 100)));

    Material material = newMaterial("Laranite");
    Terminal zulu = namedTerminal("Zulu", "Stanton", null, null, null, null);
    Terminal alpha = namedTerminal("Alpha", "Stanton", null, null, null, null);

    when(materialPriceRepository.findAllAutoLoadPrices())
        .thenReturn(
            List.of(
                newPrice(material, zulu, 8, 33, 10, 30),
                newPrice(material, alpha, 12, 28, 10, 30)));

    ProfitCalculationDto row = profitCalculationService.calculateProfit(shipId, null, null).get(0);

    assertEquals("Alpha", row.buyTerminalName());
    assertEquals("Alpha", row.sellTerminalName());
  }

  private static Terminal namedTerminal(
      String name, String starSystem, String planet, String city, String station, String outpost) {
    Terminal t = new Terminal();
    t.setName(name);
    t.setStarSystemName(starSystem);
    t.setPlanetName(planet);
    t.setCityName(city);
    t.setSpaceStationName(station);
    t.setOutpostName(outpost);
    return t;
  }

  /**
   * Builds a ship type the game files list.
   *
   * @param id its id
   * @param name its name
   * @param scu its cargo capacity, or {@code null}
   * @return the unsaved ship type with a P4K GUID
   */
  private static ShipType newShip(UUID id, String name, Integer scu) {
    ShipType s = new ShipType();
    s.setId(id);
    s.setP4kUuid(UUID.randomUUID());
    s.setName(name);
    s.setScu(scu == null ? null : BigDecimal.valueOf(scu));
    return s;
  }

  private static MaterialCategory newCategory(String name) {
    MaterialCategory category = new MaterialCategory();
    category.setId(UUID.randomUUID());
    category.setName(name);
    return category;
  }

  private static Material newMaterial(String name) {
    Material m = new Material();
    m.setId(UUID.randomUUID());
    m.setName(name);
    return m;
  }

  private static Terminal newTerminal(Boolean hasLoadingDock) {
    Terminal t = new Terminal();
    t.setStarSystemName("Stanton");
    t.setHasLoadingDock(hasLoadingDock);
    return t;
  }

  private static MaterialPrice newPrice(
      Material material, Terminal terminal, int buy, int sell, int buyAvg, int sellAvg) {
    MaterialPrice p = newPrice(material, terminal, buy, sell);
    p.setPriceBuyAvg(BigDecimal.valueOf(buyAvg));
    p.setPriceSellAvg(BigDecimal.valueOf(sellAvg));
    return p;
  }

  private static MaterialPrice newPrice(Material material, Terminal terminal, int buy, int sell) {
    MaterialPrice p = new MaterialPrice();
    p.setMaterial(material);
    p.setTerminal(terminal);
    p.setPriceBuy(BigDecimal.valueOf(buy));
    p.setPriceSell(BigDecimal.valueOf(sell));
    return p;
  }
}
