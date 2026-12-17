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
import jakarta.persistence.Table;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.Nullable;

/**
 * The tags of an item's attachment, from the catalogue's {@code definitions.items} (REQ-P4K-102);
 * written by the P4K import only, so it has no version column.
 */
@Entity
@Table(name = "game_item_tags")
@Getter
@Setter
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class GameItemTags {

  /** The item. */
  @Id
  @Column(name = "game_item_id", nullable = false)
  private UUID gameItemId;

  /** The tags the item carries, as the catalogue spells them, which hold a port's required tags. */
  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(nullable = false, columnDefinition = "text[]")
  private List<String> tags;

  /** The tags the item requires, as the catalogue spells them, which a port's tags must hold. */
  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(name = "required_tags", nullable = false, columnDefinition = "text[]")
  private List<String> requiredTags;

  /** The origin of the tags (REQ-P4K-085), {@code null} for a row no APPLY attested. */
  @Enumerated(EnumType.STRING)
  @Column(name = "p4k_value_origin", length = 16)
  @Nullable
  private P4kValueOrigin p4kValueOrigin;
}
