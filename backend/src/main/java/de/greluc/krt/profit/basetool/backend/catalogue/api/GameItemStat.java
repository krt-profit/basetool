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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.jetbrains.annotations.Nullable;

/**
 * The base value of one blueprint stat on a crafted game item, before any ingredient quality
 * applies (REQ-P4K-030). Written by the P4K import for every catalogue item with stats and by the
 * SC Wiki item sync for craftable items where no P4K value exists.
 */
@Entity
@Table(name = "game_item_stat")
@Getter
@Setter
@ToString(exclude = {"gameItem"})
@NoArgsConstructor
public class GameItemStat extends AbstractEntity<UUID> {

  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The game item the value belongs to. */
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "game_item_id", nullable = false)
  private GameItem gameItem;

  /** The blueprint stat the value is for. */
  @Enumerated(EnumType.STRING)
  @Column(name = "property", nullable = false, length = 64)
  private BlueprintStatProperty property;

  /** The base value in the property's {@link BlueprintStatProperty#getUnit() unit}. */
  @Column(name = "base_value", nullable = false)
  private Double baseValue;

  /** Where the base value comes from; a P4K value is never replaced by an SC Wiki one. */
  @Enumerated(EnumType.STRING)
  @Column(name = "source", nullable = false, length = 16)
  private GameItemStatSource source;

  /**
   * The origin of a P4K base value (REQ-P4K-085); {@code null} for an SC Wiki value and for a P4K
   * value the import has not attested.
   */
  @Enumerated(EnumType.STRING)
  @Column(name = "p4k_value_origin", length = 16)
  @Nullable
  private P4kValueOrigin p4kValueOrigin;
}
