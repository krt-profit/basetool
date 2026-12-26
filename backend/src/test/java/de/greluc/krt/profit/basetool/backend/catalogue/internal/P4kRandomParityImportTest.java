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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialExternalAlias;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialExternalAliasRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialExternalAliasSource;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * Over small random stores and catalogues, whose rows and records share names, class names and
 * GUIDs, a preview reports what its APPLY does, for several catalogues in a row (REQ-P4K-007), and
 * a second import of a catalogue moves no blueprint to another covering item (REQ-P4K-028). The
 * environment variable {@code P4K_PARITY_SEEDS} names other seeds, as in {@code 7,20-40}.
 */
@SpringBootTest
@Transactional
class P4kRandomParityImportTest {

  private static final String SEEDS = "P4K_PARITY_SEEDS";

  /** The seeds of the suite, which together report every kind of row the first 200 seeds report. */
  private static final String SUITE = "1,2,19,22,23,27,57,170,184";

  /** The sources of a material a run may merge into another or retire. */
  private static final List<MaterialSourceSystem> LEFTOVERS =
      List.of(
          MaterialSourceSystem.P4K, MaterialSourceSystem.MANUAL, MaterialSourceSystem.WIKI_ONLY);

  /** How many catalogues a seed imports one after the other. */
  private static final int CATALOGUES = 3;

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobs;
  @Autowired private P4kImportChangeRepository changes;
  @Autowired private ManufacturerRepository manufacturers;
  @Autowired private GameItemRepository items;
  @Autowired private ShipTypeRepository ships;
  @Autowired private MaterialRepository materials;
  @Autowired private MaterialCategoryRepository categories;
  @Autowired private MaterialExternalAliasRepository aliases;
  @Autowired private BlueprintRepository blueprints;
  @Autowired private EntityManager entityManager;

  @NotNull
  private static LongStream seeds() {
    return Pattern.compile(",")
        .splitAsStream(Objects.requireNonNullElse(System.getenv(SEEDS), SUITE))
        .flatMapToLong(P4kRandomParityImportTest::range);
  }

  /**
   * Reads a seed or a range of seeds.
   *
   * @param part one part of the list of seeds
   * @return the seeds
   * @throws IllegalArgumentException when the part is neither
   */
  @NotNull
  private static LongStream range(@NotNull String part) {
    String[] ends = part.split("-", 2);
    try {
      return LongStream.rangeClosed(Long.parseLong(ends[0]), Long.parseLong(ends[ends.length - 1]));
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException(
          SEEDS + " takes seeds and ranges of seeds, as in 7,20-40, not " + part, e);
    }
  }

  @ParameterizedTest
  @MethodSource("seeds")
  void aPreviewReportsWhatItsApplyDoes(long seed) {
    P4kRandomDraws draws = new P4kRandomDraws(new Random(seed));
    store(draws);
    P4kRandomCatalogues catalogues = new P4kRandomCatalogues(draws);
    P4kPreviewParity parity =
        new P4kPreviewParity(new P4kImportRuns(service, jobs), changes, entityManager);

    for (int run = 0; run < CATALOGUES; run++) {
      ObjectNode catalogue = catalogues.next();
      assertThat(parity.assertAgrees(catalogue)).isNotEmpty();
      Map<UUID, UUID> links = links(_ -> true);
      parity.assertAgrees(catalogue);
      links.keySet().retainAll(links(P4kRandomParityImportTest::isOfACoveringItem).keySet());
      assertThat(links(_ -> true)).containsAllEntriesOf(links);
    }
  }

  /** The item of each blueprint that the filter takes, by the blueprint's id. */
  @NotNull
  private Map<UUID, UUID> links(@NotNull Predicate<Blueprint> filter) {
    return blueprints.findAll().stream()
        .filter(row -> row.getOutputItem() != null)
        .filter(filter)
        .collect(Collectors.toMap(Blueprint::getId, row -> row.getOutputItem().getId()));
  }

  private static boolean isOfACoveringItem(@NotNull Blueprint row) {
    return !Objects.equals(row.getProducedItemGuid(), row.getOutputItem().getP4kUuid());
  }

  private void store(@NotNull P4kRandomDraws draws) {
    List<Manufacturer> makers = new ArrayList<>();
    each(
        draws,
        "Maker",
        name -> {
          Manufacturer maker = new Manufacturer();
          maker.setName(name);
          maker.setAbbreviation(draws.name("RM").replace(" ", ""));
          makers.add(maker);
        });
    stamp(draws, makers, P4kRandomDraws.MAKERS);
    manufacturers.saveAllAndFlush(makers);
    storeItems(draws, makers);
    storeShips(draws, makers);
    storeMaterials(draws, storeCategories(draws));
    storeBlueprints(draws);
    overrideConcepts(draws);
  }

  private void storeItems(@NotNull P4kRandomDraws draws, @NotNull List<Manufacturer> makers) {
    List<GameItem> rows = new ArrayList<>();
    each(
        draws,
        "Item",
        name -> {
          GameItem item = new GameItem();
          item.setName(name);
          item.setClassName(draws.oneIn(3) ? null : draws.className("Item"));
          item.setManufacturer(draws.oneIn(3) ? null : draws.of(makers));
          item.setSourceSystems(GameItemSourceSystem.BOTH);
          rows.add(item);
        });
    stamp(draws, rows, P4kRandomDraws.ITEMS);
    link(draws, rows, P4kRandomDraws.ITEMS, GameItem::setExternalUuid);
    items.saveAllAndFlush(rows);
  }

  private void storeShips(@NotNull P4kRandomDraws draws, @NotNull List<Manufacturer> makers) {
    List<ShipType> rows = new ArrayList<>();
    each(
        draws,
        "Ship",
        name -> {
          ShipType ship = new ShipType();
          ship.setName(name);
          ship.setGameName(draws.oneIn(2) ? null : draws.name("Ship"));
          ship.setClassName(draws.oneIn(3) ? null : draws.className("Ship"));
          ship.setManufacturer(draws.oneIn(3) ? null : draws.of(makers));
          ship.setSourceSystems(
              draws.oneIn(3) ? GameItemSourceSystem.P4K : GameItemSourceSystem.WIKI_ONLY);
          rows.add(ship);
        });
    stamp(draws, rows, P4kRandomDraws.SHIPS);
    link(draws, rows, P4kRandomDraws.SHIPS, ShipType::setExternalUuid);
    ships.saveAllAndFlush(rows);
  }

  @NotNull
  private List<MaterialCategory> storeCategories(@NotNull P4kRandomDraws draws) {
    List<MaterialCategory> rows = new ArrayList<>();
    each(
        draws,
        "Group",
        name -> {
          MaterialCategory category = new MaterialCategory();
          category.setName(name);
          rows.add(category);
        });
    stamp(draws, rows, P4kRandomDraws.GROUPS);
    return categories.saveAllAndFlush(rows);
  }

  private void storeMaterials(
      @NotNull P4kRandomDraws draws, @NotNull List<MaterialCategory> groups) {
    List<Material> rows = new ArrayList<>();
    each(
        draws,
        "Material",
        name -> {
          Material material = new Material();
          material.setName(name);
          material.setType(MaterialType.NO_REFINE);
          material.setCategory(draws.oneIn(3) ? null : draws.of(groups));
          material.setSourceSystems(draws.of(List.of(MaterialSourceSystem.values())));
          material.setIsVisible(draws.oneIn(2));
          rows.add(material);
        });
    stamp(draws, rows, P4kRandomDraws.COMMODITIES);
    link(draws, rows, P4kRandomDraws.TYPES, Material::setScwikiUuid);
    rows.forEach(row -> relate(draws, row, rows));
    materials.saveAllAndFlush(rows);
    each(
        draws,
        "Material",
        name -> {
          MaterialExternalAlias alias = new MaterialExternalAlias();
          alias.setSourceSystem(draws.of(List.of(MaterialExternalAliasSource.values())));
          alias.setExternalName(name);
          alias.setMaterial(draws.of(rows));
          alias.setCreatedBy("system");
          aliases.save(alias);
        });
    aliases.flush();
  }

  /** Makes some materials leftovers a run may merge or retire, refined ones or hidden ones. */
  private static void relate(
      @NotNull P4kRandomDraws draws, @NotNull Material row, @NotNull List<Material> rows) {
    if (draws.oneIn(2)) {
      MaterialSourceSystem source = draws.of(LEFTOVERS);
      row.setIsVisible(false);
      row.setSourceSystems(source);
      if (source != MaterialSourceSystem.P4K) {
        row.setP4kUuid(null);
        row.setP4kDeletedAt(null);
      }
      if (source == MaterialSourceSystem.MANUAL) {
        row.setScwikiUuid(null);
      }
    }
    Material refined = draws.of(rows);
    if (draws.oneIn(4) && !refined.equals(row)) {
      row.setRefinedMaterial(refined);
    }
    if (draws.oneIn(5)) {
      row.setSourcelessHiddenAt(Instant.EPOCH);
    }
  }

  private void overrideConcepts(@NotNull P4kRandomDraws draws) {
    List<ShipType> overridden =
        ships.findAll().stream().filter(ship -> isRandom(ship) && draws.oneIn(3)).toList();
    overridden.forEach(ship ->
        ships.changeConceptOverrideIfVersionMatches(
            ship.getId(), draws.of(List.of(ConceptOverride.values())), 0L));
  }

  private static boolean isRandom(@NotNull ShipType ship) {
    return P4kRandomDraws.names("Ship").contains(ship.getName());
  }

  private void storeBlueprints(@NotNull P4kRandomDraws draws) {
    List<GameItem> products = items.findAll();
    List<Blueprint> rows = new ArrayList<>();
    each(
        draws,
        "Blueprint",
        _ -> {
          Blueprint blueprint = new Blueprint();
          blueprint.setScwikiKey(draws.className("Blueprint"));
          blueprint.setOutputItem(draws.oneIn(4) ? null : draws.of(products));
          rows.add(blueprint);
        });
    stamp(draws, rows, P4kRandomDraws.BLUEPRINTS);
    link(draws, rows, P4kRandomDraws.BLUEPRINTS, Blueprint::setScwikiUuid);
    blueprints.saveAllAndFlush(rows);
  }

  private static void each(
      @NotNull P4kRandomDraws draws, @NotNull String kind, @NotNull Consumer<String> add) {
    draws.some(P4kRandomDraws.names(kind)).forEach(add);
  }

  /**
   * Gives about two of three rows a P4K GUID of their kind, and marks some of these as gone.
   *
   * @param draws the random choices
   * @param rows the rows
   * @param pool the GUIDs, at least as many as rows
   */
  private static void stamp(
      @NotNull P4kRandomDraws draws,
      @NotNull List<? extends P4kKeyedRow> rows,
      @NotNull List<UUID> pool) {
    link(draws, rows, pool, P4kKeyedRow::setP4kUuid);
    rows.stream()
        .filter(row -> row.getP4kUuid() != null && draws.oneIn(5))
        .forEach(row -> row.setP4kDeletedAt(Instant.EPOCH));
  }

  private static <T> void link(
      @NotNull P4kRandomDraws draws,
      @NotNull List<T> rows,
      @NotNull List<UUID> pool,
      @NotNull BiConsumer<T, UUID> setter) {
    List<UUID> shuffled = new ArrayList<>(pool);
    Collections.shuffle(shuffled, draws.random());
    Iterator<UUID> guids = shuffled.iterator();
    rows.stream().filter(_ -> !draws.oneIn(3)).forEach(row -> setter.accept(row, guids.next()));
  }
}
