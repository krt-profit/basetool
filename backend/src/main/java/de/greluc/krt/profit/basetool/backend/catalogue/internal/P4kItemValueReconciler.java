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

import static java.util.stream.Collectors.toUnmodifiableSet;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemValueRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kComponentValue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemLoadoutValues;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import jakarta.persistence.EntityManager;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Keeps one table of {@link P4kItemLoadoutValues} in step with the catalogue (REQ-P4K-119): one row
 * per item whose component states a value, written while the catalogue lists the component of every
 * item. An unreadable field is reported and keeps the stored row.
 *
 * @param <R> the row type
 * @param <V> the values a row holds
 */
final class P4kItemValueReconciler<R extends GameItemValueRow<V>, V>
    extends P4kItemRowReconciler<R, P4kSourced<V>> {

  /** The stored rows. */
  private final JpaRepository<R, UUID> repository;

  /** The dataset's completeness key, also the prefix an unreadable field is reported under. */
  private final String dataset;

  /** Reads the table's values from an item's. */
  private final Function<P4kItemLoadoutValues, P4kComponentValue<V>> values;

  /** Creates a row. */
  private final RowFactory<R, V> rows;

  /**
   * Binds the reconciler to its table.
   *
   * @param repository the stored rows
   * @param entityManager the run's entity manager
   * @param dataset the dataset's completeness key
   * @param values reads the table's values from an item's; {@code null} without the component
   * @param rows creates a row
   */
  P4kItemValueReconciler(
      @NotNull JpaRepository<R, UUID> repository,
      @NotNull EntityManager entityManager,
      @NotNull String dataset,
      @NotNull Function<P4kItemLoadoutValues, @Nullable P4kComponentValue<V>> values,
      @NotNull RowFactory<R, V> rows) {
    super(repository, entityManager, dataset);
    this.repository = repository;
    this.dataset = dataset;
    this.values = values;
    this.rows = rows;
  }

  /**
   * Creates the row of an item.
   *
   * @param <R> the row type
   * @param <V> the values a row holds
   */
  @FunctionalInterface
  interface RowFactory<R, V> {

    /**
     * Creates a row, not yet persisted.
     *
     * @param itemId the item
     * @param values the values
     * @param origin the values' origin
     * @return the row
     */
    @NotNull
    R create(@NotNull UUID itemId, @NotNull V values, @NotNull P4kValueOrigin origin);
  }

  /**
   * Gives a retired item's row to the survivor of a merge unless the survivor has one; the retired
   * row goes with its item.
   *
   * @param retiredId the retired item
   * @param survivorId the surviving item
   * @return the rows given to the survivor, zero or one
   */
  int reassign(@NotNull UUID retiredId, @NotNull UUID survivorId) {
    R retired = repository.findById(retiredId).orElse(null);
    if (retired == null || repository.existsById(survivorId)) {
      return 0;
    }
    repository.save(rows.create(survivorId, retired.getValues(), retired.getP4kValueOrigin()));
    return 1;
  }

  @Override
  boolean listsEveryValue(@NotNull P4kCatalogueHead head) {
    return head.isComplete(dataset);
  }

  @Override
  @NotNull
  P4kItemReading<P4kSourced<V>> read(@NotNull P4kItemDto item) {
    P4kComponentValue<V> read = values.apply(item.loadoutValues());
    if (read != null && !read.unreadable().isEmpty()) {
      return new P4kItemReading.Unknown<>(
          read.unreadable().stream()
              .map(path -> dataset + '.' + path)
              .collect(toUnmodifiableSet()));
    }
    return read == null || read.value() == null
        ? new P4kItemReading.None<>()
        : new P4kItemReading.Stated<>(new P4kSourced<>(read.value(), read.origin()));
  }

  @Override
  @NotNull
  UUID itemId(@NotNull R row) {
    return row.getGameItemId();
  }

  @Override
  boolean holds(@NotNull R row, @NotNull P4kSourced<V> value) {
    return Objects.equals(row.getValues(), value.value())
        && row.getP4kValueOrigin() == value.origin();
  }

  @Override
  @NotNull
  R create(@NotNull UUID itemId, @NotNull P4kSourced<V> value) {
    return rows.create(itemId, Objects.requireNonNull(value.value()), value.origin());
  }
}
