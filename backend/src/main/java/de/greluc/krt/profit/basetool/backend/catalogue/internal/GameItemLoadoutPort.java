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

import de.greluc.krt.profit.basetool.backend.kernel.GameText;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.jetbrains.annotations.Nullable;

/**
 * One port of an item's own default loadout, the P4K's port tree of an item root (REQ-P4K-101),
 * with the port's display name in English and German.
 */
@Entity
@Table(name = "game_item_loadout_port")
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class GameItemLoadoutPort extends LoadoutPortColumns {

  /** The item whose own default the tree describes. */
  @Column(name = "owner_item_id", nullable = false)
  private UUID ownerItemId;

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
}
