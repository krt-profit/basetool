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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import java.util.HashMap;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * The components of one dataset by their owner. An owner with several components is represented by
 * the one with the lowest {@code componentOrdinal}, the first of equal ones.
 *
 * @param <V> what is read from a component's row
 */
final class P4kReducedComponents<V> {

  /** The component that stands for each owner, by owner GUID. */
  private final Map<String, Component<V>> components = new HashMap<>();

  /**
   * Takes the component of a row; a row without an owner is dropped.
   *
   * @param row the row, for its {@code ownerGuid} and {@code componentOrdinal}
   * @param value what was read from it
   */
  void accept(@NotNull JsonNode row, @NotNull V value) {
    String owner = P4kReducedCells.text(row.get("ownerGuid"));
    if (owner == null) {
      return;
    }
    Integer ordinal = P4kReducedCells.integer(row.get("componentOrdinal"));
    Component<V> next = new Component<>(ordinal == null ? Integer.MAX_VALUE : ordinal, value);
    components.merge(
        owner, next, (kept, offered) -> offered.ordinal() < kept.ordinal() ? offered : kept);
  }

  /**
   * Returns what was read from an owner's component.
   *
   * @param guid the owner's GUID, or {@code null}
   * @return the value, or {@code null} when the dataset lists no component of the owner
   */
  @Nullable
  V of(@Nullable String guid) {
    Component<V> component = guid == null ? null : components.get(guid);
    return component == null ? null : component.value();
  }

  /**
   * One component.
   *
   * @param ordinal the component's ordinal, {@link Integer#MAX_VALUE} when unreadable
   * @param value what was read from its row
   * @param <V> the value type
   */
  private record Component<V>(int ordinal, @NotNull V value) {}
}
