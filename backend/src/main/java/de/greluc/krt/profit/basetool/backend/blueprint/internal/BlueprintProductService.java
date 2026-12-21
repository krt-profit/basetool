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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintProducts;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprint;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintRepository;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ProductKeys;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ResolvedProduct;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintFormerNameRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintIdNameRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintMiningLaserDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintProductRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatBaseDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintWeaponModeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemMiningLaserRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.kernel.LikePatterns;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read service for the blueprint product search: active recipes grouped by {@code product_key} into
 * products, each with a variant count, an example Wiki key, the manufacturer and an owned-by-caller
 * flag. The key is the produced item's GUID, else the normalised output name ({@link ProductKeys},
 * REQ-INV-070).
 *
 * <p>Grouping happens in memory, because PostgreSQL cannot compute the normalised name.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BlueprintProductService implements BlueprintProducts {

  /** Default number of products returned when the caller does not specify a limit. */
  public static final int DEFAULT_LIMIT = 25;

  /** Hard cap on the number of products returned, regardless of the requested limit. */
  public static final int MAX_LIMIT = 200;

  private final BlueprintRepository blueprintRepository;
  private final PersonalBlueprintRepository personalBlueprintRepository;
  private final ProductKeys productKeys;
  private final BlueprintMapper blueprintMapper;
  private final GameItemStatRepository gameItemStatRepository;
  private final GameItemWeaponModeRepository gameItemWeaponModeRepository;
  private final GameItemMiningLaserRepository gameItemMiningLaserRepository;
  private final GameItemRepository gameItemRepository;

  /**
   * Searches blueprint products by case-insensitive name substring, flagging those {@code
   * ownerUserId} already owns. A product whose output item an admin hid as not obtainable is left
   * out (REQ-P4K-048): the search backs the Materialbörse item pickers and the personal and default
   * blueprint pickers.
   *
   * @param query product-name substring; {@code null} / blank returns all products
   * @param limit requested maximum; clamped to {@code [1, MAX_LIMIT]}
   * @param ownerUserId {@code app_user.id} of the caller, for the owned flag
   * @return the matching products, alphabetically by name
   */
  @NotNull
  public List<BlueprintProductDto> searchProducts(
      @Nullable String query, int limit, @NotNull UUID ownerUserId) {
    int cap = Math.clamp(limit, 1, MAX_LIMIT);
    String q = query == null ? "" : query.trim();

    Set<UUID> unobtainable = Set.copyOf(gameItemRepository.findUnobtainableIds());
    List<ProductAccumulator> products = new ArrayList<>();
    for (ProductAccumulator p : offerableProducts(q).values()) {
      if (p.outputItemId == null || !unobtainable.contains(p.outputItemId)) {
        products.add(p);
      }
    }
    products.sort(
        Comparator.comparing(
            p -> p.displayName, Comparator.nullsLast(String::compareToIgnoreCase)));
    List<ProductAccumulator> capped = products.size() > cap ? products.subList(0, cap) : products;

    Set<String> owned = ownedKeys(ownerUserId, capped.stream().map(p -> p.productKey).toList());
    List<BlueprintProductDto> out = new ArrayList<>(capped.size());
    for (ProductAccumulator p : capped) {
      out.add(
          new BlueprintProductDto(
              p.productKey,
              p.displayName,
              p.variantCount,
              p.manufacturerName,
              p.exampleKey,
              owned.contains(p.productKey),
              p.manufacturerNameDe));
    }
    return out;
  }

  /**
   * Resolves a product key to its canonical product (display name and optional output-item id).
   *
   * @param productKey product key
   * @return the resolved product, or empty for a blank key or one no offerable blueprint produces
   *     (REQ-P4K-013)
   */
  @Override
  @NotNull
  public Optional<ResolvedProduct> resolveByProductKey(@Nullable String productKey) {
    if (productKey == null || productKey.isBlank()) {
      return Optional.empty();
    }
    ProductAccumulator p = offerableProducts("").get(productKey);
    return p == null
        ? Optional.empty()
        : Optional.of(new ResolvedProduct(p.productKey, p.displayName, p.outputItemId));
  }

  /**
   * Resolves a game item to its blueprint product, the identity of a stock-backed Materialbörse
   * item offer (REQ-MARKET-014, ADR-0108).
   *
   * <p>Of the active blueprints producing the item, the lowest product key is chosen, so the result
   * is deterministic and equals that of a free-stated offer for the same item.
   *
   * @param gameItemId the game item to resolve, or {@code null}
   * @return the resolved product, or empty if the id is {@code null} or no active blueprint
   *     produces the item
   */
  @Override
  @NotNull
  public Optional<ResolvedProduct> resolveByGameItem(@Nullable UUID gameItemId) {
    if (gameItemId == null) {
      return Optional.empty();
    }
    return blueprintRepository.findByOutputItemId(gameItemId).stream()
        .filter(blueprint -> blueprint.getOutputName() != null)
        .map(
            blueprint -> productKeys.of(blueprint.getProducedItemGuid(), blueprint.getOutputName()))
        .filter(key -> !key.isEmpty())
        .sorted()
        .findFirst()
        .flatMap(this::resolveByProductKey);
  }

  /**
   * Resolves product keys to the game item each product produces, in one scan of the active
   * recipes; an empty input issues no query. The keys name existing references, so a recipe the P4K
   * stamped or an admin hid still resolves (REQ-P4K-013).
   *
   * @param productKeys the product keys
   * @return product key to output-item id; keys without an active product or output item are absent
   */
  @Override
  @NotNull
  public Map<String, UUID> outputItemIdsByProductKey(@NotNull Collection<String> productKeys) {
    if (productKeys.isEmpty()) {
      return new HashMap<>();
    }
    Map<String, ProductAccumulator> products =
        buildProductMap(blueprintRepository.findActiveProductRows(""));
    Map<String, UUID> ids = new HashMap<>();
    for (String key : productKeys) {
      ProductAccumulator product = key == null ? null : products.get(key);
      if (product != null && product.outputItemId != null) {
        ids.put(key, product.outputItemId);
      }
    }
    return ids;
  }

  /**
   * Resolves a product key to the recipe graph of its representative recipe: build slots with
   * ingredients and per-quality stat modifiers, plus the variant count.
   *
   * <p>The representative is the first recipe of the group in {@code findActiveIdNameRows} order, a
   * live one whenever the group has one, and the variant count counts the recipes of its liveness
   * (REQ-P4K-013). Must run inside this service's read transaction.
   *
   * @param productKey product key (see {@link ProductKeys})
   * @return the recipe view, or empty if the key is blank or unknown
   */
  @NotNull
  public Optional<PersonalBlueprintRecipeResponse> resolveRecipe(@Nullable String productKey) {
    return representative(productKey)
        .map(found -> recipeResponse(found.recipe(), found.outputName(), found.variantCount()));
  }

  /**
   * Computes the values of a product's representative recipe at a member's branch and qualities
   * (REQ-INV-074). Must run inside this service's read transaction.
   *
   * @param productKey product key (see {@link ProductKeys})
   * @param request the member's branch and qualities
   * @return the values, or empty if the key is blank or unknown
   */
  @NotNull
  public Optional<RecipeQualityResponse> resolveRecipeQuality(
      @Nullable String productKey, @NotNull RecipeQualityRequest request) {
    return representative(productKey)
        .map(found ->
            RecipeQualities.of(
                found.recipe(),
                baseStats(found.recipe().getOutputItem()),
                weaponModes(found.recipe().getOutputItem()),
                request));
  }

  /**
   * The representative recipe of a product with its name and variant count.
   *
   * @param recipe the recipe
   * @param outputName the product's display name
   * @param variantCount the recipes of the representative's liveness
   */
  private record Representative(
      @NotNull Blueprint recipe, @NotNull String outputName, int variantCount) {}

  /**
   * Finds a product's representative recipe: the first recipe of the group in {@code
   * findActiveIdNameRows} order, a live one whenever the group has one (REQ-P4K-013).
   *
   * @param productKey product key
   * @return the representative, or empty if the key is blank or unknown
   */
  @NotNull
  private Optional<Representative> representative(@Nullable String productKey) {
    if (productKey == null || productKey.isBlank()) {
      return Optional.empty();
    }
    BlueprintIdNameRow representative = null;
    int variantCount = 0;
    for (BlueprintIdNameRow row : blueprintRepository.findActiveIdNameRows()) {
      if (row.outputName() == null
          || !productKeys.of(row.producedItemGuid(), row.outputName()).equals(productKey)) {
        continue;
      }
      if (representative == null) {
        representative = row;
      }
      if (row.retired() == representative.retired()) {
        variantCount++;
      }
    }
    if (representative == null) {
      return Optional.empty();
    }
    String outputName = Objects.requireNonNull(representative.outputName());
    int count = variantCount;
    return blueprintRepository
        .findById(representative.id())
        .map(recipe -> new Representative(recipe, outputName, count));
  }

  /**
   * Builds the recipe view of a representative recipe.
   *
   * @param recipe the recipe
   * @param outputName the product's display name
   * @param variantCount the variant count
   * @return the recipe view
   */
  @NotNull
  private PersonalBlueprintRecipeResponse recipeResponse(
      @NotNull Blueprint recipe, @NotNull String outputName, int variantCount) {
    return new PersonalBlueprintRecipeResponse(
        outputName,
        variantCount,
        blueprintMapper.toGroupDtos(recipe.getRequirementGroups()),
        blueprintMapper.toModifierDtos(recipe.getRecipeModifiers()),
        blueprintMapper.toIngredientDtos(recipe.getIngredients()),
        baseStats(recipe.getOutputItem()),
        weaponModes(recipe.getOutputItem()),
        miningLaser(recipe.getOutputItem()),
        recipe.getWikiMetadata(),
        recipe.getRequiredGroupCount());
  }

  /**
   * Reads the stored stat base values of a recipe's crafted item (REQ-INV-069).
   *
   * @param outputItem the crafted item, or {@code null} when the recipe names none
   * @return the base values ordered by property key; empty when none is stored
   */
  @NotNull
  private List<BlueprintStatBaseDto> baseStats(@Nullable GameItem outputItem) {
    if (outputItem == null || outputItem.getId() == null) {
      return List.of();
    }
    return gameItemStatRepository.findByGameItemId(outputItem.getId()).stream()
        .map(BlueprintStatBaseDto::of)
        .sorted(Comparator.comparing(BlueprintStatBaseDto::propertyKey))
        .toList();
  }

  /**
   * Reads the stored base values per fire mode and ammunition of a recipe's crafted weapon
   * (REQ-P4K-030).
   *
   * @param outputItem the crafted item, or {@code null} when the recipe names none
   * @return the entries in list order; empty when none is stored
   */
  @NotNull
  private List<BlueprintWeaponModeDto> weaponModes(@Nullable GameItem outputItem) {
    if (outputItem == null || outputItem.getId() == null) {
      return List.of();
    }
    return gameItemWeaponModeRepository.findByGameItemIdOrderByPosition(outputItem.getId()).stream()
        .map(BlueprintWeaponModeDto::of)
        .toList();
  }

  /**
   * Reads the stored values of a recipe's crafted mining laser (REQ-P4K-105).
   *
   * @param outputItem the crafted item, or {@code null} when the recipe names none
   * @return the values, or {@code null} when none is stored
   */
  @Nullable
  private BlueprintMiningLaserDto miningLaser(@Nullable GameItem outputItem) {
    if (outputItem == null || outputItem.getId() == null) {
      return null;
    }
    return gameItemMiningLaserRepository
        .findById(outputItem.getId())
        .map(BlueprintMiningLaserDto::of)
        .orElse(null);
  }

  /**
   * Resolves product keys to their representative recipe entities in one pass, picking the same
   * recipe as {@link #resolveRecipe(String)}. The entities are managed; their lazy collections must
   * be read inside this service's read transaction.
   *
   * @param productKeys the product keys (blank/null entries are ignored)
   * @return product key to representative {@link Blueprint}; keys with no active recipe are absent
   */
  @NotNull
  public Map<String, Blueprint> resolveRepresentativeBlueprints(
      @NotNull Collection<String> productKeys) {
    Set<String> wanted = new HashSet<>();
    for (String key : productKeys) {
      if (key != null && !key.isBlank()) {
        wanted.add(key);
      }
    }
    if (wanted.isEmpty()) {
      return new LinkedHashMap<>();
    }
    Map<String, UUID> firstId = new LinkedHashMap<>();
    for (BlueprintIdNameRow row : blueprintRepository.findActiveIdNameRows()) {
      if (row.outputName() == null) {
        continue;
      }
      String key = this.productKeys.of(row.producedItemGuid(), row.outputName());
      if (wanted.contains(key)) {
        firstId.putIfAbsent(key, row.id());
      }
    }
    if (firstId.isEmpty()) {
      return new LinkedHashMap<>();
    }
    Map<UUID, Blueprint> byId = new HashMap<>();
    for (Blueprint blueprint : blueprintRepository.findAllById(firstId.values())) {
      byId.put(blueprint.getId(), blueprint);
    }
    Map<String, Blueprint> resolved = new LinkedHashMap<>();
    firstId.forEach((key, id) -> {
      Blueprint blueprint = byId.get(id);
      if (blueprint != null) {
        resolved.put(key, blueprint);
      }
    });
    return resolved;
  }

  /**
   * Returns every product a new reference may name as a {@link ResolvedProduct} (product key +
   * display name + optional resolved output-item id), de-duplicated by product key. Backs the Phase
   * 4 import matching engine, which needs the full candidate set in memory to score fuzzy
   * suggestions.
   *
   * @return all offerable products, de-duplicated by product key, in master-scan order
   */
  @Override
  @NotNull
  public List<ResolvedProduct> allProducts() {
    return offerableProducts("").values().stream()
        .map(p -> new ResolvedProduct(p.productKey, p.displayName, p.outputItemId))
        .toList();
  }

  /**
   * Indexes every product a new reference may name (REQ-P4K-013) by the name keys of its recipes'
   * output names, so a name resolves to every product it names: one for a unique name, several when
   * recipes of that name produce items with different GUIDs (REQ-INV-070).
   *
   * @return name key to the products it names, in master-scan order; never {@code null}
   */
  @Override
  @NotNull
  public Map<String, List<ResolvedProduct>> productsByNameKey() {
    return nameIndex(offerableProducts(""));
  }

  /**
   * Indexes every product an existing reference may still name by its recipes' name keys, as {@link
   * #productsByNameKey()} does but with the recipes the P4K stamped or an admin hid, for moving
   * references that already exist (REQ-P4K-013). An output name a P4K APPLY replaced stays a name
   * key of its product (REQ-P4K-079), so it resolves while no other product carries it.
   *
   * @return name key to the products it names, in master-scan order; never {@code null}
   */
  @NotNull
  Map<String, List<ResolvedProduct>> knownProductsByNameKey() {
    Map<String, ProductAccumulator> products =
        buildProductMap(blueprintRepository.findActiveProductRows(""));
    for (BlueprintFormerNameRow row : blueprintRepository.findActiveFormerNameRows()) {
      ProductAccumulator product =
          products.get(productKeys.of(row.producedItemGuid(), row.outputName()));
      if (product != null) {
        product.nameKeys.add(productKeys.nameKey(row.formerName()));
      }
    }
    return nameIndex(products);
  }

  /**
   * Indexes products by the name keys of their recipes' output names.
   *
   * @param products the products by product key
   * @return name key to the products it names, in the products' order
   */
  @NotNull
  private static Map<String, List<ResolvedProduct>> nameIndex(
      @NotNull Map<String, ProductAccumulator> products) {
    Map<String, List<ResolvedProduct>> index = new LinkedHashMap<>();
    for (ProductAccumulator p : products.values()) {
      ResolvedProduct product = new ResolvedProduct(p.productKey, p.displayName, p.outputItemId);
      for (String nameKey : p.nameKeys) {
        index.computeIfAbsent(nameKey, _ -> new ArrayList<>()).add(product);
      }
    }
    return index;
  }

  /**
   * Resolves a product name to the one product it names.
   *
   * @param name the raw product name
   * @return the product, or empty when the name names none or several
   */
  @NotNull
  public Optional<ResolvedProduct> resolveUniqueByName(@Nullable String name) {
    List<ResolvedProduct> products =
        productsByNameKey().getOrDefault(productKeys.nameKey(name), List.of());
    return products.size() == 1 ? Optional.of(products.getFirst()) : Optional.empty();
  }

  /**
   * Builds the index from lower-cased {@code scwiki_key} to {@code product_key} over every active
   * recipe, backing the scmdb.net import's tag match (REQ-INV-019).
   *
   * <p>A structural key that maps to two different product keys is excluded.
   *
   * @return lower-cased {@code scwiki_key} to {@code product_key}, ambiguous keys removed; never
   *     {@code null}
   */
  @NotNull
  public Map<String, String> scwikiKeyToProductKeyIndex() {
    Map<String, String> index = new LinkedHashMap<>();
    scwikiKeyToProductKeys()
        .forEach((tagKey, productKeys) -> {
          if (productKeys.size() == 1) {
            index.put(tagKey, productKeys.iterator().next());
          }
        });
    return index;
  }

  /**
   * Builds the index from lower-cased {@code scwiki_key} to every {@code product_key} an offerable
   * recipe with that key produces (REQ-P4K-013), keeping keys that name several products
   * (REQ-XCH-012).
   *
   * @return lower-cased {@code scwiki_key} to its product keys in first-seen order; never {@code
   *     null}
   */
  @Override
  @NotNull
  public Map<String, Set<String>> scwikiKeyToProductKeys() {
    Map<String, Set<String>> index = new LinkedHashMap<>();
    for (BlueprintProductRow row : blueprintRepository.findOfferableProductRows("")) {
      if (row.scwikiKey() == null || row.outputName() == null) {
        continue;
      }
      String tagKey = row.scwikiKey().trim().toLowerCase(Locale.ROOT);
      if (tagKey.isEmpty()) {
        continue;
      }
      String productKey = productKeys.of(row.producedItemGuid(), row.outputName());
      if (productKey.isEmpty()) {
        continue;
      }
      index.computeIfAbsent(tagKey, _ -> new LinkedHashSet<>()).add(productKey);
    }
    return index;
  }

  /**
   * Loads the products a new reference may name (REQ-P4K-013) whose recipes match {@code q}.
   *
   * @param q case-insensitive output-name substring ({@code ""} = no filter)
   * @return product accumulators keyed by product key
   */
  @NotNull
  private Map<String, ProductAccumulator> offerableProducts(@NotNull String q) {
    return buildProductMap(blueprintRepository.findOfferableProductRows(LikePatterns.escape(q)));
  }

  /**
   * Groups blueprint rows by product key in first-seen order.
   *
   * @param rows the rows
   * @return product accumulators keyed by product key
   */
  @NotNull
  private Map<String, ProductAccumulator> buildProductMap(@NotNull List<BlueprintProductRow> rows) {
    Map<String, ProductAccumulator> map = new LinkedHashMap<>();
    for (BlueprintProductRow row : rows) {
      if (row.outputName() == null) {
        continue;
      }
      String key = productKeys.of(row.producedItemGuid(), row.outputName());
      if (key.isEmpty()) {
        continue;
      }
      ProductAccumulator acc =
          map.computeIfAbsent(key, k -> new ProductAccumulator(k, row.outputName()));
      acc.variantCount++;
      acc.nameKeys.add(productKeys.nameKey(row.outputName()));
      if (acc.exampleKey == null && row.scwikiKey() != null) {
        acc.exampleKey = row.scwikiKey();
      }
      if (acc.manufacturerName == null && row.manufacturerName() != null) {
        acc.manufacturerName = row.manufacturerName();
        acc.manufacturerNameDe = row.manufacturerNameDe();
      }
      if (acc.outputItemId == null && row.outputItemId() != null) {
        acc.outputItemId = row.outputItemId();
      }
    }
    return map;
  }

  /**
   * Returns the subset of {@code keys} the owner already owns, via a single bulk lookup.
   *
   * @param ownerUserId {@code app_user.id} of the owner
   * @param keys the product keys to test
   * @return the owned product keys
   */
  @NotNull
  private Set<String> ownedKeys(UUID ownerUserId, List<String> keys) {
    if (keys.isEmpty()) {
      return new HashSet<>();
    }
    Set<String> out = new HashSet<>();
    for (PersonalBlueprint pb :
        personalBlueprintRepository.findAllByOwnerUserIdAndProductKeyIn(ownerUserId, keys)) {
      out.add(pb.getProductKey());
    }
    return out;
  }

  /** Mutable per-product grouping accumulator used while collapsing recipe rows into products. */
  private static final class ProductAccumulator {
    private final String productKey;
    private final String displayName;
    private final Set<String> nameKeys = new LinkedHashSet<>();
    private int variantCount;
    private @Nullable String exampleKey;
    private @Nullable String manufacturerName;
    private @Nullable String manufacturerNameDe;
    private @Nullable UUID outputItemId;

    private ProductAccumulator(String productKey, String displayName) {
      this.productKey = productKey;
      this.displayName = displayName;
    }
  }
}
