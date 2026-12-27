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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A localised text of the catalogue: the localisation key and the resolved English and German
 * texts, each {@code null} while unknown, with the origin of all three (REQ-P4K-085). On
 * construction, escaped line breaks in {@code en} and {@code de} are decoded (REQ-P4K-045) and a
 * text that is nothing but a marker of the game files becomes {@code null} (REQ-P4K-121).
 *
 * @param key the localisation key, e.g. {@code @item_NameBEHR_LaserCannon_S2}
 * @param en the English text
 * @param de the German text
 * @param origin the origin of the key and both texts: of the record's text id and of the text row
 */
public record P4kLocalisedText(
    @Nullable String key,
    @Nullable String en,
    @Nullable String de,
    @NotNull P4kValueOrigin origin) {

  /**
   * Reads both texts as display texts.
   *
   * @param key the localisation key
   * @param en the English text
   * @param de the German text
   * @param origin the origin of the key and both texts
   */
  public P4kLocalisedText {
    en = P4kText.display(en);
    de = P4kText.display(de);
  }

  /**
   * Creates a text no catalogue cell attests, e.g. one the Basetool stores.
   *
   * @param key the localisation key
   * @param en the English text
   * @param de the German text
   * @return the text with the origin {@link P4kValueOrigin#ENCRYPTED}
   */
  @NotNull
  public static P4kLocalisedText unattested(
      @Nullable String key, @Nullable String en, @Nullable String de) {
    return new P4kLocalisedText(key, en, de, P4kValueOrigin.ENCRYPTED);
  }

  /**
   * Returns the text of an id the catalogue cannot give.
   *
   * @return a text without key and translations, of the origin {@link P4kValueOrigin#ENCRYPTED}
   */
  @NotNull
  public static P4kLocalisedText unreadable() {
    return new P4kLocalisedText(null, null, null, P4kValueOrigin.ENCRYPTED);
  }

  /**
   * Whether the catalogue names a text it cannot give.
   *
   * @param text the localised text, or {@code null}
   * @return {@code true} for a text without key and translations
   */
  public static boolean isUnreadable(@Nullable P4kLocalisedText text) {
    return text != null && text.key == null && text.en == null && text.de == null;
  }

  /**
   * Returns the English text of a possibly absent localised text.
   *
   * @param text the localised text, or {@code null}
   * @return its English text, or {@code null} when the text or its English form is absent
   */
  @Nullable
  public static String enOf(@Nullable P4kLocalisedText text) {
    return text == null ? null : text.en();
  }

  /**
   * Returns the German text of a possibly absent localised text.
   *
   * @param text the localised text, or {@code null}
   * @return its German text, or {@code null} when the text or its German form is absent
   */
  @Nullable
  public static String deOf(@Nullable P4kLocalisedText text) {
    return text == null ? null : text.de();
  }

  /**
   * Returns the localisation key of a possibly absent localised text.
   *
   * @param text the localised text, or {@code null}
   * @return its key, or {@code null} when the text or its key is absent
   */
  @Nullable
  public static String keyOf(@Nullable P4kLocalisedText text) {
    return text == null ? null : text.key();
  }

  /**
   * Returns the origin of a possibly absent localised text.
   *
   * @param text the localised text, or {@code null}
   * @return its origin, {@link P4kValueOrigin#ENCRYPTED} when the text is absent
   */
  @NotNull
  public static P4kValueOrigin originOf(@Nullable P4kLocalisedText text) {
    return text == null ? P4kValueOrigin.ENCRYPTED : text.origin();
  }
}
