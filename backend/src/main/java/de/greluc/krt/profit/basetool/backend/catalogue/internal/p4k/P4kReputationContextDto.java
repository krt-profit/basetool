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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * A reputation context of the catalogue: the scopes a faction is shown with, its primary scope
 * among them (REQ-P4K-089). A context has no name of its own.
 *
 * @param guid the Record GUID
 * @param className the Record name
 * @param recordPath the record path without {@code .xml}
 * @param sortOrderScope how the game sorts the context's scopes
 * @param primaryScopeGuid the GUID of the primary scope, or {@code null}
 * @param scopeGuids the GUIDs of the context's scopes in stored order, a dangling link read as
 *     {@code null}; {@code null} when the catalogue states no list
 */
public record P4kReputationContextDto(
    @Nullable String guid,
    @Nullable String className,
    @Nullable String recordPath,
    @Nullable String sortOrderScope,
    @Nullable String primaryScopeGuid,
    @Nullable List<String> scopeGuids)
    implements P4kRecord {

  /**
   * Returns no name: a context has none.
   *
   * @return {@code null}
   */
  @Override
  @Nullable
  public P4kLocalisedText name() {
    return null;
  }
}
