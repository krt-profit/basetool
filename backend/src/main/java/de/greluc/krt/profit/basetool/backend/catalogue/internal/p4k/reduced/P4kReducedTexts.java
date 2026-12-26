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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameTexts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * The text tables {@code texts.publicNames} and {@code texts.gameTexts}: a record names a text by
 * its id ({@code name:<n>:<key>} or {@code text:<n>:<key>}), and a row carries the key and the
 * English and German display texts.
 */
final class P4kReducedTexts {

  /** The English translation. */
  private static final String EN = "en";

  /** The German translation. */
  private static final String DE = "de";

  /** The rows by the id of their text. */
  private final Map<String, Row> byId = new HashMap<>();

  /**
   * One row of a text table.
   *
   * @param text the text
   * @param enGap why the English translation is missing, or {@code null} for a stated one
   * @param deGap why the German translation is missing, or {@code null} for a stated one
   */
  private record Row(
      @NotNull P4kLocalisedText text, @Nullable P4kGap enGap, @Nullable P4kGap deGap) {

    /**
     * Reads the English translation.
     *
     * @return the translation with the origin of the text, or its gap
     */
    @NotNull
    P4kSourced<String> english() {
      return new P4kSourced<>(text.en(), text.origin(), enGap);
    }

    /**
     * Reads the German translation.
     *
     * @return the translation with the origin of the text, or its gap
     */
    @NotNull
    P4kSourced<String> german() {
      return new P4kSourced<>(text.de(), text.origin(), deGap);
    }
  }

  /**
   * Adds one row of a text table; a repeated id keeps its first row.
   *
   * @param row the row
   */
  void accept(@NotNull JsonNode row) {
    String id = P4kReducedCells.text(row.get("id"));
    if (id == null || byId.containsKey(id)) {
      return;
    }
    JsonNode translations = P4kReducedCells.value(row.get("translations"));
    P4kLocalisedText text =
        new P4kLocalisedText(
            P4kReducedCells.text(row.get("key")),
            display(translations, EN),
            display(translations, DE),
            P4kReducedCells.strictest(row));
    byId.put(id, new Row(text, gap(row.get("translations"), EN), gap(row.get("translations"), DE)));
  }

  /**
   * Resolves the text a record names; the text's origin is the stricter of the record's text id and
   * the text row (REQ-P4K-085).
   *
   * @param id the text id with its origin
   * @return the text; {@code null} when the record names none, a text without key or translations
   *     of origin {@link P4kValueOrigin#ENCRYPTED} when the tables lack the id
   */
  @Nullable
  P4kLocalisedText resolve(@NotNull P4kSourced<String> id) {
    String key = id.value();
    if (key == null) {
      return null;
    }
    Row row = byId.get(key);
    if (row == null) {
      return new P4kLocalisedText(null, null, null, P4kValueOrigin.ENCRYPTED);
    }
    P4kLocalisedText text = row.text();
    P4kValueOrigin origin = text.origin().and(id.origin());
    return origin == text.origin()
        ? text
        : new P4kLocalisedText(text.key(), text.en(), text.de(), origin);
  }

  /**
   * Reads the English translation of the text a record names.
   *
   * @param id the text id with its origin
   * @return the translation as {@link #translation} reads it
   */
  @NotNull
  P4kSourced<String> english(@NotNull P4kSourced<String> id) {
    return translation(id, Row::english);
  }

  /**
   * Reads the German translation of the text a record names.
   *
   * @param id the text id with its origin
   * @return the translation as {@link #translation} reads it
   */
  @NotNull
  P4kSourced<String> german(@NotNull P4kSourced<String> id) {
    return translation(id, Row::german);
  }

  /**
   * Reads one translation of the text a record names.
   *
   * @param id the text id with its origin
   * @param translation reads the translation of a row
   * @return the translation with the stricter origin of the id and the text; without one, the gap
   *     of the id or the translation, {@link P4kGap#UNKNOWN} when the tables lack the id
   */
  @NotNull
  private P4kSourced<String> translation(
      @NotNull P4kSourced<String> id, @NotNull Function<Row, P4kSourced<String>> translation) {
    String key = id.value();
    if (key == null) {
      return id;
    }
    Row row = byId.get(key);
    return row == null
        ? P4kSourced.missing(P4kGap.UNKNOWN)
        : translation.apply(row).and(id.origin());
  }

  /**
   * Returns the texts by key, for a value that names its text by key (REQ-P4K-101).
   *
   * @return every text of both tables that carries a key
   */
  @NotNull
  P4kGameTexts byKey() {
    return P4kGameTexts.of(byId.values().stream().map(Row::text).toList());
  }

  /**
   * Tells why a text has no translation: the gap of the outermost cell without a value.
   *
   * @param translations the cell of the {@code translations} object, or {@code null}
   * @param language the language field
   * @return the gap, or {@code null} for a stated display text
   */
  @Nullable
  private static P4kGap gap(@Nullable JsonNode translations, @NotNull String language) {
    if (!P4kReducedCells.value(translations).isObject()) {
      return P4kReducedCells.gap(translations);
    }
    JsonNode translation = P4kReducedCells.child(translations, language);
    if (!P4kReducedCells.value(translation).isObject()) {
      return P4kReducedCells.gap(translation);
    }
    JsonNode display = P4kReducedCells.child(translation, "displayText");
    return P4kReducedCells.text(display) == null ? P4kReducedCells.gap(display) : null;
  }

  /**
   * Reads the display text of one translation.
   *
   * @param translations the {@code translations} object
   * @param language the language field
   * @return the display text, or {@code null} when absent or empty
   */
  @Nullable
  private static String display(@NotNull JsonNode translations, @NotNull String language) {
    String text =
        P4kReducedCells.text(P4kReducedCells.field(translations, language).get("displayText"));
    return text == null || text.isEmpty() ? null : text;
  }
}
