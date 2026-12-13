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

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Computes the SHA-256 digest of a ship type's loadout port tree as the P4K import writes it
 * (REQ-P4K-040): every stored value of every port in write order, with each parent named by its
 * place in that order, so neither the random row ids nor the ship type enter it.
 *
 * <p>A value that may be absent carries a presence marker, and every text and list its length, so
 * no two different trees share an encoding.
 */
final class LoadoutTreeDigest {

  /** The place a top-level port names as its parent. */
  private static final int NO_PARENT = -1;

  /** Marks an absent value. */
  private static final byte ABSENT = 0;

  /** Marks a present value ahead of its bytes. */
  private static final byte PRESENT = 1;

  /** The digest the encoding feeds. */
  private final MessageDigest sha256 = sha256();

  /** The big-endian bytes of the number written last. */
  private final ByteBuffer number = ByteBuffer.allocate(Long.BYTES);

  /** Starts an empty encoding. */
  private LoadoutTreeDigest() {}

  /**
   * Computes the digest of a tree.
   *
   * @param ports the tree's ports in write order, every parent before its children
   * @return the 32-byte SHA-256 digest
   * @throws IllegalArgumentException when a port's parent does not precede it
   */
  static byte @NotNull [] of(@NotNull List<ShipTypeLoadoutPort> ports) {
    LoadoutTreeDigest tree = new LoadoutTreeDigest();
    Map<UUID, Integer> placeById = new HashMap<>();
    for (int place = 0; place < ports.size(); place++) {
      ShipTypeLoadoutPort port = ports.get(place);
      tree.port(port, parentPlace(port.getParentId(), placeById));
      placeById.put(port.getId(), place);
    }
    return tree.sha256.digest();
  }

  /**
   * Returns the place of a port's parent in write order.
   *
   * @param parentId the parent port, or {@code null} for a top-level port
   * @param placeById the places of the ports already encoded
   * @return the parent's place, {@link #NO_PARENT} for a top-level port
   * @throws IllegalArgumentException when the parent has not been encoded yet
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
   * Encodes every stored value of one port except its row id and ship type.
   *
   * @param port the port
   * @param parentPlace the place of its parent, {@link #NO_PARENT} for a top-level port
   */
  private void port(@NotNull ShipTypeLoadoutPort port, int parentPlace) {
    integer(parentPlace);
    integer(port.getPosition());
    text(port.getName());
    optionalInteger(port.getMinSize());
    optionalInteger(port.getMaxSize());
    texts(port.getTypes());
    texts(port.getFlags());
    texts(port.getRequiredTags());
    optionalText(port.getDisplayNameKey());
    ShipLoadoutPortSource source = port.getSource();
    optionalText(source == null ? null : source.name());
    optionalId(port.getItemGuid());
    optionalId(port.getGameItemId());
  }

  /**
   * Encodes a number as four big-endian bytes.
   *
   * @param value the number
   */
  private void integer(int value) {
    number.clear();
    number.putInt(value);
    sha256.update(number.array(), 0, Integer.BYTES);
  }

  /**
   * Encodes a number as eight big-endian bytes.
   *
   * @param value the number
   */
  private void longInteger(long value) {
    number.clear();
    number.putLong(value);
    sha256.update(number.array(), 0, Long.BYTES);
  }

  /**
   * Encodes a number that may be absent.
   *
   * @param value the number, or {@code null}
   */
  private void optionalInteger(@Nullable Integer value) {
    if (value == null) {
      sha256.update(ABSENT);
    } else {
      sha256.update(PRESENT);
      integer(value);
    }
  }

  /**
   * Encodes a text as its UTF-8 length and bytes.
   *
   * @param value the text
   */
  private void text(@NotNull String value) {
    byte[] utf8 = value.getBytes(StandardCharsets.UTF_8);
    integer(utf8.length);
    sha256.update(utf8);
  }

  /**
   * Encodes a text that may be absent.
   *
   * @param value the text, or {@code null}
   */
  private void optionalText(@Nullable String value) {
    if (value == null) {
      sha256.update(ABSENT);
    } else {
      sha256.update(PRESENT);
      text(value);
    }
  }

  /**
   * Encodes a list of texts as its size and its texts in order.
   *
   * @param values the texts
   */
  private void texts(@NotNull List<String> values) {
    integer(values.size());
    values.forEach(this::text);
  }

  /**
   * Encodes an id that may be absent.
   *
   * @param value the id, or {@code null}
   */
  private void optionalId(@Nullable UUID value) {
    if (value == null) {
      sha256.update(ABSENT);
    } else {
      sha256.update(PRESENT);
      longInteger(value.getMostSignificantBits());
      longInteger(value.getLeastSignificantBits());
    }
  }

  /**
   * Returns a fresh SHA-256 digest.
   *
   * @return the digest
   * @throws IllegalStateException when the platform lacks SHA-256, which every Java platform
   *     provides
   */
  @NotNull
  private static MessageDigest sha256() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is not available", e);
    }
  }
}
