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

package de.greluc.krt.profit.basetool.backend.notification.api;

/**
 * Machine identifier of a {@link Notification}'s kind.
 *
 * <p>Persisted by name and resolved by the frontend to the i18n key {@code notifications.type.*};
 * the column has no CHECK constraint, so a new constant needs no migration.
 */
public enum NotificationType {

  /**
   * A new job order ("Auftrag") was created. The default rule notifies the leadership and
   * logisticians of the responsible org unit plus the global admins, excluding the actor.
   */
  JOB_ORDER_CREATED,

  /**
   * The requester (Auftraggeber) edited one of their own job orders (REQ-ORDERS-023). The default
   * rule notifies the officers and leads of the processing org unit, excluding the actor; rendered
   * with {@code displayId}, {@code orgUnit} and {@code requester}.
   */
  JOB_ORDER_UPDATED_BY_REQUESTER,

  /** The responsible side changed the order's need or editable details. */
  JOB_ORDER_UPDATED_BY_RESPONSIBLE,

  /**
   * An org-unit officer/lead raised a confirm-before-post bank booking request (REQ-BANK-026). The
   * default rule notifies the bank management and every employee granted on the target account,
   * excluding the requester.
   */
  BANK_BOOKING_REQUEST_CREATED,

  /**
   * A bank employee confirmed the requester's booking request (REQ-BANK-026). The default rule
   * notifies the requester.
   */
  BANK_BOOKING_REQUEST_CONFIRMED,

  /**
   * A bank employee or the request's approver rejected the requester's booking request
   * (REQ-BANK-026, REQ-BANK-041). The default rule notifies the requester; the reason is rendered
   * in the text.
   */
  BANK_BOOKING_REQUEST_REJECTED,

  /**
   * A bank employee confirmed a booking request on an account the recipient is the responsible
   * holder of (REQ-BANK-034). Resolved via the {@code ACCOUNT_RESPONSIBLE} selector; unlike {@link
   * #BANK_BOOKING_REQUEST_CONFIRMED} it renders account-centric text.
   */
  BANK_BOOKING_REQUEST_RESPONSIBLE_CONFIRMED,

  /**
   * A bank employee or the request's approver rejected a booking request on an account the
   * recipient is the responsible holder of (REQ-BANK-034). Resolved via the {@code
   * ACCOUNT_RESPONSIBLE} selector; unlike {@link #BANK_BOOKING_REQUEST_REJECTED} it renders
   * account-centric text.
   */
  BANK_BOOKING_REQUEST_RESPONSIBLE_REJECTED,

  /**
   * A new Discord user registered and awaits admin approval. The default rule notifies every admin;
   * rendered with the {@code username} parameter.
   */
  DISCORD_REGISTRATION_PENDING,

  /**
   * A member registered interest in a Materialbörse offer (REQ-MARKET-011). The default rule
   * notifies only the offer's owner, rendered with the {@code interessent} and {@code material}
   * parameters.
   */
  MATERIAL_EXCHANGE_INTEREST_REGISTERED,

  /**
   * A member signalled "Ich kann liefern" for a Materialbörse request (REQ-MARKET-020). The default
   * rule notifies only the request's owner, rendered with the {@code lieferant} and {@code
   * material} parameters.
   */
  MATERIAL_REQUEST_FULFILLMENT_SIGNALLED,

  /**
   * A member raised an erasure request (REQ-SEC-061). The default rule notifies every admin,
   * rendered with the {@code handle} parameter.
   */
  ACCOUNT_DELETION_REQUESTED,

  /**
   * An admin refused a member's erasure request (REQ-SEC-061). The default rule notifies the
   * requesting member; rendered without parameters, the reason is shown on the profile page.
   */
  ACCOUNT_DELETION_REQUEST_DECLINED,

  /**
   * A new installation of an exchange client connected to the member's account (REQ-XCH-032),
   * rendered with the registry's {@code client} name only, never the client-supplied label.
   */
  EXCHANGE_INSTALLATION_CONNECTED,

  /**
   * An admin undid an exchange client's changes to the member's data (REQ-XCH-034), rendered with
   * the registry's {@code client} name and the restored {@code count} only.
   */
  EXCHANGE_BULK_UNDO_APPLIED,

  /**
   * Stock was transferred onto the member (REQ-INV-055), rendered with the {@code actor}, the lot
   * {@code count} and the {@code lots} list (amount, material, quality, target location).
   */
  INVENTORY_TRANSFERRED_TO_USER,

  /**
   * Someone else transferred stock away from the member (REQ-INV-055), rendered with the {@code
   * actor}, the {@code newOwner}, the lot {@code count} and the {@code lots} list (amount,
   * material, quality, source location).
   */
  INVENTORY_TRANSFERRED_FROM_USER,

  /**
   * A booking request the recipient was told about was corrected by its requester (REQ-BANK-056),
   * rendered with the same parameters as {@link #BANK_BOOKING_REQUEST_CREATED}.
   */
  BANK_BOOKING_REQUEST_UPDATED,

  /**
   * The recipient became a responsible holder of a bank account (REQ-BANK-034), rendered with the
   * {@code accountNo} and the number of requests {@code pending} their approval.
   */
  BANK_ACCOUNT_RESPONSIBLE_ASSIGNED,

  /**
   * A mission's meeting time or planned start was moved (REQ-MISSION-021), rendered with {@code
   * mission}, {@code old}, {@code new} and {@code actor}.
   */
  MISSION_RESCHEDULED,

  /** A mission was cancelled (REQ-MISSION-021), rendered with {@code mission} and {@code actor}. */
  MISSION_CANCELLED,

  /** A mission was deleted (REQ-MISSION-021), rendered with {@code mission} and {@code actor}. */
  MISSION_DELETED,

  /**
   * A mission starts in 24 hours or in one hour (REQ-MISSION-022), rendered with {@code mission},
   * {@code lead}, {@code when}, {@code where} and the participant's {@code role}.
   */
  MISSION_REMINDER,

  /**
   * A mission started and the recipient has not checked in (REQ-MISSION-023), rendered with {@code
   * mission} and {@code start}.
   */
  MISSION_CHECKIN_OPEN,

  /**
   * Somebody else added the recipient to a mission (REQ-MISSION-024), rendered with {@code
   * mission}, {@code start}, {@code actor} and the stamped {@code payout} choice.
   */
  MISSION_PARTICIPANT_ADDED_BY_OTHER,

  /**
   * Somebody else removed the recipient from a mission (REQ-MISSION-024), rendered with {@code
   * mission} and {@code actor}.
   */
  MISSION_PARTICIPANT_REMOVED_BY_OTHER,

  /**
   * A participant left a mission (REQ-MISSION-027), rendered with {@code mission}, {@code
   * participant} and the {@code freed} slot or role.
   */
  MISSION_PARTICIPANT_LEFT,

  /**
   * A mission has no end time although it is over (REQ-MISSION-025), rendered with {@code mission}
   * and {@code plannedEnd}.
   */
  MISSION_NEVER_ENDED,

  /**
   * The recipient became responsible for part of a mission (REQ-MISSION-026), rendered with {@code
   * mission}, {@code actor} and the {@code role}.
   */
  MISSION_RESPONSIBILITY_ASSIGNED,

  /**
   * The stored plan of a mission route changed (REQ-TRADE-176), rendered with {@code mission} and
   * the route's {@code position}; {@code missionId} names the mission the notice opens.
   */
  MISSION_ROUTE_PLAN_CHANGED,

  /**
   * The recipient's payout of an operation was marked paid out (REQ-MISSION-028), rendered with
   * {@code operation}, {@code amount}, {@code donation}, {@code fee} and {@code actor}.
   */
  OPERATION_PAYOUT_PAID_OUT,

  /**
   * An operation was completed and its payouts are due (REQ-MISSION-029), rendered with {@code
   * operation}, {@code total}, {@code open}, {@code paid}, {@code count} and {@code unfinished}.
   */
  OPERATION_COMPLETED,

  /**
   * Responsibility changed for a job order (REQ-ORDERS-041), rendered with {@code displayId},
   * {@code handle}, {@code from} and {@code to}.
   */
  JOB_ORDER_REASSIGNED,

  /**
   * A job order was completed, rejected, cancelled or deleted (REQ-ORDERS-042), rendered with
   * {@code displayId}, {@code handle}, {@code unit} and the {@code status} word.
   */
  JOB_ORDER_FINISHED,

  /** Work on a job order has reopened. */
  JOB_ORDER_REOPENED,

  /**
   * The recipient was assigned to a job order (REQ-ORDERS-043), rendered with {@code displayId},
   * {@code handle} and {@code actor}; an automatic assignment's {@code causeCode} picks its text
   * (REQ-ORDERS-080).
   */
  JOB_ORDER_ASSIGNED,

  /**
   * Order support or material promises ended automatically (REQ-ORDERS-044), rendered with {@code
   * displayId}, {@code handle}, optional {@code material} and the {@code reason} word.
   */
  JOB_ORDER_CLAIM_WITHDRAWN,

  /** Material promises or credited contributions changed for the affected unit writers. */
  JOB_ORDER_MATERIAL_CONTRIBUTIONS_CHANGED,

  /** The order requires a valid responsibility before processing can continue. */
  JOB_ORDER_CLARIFICATION_REQUIRED,

  /** A Staffel began or ended active support for the order. */
  JOB_ORDER_PARTICIPATION_CHANGED,

  /** A new aUEC provision was reported for the affected linked holder. */
  JOB_ORDER_MONEY_PROVISIONED,

  /** An actual aUEC movement was reported for a linked participant. */
  JOB_ORDER_MONEY_MOVED,
  /** A unit's outstanding aUEC commitment changed. */
  JOB_ORDER_MONEY_COMMITMENT_CHANGED,

  /**
   * A refinery order is ready to collect (REQ-REFINERY-023), rendered with {@code order}, {@code
   * location} and the {@code outputs}.
   */
  REFINERY_ORDER_READY,

  /**
   * Somebody else changed, cancelled or stored the recipient's refinery order, or booked its yield
   * onto the recipient (REQ-REFINERY-024), rendered with {@code order}, {@code location}, {@code
   * actor} and the {@code change} word.
   */
  REFINERY_ORDER_CHANGED_BY_OTHER,

  /**
   * An offer the recipient was interested in is gone (REQ-MARKET-021), rendered with {@code item}
   * and the {@code reason} word.
   */
  MATERIAL_EXCHANGE_OFFER_UNAVAILABLE,

  /** A request the recipient could supply is gone (REQ-MARKET-022), rendered with {@code item}. */
  MATERIAL_REQUEST_UNAVAILABLE,

  /**
   * Somebody else discarded or sold part of the recipient's Lager stock (REQ-INV-056), rendered
   * with {@code actor}, the {@code action} word, {@code count} and the {@code lots}.
   */
  INVENTORY_BOOKED_OUT_BY_OTHER,

  /**
   * Somebody else moved the recipient's shared Lager stock into another pool (REQ-INV-059),
   * rendered with {@code actor}, the {@code fromUnit} and {@code toUnit} names and the {@code
   * lots}.
   */
  INVENTORY_POOL_CHANGED_BY_OTHER,

  /**
   * A minimum stock level of the member's unit turned low (REQ-NOTIF-030), rendered with {@code
   * unit}, {@code entry}, {@code tier}, {@code minimum} and {@code allocated}.
   */
  INVENTORY_STOCK_LEVEL_LOW,

  /**
   * A booking request is approved and ready to confirm (REQ-BANK-057), rendered with {@code type},
   * {@code amount}, {@code accountNo} and {@code approver}.
   */
  BANK_BOOKING_REQUEST_APPROVED,

  /**
   * An over-limit booking request waits for the recipient's approval (REQ-NOTIF-033), rendered with
   * {@code type}, {@code amount}, {@code accountNo} and {@code requester}. Resolved via the {@code
   * REQUIRED_APPROVER} selector; replaces the recipient's generic new-request notice on that
   * request and is cleared by its approval, decision or cancellation.
   */
  BANK_BOOKING_REQUEST_APPROVAL_NEEDED,

  /**
   * The recipient's bank access to an account was granted or changed (REQ-BANK-058), rendered with
   * {@code accountNo}, the {@code grantChange} word and the three rights words.
   */
  BANK_GRANT_CHANGED,

  /**
   * The recipient's bank access to an account was withdrawn (REQ-BANK-058), rendered with {@code
   * accountNo} and {@code actor}.
   */
  BANK_GRANT_REVOKED,

  /**
   * Bank staff paid an amount out to the recipient (REQ-BANK-059), rendered with {@code amount},
   * {@code fee}, {@code accountNo} and {@code actor}.
   */
  BANK_PAYOUT_RECEIVED,

  /**
   * Bank staff moved an amount to the recipient's holder, who must take the aUEC over
   * (REQ-BANK-059), rendered with {@code amount} and {@code actor}.
   */
  BANK_HOLDER_TRANSFER_RECEIVED,

  /**
   * Bank staff debited the recipient's account or reversed a booking on it (REQ-BANK-059), rendered
   * with {@code accountNo}, {@code amount}, {@code fee}, the {@code debit} word and {@code actor}.
   */
  BANK_ACCOUNT_DEBITED,

  /** Bank staff directly authorised funds on the recipient's account without a booking. */
  BANK_FUNDS_AUTHORISED,

  /**
   * A bank holder was deactivated but still holds aUEC (REQ-BANK-060), rendered with {@code holder}
   * and {@code balance}.
   */
  BANK_HOLDER_DEACTIVATED_WITH_BALANCE,

  /**
   * A leadership seat holder lacks the {@code KRT Member} role (REQ-ORG-029), rendered with {@code
   * member}, {@code unit}, the {@code seat} and {@code rank} words and the {@code mismatch} word.
   */
  ORG_LEADERSHIP_ROLE_MISMATCH,

  /**
   * A member of the recipient's unit left the organisation (REQ-ORG-030), rendered with {@code
   * member}, {@code unit}, the {@code reason} word and the {@code vacancy} word.
   */
  ORG_MEMBER_DEPARTED,

  /**
   * The recipient's ship or loaner was assigned to a mission unit (REQ-HANGAR-005), rendered with
   * {@code shipType}, {@code mission}, {@code unit} and {@code start}; its {@code kindCode} picks
   * the loaner wording.
   */
  HANGAR_SHIP_ASSIGNED,

  /**
   * An assigned ship falls out of a planned mission (REQ-HANGAR-006), rendered with {@code
   * shipType}, {@code mission} and {@code unit}; its {@code causeCode} picks the text.
   */
  HANGAR_SHIP_REMOVED_FROM_UNIT,

  /**
   * The fitted marks of the recipient's ships were reset (REQ-HANGAR-007), rendered with {@code
   * count}.
   */
  HANGAR_FITTED_RESET,

  /**
   * An admin changed the recipient's hangar (REQ-HANGAR-008), rendered with {@code actor}, the
   * {@code change} word and {@code shipType}.
   */
  HANGAR_CHANGED_BY_ADMIN,

  /**
   * An admin changed the org unit of several of the recipient's ships (REQ-HANGAR-012), rendered
   * with {@code actor} and {@code count}.
   */
  HANGAR_SHIPS_ORG_UNIT_CHANGED_BY_ADMIN,

  /**
   * An admin changed the origin of several of the recipient's ships (REQ-HANGAR-018), rendered with
   * {@code actor} and {@code count}; the origin itself is never named.
   */
  HANGAR_SHIPS_ORIGIN_CHANGED_BY_ADMIN,

  /**
   * An admin hid or showed several of the recipient's loaners (REQ-HANGAR-008, REQ-HANGAR-044),
   * rendered with {@code actor}, the {@code change} word and {@code count}.
   */
  HANGAR_LOANERS_VISIBILITY_CHANGED_BY_ADMIN,

  /**
   * A catalogue trigger made ship types in the recipient's hangar concept ships or flight ready
   * (REQ-HANGAR-030), rendered with the type names {@code conceptShips} and {@code flightReady};
   * its {@code markCode} picks the text.
   */
  HANGAR_CHANGED_BY_CATALOGUE,

  /**
   * The recipient newly holds loaners of types they own import-locked ships of without a pledge id,
   * probably loaners an earlier import created as ships (REQ-HANGAR-043), rendered with the type
   * names {@code loanerTypes}.
   */
  HANGAR_POSSIBLE_FORMER_LOANERS,

  /**
   * Ships left the recipient's hangar and took loadouts along (REQ-LOADOUT-055), rendered with the
   * ship type names {@code ships} and the number of {@code loadouts}; its {@code markCode} picks
   * the singular.
   */
  HANGAR_LOADOUTS_LOST,

  /**
   * A patch change cleared the active loadout of the recipient's ships (REQ-LOADOUT-047), rendered
   * with the patch label {@code patch} and the number of ships {@code count}.
   */
  LOADOUT_ACTIVE_CLEARED_BY_PATCH,

  /**
   * A P4K import made loadouts of the recipient stale (REQ-LOADOUT-022), rendered with the number
   * of {@code ships} and of {@code loadouts}.
   */
  LOADOUT_STALE_AFTER_IMPORT,

  /** An administrator banned the member from sharing by code (REQ-LOADOUT-042). */
  SHARING_BAN_SET,

  /** An administrator lifted the member's sharing ban (REQ-LOADOUT-042). */
  SHARING_BAN_LIFTED,

  /**
   * A shared loadout got its first open report (REQ-LOADOUT-041), rendered with the name of the
   * ship's type {@code shipType}.
   */
  LOADOUT_SHARE_REPORTED,

  /**
   * Three members reported the same value of the loadout calculator (REQ-LCALC-011), rendered with
   * the name of the ship's type {@code shipType}.
   */
  LOADOUT_VALUE_DISPUTED,

  /**
   * An administrator ended the share of the recipient's loadout (REQ-LOADOUT-041), rendered with
   * the name of the ship's type {@code shipType}.
   */
  LOADOUT_SHARE_ENDED_BY_ADMIN,

  /**
   * An administrator deleted a loadout of the recipient (REQ-LOADOUT-036), rendered with the name
   * of the ship's type {@code shipType}.
   */
  LOADOUT_DELETED_BY_ADMIN,

  /**
   * A revision of the loaner matrix waits (REQ-HANGAR-033), rendered with its stamp {@code
   * revision} and the number {@code open} of its open texts; its {@code reasonCode} picks the text.
   */
  LOANER_MATRIX_REVISION_WAITING,
  /**
   * An admin changed the recipient's blueprints (REQ-HANGAR-008), rendered with {@code actor}, the
   * {@code change} word and {@code subject}.
   */
  BLUEPRINT_CHANGED_BY_ADMIN,

  /**
   * An admin cleared the recipient's removable blueprints (REQ-HANGAR-008), rendered with {@code
   * actor} and {@code count}.
   */
  BLUEPRINT_PURGED_BY_ADMIN,

  /**
   * A connected application of the recipient was suspended (REQ-XCH-040), rendered with {@code
   * app}.
   */
  EXCHANGE_CLIENT_SUSPENDED,

  /**
   * A connected application of the recipient is active again (REQ-XCH-040), rendered with {@code
   * app}.
   */
  EXCHANGE_CLIENT_ACTIVATED,

  /**
   * A connected application of the recipient needs an update (REQ-XCH-040), rendered with {@code
   * app} and {@code version}.
   */
  EXCHANGE_CLIENT_UPDATE_REQUIRED,

  /**
   * A connected application of the recipient lost capabilities (REQ-XCH-040), rendered with {@code
   * app} and {@code capabilities}.
   */
  EXCHANGE_CLIENT_CAPABILITY_REMOVED,

  /**
   * The exchange was switched off (REQ-XCH-041); connected applications cannot read or write until
   * it is on again.
   */
  EXCHANGE_SWITCHED_OFF,

  /**
   * An admin switched the bank on for connected applications (REQ-BXCH-006); notifies the admins
   * and the Bankleitung and supersedes the other bank switch notice.
   */
  BANK_EXCHANGE_SWITCHED_ON,

  /**
   * An admin switched the bank off for connected applications (REQ-BXCH-006); notifies the admins
   * and the Bankleitung and supersedes the other bank switch notice.
   */
  BANK_EXCHANGE_SWITCHED_OFF,

  /**
   * An admin switched job orders or their writes on for connected applications (REQ-OXCH-009),
   * rendered with the coded {@code switchCode}; notifies the admins and supersedes the earlier
   * notice about the same switch.
   */
  JOB_ORDER_EXCHANGE_SWITCHED_ON,

  /**
   * An admin switched job orders or their writes off for connected applications (REQ-OXCH-009),
   * rendered with the coded {@code switchCode}; notifies the admins and supersedes the earlier
   * notice about the same switch.
   */
  JOB_ORDER_EXCHANGE_SWITCHED_OFF,

  /**
   * A member pledged a material donation (REQ-SUP-016). The default rule notifies the lead and the
   * Logisticians of the receiving unit, excluding the actor; superseded when the pledge is
   * received, declined or withdrawn.
   */
  SUPPLY_DONATION_PLEDGED,

  /**
   * A receiving unit confirmed a donation, in full or in part (REQ-SUP-016). The default rule
   * notifies the donor; rendered with the unit, the material and the received amount.
   */
  SUPPLY_DONATION_RECEIVED,

  /**
   * A receiving unit declined a pledge (REQ-SUP-016). The default rule notifies the donor; rendered
   * with the unit, the material and the reason code.
   */
  SUPPLY_DONATION_DECLINED,

  /**
   * The job order linked to an open need has stock covering the need's bucket (REQ-SUP-024). The
   * default rule notifies the lead and the Logisticians of the raising unit; superseded when the
   * need is fulfilled or withdrawn.
   */
  SUPPLY_NEED_ORDER_COVERED,

  /**
   * A need was released for purchase (REQ-PUR-024). Rendered with the unit, the material and the
   * amount; superseded when the need is fulfilled or withdrawn.
   */
  PURCHASING_NEED_RELEASED,

  /**
   * A delegate recorded a delivery for acceptance (REQ-PUR-024). Rendered with the deal number, the
   * material and the amount; superseded by the decision.
   */
  PURCHASING_DELIVERY_RECORDED,

  /**
   * A delivery was accepted or rejected (REQ-PUR-024). Rendered with the deal number and an outcome
   * code.
   */
  PURCHASING_DELIVERY_DECIDED,

  /**
   * A deal's settlement is overdue (REQ-PUR-018). Rendered with the deal number; superseded when
   * the settlement is saved.
   */
  PURCHASING_SETTLEMENT_OVERDUE,

  /**
   * Purchasing was paused (REQ-PUR-024). Rendered with a scope code and a reason code; superseded
   * by the resume.
   */
  PURCHASING_PAUSED,

  /** Purchasing was resumed (REQ-PUR-024). Rendered with a scope code. */
  PURCHASING_RESUMED,

  /** The member was appointed Handelsbeauftragter (REQ-PUR-024); superseded by a revocation. */
  PURCHASING_DELEGATE_APPOINTED,

  /** The member's appointment was revoked (REQ-PUR-024). */
  PURCHASING_DELEGATE_REVOKED,

  /**
   * One of the recipient's roles was assigned or withdrawn (REQ-SEC-088), rendered with the coded
   * {@code role} and {@code change} words.
   */
  USER_ROLE_CHANGED;

  /**
   * Whether a member may mute this type (REQ-NOTIF-027). The account-deletion types serve a legal
   * deadline, {@link #EXCHANGE_INSTALLATION_CONNECTED} is the phishing signal and {@link
   * #USER_ROLE_CHANGED} reports a change of access, so none of them can be muted.
   *
   * @return {@code false} for the types a member cannot mute, {@code true} for every other
   */
  public boolean isMutable() {
    return switch (this) {
      case ACCOUNT_DELETION_REQUESTED,
          ACCOUNT_DELETION_REQUEST_DECLINED,
          EXCHANGE_INSTALLATION_CONNECTED,
          PURCHASING_DELIVERY_RECORDED,
          PURCHASING_DELIVERY_DECIDED,
          PURCHASING_SETTLEMENT_OVERDUE,
          PURCHASING_PAUSED,
          PURCHASING_RESUMED,
          PURCHASING_DELEGATE_APPOINTED,
          PURCHASING_DELEGATE_REVOKED,
          SHARING_BAN_SET,
          SHARING_BAN_LIFTED,
          LOADOUT_SHARE_ENDED_BY_ADMIN,
          LOADOUT_DELETED_BY_ADMIN,
          USER_ROLE_CHANGED ->
          false;
      case JOB_ORDER_CREATED,
          JOB_ORDER_UPDATED_BY_REQUESTER,
          JOB_ORDER_UPDATED_BY_RESPONSIBLE,
          BANK_BOOKING_REQUEST_CREATED,
          BANK_BOOKING_REQUEST_CONFIRMED,
          BANK_BOOKING_REQUEST_REJECTED,
          BANK_BOOKING_REQUEST_RESPONSIBLE_CONFIRMED,
          BANK_BOOKING_REQUEST_RESPONSIBLE_REJECTED,
          DISCORD_REGISTRATION_PENDING,
          LOADOUT_SHARE_REPORTED,
          LOADOUT_VALUE_DISPUTED,
          MATERIAL_EXCHANGE_INTEREST_REGISTERED,
          MATERIAL_REQUEST_FULFILLMENT_SIGNALLED,
          EXCHANGE_BULK_UNDO_APPLIED,
          INVENTORY_TRANSFERRED_TO_USER,
          INVENTORY_TRANSFERRED_FROM_USER,
          BANK_BOOKING_REQUEST_UPDATED,
          BANK_ACCOUNT_RESPONSIBLE_ASSIGNED,
          MISSION_RESCHEDULED,
          MISSION_CANCELLED,
          MISSION_DELETED,
          MISSION_REMINDER,
          MISSION_CHECKIN_OPEN,
          MISSION_PARTICIPANT_ADDED_BY_OTHER,
          MISSION_PARTICIPANT_REMOVED_BY_OTHER,
          MISSION_PARTICIPANT_LEFT,
          MISSION_NEVER_ENDED,
          MISSION_RESPONSIBILITY_ASSIGNED,
          MISSION_ROUTE_PLAN_CHANGED,
          OPERATION_PAYOUT_PAID_OUT,
          OPERATION_COMPLETED,
          JOB_ORDER_REASSIGNED,
          JOB_ORDER_FINISHED,
          JOB_ORDER_REOPENED,
          JOB_ORDER_ASSIGNED,
          JOB_ORDER_CLAIM_WITHDRAWN,
          JOB_ORDER_MATERIAL_CONTRIBUTIONS_CHANGED,
          JOB_ORDER_CLARIFICATION_REQUIRED,
          JOB_ORDER_PARTICIPATION_CHANGED,
          JOB_ORDER_MONEY_PROVISIONED,
          JOB_ORDER_MONEY_MOVED,
          JOB_ORDER_MONEY_COMMITMENT_CHANGED,
          REFINERY_ORDER_READY,
          REFINERY_ORDER_CHANGED_BY_OTHER,
          MATERIAL_EXCHANGE_OFFER_UNAVAILABLE,
          MATERIAL_REQUEST_UNAVAILABLE,
          INVENTORY_BOOKED_OUT_BY_OTHER,
          INVENTORY_POOL_CHANGED_BY_OTHER,
          INVENTORY_STOCK_LEVEL_LOW,
          BANK_BOOKING_REQUEST_APPROVED,
          BANK_BOOKING_REQUEST_APPROVAL_NEEDED,
          BANK_GRANT_CHANGED,
          BANK_GRANT_REVOKED,
          BANK_PAYOUT_RECEIVED,
          BANK_HOLDER_TRANSFER_RECEIVED,
          BANK_ACCOUNT_DEBITED,
          BANK_FUNDS_AUTHORISED,
          BANK_HOLDER_DEACTIVATED_WITH_BALANCE,
          ORG_LEADERSHIP_ROLE_MISMATCH,
          ORG_MEMBER_DEPARTED,
          HANGAR_SHIP_ASSIGNED,
          HANGAR_SHIP_REMOVED_FROM_UNIT,
          HANGAR_FITTED_RESET,
          HANGAR_CHANGED_BY_ADMIN,
          HANGAR_SHIPS_ORG_UNIT_CHANGED_BY_ADMIN,
          HANGAR_SHIPS_ORIGIN_CHANGED_BY_ADMIN,
          HANGAR_LOANERS_VISIBILITY_CHANGED_BY_ADMIN,
          HANGAR_CHANGED_BY_CATALOGUE,
          HANGAR_POSSIBLE_FORMER_LOANERS,
          HANGAR_LOADOUTS_LOST,
          LOADOUT_ACTIVE_CLEARED_BY_PATCH,
          LOADOUT_STALE_AFTER_IMPORT,
          LOANER_MATRIX_REVISION_WAITING,
          BLUEPRINT_CHANGED_BY_ADMIN,
          BLUEPRINT_PURGED_BY_ADMIN,
          EXCHANGE_CLIENT_SUSPENDED,
          EXCHANGE_CLIENT_ACTIVATED,
          EXCHANGE_CLIENT_UPDATE_REQUIRED,
          EXCHANGE_CLIENT_CAPABILITY_REMOVED,
          EXCHANGE_SWITCHED_OFF,
          BANK_EXCHANGE_SWITCHED_ON,
          BANK_EXCHANGE_SWITCHED_OFF,
          JOB_ORDER_EXCHANGE_SWITCHED_ON,
          JOB_ORDER_EXCHANGE_SWITCHED_OFF,
          SUPPLY_DONATION_PLEDGED,
          SUPPLY_DONATION_RECEIVED,
          SUPPLY_DONATION_DECLINED,
          SUPPLY_NEED_ORDER_COVERED,
          PURCHASING_NEED_RELEASED ->
          true;
    };
  }
}
