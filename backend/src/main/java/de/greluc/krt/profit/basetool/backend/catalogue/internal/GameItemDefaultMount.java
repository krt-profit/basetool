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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serial;
import java.io.Serializable;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.jetbrains.annotations.Nullable;

/**
 * The default mounts of an item on one vehicle, from the catalogue's {@code
 * items[].defaultMountEditability.byVehicle[]} (REQ-P4K-084); written by the P4K import only, so it
 * has no version column.
 */
@Entity
@Table(name = "game_item_default_mount")
@IdClass(GameItemDefaultMount.Key.class)
@Getter
@Setter
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class GameItemDefaultMount {

  /** The item the vehicle's default loadout mounts. */
  @Id
  @Column(name = "game_item_id", nullable = false)
  private UUID gameItemId;

  /** The vehicle's P4K GUID, the {@code p4kUuid} of an imported ship type. */
  @Id
  @Column(name = "vehicle_guid", nullable = false)
  private UUID vehicleGuid;

  /** The mounts on a port flagged editable, so a player can take the item off. */
  @Column(name = "editable_mounts", nullable = false)
  private int editableMounts;

  /** The mounts on a port flagged uneditable. */
  @Column(name = "fixed_mounts", nullable = false)
  private int fixedMounts;

  /** The origin of the row's values (REQ-P4K-085), {@code null} for a row no APPLY attested. */
  @Enumerated(EnumType.STRING)
  @Column(name = "p4k_value_origin", length = 16)
  @Nullable
  private P4kValueOrigin p4kValueOrigin;

  /** The composite key of a row; both halves are {@code null} only while JPA fills a new key. */
  @Getter
  @Setter
  @EqualsAndHashCode
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Key implements Serializable {

    @Serial private static final long serialVersionUID = 1L;

    /** The item. */
    @Nullable private UUID gameItemId;

    /** The vehicle's P4K GUID. */
    @Nullable private UUID vehicleGuid;
  }
}
