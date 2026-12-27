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

package de.greluc.krt.profit.basetool.backend.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialPrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialPriceOverviewDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialCategoryNode;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialCategoryRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialMatrixItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialPriceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialPriceOverviewService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialPriceRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialSaleRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialSellingTerminalDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TerminalRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;

/**
 * Verifies {@link MaterialPriceRepository#findMatrixItems} against PostgreSQL: the four optional
 * filters, their intersection and the base predicates (REQ-UI-014), the UEX update time of {@link
 * MaterialPriceRepository#findPricesByMaterialId} (REQ-UI-015) and the buying terminals of {@link
 * MaterialPriceRepository#findSaleRows} (REQ-INV-072). Fixtures use unique names; each test rolls
 * back.
 */
@SpringBootTest
@Transactional
class MaterialMatrixQueryDataTest {

  private static final Pageable PAGE = PageRequest.of(0, 1000);

  @Autowired private MaterialPriceRepository materialPriceRepository;
  @Autowired private MaterialPriceOverviewService materialPriceOverviewService;
  @Autowired private MaterialRepository materialRepository;
  @Autowired private MaterialCategoryRepository materialCategoryRepository;
  @Autowired private TerminalRepository terminalRepository;
  @Autowired private EntityManager entityManager;

  private String uid;
  private String aluminum;
  private String titanium;
  private String stanton;
  private String pyro;
  private String area18;
  private String lorville;
  private String pyroRuin;
  private String hiddenDock;
  private String staleDock;

  @BeforeEach
  void seed() {
    uid = UUID.randomUUID().toString();
    aluminum = "Aluminum-" + uid;
    titanium = "Titanium-" + uid;
    stanton = "Stanton-" + uid;
    pyro = "Pyro-" + uid;
    area18 = "Area18-" + uid;
    lorville = "Lorville-" + uid;
    pyroRuin = "Ruin-" + uid;
    hiddenDock = "HiddenDock-" + uid;
    staleDock = "StaleDock-" + uid;

    Material alu = persistMaterial(aluminum);
    Material tit = persistMaterial(titanium);

    Terminal tArea18 = persistTerminal(area18, stanton, true, true, false);
    Terminal tLorville = persistTerminal(lorville, stanton, false, false, false);
    Terminal tRuin = persistTerminal(pyroRuin, pyro, true, false, false);
    Terminal tHidden = persistTerminal(hiddenDock, stanton, true, true, true);
    Terminal tStale = persistTerminal(staleDock, stanton, true, true, false);

    persistSellPrice(alu, tArea18, 100);
    persistBuyPrice(alu, tLorville, 50);
    persistSellPrice(alu, tRuin, 80);
    persistSellPrice(tit, tArea18, 200);
    persistSellPrice(alu, tHidden, 999);
    persistNeutralisedPrice(alu, tStale);
  }

  @Test
  void materialNamesFilter_keepsOnlyNamedMaterials_andExcludesHiddenTerminal() {
    Page<MaterialMatrixItemDto> page =
        materialPriceRepository.findMatrixItems(List.of(aluminum), null, null, null, null, PAGE);

    assertThat(page.getContent())
        .extracting(MaterialMatrixItemDto::terminalName)
        .containsExactlyInAnyOrder(area18, lorville, pyroRuin);
    assertThat(page.getContent())
        .extracting(MaterialMatrixItemDto::materialName)
        .containsOnly(aluminum);
    assertThat(page.getContent())
        .extracting(MaterialMatrixItemDto::terminalName)
        .doesNotContain(hiddenDock);
  }

  @Test
  void starSystemsFilter_restrictsToNamedSystems() {
    Page<MaterialMatrixItemDto> page =
        materialPriceRepository.findMatrixItems(null, List.of(pyro), null, null, null, PAGE);

    assertThat(page.getContent())
        .extracting(MaterialMatrixItemDto::terminalName)
        .containsExactly(pyroRuin);
    assertThat(page.getContent())
        .extracting(MaterialMatrixItemDto::materialName)
        .containsExactly(aluminum);
  }

  @Test
  void hasLoadingDockFilter_keepsOnlyDockTerminals() {
    Page<MaterialMatrixItemDto> page =
        materialPriceRepository.findMatrixItems(
            null, List.of(stanton, pyro), Boolean.TRUE, null, null, PAGE);

    assertThat(page.getContent())
        .extracting(MaterialMatrixItemDto::terminalName)
        .containsExactlyInAnyOrder(area18, area18, pyroRuin);
    assertThat(page.getContent())
        .extracting(MaterialMatrixItemDto::terminalName)
        .doesNotContain(lorville, hiddenDock);
  }

  @Test
  void isAutoLoadFilter_keepsOnlyAutoLoadTerminals() {
    Page<MaterialMatrixItemDto> page =
        materialPriceRepository.findMatrixItems(
            null, List.of(stanton, pyro), null, Boolean.TRUE, null, PAGE);

    assertThat(page.getContent())
        .extracting(MaterialMatrixItemDto::terminalName)
        .containsExactlyInAnyOrder(area18, area18);
    assertThat(page.getContent())
        .extracting(MaterialMatrixItemDto::materialName)
        .containsExactlyInAnyOrder(aluminum, titanium);
  }

  @Test
  void combinedFilters_intersectAcrossEveryDimension() {
    Page<MaterialMatrixItemDto> page =
        materialPriceRepository.findMatrixItems(
            List.of(aluminum), List.of(stanton), Boolean.TRUE, null, null, PAGE);

    assertThat(page.getContent()).hasSize(1);
    assertThat(page.getContent().get(0).terminalName()).isEqualTo(area18);
    assertThat(page.getContent().get(0).materialName()).isEqualTo(aluminum);
  }

  /** The category filter keeps the materials of the given groups only (REQ-TRADE-047). */
  @Test
  void categoryFilter_keepsOnlyTheMaterialsOfTheGroups() {
    MaterialCategory metal = persistCategory("Metal-" + uid, null);
    MaterialCategory alloy = persistCategory("Alloy-" + uid, metal);
    material(aluminum).setCategory(metal);
    material(titanium).setCategory(alloy);

    assertThat(matrixMaterials(Set.of(metal.getId()))).containsOnly(aluminum);
    assertThat(matrixMaterials(Set.of(metal.getId(), alloy.getId()))).contains(aluminum, titanium);
    assertThat(matrixMaterials(Set.of(UUID.randomUUID()))).isEmpty();
  }

  /** The tree nodes carry the parent, and whether a picker offers the group (REQ-P4K-013). */
  @Test
  void categoryNodes_carryTheParentAndWhetherTheGroupIsOffered() {
    MaterialCategory metal = persistCategory("Metal-" + uid, null);
    MaterialCategory hidden = persistCategory("Hidden-" + uid, metal);
    hidden.setP4kHiddenAt(Instant.parse("2026-12-01T00:00:00Z"));
    MaterialCategory stamped = persistCategory("Stamped-" + uid, metal);
    stamped.setP4kDeletedAt(Instant.parse("2026-12-01T00:00:00Z"));

    assertThat(materialCategoryRepository.findNodes())
        .contains(
            new MaterialCategoryNode(metal.getId(), "Metal-" + uid, null, true),
            new MaterialCategoryNode(hidden.getId(), "Hidden-" + uid, metal.getId(), false),
            new MaterialCategoryNode(stamped.getId(), "Stamped-" + uid, metal.getId(), false));
  }

  /** A group counts as traded when a visible terminal trades one of its materials. */
  @Test
  void tradedCategories_areThoseWithARowInTheMatrix() {
    MaterialCategory traded = persistCategory("Traded-" + uid, null);
    MaterialCategory hiddenOnly = persistCategory("HiddenOnly-" + uid, null);
    MaterialCategory untraded = persistCategory("Untraded-" + uid, null);
    material(aluminum).setCategory(traded);
    Material secret = persistMaterial("Secret-" + uid);
    secret.setCategory(hiddenOnly);
    persistSellPrice(secret, persistTerminal("Secret-" + uid, stanton, false, false, true), 100);
    persistMaterial("Unpriced-" + uid).setCategory(untraded);

    assertThat(materialPriceRepository.findTradedCategoryIds())
        .contains(traded.getId())
        .doesNotContain(hiddenOnly.getId(), untraded.getId());
  }

  @Test
  void noFilters_returnsEveryActiveSeededRow_butNeverTheHiddenTerminal() {
    Page<MaterialMatrixItemDto> page =
        materialPriceRepository.findMatrixItems(
            null, List.of(stanton, pyro), null, null, null, PAGE);

    assertThat(page.getContent())
        .extracting(MaterialMatrixItemDto::terminalName)
        .containsExactlyInAnyOrder(area18, area18, lorville, pyroRuin);
    assertThat(page.getContent())
        .extracting(MaterialMatrixItemDto::terminalName)
        .doesNotContain(hiddenDock, staleDock);
  }

  @Test
  void neutralisedPrice_isExcludedByActiveSidePredicate_notByHiddenOrFilter() {
    Page<MaterialMatrixItemDto> unfiltered =
        materialPriceRepository.findMatrixItems(
            null, List.of(stanton, pyro), null, null, null, PAGE);
    assertThat(unfiltered.getContent())
        .extracting(MaterialMatrixItemDto::terminalName)
        .doesNotContain(staleDock);

    Page<MaterialMatrixItemDto> matchingFilter =
        materialPriceRepository.findMatrixItems(
            List.of(aluminum), List.of(stanton), Boolean.TRUE, Boolean.TRUE, null, PAGE);
    assertThat(matchingFilter.getContent())
        .extracting(MaterialMatrixItemDto::terminalName)
        .doesNotContain(staleDock);
  }

  @Test
  void detailPriceList_carriesTheUexUpdateTimePerRow() {
    Material copper = persistMaterial("Copper-" + uid);
    Terminal stamped = persistTerminal("Stamped-" + uid, stanton, true, true, false);
    Terminal unstamped = persistTerminal("Unstamped-" + uid, stanton, true, true, false);
    Instant updatedAt = Instant.parse("2026-10-17T09:12:00Z");
    persistPrice(copper, stamped, null, BigDecimal.valueOf(90)).setDateModified(updatedAt);
    persistPrice(copper, unstamped, null, BigDecimal.valueOf(80));

    Page<MaterialPriceDto> page =
        materialPriceRepository.findPricesByMaterialId(copper.getId(), PAGE);

    assertThat(page.getContent())
        .extracting(MaterialPriceDto::terminalName, MaterialPriceDto::uexUpdatedAt)
        .containsExactlyInAnyOrder(
            tuple("Stamped-" + uid, updatedAt), tuple("Unstamped-" + uid, null));
  }

  /**
   * The detail price list carries UEX's averages and the container sizes, and the {@code integer[]}
   * column round-trips in UEX order (REQ-DATA-030).
   */
  @Test
  void detailPriceList_carriesTheUexAveragesAndContainerSizes() {
    Material copper = persistMaterial("Copper-" + uid);
    Terminal terminal = persistTerminal("Averaged-" + uid, stanton, true, true, false);
    MaterialPrice price = persistPrice(copper, terminal, null, BigDecimal.valueOf(90));
    price.setPriceSellAvg(new BigDecimal("88.5"));
    price.setScuSellAvg(4_368_560_000L);
    price.setScuSellStockAvg(40L);
    price.setContainerSizes(List.of(1, 2, 4, 8, 16, 24, 32));
    entityManager.flush();
    entityManager.clear();

    Page<MaterialPriceDto> page =
        materialPriceRepository.findPricesByMaterialId(copper.getId(), PAGE);

    assertThat(page.getContent())
        .singleElement()
        .satisfies(dto -> {
          assertThat(dto.priceSellAvg()).isEqualByComparingTo("88.5");
          assertThat(dto.priceBuyAvg()).isNull();
          assertThat(dto.scuSellAvg()).isEqualTo(4_368_560_000L);
          assertThat(dto.expectedPriceSell()).isEqualByComparingTo("88.5");
          assertThat(dto.expectedPriceBuy()).isNull();
          assertThat(dto.scuSellStockAvg()).isEqualTo(40L);
          assertThat(dto.scuBuyAvg()).isNull();
          assertThat(dto.containerSizes()).containsExactly(1, 2, 4, 8, 16, 24, 32);
        });
  }

  /**
   * A side UEX trades without a price keeps its row in every price list, whatever its grade, and
   * the detail list tells "out of stock" from "not traded" (REQ-TRADE-003).
   */
  @Test
  void priceLists_keepATradedSideWithoutAPrice_andCarryItsGrade() {
    Material tin = persistMaterial("Tin-" + uid);
    Terminal outOfStock = persistTerminal("OutOfStock-" + uid, stanton, false, false, false);
    Terminal fullStock = persistTerminal("FullStock-" + uid, stanton, false, false, false);
    Terminal untraded = persistTerminal("Untraded-" + uid, stanton, false, false, false);
    persistGrades(tin, outOfStock, 1, 0);
    persistGrades(tin, fullStock, 0, 7);
    persistGrades(tin, untraded, 0, 0);

    assertThat(materialPriceRepository.findPricesByMaterialId(tin.getId(), PAGE).getContent())
        .extracting(
            MaterialPriceDto::terminalName,
            MaterialPriceDto::inventoryGradeBuy,
            MaterialPriceDto::inventoryGradeSell)
        .containsExactlyInAnyOrder(
            tuple("OutOfStock-" + uid, 1, 0), tuple("FullStock-" + uid, 0, 7));
    assertThat(
            materialPriceRepository
                .findMatrixItems(List.of("Tin-" + uid), null, null, null, null, PAGE)
                .getContent())
        .extracting(MaterialMatrixItemDto::terminalName)
        .containsExactlyInAnyOrder("OutOfStock-" + uid, "FullStock-" + uid);
    assertThat(materialPriceRepository.findSellingTerminalsByMaterialId(tin.getId()))
        .extracting(MaterialSellingTerminalDto::terminalName)
        .containsExactly("FullStock-" + uid);
  }

  /** The stale-row sweep finds a row by its grade alone and leaves both grades unknown. */
  @Test
  void clearingAStaleRow_forgetsItsGrades() {
    MaterialPrice stale =
        persistGrades(
            persistMaterial("Zinc-" + uid),
            persistTerminal("Sweep-" + uid, stanton, false, false, false),
            0,
            3);
    entityManager.flush();
    assertThat(materialPriceRepository.findIdsWithLivePrices()).contains(stale.getId());

    assertThat(materialPriceRepository.clearPricesByIds(List.of(stale.getId()))).isEqualTo(1);
    entityManager.clear();

    MaterialPrice cleared = materialPriceRepository.findById(stale.getId()).orElseThrow();
    assertThat(cleared.getInventoryGradeBuy()).isNull();
    assertThat(cleared.getInventoryGradeSell()).isNull();
    assertThat(materialPriceRepository.findIdsWithLivePrices()).doesNotContain(stale.getId());
  }

  /** The terminal's UEX services, container limit and game version round-trip (REQ-DATA-030). */
  @Test
  void terminal_roundTripsTheUexServicesAndGameVersion() {
    Terminal terminal = persistTerminal("Serviced-" + uid, stanton, true, true, false);
    terminal.setMaxContainerSize(32);
    terminal.setIsRefinery(true);
    terminal.setIsRefuel(false);
    terminal.setGameVersion("4.3.1");
    entityManager.flush();
    entityManager.clear();

    Terminal reloaded = terminalRepository.findById(terminal.getId()).orElseThrow();

    assertThat(reloaded.getMaxContainerSize()).isEqualTo(32);
    assertThat(reloaded.getIsRefinery()).isTrue();
    assertThat(reloaded.getIsRefuel()).isFalse();
    assertThat(reloaded.getIsRepair()).isNull();
    assertThat(reloaded.getGameVersion()).isEqualTo("4.3.1");
  }

  @Test
  void priceOverview_requiresAPositiveBuyOrSellPriceAtAVisibleTerminal() {
    String prefix = "Overview-" + uid + "-";
    Terminal visible = persistTerminal("Overview-" + area18, stanton, false, false, false);
    Terminal hidden = persistTerminal("Overview-" + hiddenDock, stanton, false, false, true);
    persistNeutralisedPrice(persistMaterial(prefix + "A-cleared"), visible);
    persistPrice(
        persistMaterial(prefix + "B-nonpositive"),
        visible,
        BigDecimal.ZERO,
        BigDecimal.ONE.negate());
    persistBuyPrice(persistMaterial(prefix + "C-hidden"), hidden, 500);
    Material buyOnly = persistMaterial(prefix + "D-buy");
    Material sellOnly = persistMaterial(prefix + "E-sell");
    persistBuyPrice(buyOnly, visible, 50);
    persistSellPrice(buyOnly, hidden, 999);
    persistSellPrice(sellOnly, visible, 100);

    Page<MaterialPriceOverviewDto> page =
        materialPriceOverviewService.getMaterialPriceOverview(
            prefix, PageRequest.of(0, 2, Sort.by("name")));

    assertThat(page.getTotalElements()).isEqualTo(2);
    assertThat(page.getContent())
        .extracting(
            MaterialPriceOverviewDto::id,
            MaterialPriceOverviewDto::minPriceBuy,
            MaterialPriceOverviewDto::maxPriceSell)
        .containsExactly(
            tuple(buyOnly.getId(), BigDecimal.valueOf(50), null),
            tuple(sellOnly.getId(), null, BigDecimal.valueOf(100)));
  }

  /** The matrix rows and the price overview read UEX's averages (REQ-DATA-030). */
  @Test
  void matrixAndPriceOverview_computeWithTheUexAverages() {
    String name = "Averaged-" + uid;
    Material averaged = persistMaterial(name);
    Terminal alpha = persistTerminal("Alpha-" + uid, stanton, false, false, false);
    Terminal bravo = persistTerminal("Bravo-" + uid, stanton, false, false, false);
    MaterialPrice first =
        persistPrice(averaged, alpha, BigDecimal.valueOf(500), BigDecimal.valueOf(600));
    first.setPriceBuyAvg(BigDecimal.valueOf(520));
    first.setPriceSellAvg(BigDecimal.valueOf(540));
    MaterialPrice second =
        persistPrice(averaged, bravo, BigDecimal.valueOf(510), BigDecimal.valueOf(560));
    second.setPriceBuyAvg(BigDecimal.valueOf(505));

    assertThat(
            materialPriceRepository
                .findMatrixItems(List.of(name), null, null, null, null, PAGE)
                .getContent())
        .extracting(
            MaterialMatrixItemDto::terminalName,
            MaterialMatrixItemDto::priceBuy,
            MaterialMatrixItemDto::priceSell,
            MaterialMatrixItemDto::expectedPriceBuy,
            MaterialMatrixItemDto::expectedPriceSell)
        .containsExactlyInAnyOrder(
            tuple(
                "Alpha-" + uid,
                BigDecimal.valueOf(500),
                BigDecimal.valueOf(600),
                BigDecimal.valueOf(520),
                BigDecimal.valueOf(540)),
            tuple(
                "Bravo-" + uid,
                BigDecimal.valueOf(510),
                BigDecimal.valueOf(560),
                BigDecimal.valueOf(505),
                BigDecimal.valueOf(560)));
    assertThat(materialPriceOverviewService.getMaterialPriceOverview(name, PAGE).getContent())
        .extracting(MaterialPriceOverviewDto::minPriceBuy, MaterialPriceOverviewDto::maxPriceSell)
        .containsExactly(tuple(BigDecimal.valueOf(505), BigDecimal.valueOf(560)));
  }

  @Test
  void saleRows_keepThePositiveSalePricesAtVisibleTerminals_byTerminalName() {
    String prefix = "SaleRows-" + uid + "-";
    Material priced = persistMaterial(prefix + "priced");
    Material nonPositive = persistMaterial(prefix + "nonpositive");
    Material hiddenOnly = persistMaterial(prefix + "hidden");
    Material notAsked = persistMaterial(prefix + "notasked");
    Terminal bravo = persistTerminal(prefix + "Bravo", stanton, false, false, false);
    Terminal alpha = persistTerminal(prefix + "Alpha", stanton, false, false, false);
    Terminal charlie = persistTerminal(prefix + "Charlie", stanton, false, false, false);
    Terminal hidden = persistTerminal(prefix + "Hidden", stanton, false, false, true);
    persistPrice(priced, bravo, null, BigDecimal.valueOf(300))
        .setPriceSellAvg(BigDecimal.valueOf(280));
    persistSellPrice(priced, alpha, 250);
    persistBuyPrice(priced, charlie, 100);
    persistSellPrice(priced, hidden, 999);
    persistPrice(nonPositive, alpha, BigDecimal.TEN, BigDecimal.ZERO)
        .setPriceSellAvg(BigDecimal.valueOf(400));
    persistPrice(nonPositive, bravo, null, BigDecimal.ONE.negate());
    persistSellPrice(hiddenOnly, hidden, 500);
    persistSellPrice(notAsked, alpha, 700);

    List<MaterialSaleRow> rows =
        materialPriceRepository.findSaleRows(
            List.of(priced.getId(), nonPositive.getId(), hiddenOnly.getId()));

    assertThat(rows)
        .extracting(
            MaterialSaleRow::materialId,
            MaterialSaleRow::terminalName,
            MaterialSaleRow::priceSell,
            MaterialSaleRow::priceSellAvg)
        .containsExactly(
            tuple(priced.getId(), prefix + "Alpha", BigDecimal.valueOf(250), null),
            tuple(
                priced.getId(),
                prefix + "Bravo",
                BigDecimal.valueOf(300),
                BigDecimal.valueOf(280)));
  }

  /**
   * The materials of the matrix rows in the seeded systems, limited to some groups.
   *
   * @param categoryIds the groups
   * @return one name per row
   */
  private @NotNull List<String> matrixMaterials(@NotNull Set<UUID> categoryIds) {
    return materialPriceRepository
        .findMatrixItems(null, List.of(stanton, pyro), null, null, categoryIds, PAGE)
        .map(MaterialMatrixItemDto::materialName)
        .getContent();
  }

  /**
   * A seeded material.
   *
   * @param name its name
   * @return the managed row
   */
  private @NotNull Material material(@NotNull String name) {
    return entityManager
        .createQuery("SELECT m FROM Material m WHERE m.name = :name", Material.class)
        .setParameter("name", name)
        .getSingleResult();
  }

  /**
   * Persists a commodity category.
   *
   * @param name its name
   * @param parent the group above it, or {@code null}
   * @return the managed row
   */
  private @NotNull MaterialCategory persistCategory(
      @NotNull String name, @Nullable MaterialCategory parent) {
    MaterialCategory category = new MaterialCategory();
    category.setName(name);
    category.setParent(parent);
    entityManager.persist(category);
    return category;
  }

  private Material persistMaterial(String name) {
    Material material = new Material();
    material.setName(name);
    material.setType(MaterialType.RAW);
    material.setIsIllegal(0);
    material.setIsVolatileQt(0);
    material.setIsVolatileTime(0);
    return materialRepository.save(material);
  }

  private Terminal persistTerminal(
      String name, String starSystemName, boolean dock, boolean autoLoad, boolean hidden) {
    Terminal terminal = new Terminal();
    terminal.setName(name);
    terminal.setStarSystemName(starSystemName);
    terminal.setHasLoadingDock(dock);
    terminal.setIsAutoLoad(autoLoad);
    terminal.setHidden(hidden);
    return terminalRepository.save(terminal);
  }

  private void persistSellPrice(Material material, Terminal terminal, long sell) {
    persistPrice(material, terminal, null, BigDecimal.valueOf(sell));
  }

  private void persistBuyPrice(Material material, Terminal terminal, long buy) {
    persistPrice(material, terminal, BigDecimal.valueOf(buy), null);
  }

  /**
   * Persists a neutralised price row — both sides inactive and price-less, the shape the UEX
   * stale-row sweep leaves behind — so the matrix query's active-side predicate must exclude it.
   *
   * @param material the material
   * @param terminal the terminal
   */
  private void persistNeutralisedPrice(Material material, Terminal terminal) {
    persistPrice(material, terminal, null, null);
  }

  private MaterialPrice persistGrades(
      Material material, Terminal terminal, int gradeBuy, int gradeSell) {
    MaterialPrice price = persistPrice(material, terminal, null, null);
    price.setInventoryGradeBuy(gradeBuy);
    price.setInventoryGradeSell(gradeSell);
    return price;
  }

  private MaterialPrice persistPrice(
      Material material, Terminal terminal, BigDecimal buy, BigDecimal sell) {
    MaterialPrice price = new MaterialPrice();
    price.setMaterial(material);
    price.setTerminal(terminal);
    price.setPriceBuy(buy);
    price.setPriceSell(sell);
    price.setInventoryGradeBuy(buy == null ? null : 4);
    price.setInventoryGradeSell(sell == null ? null : 4);
    return materialPriceRepository.save(price);
  }
}
