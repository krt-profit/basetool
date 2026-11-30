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

import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintImportSuggestionDto;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ProductKeys;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ResolvedProduct;
import de.greluc.krt.profit.basetool.backend.kernel.FuzzyNameMatcher;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The fuzzy suggestions one blueprint import preview or name resolution draws from the master
 * products, with a cap on the number of lookups (REQ-INV-014).
 *
 * <p>Each product's name key is computed once, on the first lookup. One instance serves one request
 * and is not thread-safe.
 */
final class BlueprintFuzzySearch {

  /** Orders products of equal score by name, case-insensitively, unnamed products last. */
  private static final Comparator<ResolvedProduct> BY_PRODUCT_NAME =
      Comparator.comparing(
          ResolvedProduct::productName, Comparator.nullsLast(String::compareToIgnoreCase));

  /** Orders candidates of equal score by their product's name. */
  private static final Comparator<Candidate> TIE_BREAK =
      Comparator.comparing(Candidate::product, BY_PRODUCT_NAME);

  private final FuzzyNameMatcher matcher;
  private final ProductKeys productKeys;
  private final Collection<ResolvedProduct> products;

  /** Lookups this search may still run. */
  private int remainingLookups;

  /** Lookups refused because none was left. */
  private int refusedLookups;

  /** The products with their name keys, in the order given; built on the first lookup. */
  private @Nullable List<Candidate> candidates;

  /**
   * Creates a search over {@code products} that runs at most {@code maxLookups} lookups.
   *
   * @param matcher the scoring matcher
   * @param productKeys derives each product's name key
   * @param products the master products, the candidate set
   * @param maxLookups the number of lookups this search runs before it refuses further ones
   */
  BlueprintFuzzySearch(
      @NotNull FuzzyNameMatcher matcher,
      @NotNull ProductKeys productKeys,
      @NotNull Collection<ResolvedProduct> products,
      int maxLookups) {
    this.matcher = matcher;
    this.productKeys = productKeys;
    this.products = products;
    this.remainingLookups = maxLookups;
  }

  /**
   * Returns the best {@link FuzzyNameMatcher#DEFAULT_LIMIT} products scoring at least {@link
   * FuzzyNameMatcher#DEFAULT_THRESHOLD}, highest first, ties broken by product name. Each call
   * spends one lookup; once none is left, the call is refused and searches nothing.
   *
   * @param normalizedQuery the normalized external name
   * @return the suggestions; empty when no product reaches the threshold or the call was refused
   */
  @NotNull
  List<BlueprintImportSuggestionDto> suggest(@NotNull String normalizedQuery) {
    if (remainingLookups <= 0) {
      refusedLookups++;
      return List.of();
    }
    remainingLookups--;
    return matcher
        .topMatches(
            normalizedQuery,
            candidates(),
            Candidate::key,
            TIE_BREAK,
            FuzzyNameMatcher.DEFAULT_LIMIT,
            FuzzyNameMatcher.DEFAULT_THRESHOLD)
        .stream()
        .map(match ->
            new BlueprintImportSuggestionDto(
                match.candidate().product().productKey(),
                match.candidate().product().productName(),
                match.score()))
        .toList();
  }

  /**
   * Returns how many lookups were refused because the budget was spent.
   *
   * @return the refused lookups, {@code 0} while the budget held
   */
  int refusedLookups() {
    return refusedLookups;
  }

  /**
   * Returns the products with their name keys, building the list on the first call.
   *
   * @return the candidates in the order of the products given
   */
  @NotNull
  private List<Candidate> candidates() {
    if (candidates == null) {
      candidates =
          products.stream()
              .map(p -> new Candidate(p, productKeys.nameKey(p.productName())))
              .toList();
    }
    return candidates;
  }

  /**
   * A master product with its precomputed name key.
   *
   * @param product the product
   * @param key the normalized name key; empty for a product without a name, which the matcher skips
   */
  private record Candidate(@NotNull ResolvedProduct product, @NotNull String key) {}
}
