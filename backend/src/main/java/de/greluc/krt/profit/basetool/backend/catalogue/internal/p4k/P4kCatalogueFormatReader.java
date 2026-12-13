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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import java.io.IOException;
import java.io.InputStream;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;

/**
 * Streams one {@link P4kCatalogueFormat} into the import's model; every method reads the whole
 * decompressed content of one upload once and never holds the file in memory.
 */
public interface P4kCatalogueFormatReader {

  /**
   * Reads the head only and stops after it.
   *
   * @param in the decompressed catalogue
   * @return the head; a field the file lacks is {@code null}, empty or {@code false}
   * @throws P4kCatalogueFormatException when the content is not a JSON object
   */
  @NotNull
  P4kCatalogueHead readHead(@NotNull InputStream in);

  /**
   * Reads the head and every kind the import holds, skipping everything else, the loadouts
   * included; the held part is counted against {@code heldLimitBytes} while it is read.
   *
   * @param in the decompressed catalogue
   * @param heldLimitBytes the most bytes of catalogue JSON the held part may span together
   * @return the catalogue
   * @throws P4kCatalogueFormatException when the content is not catalogue JSON
   * @throws P4kContentTooLargeException when the content passes the decompressed limit or the held
   *     part passes {@code heldLimitBytes}
   */
  @NotNull
  P4kCatalogue read(@NotNull InputStream in, long heldLimitBytes);

  /**
   * Reads the content to its end without building a record, counting the bytes the part {@link
   * #read} holds spans and, in a format whose reader measures them, every loadout row {@link
   * #readLoadouts} builds.
   *
   * @param in the decompressed catalogue
   * @param heldLimitBytes the most bytes of catalogue JSON the held part may span together
   * @param loadoutRows the limit one loadout row is measured against
   * @throws IOException when the stream cannot be read
   * @throws P4kCatalogueFormatException when the content is not catalogue JSON
   * @throws P4kContentTooLargeException when the content passes the decompressed limit, the held
   *     part passes {@code heldLimitBytes}, or a measured loadout row passes {@code loadoutRows}
   */
  void drain(@NotNull InputStream in, long heldLimitBytes, @NotNull P4kStreamedRowLimit loadoutRows)
      throws IOException;

  /**
   * Streams the loadouts one at a time, so they never sit in memory as a whole. Each row is built
   * whole; its size is bounded only where {@link #drain} measured it.
   *
   * @param in the decompressed catalogue
   * @param action receives each loadout in catalogue order
   * @throws P4kCatalogueFormatException when the content is not catalogue JSON
   * @throws P4kContentTooLargeException when the content passes the decompressed limit
   */
  void readLoadouts(@NotNull InputStream in, @NotNull Consumer<P4kLoadoutDto> action);
}
