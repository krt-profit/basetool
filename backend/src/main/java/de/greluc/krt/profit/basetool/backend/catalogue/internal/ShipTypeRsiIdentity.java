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

import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One RSI identity of a ship type (REQ-P4K-086): RSI's Ship Matrix id, unique across types, with
 * its store slug and short store name. Only the P4K import writes it; a ship-type merge moves it to
 * the surviving type.
 */
@Entity
@Table(name = "ship_type_rsi_identity")
@Getter
@Setter
@NoArgsConstructor
public class ShipTypeRsiIdentity extends AbstractEntity<UUID> {

  /** The row id. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The ship type holding the identity. */
  @Column(name = "ship_type_id", nullable = false)
  @NotNull
  private UUID shipTypeId;

  /** RSI's Ship Matrix id. */
  @Column(name = "rsi_id", nullable = false, unique = true)
  private int rsiId;

  /** RSI's store slug, or {@code null} when the source gave none. */
  @Column(name = "slug", length = 200)
  @Nullable
  private String slug;

  /** RSI's short store name, or {@code null} when the source gave none. */
  @Column(name = "store_name", length = 200)
  @Nullable
  private String storeName;

  /** The source that last wrote the identity. */
  @Enumerated(EnumType.STRING)
  @Column(name = "source", nullable = false, length = 16)
  @NotNull
  private RsiIdentitySource source;
}
