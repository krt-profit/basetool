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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the catalogue states about a factory part of a player ship or of an item mounted on one that
 * has no {@code game_item} (REQ-P4K-123), written by the P4K import only. Two rows are equal when
 * they state the same.
 */
@Entity
@Table(name = "loadout_factory_part")
@Getter
@ToString
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
class LoadoutFactoryPartRow {

  /** The part's GUID in the game files. */
  @Id
  @Column(name = "item_guid", nullable = false)
  private UUID itemGuid;

  /** Whether the export defines the part or only mounts it. */
  @Column(nullable = false)
  private boolean defined;

  /** The part's type, or {@code null}. */
  @Nullable
  @Column(name = "p4k_type")
  private String type;

  /** The part's subtype, or {@code null}. */
  @Nullable
  @Column(name = "p4k_sub_type")
  private String subType;

  /** The part's size, or {@code null}. */
  @Nullable
  @Column(name = "p4k_size")
  private Integer size;

  /** The values the calculator reads, none for a part that is not defined. */
  @NotNull
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "part_values", nullable = false, columnDefinition = "jsonb")
  private LoadoutItemValues partValues;

  /**
   * The strictest origin of the type, the size and the values, or {@code null} while unattested
   * (REQ-P4K-085).
   */
  @Nullable
  @Enumerated(EnumType.STRING)
  @Column(name = "p4k_value_origin", length = 16)
  private P4kValueOrigin p4kValueOrigin;
}
