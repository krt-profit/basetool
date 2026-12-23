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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Pins the closed vocabulary of {@link AuditEventType} (REQ-AUDIT-001, ADR-0430): every type is
 * stored under its own name, read back as the same type of the same area, and no two areas declare
 * the same name.
 */
class AuditEventTypeTest {

  private final AuditEventTypeConverter converter = new AuditEventTypeConverter();

  @Test
  void everyType_roundTripsThroughItsPersistedName_withTheSameDomain() {
    for (AuditEventType type : AuditEventType.values()) {
      String stored = converter.convertToDatabaseColumn(type);
      AuditEventType read = converter.convertToEntityAttribute(stored);

      assertThat(stored).isEqualTo(type.name());
      assertThat(read).isSameAs(type);
      assertThat(read.domain()).as("domain of %s", stored).isEqualTo(type.domain());
    }
  }

  @Test
  void eachAreaEnum_holdsTheTypesOfItsOwnDomain() {
    Map<Class<?>, Set<AuditDomain>> domainsByEnum =
        AuditEventType.values().stream()
            .collect(
                Collectors.groupingBy(
                    Object::getClass,
                    Collectors.mapping(AuditEventType::domain, Collectors.toSet())));

    assertThat(domainsByEnum.values()).allSatisfy(domains -> assertThat(domains).hasSize(1));
    assertThat(domainsByEnum.values().stream().flatMap(Set::stream).toList())
        .containsExactlyInAnyOrder(AuditDomain.values());
  }

  @ParameterizedTest
  @CsvSource({
    "HANGAR_SHIP_CREATED, HANGAR",
    "MIN_STOCK_LEVEL_CATALOGUE_REASSIGNED, INVENTORY",
    "HANGAR_SHIP_CATALOGUE_REASSIGNED, HANGAR",
    "MISSION_CATALOGUE_REASSIGNED, MISSION",
    "MISSION_ROUTE_ADDED, MISSION",
    "MISSION_ROUTE_LABEL_CHANGED, MISSION",
    "MISSION_ROUTE_PLAN_UPDATED, MISSION",
    "MISSION_ROUTE_FLEET_CHANGED, MISSION",
    "MISSION_ROUTES_REORDERED, MISSION",
    "MISSION_ROUTE_REMOVED, MISSION",
    "MISSION_FLIGHT_STARTED, MISSION",
    "MISSION_FLIGHT_POSITION_STEPPED, MISSION",
    "MISSION_FLIGHT_LOADING_JOB_CHANGED, MISSION",
    "MISSION_FLIGHT_MARK_SET, MISSION",
    "MISSION_FLIGHT_MARK_CLEARED, MISSION",
    "MISSION_FLIGHT_EDIT_APPLIED, MISSION",
    "MISSION_FLIGHT_EDIT_UNDONE, MISSION",
    "MISSION_FLIGHT_EDIT_REDONE, MISSION",
    "MISSION_FLIGHT_ENDED, MISSION",
    "QUALITY_TIER_CREATED, JOB_ORDER",
    "PERSONAL_DATA_PURGED_ON_USER_DELETION, PERSONAL_INVENTORY",
    "PERSONAL_DATA_EXPORTED, ROLE",
    "MEMBERSHIP_GRANTED, ROLE",
    "BLUEPRINT_ALIAS_APPROVED, BLUEPRINT",
    "BLUEPRINT_ALIAS_REJECTED, BLUEPRINT",
    "BLUEPRINT_ALIAS_RETARGETED, BLUEPRINT",
    "JOB_ORDER_EXCHANGE_SWITCH_CHANGED, CONNECTED_APPS",
    "BANK_EXCHANGE_SWITCH_CHANGED, CONNECTED_APPS",
    "NEED_RAISED, SUPPLY",
    "RISK_CLASSES_CHANGED, PURCHASING",
    "CATALOGUE_LOANER_PAIR_OVERRIDE_SET, CATALOGUE",
    "HOME_LOCATION_PREFERENCE_SET, PATCH_CHANGE",
    "SAVED_ROUTE_CREATED, TRADE_ROUTE",
    "SAVED_ROUTE_LABEL_CHANGED, TRADE_ROUTE",
    "SAVED_ROUTE_CONTENT_REPLACED, TRADE_ROUTE",
    "SAVED_ROUTE_DELETED, TRADE_ROUTE",
    "SHARED_ROUTE_CREATED, TRADE_ROUTE",
    "SHARED_ROUTE_REVOKED, TRADE_ROUTE",
    "UNIT_ROUTE_CREATED, TRADE_ROUTE",
    "UNIT_ROUTE_LABEL_CHANGED, TRADE_ROUTE",
    "UNIT_ROUTE_CONTENT_REPLACED, TRADE_ROUTE",
    "UNIT_ROUTE_DELETED, TRADE_ROUTE",
    "TRADE_ROUTE_SETTINGS_CHANGED, TRADE_ROUTE",
    "STOP_RATINGS_RESET, TRADE_ROUTE",
    "STOP_RATING_CLEANUP_FINISHED, TRADE_ROUTE",
    "TRADE_ROUTES_PURGED_ON_USER_DELETION, TRADE_ROUTE",
    "TRADE_ROUTE_AUDIT_EXPORTED, TRADE_ROUTE",
    "TRADE_ROUTE_AUDIT_PURGED, TRADE_ROUTE"
  })
  void storedName_readsBackInItsArea(String stored, AuditDomain domain) {
    AuditEventType read = converter.convertToEntityAttribute(stored);

    assertThat(read.name()).isEqualTo(stored);
    assertThat(read.domain()).isEqualTo(domain);
  }

  @Test
  void noTwoAreas_declareTheSameName() {
    List<String> names = AuditEventType.values().stream().map(AuditEventType::name).toList();

    assertThat(new HashSet<>(names)).hasSameSizeAs(names);
  }

  @Test
  void theVocabulary_holdsEveryTypeOfEveryPermittedAreaEnum() {
    Set<Class<?>> permitted = Set.of(AuditEventType.class.getPermittedSubclasses());
    Set<Class<?>> listed =
        AuditEventType.values().stream().map(Object::getClass).collect(Collectors.toSet());
    long declaredCount = permitted.stream().mapToLong(type -> type.getEnumConstants().length).sum();

    assertThat(listed).isEqualTo(permitted);
    assertThat(AuditEventType.values()).hasSize(Math.toIntExact(declaredCount));
    assertThat(permitted).hasSize(AuditDomain.values().length);
  }

  @Test
  void theVocabulary_isOrderedByDomain() {
    List<AuditDomain> domains =
        AuditEventType.values().stream().map(AuditEventType::domain).toList();

    assertThat(domains).isSorted();
  }

  @Test
  void anUnknownName_isRefused() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> converter.convertToEntityAttribute("NO_SUCH_AUDIT_EVENT"))
        .withMessageContaining("NO_SUCH_AUDIT_EVENT");
  }

  @Test
  void aMissingValue_staysMissing() {
    assertThat(converter.convertToDatabaseColumn(null)).isNull();
    assertThat(converter.convertToEntityAttribute(null)).isNull();
  }
}
