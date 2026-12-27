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

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpTunnelSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SurfaceType;
import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import de.greluc.krt.profit.basetool.backend.kernel.GameText;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A node of the game's location tree, imported from the P4K catalogue's {@code starmapObjects}
 * (REQ-P4K-034, ADR-0345): star systems, planets, moons, stations, jump points, Lagrange points and
 * POIs, P4K-only objects included. The P4K import writes every column but the admin's visibility
 * override (REQ-P4K-038) and surface type (REQ-P4K-118); the UEX location tables link to it.
 */
@Entity
@Table(name = "starmap_object")
@Getter
@Setter
@NoArgsConstructor
public class StarmapObject extends AbstractEntity<UUID> implements P4kKeyedRow {

  /** Surrogate primary key, assigned by Hibernate before insert. */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The P4K GUID, the object's identity and unique. */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_uuid", nullable = false, unique = true)
  private UUID p4kUuid;

  /** The Record name without its type. */
  @Column(name = "class_name")
  @Nullable
  private String className;

  /** The record path without {@code .xml}. */
  @Column(name = "record_path", columnDefinition = "TEXT")
  @Nullable
  private String recordPath;

  /** The name of the object's {@code StarMapObjectType}, e.g. {@code Planet} or {@code Outpost}. */
  @Setter(AccessLevel.NONE)
  @Column(name = "type", length = 64)
  @Nullable
  private String type;

  /** The parent object, or {@code null} for a root or a parent the catalogue does not list. */
  @Column(name = "parent_id")
  @Nullable
  private UUID parentId;

  /** The folder of the star system that places the object, e.g. {@code stanton}. */
  @Column(name = "star_system", length = 64)
  @Nullable
  private String starSystem;

  /** The x coordinate in metres in the star system's frame, {@code null} without a position. */
  @Column(name = "position_x")
  @Nullable
  private Double positionX;

  /** The y coordinate in metres in the star system's frame, {@code null} without a position. */
  @Column(name = "position_y")
  @Nullable
  private Double positionY;

  /** The z coordinate in metres in the star system's frame, {@code null} without a position. */
  @Column(name = "position_z")
  @Nullable
  private Double positionZ;

  /** The Record's {@code hideInStarmap}, {@code null} when the Record states none. */
  @Column(name = "hide_in_starmap")
  @Nullable
  private Boolean hideInStarmap;

  /** The English name, a game text of the archive's localisation. */
  @Column(name = "name", columnDefinition = "TEXT")
  @Nullable
  @GameText
  private String name;

  /** The German name, a game text of the archive's localisation. */
  @Column(name = "name_de", columnDefinition = "TEXT")
  @Nullable
  @GameText
  private String nameDe;

  /** The radius in metres a quantum jump must not cross, {@code null} when unstated. */
  @Column(name = "obstruction_radius")
  @Nullable
  private Double obstructionRadius;

  /** The distance in metres at which a quantum jump to the object ends. */
  @Column(name = "arrival_radius")
  @Nullable
  private Double arrivalRadius;

  /** The radius in metres within which the object is the traveller's location. */
  @Column(name = "adoption_radius")
  @Nullable
  private Double adoptionRadius;

  /** Whether objects of this type are quantum-travel destinations, {@code null} when unstated. */
  @Column(name = "quantum_destination")
  @Nullable
  private Boolean quantumDestination;

  /** Whether routing ignores objects of this type as obstacles, {@code null} when unstated. */
  @Column(name = "ignored_as_obstacle")
  @Nullable
  private Boolean ignoredAsObstacle;

  /** Whether the object is closed to quantum travel, {@code null} when unstated. */
  @Column(name = "block_travel")
  @Nullable
  private Boolean blockTravel;

  /** The largest ship the object's jump gate admits (REQ-TRADE-031). */
  @Enumerated(EnumType.STRING)
  @Column(name = "largest_ship_size", length = 4)
  @Nullable
  private JumpTunnelSize largestShipSize;

  /**
   * The game's navigation icon, e.g. {@code LandingZone} or {@code Station} (REQ-MAP-010), {@code
   * null} when unstated.
   */
  @Column(name = "nav_icon")
  @Nullable
  private String navIcon;

  /**
   * The names of the amenities the game lists for the object, in its order; empty for an object
   * without any, {@code null} when the catalogue has not stated them.
   */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "amenities", columnDefinition = "jsonb")
  @Nullable
  private List<String> amenities;

  /** The record of the object's faction, e.g. {@code headhunters}; no name to show. */
  @Column(name = "affiliation")
  @Nullable
  private String affiliation;

  /** The record of the object's jurisdiction, e.g. {@code crusaderindustries}; no name to show. */
  @Column(name = "jurisdiction")
  @Nullable
  private String jurisdiction;

  /** The public English name of the object's jurisdiction, or {@code null}. */
  @Column(name = "jurisdiction_name", columnDefinition = "TEXT")
  @Nullable
  private String jurisdictionName;

  /** The public German name of the object's jurisdiction, or {@code null}. */
  @Column(name = "jurisdiction_name_de", columnDefinition = "TEXT")
  @Nullable
  private String jurisdictionNameDe;

  /** The radius of a celestial body's surface in metres (REQ-MAP-003). */
  @Column(name = "body_radius")
  @Nullable
  private Double bodyRadius;

  /** The English description, a game text. */
  @GameText
  @Column(name = "description", columnDefinition = "TEXT")
  @Nullable
  private String description;

  /** The German description, a game text. */
  @GameText
  @Column(name = "description_de", columnDefinition = "TEXT")
  @Nullable
  private String descriptionDe;

  /** How many storage slots the game registers for the object (REQ-P4K-083), or {@code null}. */
  @Column(name = "storage_slots")
  @Nullable
  private Integer storageSlots;

  /** Whether the game lists the registered storage to the player, {@code null} when unstated. */
  @Column(name = "storage_visible_to_player")
  @Nullable
  private Boolean storageVisibleToPlayer;

  /** Whether the registered storage is a lawful one, {@code null} when unstated. */
  @Column(name = "storage_lawful")
  @Nullable
  private Boolean storageLawful;

  /** Whether the registered storage holds impounded goods, {@code null} when unstated. */
  @Column(name = "storage_impound_location")
  @Nullable
  private Boolean storageImpoundLocation;

  /** The object whose storage this one uses (REQ-P4K-083), or {@code null}. */
  @Column(name = "storage_inventory_id")
  @Nullable
  private UUID storageInventoryId;

  /** The origins of the values the P4K import attested in this row's columns (REQ-P4K-085). */
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "p4k_value_origins", columnDefinition = "jsonb", nullable = false)
  @NotNull
  private P4kValueOrigins p4kValueOrigins = P4kValueOrigins.NONE;

  /** An admin's explicit visibility, winning over the rule (REQ-P4K-038), or {@code null}. */
  @Enumerated(EnumType.STRING)
  @Column(name = "visibility_override", length = 8)
  @Nullable
  private StarmapVisibilityOverride visibilityOverride;

  /** How the starmap draws the planet or moon, set by an admin (REQ-P4K-118), or {@code null}. */
  @Enumerated(EnumType.STRING)
  @Column(name = "surface_type", length = 16)
  @Nullable
  private SurfaceType surfaceType;

  /** The time of the last P4K match. */
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_synced_at")
  private Instant p4kSyncedAt;

  /** The P4K import run that last matched the object (REQ-P4K-005), or {@code null}. */
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_seen_run_id")
  @Nullable
  private UUID p4kSeenRunId;

  /**
   * When the sweep found the object gone from a complete catalogue (REQ-P4K-011), or {@code null}.
   */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_deleted_at")
  @Nullable
  private Instant p4kDeletedAt;

  /** When an admin hid the object through a review case (REQ-P4K-016), or {@code null}. */
  @Getter(onMethod_ = @__(@Override))
  @Setter(onMethod_ = @__(@Override))
  @Column(name = "p4k_hidden_at")
  @Nullable
  private Instant p4kHiddenAt;

  /**
   * Sets the object's type; an object that is no planet or moon any more loses its surface type,
   * which the database allows on no other object (REQ-P4K-118).
   *
   * @param type the name of the {@code StarMapObjectType}, or {@code null}
   */
  public void setType(@Nullable String type) {
    this.type = type;
    if (!SurfaceType.fits(type)) {
      surfaceType = null;
    }
  }

  /**
   * Whether the catalogue placed the object, so it has a position.
   *
   * @return {@code true} when all three coordinates are set
   */
  public boolean hasPosition() {
    return positionX != null && positionY != null && positionZ != null;
  }

  /**
   * Returns the position in the star system's frame.
   *
   * @return the position, or {@code null} without one or with a coordinate that is no finite number
   */
  @Nullable
  StarmapPosition position() {
    return isFinite(positionX) && isFinite(positionY) && isFinite(positionZ)
        ? new StarmapPosition(positionX, positionY, positionZ)
        : null;
  }

  @Contract("null -> false")
  private static boolean isFinite(@Nullable Double coordinate) {
    return coordinate != null && Double.isFinite(coordinate);
  }
}
