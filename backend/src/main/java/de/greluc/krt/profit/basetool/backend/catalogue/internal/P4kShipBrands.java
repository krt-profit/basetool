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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kManufacturerDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads the brand a ship's English name begins with (REQ-P4K-059): the manufacturer whose name's
 * first word, code or class name is the ship name's first word, when exactly one manufacturer
 * carries that word. The game files give some ships another brand's GUID ("Esperia Stinger" the
 * Vanduul GUID); the brand in the name wins over it.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class P4kShipBrands {

  /** The matched or created manufacturers by the folded words that name them. */
  @NotNull private final Map<String, Brand> byWord;

  /**
   * Collects the words that name each matched or created manufacturer; a borrowed name names no
   * brand.
   *
   * @param manufacturers the catalogue's manufacturers
   * @param context the run, which resolves a manufacturer GUID to its matched or created row
   * @return the brands by word
   */
  @NotNull
  static P4kShipBrands of(
      @NotNull List<P4kManufacturerDto> manufacturers, @NotNull P4kImportContext context) {
    List<P4kManufacturerDto> canonical =
        manufacturers.stream()
            .filter(record -> !P4kManufacturerRecordPath.isAuxiliary(record.recordPath()))
            .toList();
    P4kManufacturerFamilies families = P4kManufacturerFamilies.of(canonical);
    Map<String, Brand> byWord = new HashMap<>();
    for (P4kManufacturerDto record : canonical) {
      Manufacturer row = context.manufacturer(record.guid());
      if (row == null) {
        continue;
      }
      P4kValueOrigin identity = record.identityOrigin();
      String nameWord =
          families.lenderOf(record.parsedGuid()) == null ? firstWord(record.nameEn()) : "";
      add(byWord, nameWord, row, identity.and(P4kLocalisedText.originOf(record.name())));
      add(byWord, fold(record.code().value()), row, identity.and(record.code().origin()));
      add(byWord, fold(record.className()), row, identity);
    }
    return new P4kShipBrands(byWord);
  }

  /**
   * Records that a word names a manufacturer.
   *
   * @param byWord the brands by word
   * @param word the folded word, empty for none
   * @param row the manufacturer
   * @param origin the origin of the manufacturer value that carries the word
   */
  private static void add(
      @NotNull Map<String, Brand> byWord,
      @NotNull String word,
      @NotNull Manufacturer row,
      @NotNull P4kValueOrigin origin) {
    if (!word.isEmpty()) {
      byWord.merge(word, new Brand(Set.of(row), origin), Brand::with);
    }
  }

  /**
   * Returns the brand a ship's English name begins with.
   *
   * @param shipName the ship's English name, or {@code null}
   * @return the only manufacturer the first word names, with the strictest origin of every
   *     manufacturer value that carries the word (REQ-P4K-085); the absent value when the word
   *     names none or several
   */
  @NotNull
  P4kSourced<Manufacturer> named(@Nullable String shipName) {
    Brand brand = byWord.get(firstWord(shipName));
    return brand == null || brand.rows().size() != 1
        ? P4kSourced.absent()
        : new P4kSourced<>(brand.rows().iterator().next(), brand.origin());
  }

  /**
   * The manufacturers one word names; a row counts once by entity equality, which compares saved
   * rows by id and a preview's unsaved row by identity.
   *
   * @param rows the manufacturers the word names
   * @param origin the strictest origin of every manufacturer value that carries the word
   */
  private record Brand(@NotNull Set<Manufacturer> rows, @NotNull P4kValueOrigin origin) {

    /**
     * Joins another manufacturer value that carries the same word.
     *
     * @param other the other value's brand
     * @return the manufacturers of both, with the stricter origin
     */
    @NotNull
    Brand with(@NotNull Brand other) {
      Set<Manufacturer> joined = new HashSet<>(rows);
      joined.addAll(other.rows());
      return new Brand(joined, origin.and(other.origin()));
    }
  }

  /**
   * Returns the folded first word of a name.
   *
   * @param name the name, or {@code null}
   * @return the first word, lower-cased, empty when there is none
   */
  @NotNull
  private static String firstWord(@Nullable String name) {
    String folded = fold(name);
    int space = folded.indexOf(' ');
    return space < 0 ? folded : folded.substring(0, space);
  }

  /**
   * Folds a text to its comparison key.
   *
   * @param text the text, or {@code null}
   * @return the stripped, lower-cased text, empty when absent
   */
  @NotNull
  private static String fold(@Nullable String text) {
    return P4kManufacturerFamilies.fold(text);
  }
}
