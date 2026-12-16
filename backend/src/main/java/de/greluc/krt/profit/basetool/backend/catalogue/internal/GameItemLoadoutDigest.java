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

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * The digest of the port tree the P4K import last wrote for an item (REQ-P4K-101), {@link
 * LoadoutTreeDigest}: an APPLY rewrites the tree only when the digest of the tree it reads differs
 * or none is stored. An item merge that repoints a tree's ports removes the tree's digest.
 */
@Entity
@Table(name = "game_item_loadout_digest")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class GameItemLoadoutDigest {

  /** The item whose tree the digest describes. */
  @Id
  @Column(name = "game_item_id", nullable = false, updatable = false)
  private UUID gameItemId;

  /** The 32-byte SHA-256 digest; written only, compared through a stored-digest read. */
  @Getter(AccessLevel.NONE)
  @Column(nullable = false)
  private byte[] digest;
}
