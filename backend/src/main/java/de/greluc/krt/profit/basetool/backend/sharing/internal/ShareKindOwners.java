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

import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKindOwner;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Finds the module that owns the shared things of a kind. */
@Component
class ShareKindOwners {

  private final Map<ShareKind, ShareKindOwner> owners;

  /**
   * Collects the owners.
   *
   * @param owners the modules that own the shared things, at most one per kind
   */
  ShareKindOwners(@NotNull List<ShareKindOwner> owners) {
    this.owners =
        owners.stream()
            .collect(Collectors.toUnmodifiableMap(ShareKindOwner::kind, Function.identity()));
  }

  /**
   * Finds the owner of a kind.
   *
   * @param kind the kind
   * @return its owner, or {@code null} while no module owns the kind
   */
  @Nullable
  ShareKindOwner of(@NotNull ShareKind kind) {
    return owners.get(kind);
  }
}
