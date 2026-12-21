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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import java.util.List;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** A catalogue domain delivered as snapshots, each granted by a read scope (REQ-CATX-001). */
@Getter
@RequiredArgsConstructor
public enum ExchangeCatalogDomain {

  /** The manufacturers (REQ-CATX-011). */
  MANUFACTURERS("manufacturers", true),

  /** The game items (REQ-CATX-013). */
  ITEMS("items", true),

  /** The blueprints with their recipes (REQ-CATX-018). */
  BLUEPRINTS("blueprints", true),

  /** The commodities with their resource groups (REQ-CATX-019). */
  COMMODITIES("commodities", true),

  /** The blueprint pools, read under the blueprints' scope (REQ-CATX-020). */
  BLUEPRINT_POOLS("blueprint-pools", true),

  /** The contracts and sub contracts (REQ-CATX-021). */
  CONTRACTS("contracts", true),

  /** The contract scenarios, read under the contracts' scope (REQ-CATX-022). */
  CONTRACT_SCENARIOS("contract-scenarios", true),

  /** The faction reputations with their scopes and standings (REQ-CATX-023). */
  FACTIONS("factions", true),

  /** The ship and vehicle types with their variant groups and paints (REQ-CATX-024). */
  SHIPS("ships", true),

  /** The default loadouts of the ship and vehicle types (REQ-CATX-025). */
  LOADOUTS("loadouts", true),

  /** The starmap objects with their positions and storage registrations (REQ-CATX-026). */
  STARMAP("starmap", true),

  /** The shops with their item lists, built in the member variant alone (REQ-CATX-027). */
  SHOPS("shops", false);

  /** The domain's name in paths, metric tags and the snapshot documents. */
  @NotNull private final String slug;

  /** Whether the domain is also built in the public variant (REQ-CATX-002). */
  private final boolean publicVariant;

  /**
   * Lists the variants the domain is built, stored and measured in.
   *
   * @return both variants, or the member variant alone for a member-only domain
   */
  @NotNull
  @Unmodifiable
  public List<ExchangeCatalogVariant> variants() {
    return publicVariant
        ? List.of(ExchangeCatalogVariant.values())
        : List.of(ExchangeCatalogVariant.MEMBER);
  }
}
