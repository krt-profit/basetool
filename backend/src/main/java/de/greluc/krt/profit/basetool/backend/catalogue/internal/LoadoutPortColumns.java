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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoPurpose;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortEditability;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortVisibility;
import de.greluc.krt.profit.basetool.backend.kernel.GameText;
import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.Nullable;

/**
 * The columns every stored port of a P4K port tree has, whether the tree is a ship type's default
 * loadout or an item's (REQ-P4K-040, REQ-P4K-101): a fact of the game data, written by the P4K
 * import only, so it has no version column. A subclass adds the column of the tree's owner.
 */
@MappedSuperclass
@Getter
@Setter
@ToString
public abstract class LoadoutPortColumns {

  /** The row id, assigned by the import so nested ports can reference their parent. */
  @Id private UUID id;

  /** The port whose attachment carries this one, {@code null} for a top-level port. */
  @Nullable
  @Column(name = "parent_id")
  private UUID parentId;

  /** The place among its siblings, in catalogue order from 0. */
  @Column(nullable = false)
  private int position;

  /** The port name as the catalogue spells it. */
  @Column(nullable = false)
  private String name;

  /** The smallest item size the port takes, {@code null} when the game data gives none. */
  @Nullable
  @Column(name = "min_size")
  private Integer minSize;

  /** The largest item size the port takes, {@code null} when the game data gives none. */
  @Nullable
  @Column(name = "max_size")
  private Integer maxSize;

  /** The item types the port takes, each {@code Type} or {@code Type.SubType}, in stored order. */
  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(nullable = false, columnDefinition = "text[]")
  private List<String> types;

  /** The port's flags without a leading {@code $}. */
  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(nullable = false, columnDefinition = "text[]")
  private List<String> flags;

  /**
   * What the flags say about swapping the port's item by hand, {@code null} when the catalogue
   * states no flags or a value the import does not know.
   */
  @Nullable
  @Enumerated(EnumType.STRING)
  @Column(name = "mount_editability", length = 16)
  private P4kPortEditability mountEditability;

  /** Whether the port takes another item only in exchange, {@code null} when not stated. */
  @Nullable
  @Column(name = "mount_swap_only")
  private Boolean mountSwapOnly;

  /**
   * Whether the game shows the port, {@code null} when the catalogue does not state it or gives a
   * value the import does not know.
   */
  @Nullable
  @Enumerated(EnumType.STRING)
  @Column(length = 16)
  private P4kPortVisibility visibility;

  /** The origin of {@link #getVisibility()} (REQ-P4K-085), {@code null} without a visibility. */
  @Nullable
  @Enumerated(EnumType.STRING)
  @Column(name = "visibility_value_origin", length = 16)
  private P4kValueOrigin visibilityValueOrigin;

  /**
   * The tags the port offers as the catalogue spells them, which an item's required tags must be
   * among (REQ-P4K-102).
   */
  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(name = "port_tags", nullable = false, columnDefinition = "text[]")
  private List<String> portTags;

  /** The tags an item must carry to fit the port, as the catalogue spells them. */
  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(name = "required_tags", nullable = false, columnDefinition = "text[]")
  private List<String> requiredTags;

  /** The localisation key of the port's display name, kept as a key, or {@code null}. */
  @Nullable
  @Column(name = "display_name_key")
  private String displayNameKey;

  /** The English display name of {@link #getDisplayNameKey()}, a game text, or {@code null}. */
  @Nullable
  @GameText
  @Column(name = "display_name_en", columnDefinition = "text")
  private String displayNameEn;

  /** The German display name of {@link #getDisplayNameKey()}, a game text, or {@code null}. */
  @Nullable
  @GameText
  @Column(name = "display_name_de", columnDefinition = "text")
  private String displayNameDe;

  /** Where the attachment comes from; {@code null} for a value the import does not know. */
  @Nullable
  @Enumerated(EnumType.STRING)
  @Column(length = 16)
  private LoadoutPortSource source;

  /** The GUID of the entity the port holds by default, {@code null} for an empty port. */
  @Nullable
  @Column(name = "item_guid")
  private UUID itemGuid;

  /** Whether the export names a default item for which it found no GUID. */
  @Column(name = "item_unresolved", nullable = false)
  private boolean itemUnresolved;

  /** The item row {@link #itemGuid} resolves to, {@code null} when there is none. */
  @Nullable
  @Column(name = "game_item_id")
  private UUID gameItemId;

  /**
   * The strictest origin of the port's stored values but its visibility (REQ-P4K-085); {@code null}
   * for a port the import has not attested.
   */
  @Nullable
  @Enumerated(EnumType.STRING)
  @Column(name = "p4k_value_origin", length = 16)
  private P4kValueOrigin p4kValueOrigin;

  /**
   * Returns what the port's default cargo grid is used for.
   *
   * @return the purpose; {@code null} when it is unknown, for a port without a cargo grid and for
   *     every port of an item's own tree
   */
  @Nullable
  public CargoPurpose getCargoPurpose() {
    return null;
  }

  /**
   * Returns the origin of {@link #getCargoPurpose()} (REQ-P4K-085).
   *
   * @return the origin, or {@code null} for no purpose and one the last import did not confirm
   */
  @Nullable
  public P4kValueOrigin getCargoPurposeValueOrigin() {
    return null;
  }
}
