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

import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The texts of a catalogue by localisation key, for a text a catalogue value names by its key
 * rather than by a text id, such as a loadout port's display name (REQ-P4K-101). Keys match without
 * regard to case, as the game's localisation looks them up. Two instances holding the same texts
 * are equal, so two reads of one catalogue compare alike.
 */
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class P4kGameTexts {

  /** The texts of a catalogue that lists none. */
  public static final P4kGameTexts EMPTY = new P4kGameTexts(Map.of());

  /** The texts by lower-case key. */
  @NotNull private final Map<String, P4kLocalisedText> byKey;

  /**
   * Indexes texts by their key; of texts sharing a key the first counts, and a text without key is
   * left out.
   *
   * @param texts the texts
   * @return the texts by key
   */
  @NotNull
  public static P4kGameTexts of(@NotNull Collection<P4kLocalisedText> texts) {
    Map<String, P4kLocalisedText> byKey = HashMap.newHashMap(texts.size());
    for (P4kLocalisedText text : texts) {
      if (text.key() != null) {
        byKey.putIfAbsent(normalised(text.key()), text);
      }
    }
    return new P4kGameTexts(Map.copyOf(byKey));
  }

  /**
   * Returns the text of a localisation key.
   *
   * @param key the key, e.g. {@code @port_NameMissileRackSlot01}, or {@code null}
   * @return the text, or {@code null} when the key is {@code null} or the catalogue lists no text
   *     for it
   */
  @Nullable
  public P4kLocalisedText byKey(@Nullable String key) {
    return key == null ? null : byKey.get(normalised(key));
  }

  /**
   * Normalises a key for the lookup.
   *
   * @param key the key
   * @return the key in lower case
   */
  @NotNull
  private static String normalised(@NotNull String key) {
    return key.toLowerCase(Locale.ROOT);
  }
}
