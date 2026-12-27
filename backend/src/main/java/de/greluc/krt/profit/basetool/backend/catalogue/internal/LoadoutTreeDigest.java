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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoPurpose;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortEditability;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortVisibility;
import de.greluc.krt.profit.basetool.backend.kernel.CanonicalDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Computes the digest of a loadout port tree as the P4K import writes it (REQ-P4K-040,
 * REQ-P4K-101): the {@link CanonicalDigest} of every stored value of every port in write order,
 * with each parent named by its place in that order, so neither the random row ids nor the tree's
 * owner enter it.
 */
final class LoadoutTreeDigest {

  /** The place a top-level port names as its parent. */
  private static final int NO_PARENT = -1;

  private LoadoutTreeDigest() {}

  /**
   * Computes the digest of a tree, a ship type's or an item's.
   *
   * @param ports the tree's ports in write order, every parent before its children
   * @return the 32-byte SHA-256 digest
   * @throws IllegalArgumentException when a port's parent does not precede it
   */
  static byte @NotNull [] of(@NotNull List<? extends LoadoutPortColumns> ports) {
    List<NamedPort> digested = new ArrayList<>(ports.size());
    Map<UUID, Integer> placeById = HashMap.newHashMap(ports.size());
    for (int place = 0; place < ports.size(); place++) {
      LoadoutPortColumns port = ports.get(place);
      digested.add(
          new NamedPort(
              DigestedPort.of(port, parentPlace(port.getParentId(), placeById)),
              port.getDisplayNameEn(),
              port.getDisplayNameDe()));
      placeById.put(port.getId(), place);
    }
    return CanonicalDigest.of(digested);
  }

  /**
   * Returns the place of a port's parent in write order.
   *
   * @param parentId the parent port, or {@code null} for a top-level port
   * @param placeById the places of the ports already digested
   * @return the parent's place, {@link #NO_PARENT} for a top-level port
   * @throws IllegalArgumentException when the parent has not been digested yet
   */
  private static int parentPlace(@Nullable UUID parentId, @NotNull Map<UUID, Integer> placeById) {
    if (parentId == null) {
      return NO_PARENT;
    }
    Integer place = placeById.get(parentId);
    if (place == null) {
      throw new IllegalArgumentException("A loadout port's parent must precede it");
    }
    return place;
  }

  /**
   * Every stored value of a port except its row id, its owner and its display names, its parent by
   * place. Public, so {@link CanonicalDigest} can read its components.
   *
   * @param parentPlace the place of its parent, {@link #NO_PARENT} for a top-level port
   * @param position the place among its siblings
   * @param name the port name
   * @param minSize the smallest item size it takes, or {@code null}
   * @param maxSize the largest item size it takes, or {@code null}
   * @param types the item types it takes
   * @param flags the port flags
   * @param mountEditability what the flags say about swapping its item, or {@code null}
   * @param mountSwapOnly whether it takes an item only in exchange, or {@code null}
   * @param visibility whether the game shows it, or {@code null}
   * @param visibilityOrigin the origin of the visibility, or {@code null}
   * @param portTags the tags it offers
   * @param requiredTags the tags an item must carry
   * @param displayNameKey the localisation key of its name, or {@code null}
   * @param source where its default item comes from, or {@code null}
   * @param itemGuid the default item's GUID, or {@code null}
   * @param itemUnresolved whether the export could not resolve the default item
   * @param gameItemId the default item's row, or {@code null}
   * @param origin the origin of its values, or {@code null} when not attested
   * @param cargoPurpose what its default cargo grid is used for, or {@code null}
   * @param cargoPurposeOrigin the origin of the purpose, or {@code null}
   */
  public record DigestedPort(
      int parentPlace,
      int position,
      @NotNull String name,
      @Nullable Integer minSize,
      @Nullable Integer maxSize,
      @NotNull List<String> types,
      @NotNull List<String> flags,
      @Nullable P4kPortEditability mountEditability,
      @Nullable Boolean mountSwapOnly,
      @Nullable P4kPortVisibility visibility,
      @Nullable P4kValueOrigin visibilityOrigin,
      @NotNull List<String> portTags,
      @NotNull List<String> requiredTags,
      @Nullable String displayNameKey,
      @Nullable LoadoutPortSource source,
      @Nullable UUID itemGuid,
      boolean itemUnresolved,
      @Nullable UUID gameItemId,
      @Nullable P4kValueOrigin origin,
      @Nullable CargoPurpose cargoPurpose,
      @Nullable P4kValueOrigin cargoPurposeOrigin) {

    /**
     * Takes the digested values of one port.
     *
     * @param port the port
     * @param parentPlace the place of its parent, {@link #NO_PARENT} for a top-level port
     * @return the port's digested values
     */
    static @NotNull DigestedPort of(@NotNull LoadoutPortColumns port, int parentPlace) {
      return new DigestedPort(
          parentPlace,
          port.getPosition(),
          port.getName(),
          port.getMinSize(),
          port.getMaxSize(),
          port.getTypes(),
          port.getFlags(),
          port.getMountEditability(),
          port.getMountSwapOnly(),
          port.getVisibility(),
          port.getVisibilityValueOrigin(),
          port.getPortTags(),
          port.getRequiredTags(),
          port.getDisplayNameKey(),
          port.getSource(),
          port.getItemGuid(),
          port.isItemUnresolved(),
          port.getGameItemId(),
          port.getP4kValueOrigin(),
          port.getCargoPurpose(),
          port.getCargoPurposeValueOrigin());
    }
  }

  /**
   * The digested values of a port: the values below and the display names. Public, so {@link
   * CanonicalDigest} can read its components.
   *
   * @param values the values every stored port has
   * @param displayNameEn the English display name, or {@code null}
   * @param displayNameDe the German display name, or {@code null}
   */
  public record NamedPort(
      @NotNull DigestedPort values,
      @Nullable String displayNameEn,
      @Nullable String displayNameDe) {}
}
