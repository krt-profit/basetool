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

package de.greluc.krt.profit.basetool.backend.service;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationRule;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationRuleRepository;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationRuleSelector;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationType;
import de.greluc.krt.profit.basetool.backend.notification.api.SelectorKind;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * The default rules the migrations seed for the notifications of issue #2414: each event has its
 * enabled rule, raising the intended notification type to the intended kinds of recipient, and
 * excluding the actor where the notice would only tell people what they did themselves.
 */
@SpringBootTest
class SeededNotificationRulesIntegrationTest {

  @Autowired private NotificationRuleRepository notificationRuleRepository;

  private static Arguments rule(
      NotificationEventType event,
      NotificationType type,
      boolean excludeActor,
      SelectorKind... kinds) {
    return Arguments.of(event, type, excludeActor, List.of(kinds));
  }

  static Stream<Arguments> seededRules() {
    return Stream.of(
        rule(
            NotificationEventType.MISSION_RESCHEDULED,
            NotificationType.MISSION_RESCHEDULED,
            true,
            SelectorKind.MISSION_PARTICIPANTS),
        rule(
            NotificationEventType.MISSION_CANCELLED,
            NotificationType.MISSION_CANCELLED,
            true,
            SelectorKind.MISSION_PARTICIPANTS),
        rule(
            NotificationEventType.MISSION_DELETED,
            NotificationType.MISSION_DELETED,
            true,
            SelectorKind.EVENT_RECIPIENTS),
        rule(
            NotificationEventType.MISSION_REMINDER_DUE,
            NotificationType.MISSION_REMINDER,
            false,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.MISSION_STARTED,
            NotificationType.MISSION_CHECKIN_OPEN,
            false,
            SelectorKind.MISSION_PARTICIPANTS),
        rule(
            NotificationEventType.MISSION_PARTICIPANT_ADDED,
            NotificationType.MISSION_PARTICIPANT_ADDED_BY_OTHER,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.MISSION_PARTICIPANT_REMOVED,
            NotificationType.MISSION_PARTICIPANT_REMOVED_BY_OTHER,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.MISSION_PARTICIPANT_LEFT,
            NotificationType.MISSION_PARTICIPANT_LEFT,
            true,
            SelectorKind.MISSION_LEADERSHIP),
        rule(
            NotificationEventType.MISSION_NEVER_ENDED,
            NotificationType.MISSION_NEVER_ENDED,
            false,
            SelectorKind.MISSION_LEADERSHIP),
        rule(
            NotificationEventType.MISSION_RESPONSIBILITY_ASSIGNED,
            NotificationType.MISSION_RESPONSIBILITY_ASSIGNED,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.MISSION_ROUTE_PLAN_CHANGED,
            NotificationType.MISSION_ROUTE_PLAN_CHANGED,
            true,
            SelectorKind.EVENT_RECIPIENTS),
        rule(
            NotificationEventType.OPERATION_PAYOUT_MARKED,
            NotificationType.OPERATION_PAYOUT_PAID_OUT,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.OPERATION_COMPLETED,
            NotificationType.OPERATION_COMPLETED,
            true,
            SelectorKind.ORG_RELATIVE_ROLE,
            SelectorKind.ORG_RELATIVE_ROLE),
        rule(
            NotificationEventType.JOB_ORDER_REASSIGNED,
            NotificationType.JOB_ORDER_REASSIGNED,
            true,
            SelectorKind.ORG_RELATIVE_ROLE,
            SelectorKind.ORG_RELATIVE_ROLE,
            SelectorKind.ORG_RELATIVE_ROLE),
        rule(
            NotificationEventType.JOB_ORDER_FINISHED,
            NotificationType.JOB_ORDER_FINISHED,
            true,
            SelectorKind.ORG_RELATIVE_ROLE,
            SelectorKind.ORG_RELATIVE_ROLE,
            SelectorKind.EVENT_RECIPIENTS),
        rule(
            NotificationEventType.JOB_ORDER_REOPENED,
            NotificationType.JOB_ORDER_REOPENED,
            true,
            SelectorKind.ORG_RELATIVE_ROLE,
            SelectorKind.ORG_RELATIVE_ROLE,
            SelectorKind.EVENT_RECIPIENTS),
        rule(
            NotificationEventType.JOB_ORDER_ASSIGNEE_ADDED,
            NotificationType.JOB_ORDER_ASSIGNED,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.JOB_ORDER_CLAIM_WITHDRAWN,
            NotificationType.JOB_ORDER_CLAIM_WITHDRAWN,
            true,
            SelectorKind.EVENT_RECIPIENT,
            SelectorKind.EVENT_RECIPIENTS),
        rule(
            NotificationEventType.REFINERY_ORDER_READY,
            NotificationType.REFINERY_ORDER_READY,
            false,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.REFINERY_ORDER_CHANGED_BY_OTHER,
            NotificationType.REFINERY_ORDER_CHANGED_BY_OTHER,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.MATERIAL_EXCHANGE_OFFER_UNAVAILABLE,
            NotificationType.MATERIAL_EXCHANGE_OFFER_UNAVAILABLE,
            true,
            SelectorKind.EVENT_RECIPIENTS),
        rule(
            NotificationEventType.MATERIAL_REQUEST_UNAVAILABLE,
            NotificationType.MATERIAL_REQUEST_UNAVAILABLE,
            true,
            SelectorKind.EVENT_RECIPIENTS),
        rule(
            NotificationEventType.INVENTORY_BOOKED_OUT_BY_OTHER,
            NotificationType.INVENTORY_BOOKED_OUT_BY_OTHER,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.BANK_BOOKING_REQUEST_APPROVED,
            NotificationType.BANK_BOOKING_REQUEST_APPROVED,
            true,
            SelectorKind.ROLE,
            SelectorKind.ACCOUNT_GRANT,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.BANK_BOOKING_REQUEST_APPROVAL_REVOKED,
            NotificationType.BANK_BOOKING_REQUEST_APPROVAL_NEEDED,
            false,
            SelectorKind.REQUIRED_APPROVER),
        rule(
            NotificationEventType.BANK_GRANT_CHANGED,
            NotificationType.BANK_GRANT_CHANGED,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.BANK_GRANT_REVOKED,
            NotificationType.BANK_GRANT_REVOKED,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.BANK_PAYOUT_BOOKED,
            NotificationType.BANK_PAYOUT_RECEIVED,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.BANK_HOLDER_TRANSFER_BOOKED,
            NotificationType.BANK_HOLDER_TRANSFER_RECEIVED,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.BANK_ACCOUNT_DEBITED,
            NotificationType.BANK_ACCOUNT_DEBITED,
            true,
            SelectorKind.ACCOUNT_RESPONSIBLE),
        rule(
            NotificationEventType.BANK_FUNDS_AUTHORISED,
            NotificationType.BANK_FUNDS_AUTHORISED,
            true,
            SelectorKind.ACCOUNT_RESPONSIBLE),
        rule(
            NotificationEventType.BANK_HOLDER_DEACTIVATED_WITH_BALANCE,
            NotificationType.BANK_HOLDER_DEACTIVATED_WITH_BALANCE,
            true,
            SelectorKind.ROLE),
        rule(
            NotificationEventType.ORG_LEADERSHIP_ROLE_MISMATCH,
            NotificationType.ORG_LEADERSHIP_ROLE_MISMATCH,
            false,
            SelectorKind.ROLE),
        rule(
            NotificationEventType.ORG_MEMBER_DEPARTED,
            NotificationType.ORG_MEMBER_DEPARTED,
            true,
            SelectorKind.ORG_RELATIVE_ROLE),
        rule(
            NotificationEventType.HANGAR_SHIP_ASSIGNED_TO_UNIT,
            NotificationType.HANGAR_SHIP_ASSIGNED,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.HANGAR_SHIP_LEFT_MISSION,
            NotificationType.HANGAR_SHIP_REMOVED_FROM_UNIT,
            true,
            SelectorKind.MISSION_LEADERSHIP,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.HANGAR_FITTED_RESET_FOR_OWNER,
            NotificationType.HANGAR_FITTED_RESET,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.HANGAR_CHANGED_BY_ADMIN,
            NotificationType.HANGAR_CHANGED_BY_ADMIN,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.HANGAR_SHIPS_ORG_UNIT_CHANGED_BY_ADMIN,
            NotificationType.HANGAR_SHIPS_ORG_UNIT_CHANGED_BY_ADMIN,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.HANGAR_SHIPS_ORIGIN_CHANGED_BY_ADMIN,
            NotificationType.HANGAR_SHIPS_ORIGIN_CHANGED_BY_ADMIN,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.HANGAR_LOANERS_VISIBILITY_CHANGED_BY_ADMIN,
            NotificationType.HANGAR_LOANERS_VISIBILITY_CHANGED_BY_ADMIN,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.HANGAR_CHANGED_BY_CATALOGUE,
            NotificationType.HANGAR_CHANGED_BY_CATALOGUE,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.HANGAR_POSSIBLE_FORMER_LOANERS,
            NotificationType.HANGAR_POSSIBLE_FORMER_LOANERS,
            false,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.LOADOUT_ACTIVE_CLEARED_BY_PATCH,
            NotificationType.LOADOUT_ACTIVE_CLEARED_BY_PATCH,
            false,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.LOADOUT_STALE_AFTER_IMPORT,
            NotificationType.LOADOUT_STALE_AFTER_IMPORT,
            false,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.SHARING_BAN_SET,
            NotificationType.SHARING_BAN_SET,
            false,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.SHARING_BAN_LIFTED,
            NotificationType.SHARING_BAN_LIFTED,
            false,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.LOADOUT_SHARE_REPORTED,
            NotificationType.LOADOUT_SHARE_REPORTED,
            false,
            SelectorKind.ROLE),
        rule(
            NotificationEventType.LOADOUT_VALUE_DISPUTED,
            NotificationType.LOADOUT_VALUE_DISPUTED,
            false,
            SelectorKind.ROLE),
        rule(
            NotificationEventType.LOADOUT_SHARE_ENDED_BY_ADMIN,
            NotificationType.LOADOUT_SHARE_ENDED_BY_ADMIN,
            false,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.LOADOUT_DELETED_BY_ADMIN,
            NotificationType.LOADOUT_DELETED_BY_ADMIN,
            false,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.HANGAR_LOADOUTS_LOST,
            NotificationType.HANGAR_LOADOUTS_LOST,
            false,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.LOANER_MATRIX_REVISION_WAITING,
            NotificationType.LOANER_MATRIX_REVISION_WAITING,
            true,
            SelectorKind.ROLE),
        rule(
            NotificationEventType.BLUEPRINT_CHANGED_BY_ADMIN,
            NotificationType.BLUEPRINT_CHANGED_BY_ADMIN,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.BLUEPRINT_PURGED_BY_ADMIN,
            NotificationType.BLUEPRINT_PURGED_BY_ADMIN,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.EXCHANGE_CLIENT_SUSPENDED,
            NotificationType.EXCHANGE_CLIENT_SUSPENDED,
            true,
            SelectorKind.EXCHANGE_CLIENT_HOLDERS),
        rule(
            NotificationEventType.EXCHANGE_CLIENT_ACTIVATED,
            NotificationType.EXCHANGE_CLIENT_ACTIVATED,
            true,
            SelectorKind.EXCHANGE_CLIENT_HOLDERS),
        rule(
            NotificationEventType.EXCHANGE_CLIENT_UPDATE_REQUIRED,
            NotificationType.EXCHANGE_CLIENT_UPDATE_REQUIRED,
            true,
            SelectorKind.EXCHANGE_CLIENT_HOLDERS),
        rule(
            NotificationEventType.EXCHANGE_CLIENT_CAPABILITY_REMOVED,
            NotificationType.EXCHANGE_CLIENT_CAPABILITY_REMOVED,
            true,
            SelectorKind.EXCHANGE_CLIENT_HOLDERS),
        rule(
            NotificationEventType.EXCHANGE_SWITCHED_OFF,
            NotificationType.EXCHANGE_SWITCHED_OFF,
            true,
            SelectorKind.EXCHANGE_CLIENT_HOLDERS),
        rule(
            NotificationEventType.BANK_EXCHANGE_SWITCHED_ON,
            NotificationType.BANK_EXCHANGE_SWITCHED_ON,
            true,
            SelectorKind.ROLE,
            SelectorKind.ROLE),
        rule(
            NotificationEventType.BANK_EXCHANGE_SWITCHED_OFF,
            NotificationType.BANK_EXCHANGE_SWITCHED_OFF,
            true,
            SelectorKind.ROLE,
            SelectorKind.ROLE),
        rule(
            NotificationEventType.JOB_ORDER_EXCHANGE_SWITCHED_ON,
            NotificationType.JOB_ORDER_EXCHANGE_SWITCHED_ON,
            true,
            SelectorKind.ROLE),
        rule(
            NotificationEventType.JOB_ORDER_EXCHANGE_SWITCHED_OFF,
            NotificationType.JOB_ORDER_EXCHANGE_SWITCHED_OFF,
            true,
            SelectorKind.ROLE),
        rule(
            NotificationEventType.OPERATION_COMPLETED_UNOWNED,
            NotificationType.OPERATION_COMPLETED,
            true,
            SelectorKind.SEAT_HOLDERS),
        rule(
            NotificationEventType.SUPPLY_DONATION_PLEDGED,
            NotificationType.SUPPLY_DONATION_PLEDGED,
            true,
            SelectorKind.ORG_RELATIVE_ROLE,
            SelectorKind.ORG_RELATIVE_ROLE),
        rule(
            NotificationEventType.SUPPLY_DONATION_RECEIVED,
            NotificationType.SUPPLY_DONATION_RECEIVED,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.SUPPLY_DONATION_DECLINED,
            NotificationType.SUPPLY_DONATION_DECLINED,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.INVENTORY_STOCK_LEVEL_LOW,
            NotificationType.INVENTORY_STOCK_LEVEL_LOW,
            false,
            SelectorKind.ORG_RELATIVE_ROLE,
            SelectorKind.ORG_RELATIVE_ROLE),
        rule(
            NotificationEventType.SUPPLY_NEED_ORDER_COVERED,
            NotificationType.SUPPLY_NEED_ORDER_COVERED,
            true,
            SelectorKind.ORG_RELATIVE_ROLE,
            SelectorKind.ORG_RELATIVE_ROLE),
        rule(
            NotificationEventType.PURCHASING_NEED_RELEASED,
            NotificationType.PURCHASING_NEED_RELEASED,
            true,
            SelectorKind.EVENT_RECIPIENTS),
        rule(
            NotificationEventType.PURCHASING_DELIVERY_RECORDED,
            NotificationType.PURCHASING_DELIVERY_RECORDED,
            true,
            SelectorKind.ORG_RELATIVE_ROLE,
            SelectorKind.ORG_RELATIVE_ROLE),
        rule(
            NotificationEventType.PURCHASING_DELIVERY_DECIDED,
            NotificationType.PURCHASING_DELIVERY_DECIDED,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.PURCHASING_SETTLEMENT_OVERDUE,
            NotificationType.PURCHASING_SETTLEMENT_OVERDUE,
            false,
            SelectorKind.EVENT_RECIPIENTS,
            SelectorKind.ROLE),
        rule(
            NotificationEventType.PURCHASING_PAUSED,
            NotificationType.PURCHASING_PAUSED,
            true,
            SelectorKind.ORG_RELATIVE_ROLE,
            SelectorKind.EVENT_RECIPIENTS),
        rule(
            NotificationEventType.PURCHASING_RESUMED,
            NotificationType.PURCHASING_RESUMED,
            true,
            SelectorKind.ORG_RELATIVE_ROLE,
            SelectorKind.EVENT_RECIPIENTS),
        rule(
            NotificationEventType.PURCHASING_DELEGATE_APPOINTED,
            NotificationType.PURCHASING_DELEGATE_APPOINTED,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.PURCHASING_DELEGATE_REVOKED,
            NotificationType.PURCHASING_DELEGATE_REVOKED,
            true,
            SelectorKind.EVENT_RECIPIENT),
        rule(
            NotificationEventType.USER_ROLE_CHANGED,
            NotificationType.USER_ROLE_CHANGED,
            true,
            SelectorKind.EVENT_RECIPIENT));
  }

  @ParameterizedTest(name = "{0} raises {1}")
  @MethodSource("seededRules")
  void everyEventHasItsEnabledDefaultRule(
      NotificationEventType event,
      NotificationType type,
      boolean excludeActor,
      List<SelectorKind> kinds) {
    List<NotificationRule> rules =
        notificationRuleRepository.findEnabledByEventTypeWithSelectors(event);

    assertThat(rules)
        .singleElement()
        .satisfies(rule -> {
          assertThat(rule.getNotificationType()).isEqualTo(type);
          assertThat(rule.isExcludeActor()).isEqualTo(excludeActor);
          assertThat(rule.getSelectors())
              .extracting(NotificationRuleSelector::getKind)
              .containsExactlyInAnyOrderElementsOf(kinds);
        });
  }
}
