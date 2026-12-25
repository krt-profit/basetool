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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradingCategoryDto;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** The tree of the commodity categories, read as a snapshot. */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class MaterialCategoryTree {

  private static final Comparator<MaterialCategoryNode> BY_NAME =
      Comparator.comparing(MaterialCategoryNode::name, String.CASE_INSENSITIVE_ORDER)
          .thenComparing(MaterialCategoryNode::id);

  /** The top-level categories by name. */
  private final List<MaterialCategoryNode> roots;

  /** The direct subgroups of each category by name. */
  private final Map<UUID, List<MaterialCategoryNode>> children;

  /**
   * Builds the tree.
   *
   * @param nodes every category, whose parents never form a cycle
   * @return the tree
   */
  static @NotNull MaterialCategoryTree of(@NotNull Collection<MaterialCategoryNode> nodes) {
    List<MaterialCategoryNode> roots = new ArrayList<>();
    Map<UUID, List<MaterialCategoryNode>> children = new HashMap<>();
    for (MaterialCategoryNode node : nodes.stream().sorted(BY_NAME).toList()) {
      UUID parentId = node.parentId();
      if (parentId == null) {
        roots.add(node);
      } else {
        children.computeIfAbsent(parentId, _ -> new ArrayList<>()).add(node);
      }
    }
    return new MaterialCategoryTree(roots, children);
  }

  /**
   * A category and every category below it.
   *
   * @param id the category; an unknown one stands for itself only
   * @return the ids
   */
  @NotNull
  Set<UUID> withSubgroups(@NotNull UUID id) {
    Set<UUID> ids = new HashSet<>();
    Deque<UUID> open = new ArrayDeque<>(List.of(id));
    while (!open.isEmpty()) {
      UUID next = open.pop();
      if (ids.add(next)) {
        childrenOf(next).forEach(child -> open.push(child.id()));
      }
    }
    return ids;
  }

  /**
   * The categories a filter offers, each followed by its subgroups. A category without a traded
   * commodity in it or below is left out; the subgroups of one no picker offers move up.
   *
   * @param traded the categories that hold a traded commodity themselves
   * @return the options in display order
   */
  @NotNull
  List<TradingCategoryDto> options(@NotNull Set<UUID> traded) {
    List<TradingCategoryDto> options = new ArrayList<>();
    roots.forEach(root -> addOptions(root, 0, traded, options));
    return options;
  }

  /**
   * Appends a category and its subgroups to the options.
   *
   * @param node the category
   * @param depth the number of offered categories above it
   * @param traded the categories that hold a traded commodity themselves
   * @param options the options so far
   */
  private void addOptions(
      @NotNull MaterialCategoryNode node,
      int depth,
      @NotNull Set<UUID> traded,
      @NotNull List<TradingCategoryDto> options) {
    boolean offered =
        node.offered() && withSubgroups(node.id()).stream().anyMatch(traded::contains);
    if (offered) {
      options.add(new TradingCategoryDto(node.id(), node.name(), depth));
    }
    int childDepth = offered ? depth + 1 : depth;
    childrenOf(node.id()).forEach(child -> addOptions(child, childDepth, traded, options));
  }

  /**
   * The direct subgroups of a category.
   *
   * @param id the category
   * @return its subgroups by name
   */
  private @NotNull List<MaterialCategoryNode> childrenOf(@NotNull UUID id) {
    return children.getOrDefault(id, List.of());
  }
}
