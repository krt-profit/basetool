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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kDraft;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameTexts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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

    /** A row with a part nobody can read, and the row of an id the tables lack. */
    private static final Row UNREADABLE =
        new Row(P4kLocalisedText.unreadable(), P4kGap.UNREADABLE, P4kGap.UNREADABLE);

    /**
     * Reads the English translation.
     *
     * @return the translation with the origin of the text, or its gap
     */
    @NotNull
    P4kSourced<String> english() {
      return translation(text.en(), enGap);
    }

    /**
     * Reads the German translation.
     *
     * @return the translation with the origin of the text, or its gap
     */
    @NotNull
    P4kSourced<String> german() {
      return translation(text.de(), deGap);
    }

    @NotNull
    private P4kSourced<String> translation(@Nullable String translated, @Nullable P4kGap gap) {
      return translated == null
          ? P4kSourced.missing(Objects.requireNonNullElse(gap, P4kGap.UNSTATED))
          : new P4kSourced<>(translated, text.origin());
    }
  }

  /**
   * Adds one row of a text table; a repeated id keeps its first row. A row with a part nobody can
   * read holds a text the catalogue cannot give.
   *
   * @param row the row
   */
  void accept(@NotNull JsonNode row) {
    String id = P4kReducedCells.text(row.get("id"));
    if (id == null || byId.containsKey(id)) {
      return;
    }
    P4kReducedEntry entry = P4kReducedEntry.of(row);
    P4kReducedEntry translations = entry.in("translations");
    P4kLocalisedText text =
        new P4kLocalisedText(
            entry.text("key"),
            display(translations, EN),
            display(translations, DE),
            entry.strictest());
    byId.put(
        id,
        entry.gap() == P4kGap.UNREADABLE
            ? Row.UNREADABLE
            : new Row(text, gap(row.get("translations"), EN), gap(row.get("translations"), DE)));
  }

  /**
   * Resolves the text a record names; the text's origin is the stricter of the record's text id and
   * the text row (REQ-P4K-085).
   *
   * @param id the text id with its origin
   * @return the text; {@code null} when the record names none, {@link P4kLocalisedText#unreadable}
   *     when its id cannot be read or the tables lack it
   */
  @Nullable
  P4kLocalisedText resolve(@NotNull P4kSourced<String> id) {
    String key = id.value();
    if (key == null) {
      return id.gap() == P4kGap.UNREADABLE ? P4kLocalisedText.unreadable() : null;
    }
    P4kLocalisedText text = byId.getOrDefault(key, Row.UNREADABLE).text();
    P4kValueOrigin origin = text.origin().and(id.origin());
    return origin == text.origin()
        ? text
        : new P4kLocalisedText(text.key(), text.en(), text.de(), origin);
  }

  /**
   * Gives up a list with an entry that names a text the catalogue cannot give.
   *
   * @param list the list, its texts resolved
   * @param texts reads each text of an entry, by its record component
   * @param <T> the entry type
   * @return the list; a draft of it with the gap {@link P4kGap#UNREADABLE} when {@link #resolve}
   *     could not give a text
   */
  @NotNull
  static <T> P4kSourced<List<T>> whole(
      @NotNull P4kSourced<List<T>> list,
      @NotNull Map<String, Function<T, @Nullable P4kLocalisedText>> texts) {
    List<T> entries = Objects.requireNonNullElse(list.readable(), List.of());
    Set<String> holes = new HashSet<>();
    for (int index = 0; index < entries.size(); index++) {
      T entry = entries.get(index);
      String place = "[" + index + "].";
      texts.forEach((component, text) -> {
        if (entry != null && P4kLocalisedText.isUnreadable(text.apply(entry))) {
          holes.add(place + component);
        }
      });
    }
    if (holes.isEmpty()) {
      return list;
    }
    P4kDraft<List<T>> draft = list.draft();
    if (draft != null) {
      holes.addAll(draft.holes());
    }
    P4kValueOrigin origin = draft == null ? list.origin() : draft.origin();
    return P4kSourced.partly(new P4kDraft<>(entries, origin, holes), P4kGap.UNREADABLE);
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
   *     of the id or the translation, {@link P4kGap#UNREADABLE} when the tables lack the id
   */
  @NotNull
  private P4kSourced<String> translation(
      @NotNull P4kSourced<String> id, @NotNull Function<Row, P4kSourced<String>> translation) {
    String key = id.value();
    if (key == null) {
      return id;
    }
    return translation.apply(byId.getOrDefault(key, Row.UNREADABLE)).and(id.origin());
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
  private static String display(@NotNull P4kReducedEntry translations, @NotNull String language) {
    String text = translations.in(language).text("displayText");
    return text == null || text.isEmpty() ? null : text;
  }
}
