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

import jakarta.validation.Valid;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The port definitions of one item (REQ-P4K-112). A reading with an unreadable value is unknown: it
 * states nothing about the item's ports, so the import keeps what it stored.
 *
 * @param ports the ports in the order of container and ordinal; an unknown reading lists a port
 *     with what could be read of it, so a correction finds each at its index, and none at all when
 *     a port's place or name could not be read
 * @param unreadable the fields of the catalogue the import could not read, empty for a known
 *     reading
 */
public record P4kItemPorts(
    @NotNull @Unmodifiable List<@Valid P4kItemPort> ports,
    @NotNull @Unmodifiable Set<String> unreadable) {

  /** The field of the catalogue an unreadable value is reported under. */
  public static final String FIELD = "itemPorts";

  /** Copies the ports and the unreadable fields. */
  public P4kItemPorts {
    ports = List.copyOf(ports);
    unreadable = Set.copyOf(unreadable);
  }

  /**
   * Tells whether every value of the reading was read.
   *
   * @return {@code true} when no field was unreadable
   */
  public boolean isKnown() {
    return unreadable.isEmpty();
  }
}
