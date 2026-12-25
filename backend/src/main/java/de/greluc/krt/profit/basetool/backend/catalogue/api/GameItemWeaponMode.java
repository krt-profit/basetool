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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.Nullable;

/**
 * The base damage and fire rate of one fire mode and ammunition of a weapon, before any ingredient
 * quality applies (REQ-P4K-030, ADR-0449): a projectile's damage per pellet and fire rate, a beam's
 * damage per second and damage ranges, or a tool beam's rates. Written by the P4K import only; a
 * value the catalogue does not state for the mode is {@code null}.
 */
@Entity
@Table(name = "game_item_weapon_mode")
@Getter
@Setter
@ToString(exclude = {"gameItem"})
@NoArgsConstructor
public class GameItemWeaponMode extends AbstractEntity<UUID> {

  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The weapon the entry belongs to. */
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "game_item_id", nullable = false)
  private GameItem gameItem;

  /** The entry's place in the weapon's list, counted from zero. */
  @Column(name = "position", nullable = false)
  private int position;

  /** The fire mode's slot in the weapon's fire actions, counted from zero. */
  @Column(name = "mode_index", nullable = false)
  private int modeIndex;

  /** The kind of the fire mode. */
  @Enumerated(EnumType.STRING)
  @Column(name = "mode_kind", nullable = false, length = 16)
  private WeaponFireModeKind modeKind;

  /** The role of the ammunition the entry fires, or {@code null} when the catalogue names none. */
  @Nullable
  @Enumerated(EnumType.STRING)
  @Column(name = "ammunition_role", length = 16)
  private WeaponAmmunitionRole ammunitionRole;

  /** The projectiles one discharge fires, or {@code null} when unstated. */
  @Nullable
  @Column(name = "pellets")
  private Integer pellets;

  /** The damage of one projectile summed over its damage types, or {@code null} when unstated. */
  @Nullable
  @Column(name = "damage_per_pellet")
  private Double damagePerPellet;

  /** The discharges per minute, or {@code null} when unstated. */
  @Nullable
  @Column(name = "fire_rate")
  private Double fireRate;

  /**
   * The metres a projectile flies before it expires, its speed times its lifetime, or {@code null}
   * when unstated.
   */
  @Nullable
  @Column(name = "flight_distance")
  private Double flightDistance;

  /**
   * The damage per second of a beam summed over its damage types, or {@code null} when unstated.
   */
  @Nullable
  @Column(name = "damage_per_second")
  private Double damagePerSecond;

  /** The distance in metres up to which a beam deals its full damage, or {@code null}. */
  @Nullable
  @Column(name = "full_damage_range")
  private Double fullDamageRange;

  /** The distance in metres from which a beam deals no damage, or {@code null}. */
  @Nullable
  @Column(name = "zero_damage_range")
  private Double zeroDamageRange;

  /** A salvage or repair beam's highest health repair rate, or {@code null}. */
  @Nullable
  @Column(name = "health_repair_rate")
  private Double healthRepairRate;

  /** A salvage or repair beam's highest damage-map repair rate, or {@code null}. */
  @Nullable
  @Column(name = "damage_map_repair_rate")
  private Double damageMapRepairRate;

  /** A salvage or repair beam's material efficiency, or {@code null}. */
  @Nullable
  @Column(name = "material_efficiency")
  private Double materialEfficiency;

  /** A healing beam's dose rate in thousandths of an SCU per second, or {@code null}. */
  @Nullable
  @Column(name = "healing_dose_rate")
  private Double healingDoseRate;

  /** A gathering beam's collection rate, or {@code null}. */
  @Nullable
  @Column(name = "collection_rate")
  private Double collectionRate;

  /** What the entry states besides its base values (REQ-P4K-119), or {@code null} for nothing. */
  @Nullable
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "details", columnDefinition = "jsonb")
  private WeaponModeDetails details;

  /**
   * The origin of the entry's values, that of the item's stats, or {@code null} while unattested
   * (REQ-P4K-085).
   */
  @Nullable
  @Enumerated(EnumType.STRING)
  @Column(name = "p4k_value_origin", length = 16)
  private P4kValueOrigin p4kValueOrigin;
}
