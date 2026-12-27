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

package de.greluc.krt.profit.basetool.backend.sharing.internal;

import de.greluc.krt.profit.basetool.backend.sharing.api.OpenedShare;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;

/**
 * One running share (REQ-TRADE-088). Rows are written by {@link ShareRepository}'s statements only,
 * because two requests may share one target at the same time.
 */
@Entity
@Table(name = "share_code")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Share {

  @Id private UUID id;

  @Column(nullable = false, updatable = false, length = ShareCode.LENGTH)
  private String code;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, updatable = false, length = 20)
  private ShareKind kind;

  @Column(name = "target_id", nullable = false, updatable = false)
  private UUID targetId;

  @Column(name = "owner_id", nullable = false, updatable = false)
  private UUID ownerId;

  /**
   * Reads the row as the code and what it opens.
   *
   * @return the code with its target
   */
  @NotNull
  OpenedShare opened() {
    return new OpenedShare(new ShareCode(code), new ShareTarget(kind, targetId));
  }

  /**
   * Returns the id, which no other share of the target ever has.
   *
   * @return the id
   */
  @NotNull
  UUID shareId() {
    return id;
  }
}
