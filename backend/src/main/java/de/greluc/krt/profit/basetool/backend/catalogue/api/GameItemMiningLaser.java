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

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.jetbrains.annotations.Nullable;

/**
 * The values of a mining laser item, from the catalogue's {@code configurations.miningLasers}
 * (REQ-P4K-105); written by the P4K import only, so it has no version column. Every modifier is the
 * change in percent the game applies to the value it names; at least one value is stated.
 */
@Entity
@Table(name = "game_item_mining_laser")
@Getter
@Setter
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class GameItemMiningLaser {

  /** The mining laser item. */
  @Id
  @Column(name = "game_item_id", nullable = false)
  private UUID gameItemId;

  /** The share of its full power, from 0 to 1, the laser can be throttled down to. */
  @Column(name = "throttle_minimum")
  @Nullable
  private Double throttleMinimum;

  /** The change of the rock's instability. */
  @Column(name = "instability")
  @Nullable
  private Double instability;

  /** The change of the optimal charge window's size. */
  @Column(name = "optimal_window_size")
  @Nullable
  private Double optimalWindowSize;

  /** The change of the rate at which the optimal charge window fills. */
  @Column(name = "optimal_window_rate")
  @Nullable
  private Double optimalWindowRate;

  /** The change of the rock's resistance. */
  @Column(name = "resistance")
  @Nullable
  private Double resistance;

  /** The change of the damage a shattering rock deals. */
  @Column(name = "shatter_damage")
  @Nullable
  private Double shatterDamage;

  /** The change of the cluster factor. */
  @Column(name = "cluster_factor")
  @Nullable
  private Double clusterFactor;

  /** The change of the rate at which the catastrophic charge window fills. */
  @Column(name = "catastrophic_window_rate")
  @Nullable
  private Double catastrophicWindowRate;

  /** The share in percent of inert material the ore filter keeps out of the extraction. */
  @Column(name = "inert_filter")
  @Nullable
  private Double inertFilter;

  /** The origin of the values (REQ-P4K-085), {@code null} for a row no APPLY attested. */
  @Enumerated(EnumType.STRING)
  @Column(name = "p4k_value_origin", length = 16)
  @Nullable
  private P4kValueOrigin p4kValueOrigin;
}
