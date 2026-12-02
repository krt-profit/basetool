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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import java.util.Map;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.util.StringUtils;

/** Refuses exact-name reconciliation when catalogue facts identify incompatible item variants. */
public final class ItemIdentityCompatibility {

  /** The game-row kind of an item UEX files under another kind, by UEX's kind (REQ-DATA-044). */
  private static final Map<GameItemKind, GameItemKind> GAME_KIND_OF_UEX_KIND =
      Map.of(
          GameItemKind.CLOTHING, GameItemKind.ARMOR,
          GameItemKind.VEHICLE_WEAPON, GameItemKind.VEHICLE_ITEM);

  private ItemIdentityCompatibility() {}

  /**
   * Verifies that the known kind, manufacturer and engine class do not contradict the source.
   *
   * @param candidate existing item
   * @param kind source item kind
   * @param manufacturer resolved source manufacturer
   * @param className source engine class
   * @return whether every known discriminating fact agrees
   */
  static boolean matches(
      @NotNull GameItem candidate,
      @NotNull GameItemKind kind,
      @Nullable Manufacturer manufacturer,
      @Nullable String className) {
    return kindsAgree(candidate.getKind(), kind)
        && manufacturersAgree(candidate.getManufacturer(), manufacturer)
        && classNamesAgree(candidate.getClassName(), className);
  }

  /**
   * Verifies that a UEX listing's facts do not contradict a game row's, for a merge by name
   * (REQ-DATA-044). Beyond {@link #matches}: UEX's {@code CLOTHING} agrees with the game row's
   * {@code ARMOR} and UEX's {@code VEHICLE_WEAPON} with {@code VEHICLE_ITEM}; no UEX manufacturer
   * contradicts a game row whose manufacturer comes from the game files; and the placeholder
   * manufacturer "Unknown" on either side counts as none.
   *
   * @param gameRow the game row
   * @param uexKind the kind the listing's UEX category derives
   * @param uexManufacturer the manufacturer the listing's UEX company resolves to
   * @param uexClassName the listing's engine class
   * @return whether every known discriminating fact agrees
   */
  static boolean matchesUexListing(
      @NotNull GameItem gameRow,
      @NotNull GameItemKind uexKind,
      @Nullable Manufacturer uexManufacturer,
      @Nullable String uexClassName) {
    return (kindsAgree(gameRow.getKind(), uexKind)
            || GAME_KIND_OF_UEX_KIND.get(uexKind) == gameRow.getKind())
        && uexManufacturerAgrees(gameRow, uexManufacturer)
        && classNamesAgree(gameRow.getClassName(), uexClassName);
  }

  private static boolean kindsAgree(@NotNull GameItemKind first, @NotNull GameItemKind second) {
    return first == GameItemKind.GENERIC || second == GameItemKind.GENERIC || first == second;
  }

  private static boolean manufacturersAgree(
      @Nullable Manufacturer first, @Nullable Manufacturer second) {
    return first == null || second == null || Objects.equals(first.getId(), second.getId());
  }

  /**
   * Tells whether a UEX manufacturer leaves a game row's manufacturer uncontradicted; the
   * placeholder check runs last, since it loads a lazy manufacturer.
   *
   * @param gameRow the game row
   * @param uexManufacturer the manufacturer the listing's UEX company resolves to
   * @return whether the manufacturers agree
   */
  private static boolean uexManufacturerAgrees(
      @NotNull GameItem gameRow, @Nullable Manufacturer uexManufacturer) {
    Manufacturer own = gameRow.getManufacturer();
    return gameRow.getP4kManufacturer() != null
        || manufacturersAgree(own, uexManufacturer)
        || GameItemManufacturerPrecedence.isPlaceholder(own)
        || GameItemManufacturerPrecedence.isPlaceholder(uexManufacturer);
  }

  private static boolean classNamesAgree(@Nullable String first, @Nullable String second) {
    return !StringUtils.hasText(first)
        || !StringUtils.hasText(second)
        || first.equalsIgnoreCase(second);
  }
}
