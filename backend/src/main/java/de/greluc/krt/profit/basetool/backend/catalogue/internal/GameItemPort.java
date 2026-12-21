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
import de.greluc.krt.profit.basetool.backend.kernel.GameText;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.Nullable;

/**
 * One port an item's definition declares, from the catalogue's {@code configurations.itemPorts}
 * (REQ-P4K-112); written by the P4K import only, so it has no version column. The display names are
 * for the Basetool's own pages, never for the catalogue exchange.
 */
@Entity
@Table(name = "game_item_port")
@IdClass(GameItemPort.Key.class)
@Getter
@Setter
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class GameItemPort {

  /** The item whose definition declares the port. */
  @Id
  @Column(name = "game_item_id", nullable = false)
  private UUID gameItemId;

  /** The {@code componentOrdinal} of the port container that declares the port. */
  @Id
  @Column(nullable = false)
  private int container;

  /** The {@code portOrdinal}, the port's place in its container. */
  @Id
  @Column(nullable = false)
  private int ordinal;

  /** The port name as the catalogue spells it; names can repeat within an item. */
  @Column(nullable = false)
  private String name;

  /** The localisation key of the port's display name, or {@code null}. */
  @Nullable
  @Column(name = "display_name_key")
  private String displayNameKey;

  /** The English display name, a game text, or {@code null}. */
  @Nullable
  @GameText
  @Column(name = "display_name_en", columnDefinition = "text")
  private String displayNameEn;

  /** The German display name, a game text, or {@code null}. */
  @Nullable
  @GameText
  @Column(name = "display_name_de", columnDefinition = "text")
  private String displayNameDe;

  /** The smallest item size the port takes, {@code null} for no lower limit. */
  @Nullable
  @Column(name = "min_size")
  private Integer minSize;

  /** The largest item size the port takes, {@code null} for no upper limit. */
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

  /** The tags the port offers, as the catalogue spells them. */
  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(name = "port_tags", nullable = false, columnDefinition = "text[]")
  private List<String> portTags;

  /** The tags an item must carry to fit the port, as the catalogue spells them. */
  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(name = "required_tags", nullable = false, columnDefinition = "text[]")
  private List<String> requiredTags;

  /** The origin of the port's values (REQ-P4K-085), {@code null} for a row no APPLY attested. */
  @Nullable
  @Enumerated(EnumType.STRING)
  @Column(name = "p4k_value_origin", length = 16)
  private P4kValueOrigin p4kValueOrigin;

  /** The composite key of a row; the item is {@code null} only while JPA fills a new key. */
  @Getter
  @Setter
  @EqualsAndHashCode
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Key implements Serializable {

    @Serial private static final long serialVersionUID = 1L;

    /** The item. */
    @Nullable private UUID gameItemId;

    /** The container's ordinal. */
    private int container;

    /** The port's ordinal in its container. */
    private int ordinal;
  }
}
