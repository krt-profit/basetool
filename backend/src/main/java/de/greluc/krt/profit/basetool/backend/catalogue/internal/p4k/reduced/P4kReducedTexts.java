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

  /** The texts by id. */
  private final Map<String, P4kLocalisedText> byId = new HashMap<>();

  /** Why a text has no English translation, by id; none for one that has or names a marker. */
  private final Map<String, P4kGap> englishGaps = new HashMap<>();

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
    P4kGap englishGap = gap(row.get("translations"), EN);
    if (englishGap != null) {
      englishGaps.put(id, englishGap);
    }
    byId.put(
        id,
        new P4kLocalisedText(
            P4kReducedCells.text(row.get("key")),
            display(translations, EN),
            display(translations, DE),
            P4kReducedCells.strictest(row)));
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
    P4kLocalisedText text = byId.get(key);
    if (text == null) {
      return new P4kLocalisedText(null, null, null, P4kValueOrigin.ENCRYPTED);
    }
    P4kValueOrigin origin = text.origin().and(id.origin());
    return origin == text.origin()
        ? text
        : new P4kLocalisedText(text.key(), text.en(), text.de(), origin);
  }

  /**
   * Tells why the text a record names has no English translation.
   *
   * @param id the text id with its origin
   * @return the gap, {@link P4kGap#UNKNOWN} when the tables lack the id; {@code null} for a text
   *     with an English translation
   */
  @Nullable
  P4kGap englishGap(@NotNull P4kSourced<String> id) {
    String key = id.value();
    if (key == null) {
      return id.gap();
    }
    P4kLocalisedText text = byId.get(key);
    if (text == null) {
      return P4kGap.UNKNOWN;
    }
    return text.en() == null ? englishGaps.getOrDefault(key, P4kGap.UNSTATED) : null;
  }

  /**
   * Returns the texts by key, for a value that names its text by key (REQ-P4K-101).
   *
   * @return every text of both tables that carries a key
   */
  @NotNull
  P4kGameTexts byKey() {
    return P4kGameTexts.of(byId.values());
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
