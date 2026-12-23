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
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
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
 * One item fact of a game item, written by the P4K import only (REQ-P4K-111); a fact without a
 * finite value in the catalogue has no row.
 */
@Entity
@Table(name = "game_item_fact")
@Getter
@Setter
@ToString(exclude = {"gameItem"})
@NoArgsConstructor
public class GameItemFactValue extends AbstractEntity<UUID> {

  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The game item the value belongs to. */
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "game_item_id", nullable = false)
  private GameItem gameItem;

  /** The fact the value is for. */
  @Enumerated(EnumType.STRING)
  @Column(name = "fact", nullable = false, length = 64)
  private GameItemFact fact;

  /** The value in the fact's {@link GameItemFact#getUnit() unit}. */
  @Column(name = "fact_value", nullable = false)
  private Double factValue;

  /**
   * The origin of the rows the value is read from, or {@code null} while unattested (REQ-P4K-085).
   */
  @Nullable
  @Enumerated(EnumType.STRING)
  @Column(name = "p4k_value_origin", length = 16)
  private P4kValueOrigin p4kValueOrigin;
}
