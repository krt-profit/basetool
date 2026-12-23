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

package de.greluc.krt.profit.basetool.backend.audit.api;

import com.google.errorprone.annotations.Immutable;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Classifies an {@code AuditEvent} row (REQ-AUDIT-001, ADR-0430). Each audited area declares its
 * types in an enum of its own, which fixes their {@link AuditDomain}; a row stores the type's
 * constant name, which is unique across all areas and not mirrored by a database CHECK constraint.
 */
@Immutable
public sealed interface AuditEventType
    permits InventoryAuditEventType,
        JobOrderAuditEventType,
        RefineryAuditEventType,
        PersonalInventoryAuditEventType,
        MissionAuditEventType,
        OperationAuditEventType,
        RoleAuditEventType,
        MarketAuditEventType,
        HangarAuditEventType,
        BlueprintAuditEventType,
        ConnectedAppsAuditEventType,
        SupplyAuditEventType,
        PurchasingAuditEventType,
        CatalogueAuditEventType,
        PatchChangeAuditEventType,
        ReputationAuditEventType,
        TradeRouteAuditEventType,
        LoadoutAuditEventType {

  /**
   * The constant name, stored in {@code audit_event.event_type} and sent as the API value.
   *
   * @return the name, unique across every area
   */
  @NotNull
  String name();

  /**
   * The functional area this event type belongs to; pins the persisted {@code domain} column.
   *
   * @return the owning {@link AuditDomain}
   */
  @NotNull
  AuditDomain domain();

  /**
   * Every event type of every area, ordered by {@link AuditDomain} and then by declaration.
   *
   * @return the closed vocabulary
   */
  static @NotNull @Unmodifiable List<AuditEventType> values() {
    return Vocabulary.ALL;
  }

  /**
   * Resolves an event type by its stored name.
   *
   * @param name the stored or requested name
   * @return the event type of that name
   * @throws IllegalArgumentException when no area declares the name
   */
  static @NotNull AuditEventType valueOf(@NotNull String name) {
    AuditEventType type = Vocabulary.BY_NAME.get(name);
    if (type == null) {
      throw new IllegalArgumentException("No audit event type " + name);
    }
    return type;
  }

  /**
   * Holds the closed vocabulary behind {@link #values()} and {@link #valueOf(String)}; loading it
   * fails when two areas declare the same name.
   */
  final class Vocabulary {

    /** Every event type, ordered by {@link AuditDomain} and then by declaration. */
    private static final @Unmodifiable List<AuditEventType> ALL =
        Arrays.stream(AuditDomain.values()).flatMap(domain -> typesOf(domain).stream()).toList();

    /** Every event type by its stored name. */
    private static final @Unmodifiable Map<String, AuditEventType> BY_NAME =
        ALL.stream()
            .collect(Collectors.toUnmodifiableMap(AuditEventType::name, Function.identity()));

    private Vocabulary() {}

    private static @NotNull @Unmodifiable List<AuditEventType> typesOf(
        @NotNull AuditDomain domain) {
      return switch (domain) {
        case INVENTORY -> List.of(InventoryAuditEventType.values());
        case JOB_ORDER -> List.of(JobOrderAuditEventType.values());
        case REFINERY -> List.of(RefineryAuditEventType.values());
        case PERSONAL_INVENTORY -> List.of(PersonalInventoryAuditEventType.values());
        case MISSION -> List.of(MissionAuditEventType.values());
        case OPERATION -> List.of(OperationAuditEventType.values());
        case ROLE -> List.of(RoleAuditEventType.values());
        case MARKET -> List.of(MarketAuditEventType.values());
        case HANGAR -> List.of(HangarAuditEventType.values());
        case BLUEPRINT -> List.of(BlueprintAuditEventType.values());
        case CONNECTED_APPS -> List.of(ConnectedAppsAuditEventType.values());
        case SUPPLY -> List.of(SupplyAuditEventType.values());
        case PURCHASING -> List.of(PurchasingAuditEventType.values());
        case CATALOGUE -> List.of(CatalogueAuditEventType.values());
        case PATCH_CHANGE -> List.of(PatchChangeAuditEventType.values());
        case REPUTATION -> List.of(ReputationAuditEventType.values());
        case TRADE_ROUTE -> List.of(TradeRouteAuditEventType.values());
        case LOADOUT -> List.of(LoadoutAuditEventType.values());
      };
    }
  }
}
