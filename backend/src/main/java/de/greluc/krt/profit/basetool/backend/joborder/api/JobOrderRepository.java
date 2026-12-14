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

package de.greluc.krt.profit.basetool.backend.joborder.api;

import de.greluc.krt.profit.basetool.backend.inventory.api.JobOrderEarmark;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Spring Data repository for Job Order. */
@Repository
public interface JobOrderRepository extends JpaRepository<JobOrder, UUID> {

  /**
   * Counts job orders in the given lifecycle status, backing the {@code basetool_job_order_open_*}
   * queue-depth gauge (REQ-OBS-011).
   *
   * @param status the bounded lifecycle status to count
   * @return the number of job orders in that status
   */
  long countByStatus(JobOrderStatus status);

  /**
   * Finds the creation timestamp of the oldest job order in the given status, for the "oldest open
   * job order age" gauge (REQ-OBS-011).
   *
   * @param status the bounded lifecycle status to scan (typically {@code OPEN})
   * @return the earliest {@code createdAt} in that status, or {@code null} when none exists
   */
  @Query("SELECT MIN(o.createdAt) FROM JobOrder o WHERE o.status = :status")
  Instant findOldestCreatedAtByStatus(@Param("status") JobOrderStatus status);

  /**
   * Derived Spring-Data query - returns entities matching {@code Id}. Eagerly fetches the
   * configured relations via {@code @EntityGraph}.
   */
  @EntityGraph(
      attributePaths = {
        "materials",
        "materials.material",
        "handovers",
        "handovers.items",
        "handovers.items.material",
        "assignees",
        "assignees.user",
        "responsibleOrgUnit",
        "requestingOrgUnit"
      })
  @Override
  Optional<JobOrder> findById(UUID id);

  /**
   * Loads every {@code OPEN} or {@code IN_PROGRESS} job order with its material lines and item
   * lines, ordered by ascending {@code priority} (nulls last), then descending {@code displayId}.
   *
   * <p>Each order is returned exactly once (REQ-ORDERS-018). Handovers are not fetched, and neither
   * are the game items, blueprints and materials the lines reference: they batch-load by id when
   * read (REQ-DATA-003).
   *
   * @return the active stock orders in queue order
   */
  @EntityGraph(
      attributePaths = {
        "materials",
        "items",
        "items.materials",
        "responsibleOrgUnit",
        "requestingOrgUnit"
      })
  @Query(
      "SELECT o FROM JobOrder o WHERE "
          + JobOrderScope.STOCK_KINDS
          + " AND o.status IN ('OPEN', 'IN_PROGRESS') ORDER BY o.priority ASC NULLS LAST,"
          + " o.displayId DESC")
  List<JobOrder> findAllActiveWithMaterials();

  /**
   * Loads permitted active references in queue order with both material-requirement branches.
   *
   * <p>The game items, blueprints and materials the lines reference are not fetched; they
   * batch-load by id when read (REQ-DATA-003).
   *
   * @param isAdminAllScope whether the caller reads every order
   * @param activeOrgUnitId the effective pinned unit, absent when unpinned
   * @param memberOrgUnitIds the current authorized unit scope
   * @param callerId the caller identity for personal assignments
   * @return complete references ordered by priority, then newest number
   */
  @EntityGraph(
      attributePaths = {
        "materials",
        "items",
        "items.materials",
        "responsibleOrgUnit",
        "requestingOrgUnit"
      })
  @Query(
      "SELECT o FROM JobOrder o WHERE "
          + JobOrderScope.READ_PREDICATE
          + " AND "
          + JobOrderScope.STOCK_KINDS
          + " AND o.status IN ('OPEN', 'IN_PROGRESS') ORDER BY o.priority ASC NULLS LAST,"
          + " o.displayId DESC")
  List<JobOrder> findReadableActiveWithMaterials(
      @Param("isAdminAllScope") boolean isAdminAllScope,
      @Param("activeOrgUnitId") @Nullable UUID activeOrgUnitId,
      @Param("memberOrgUnitIds") Collection<UUID> memberOrgUnitIds,
      @Param("callerId") UUID callerId);

  /**
   * Loads the orders in the given statuses that one of the given org units is responsible for, with
   * both kinds' requirement branches and both org units, for the exchange's org demand
   * (REQ-XCH-018, REQ-XCH-047).
   *
   * <p>The game items, blueprints and materials the lines reference are not fetched; they
   * batch-load by id when read (REQ-DATA-003).
   *
   * @param statuses the statuses to keep; never empty
   * @param orgUnitIds the responsible org units; never empty
   * @return the orders, ordered by {@code displayId}
   */
  @EntityGraph(
      attributePaths = {
        "materials",
        "items",
        "items.materials",
        "responsibleOrgUnit",
        "requestingOrgUnit"
      })
  @Query(
      "SELECT o FROM JobOrder o WHERE "
          + JobOrderScope.STOCK_KINDS
          + " AND o.responsibleOrgUnit.id IN :orgUnitIds AND o.status IN :statuses ORDER BY"
          + " o.displayId ASC")
  List<JobOrder> findOpenForExchangeDemand(
      @Param("statuses") Collection<JobOrderStatus> statuses,
      @Param("orgUnitIds") Collection<UUID> orgUnitIds);

  /**
   * Loads the orders in the given statuses that one of the given org units is responsible for,
   * without any association, for the job-order picker of a need (REQ-SUP-003).
   *
   * @param statuses the statuses to keep; never empty
   * @param orgUnitIds the responsible org units; never empty
   * @return the orders, ordered by descending {@code displayId}
   */
  @Query(
      "SELECT o FROM JobOrder o WHERE "
          + JobOrderScope.STOCK_KINDS
          + " AND o.responsibleOrgUnit.id IN :orgUnitIds AND o.status IN :statuses ORDER BY"
          + " o.displayId DESC")
  List<JobOrder> findByResponsibleOrgUnitsAndStatuses(
      @Param("statuses") Collection<JobOrderStatus> statuses,
      @Param("orgUnitIds") Collection<UUID> orgUnitIds);

  /**
   * Loads the given orders with both kinds' material requirement branches, for the coverage a
   * linked need shows (REQ-SUP-023).
   *
   * <p>The materials the lines reference are not fetched; they batch-load by id when read
   * (REQ-DATA-003).
   *
   * @param ids the orders; never empty
   * @return the existing orders among {@code ids}, in no particular order
   */
  @EntityGraph(attributePaths = {"materials", "items", "items.materials", "responsibleOrgUnit"})
  @Query("SELECT o FROM JobOrder o WHERE o.id IN :ids")
  List<JobOrder> findAllWithMaterialRequirements(@Param("ids") Collection<UUID> ids);

  /**
   * Scoped, unpaged list of the orders in the given statuses with both kinds' material requirement
   * branches, for the cross-order material-demand overview (REQ-ORDERS-034). Scope is applied in
   * SQL via {@link JobOrderScope#READ_PREDICATE}.
   *
   * <p>Unpaged because the result is aggregated into sums (ADR-0104); callers bound it by passing
   * only non-terminal statuses. The materials the lines reference are not fetched; they batch-load
   * by id when read (REQ-DATA-003).
   *
   * @param statuses the statuses to keep; never empty.
   * @param isAdminAllScope {@code true} iff the caller is an admin without an active pin, which
   *     disables the scope filter.
   * @param activeOrgUnitId the single OrgUnit the caller is pinned to, or {@code null}.
   * @param memberOrgUnitIds the OrgUnits the caller belongs to (non-admin path); empty for admins
   *     and anonymous callers.
   * @return the scoped orders with their requirement branches loaded, ordered by {@code displayId}.
   */
  @EntityGraph(
      attributePaths = {
        "materials",
        "items",
        "items.materials",
        "responsibleOrgUnit",
        "requestingOrgUnit"
      })
  @Query(
      "SELECT o FROM JobOrder o WHERE "
          + JobOrderScope.READ_PREDICATE
          + " AND "
          + JobOrderScope.STOCK_KINDS
          + " AND o.status IN :statuses ORDER BY o.displayId ASC")
  List<JobOrder> findScopedOrdersWithMaterialRequirements(
      @Param("statuses") Collection<JobOrderStatus> statuses,
      @Param("isAdminAllScope") boolean isAdminAllScope,
      @Param("activeOrgUnitId") @Nullable UUID activeOrgUnitId,
      @Param("memberOrgUnitIds") Collection<UUID> memberOrgUnitIds,
      @Param("callerId") UUID callerId);

  /**
   * Unscoped list of the orders in the given statuses that the given units requested, with both
   * kinds' requirement branches and the requested items, for the requested amount of the minimum
   * stock levels (REQ-INV-067).
   *
   * <p>Unpaged because the result is aggregated into sums; callers pass only non-terminal statuses.
   * The game items and materials the lines reference are not fetched; they batch-load by id when
   * read (REQ-DATA-003).
   *
   * @param statuses the statuses to keep; never empty.
   * @param requestingOrgUnitIds the requesting units; never empty.
   * @return the orders with their requirement branches loaded.
   */
  @EntityGraph(attributePaths = {"materials", "items", "items.materials", "requestingOrgUnit"})
  @Query(
      "SELECT o FROM JobOrder o WHERE o.status IN :statuses"
          + " AND o.requestingOrgUnit.id IN :requestingOrgUnitIds")
  List<JobOrder> findRequestedBy(
      @Param("statuses") Collection<JobOrderStatus> statuses,
      @Param("requestingOrgUnitIds") Collection<UUID> requestingOrgUnitIds);

  /**
   * Scoped, paged job-order list behind {@code GET /api/v1/orders}, combining visibility scope,
   * status filter and optional squadron display filter.
   *
   * <p>All display filters narrow the common read predicate. Only the two org units are fetched;
   * collections batch-load (REQ-DATA-003).
   *
   * @param statuses status values to keep; pass the full enum set to disable status filtering
   *     (never empty).
   * @param noSquadronFilter {@code true} to disable the squadron display filter.
   * @param squadronIds the squadron ids to match on either side; never empty, pass a placeholder
   *     when {@code noSquadronFilter} is {@code true}.
   * @param processingFilter {@code true} to keep only orders a unit in {@code processingOrgUnitIds}
   *     is responsible for.
   * @param processingOrgUnitIds the org units whose processing queue is asked for; never empty,
   *     pass a placeholder when {@code processingFilter} is {@code false}.
   * @param isAdminAllScope {@code true} iff the caller is an admin without an active selection,
   *     which disables the scope filter.
   * @param activeOrgUnitId the single OrgUnit the caller is pinned to, or {@code null}.
   * @param memberOrgUnitIds the OrgUnits the caller belongs to (non-admin path); empty for admins
   *     and anonymous callers.
   * @param callerId the caller's user id for the assignee grant; a placeholder when unknown.
   * @param pageable page request.
   * @return paged job orders visible to the caller, matching the status and squadron filters.
   */
  @EntityGraph(attributePaths = {"responsibleOrgUnit", "requestingOrgUnit"})
  @Query(
      "SELECT o FROM JobOrder o WHERE "
          + JobOrderScope.READ_PREDICATE
          + " AND o.type IN :types AND o.status IN :statuses AND (:noSquadronFilter = TRUE OR"
          + " o.responsibleOrgUnit.id IN :squadronIds OR o.requestingOrgUnit.id IN :squadronIds)"
          + " AND (:processingFilter = FALSE OR o.responsibleOrgUnit.id IN :processingOrgUnitIds"
          + " OR EXISTS (SELECT p.id FROM JobOrderParticipation p WHERE p.jobOrder = o"
          + " AND p.active = true AND p.claimingOrgUnit.id IN :processingOrgUnitIds))")
  Page<JobOrder> findScopedJobOrders(
      @Param("statuses") List<JobOrderStatus> statuses,
      @Param("noSquadronFilter") boolean noSquadronFilter,
      @Param("squadronIds") @Nullable Collection<UUID> squadronIds,
      @Param("processingFilter") boolean processingFilter,
      @Param("processingOrgUnitIds") Collection<UUID> processingOrgUnitIds,
      @Param("isAdminAllScope") boolean isAdminAllScope,
      @Param("activeOrgUnitId") @Nullable UUID activeOrgUnitId,
      @Param("memberOrgUnitIds") Collection<UUID> memberOrgUnitIds,
      @Param("callerId") UUID callerId,
      @Param("types") List<JobOrderType> types,
      Pageable pageable);

  /**
   * Paged list of the orders on which {@code callerId} holds an assignee entry, behind {@code GET
   * /api/v1/orders?assignedToMe=true} (REQ-ORDERS-040). The entry is the visibility grant itself
   * (REQ-ORDERS-047), so no tenancy predicate applies.
   *
   * @param statuses status values to keep; pass the full enum set to disable status filtering
   *     (never empty).
   * @param callerId the caller's user id.
   * @param pageable page request (carries the sort).
   * @return paged job orders the caller is an assignee of.
   */
  @EntityGraph(attributePaths = {"responsibleOrgUnit", "requestingOrgUnit"})
  @Query(
      """
      SELECT o FROM JobOrder o WHERE o.type IN :types AND o.status IN :statuses AND EXISTS
      (SELECT 1 FROM JobOrderAssignee a WHERE a.jobOrder = o AND a.user.id = :callerId)
      """)
  Page<JobOrder> findAssignedJobOrders(
      @Param("statuses") List<JobOrderStatus> statuses,
      @Param("callerId") UUID callerId,
      @Param("types") List<JobOrderType> types,
      Pageable pageable);

  /**
   * The orders whose number starts with {@code numberPrefix} that the caller may open from the
   * order list: the scoped orders when {@code scoped} is set, and always the orders the caller is
   * an assignee of (REQ-ORDERS-047), by ascending number.
   *
   * @param numberPrefix the digits the number starts with.
   * @param scoped whether the caller may use the scoped order list.
   * @param isAdminAllScope {@code true} iff the caller is an admin without an active pin.
   * @param activeOrgUnitId the single OrgUnit the caller is pinned to, or {@code null}.
   * @param memberOrgUnitIds the OrgUnits the caller belongs to (non-admin path).
   * @param callerId the caller's user id for the assignee grant; a placeholder when unknown.
   * @param pageable page request carrying the limit.
   * @return the matching orders, at most one page.
   */
  @Query(
      "SELECT o FROM JobOrder o WHERE CAST(o.displayId AS string) LIKE CONCAT(:numberPrefix, '%')"
          + " AND (:scoped = true OR "
          + JobOrderScope.READ_PREDICATE
          + ") ORDER BY o.displayId ASC")
  List<JobOrder> findVisibleByNumberPrefix(
      @Param("numberPrefix") String numberPrefix,
      @Param("scoped") boolean scoped,
      @Param("isAdminAllScope") boolean isAdminAllScope,
      @Param("activeOrgUnitId") @Nullable UUID activeOrgUnitId,
      @Param("memberOrgUnitIds") Collection<UUID> memberOrgUnitIds,
      @Param("callerId") UUID callerId,
      Pageable pageable);

  /**
   * Whether {@code userId} holds an assignee entry on any job order.
   *
   * @param userId the user to check.
   * @return {@code true} iff at least one entry exists.
   */
  boolean existsByAssigneesUserId(UUID userId);

  /**
   * Tests whether a current unit scope owns an existing processing queue.
   *
   * @param unitIds the current authorized units, never empty
   * @return whether at least one current responsibility matches
   */
  boolean existsByResponsibleOrgUnitIdIn(Collection<UUID> unitIds);

  /**
   * Requester-side paged job-order list (REQ-ORDERS-023): orders whose {@code requestingOrgUnit} is
   * one of {@code requesterOrgUnitIds} and whose status is in {@code statuses}, regardless of the
   * responsible side. Sorted by the {@link Pageable}.
   *
   * @param statuses status values to keep; pass the full enum set to disable status filtering
   *     (never empty).
   * @param requesterOrgUnitIds the org units in the caller's requester scope; never empty.
   * @param pageable page request (carries the sort).
   * @return paged job orders the caller's org units requested.
   */
  @EntityGraph(attributePaths = {"responsibleOrgUnit", "requestingOrgUnit"})
  @Query(
      """
      SELECT o FROM JobOrder o WHERE o.requestingOrgUnit.id IN :requesterOrgUnitIds
      AND o.status IN :statuses AND o.type IN :types
      """)
  Page<JobOrder> findRequestedOrders(
      @Param("statuses") List<JobOrderStatus> statuses,
      @Param("requesterOrgUnitIds") Collection<UUID> requesterOrgUnitIds,
      @Param("types") List<JobOrderType> types,
      Pageable pageable);

  /**
   * Loads one job order with its item lines and each line's blueprint and game item in a single
   * query, for the item blueprint-coverage view. A {@code MATERIAL} order has no items.
   *
   * @param id the job-order id
   * @return the order with items, blueprints and game items loaded, or empty when the id is unknown
   */
  @Query(
      """
      SELECT o FROM JobOrder o
      LEFT JOIN FETCH o.items i
      LEFT JOIN FETCH i.blueprint
      LEFT JOIN FETCH i.gameItem
      WHERE o.id = :id
      """)
  Optional<JobOrder> findByIdWithItemBlueprints(@Param("id") UUID id);

  /**
   * Loads affected order identities in stable pages before eligibility maintenance.
   *
   * @param unitIds the changed responsibility or claiming units
   * @param pageable the bounded identity page
   * @return affected identities in ascending order
   */
  @Query(
      "SELECT o.id FROM JobOrder o WHERE o.responsibleOrgUnit.id IN :unitIds OR EXISTS (SELECT c.id"
          + " FROM MaterialClaim c WHERE c.jobOrder = o AND c.claimingOrgUnit.id IN :unitIds) OR"
          + " EXISTS (SELECT p.id FROM JobOrderParticipation p WHERE p.jobOrder = o AND"
          + " p.claimingOrgUnit.id IN :unitIds) ORDER BY o.id")
  List<UUID> findIdsAffectedByUnits(@Param("unitIds") Collection<UUID> unitIds, Pageable pageable);

  /**
   * Loads order parties and active-account facts for one bounded clarification batch.
   *
   * @param ids the affected order identifiers
   * @return order rows with their units and assignee accounts
   */
  @EntityGraph(
      attributePaths = {"responsibleOrgUnit", "requestingOrgUnit", "assignees", "assignees.user"})
  List<JobOrder> findNotificationContextByIdIn(Collection<UUID> ids);

  /**
   * Counts every order whose current responsibility fails the active Profit hierarchy.
   *
   * @return the bounded clarification backlog across all lifecycle states
   */
  @Query(
      "SELECT COUNT(o) FROM JobOrder o WHERE NOT EXISTS (SELECT p.id FROM OrgUnit p WHERE TYPE(p) ="
          + " Bereich AND p.active = true AND p.department ="
          + " de.greluc.krt.profit.basetool.backend.orgunit.api.Department.PROFIT AND"
          + " (o.originalProfitOrgUnitId IS NULL OR o.originalProfitOrgUnitId = p.id) AND"
          + " o.responsibleOrgUnit.active = true AND (o.responsibleOrgUnit.id = p.id OR"
          + " (TYPE(o.responsibleOrgUnit) IN (Squadron, SpecialCommand) AND"
          + " o.responsibleOrgUnit.parent.id = p.id)))")
  long countInvalidResponsibilities();

  /**
   * Returns the highest priority across all job orders, used to assign a new order's priority;
   * empty when there are no orders.
   */
  @Query("SELECT MAX(o.priority) FROM JobOrder o")
  Optional<Integer> findMaxPriority();

  /**
   * Acquires a {@link LockModeType#PESSIMISTIC_WRITE} on every job-order ordered by id. Used by the
   * bulk priority-reorder flow to serialise concurrent re-shuffles and avoid the optimistic-locking
   * conflicts that would otherwise fall out of the {@code @Version} bumps - see the "Pessimistic
   * locking for bulk reorders" note in docs/agents/backend-concurrency.md.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT o FROM JobOrder o ORDER BY o.id")
  List<JobOrder> lockAllJobOrders();

  /**
   * Locks the priority sequence without comparing an information edit's managed entity version.
   *
   * @return the locked order identities in queue lock order
   */
  @Query(value = "SELECT id FROM job_order ORDER BY id FOR NO KEY UPDATE", nativeQuery = true)
  List<UUID> lockPriorityQueueRows();

  /**
   * Locks the order's mutable scalars after the complete material and stock resources are held.
   *
   * @param id the order being edited
   * @return the locked order id, or empty after deletion
   */
  @Query(value = "SELECT id FROM job_order WHERE id = :id FOR NO KEY UPDATE", nativeQuery = true)
  Optional<UUID> lockForScopedEdit(@Param("id") UUID id);

  /**
   * Checks the permanent hard-delete boundary while the caller holds the order write guard.
   *
   * @param orderId the aUEC order
   * @return whether a monetary submission was durably accepted
   */
  @Query(
      value =
          """
          SELECT EXISTS (SELECT 1 FROM job_order_money_operation WHERE order_id = :orderId)
              OR EXISTS (SELECT 1 FROM job_order_linked_money_attempt WHERE order_id = :orderId)
          """,
      nativeQuery = true)
  boolean hasDurableMoneySubmission(@Param("orderId") UUID orderId);

  /**
   * Checks whether the caller is a currently linked holder or recipient in any money order.
   *
   * @param callerId the account whose workspace admission is checked
   * @return whether one valid personal order relationship exists
   */
  @Query("SELECT COUNT(o) > 0 FROM JobOrder o WHERE " + JobOrderScope.MONEY_PARTICIPANT_LINK)
  boolean hasMoneyWorkspaceReadGrant(@Param("callerId") UUID callerId);

  /**
   * Checks the current holder or recipient relationship to a money order.
   *
   * @param orderId the order the caller would read
   * @param callerId the account requesting it
   * @return whether the linked participant may read the order
   */
  @Query(
      "SELECT COUNT(o) > 0 FROM JobOrder o WHERE o.id = :orderId AND "
          + JobOrderScope.MONEY_PARTICIPANT_LINK)
  boolean hasMoneyPersonalReadGrant(
      @Param("orderId") UUID orderId, @Param("callerId") UUID callerId);

  /**
   * Checks the current personal holder link for one order, independently of status and balance.
   *
   * @param orderId the order the caller would read
   * @param callerId the account requesting it
   * @return whether a current authorised link grants full order reading
   */
  @Query(
      "SELECT COUNT(h) > 0 FROM JobOrderMoneyHolder h WHERE h.orderId = :orderId AND "
          + JobOrderScope.ACTIVE_HOLDER_LINK)
  boolean hasMoneyHolderReadGrant(@Param("orderId") UUID orderId, @Param("callerId") UUID callerId);

  /**
   * Locks all planned earmark targets in priority-queue row order after physical stock locks.
   *
   * @param ids the order targets
   * @return the existing locked target identities
   */
  @Query(
      value = "SELECT id FROM job_order WHERE id IN (:ids) ORDER BY id FOR NO KEY UPDATE",
      nativeQuery = true)
  List<UUID> lockForOrderEarmarks(@Param("ids") Collection<UUID> ids);

  /** The two-key PostgreSQL advisory namespace of an order's ITEM fulfillment section. */
  int ITEM_FULFILLMENT_LOCK_SPACE = 0x4A4F4946;

  /**
   * Serializes item fulfillment before any line snapshot, stock resource or priority queue lock.
   *
   * @param id the order whose item section is changing
   * @return always one
   */
  @Query(
      value =
          "SELECT 1 FROM pg_advisory_xact_lock("
              + ITEM_FULFILLMENT_LOCK_SPACE
              + ", hashtext(CAST(:id AS text)))",
      nativeQuery = true)
  int lockItemFulfillment(@Param("id") UUID id);

  /** Returns every job order the given user is an assignee of. */
  @Query("SELECT j FROM JobOrder j JOIN j.assignees a WHERE a.user.id = :userId")
  List<JobOrder> findByAssigneeId(@Param("userId") UUID userId);

  /**
   * Removes the given user from every job-order's assignee set via a direct delete on the join
   * table. Native query because a JPQL bulk-delete on a {@code @ManyToMany} association would
   * require loading every job-order first.
   */
  @Modifying
  @Query(value = "DELETE FROM job_order_assignees WHERE user_id = :userId", nativeQuery = true)
  void removeAssignee(@Param("userId") UUID userId);

  /**
   * Replaces a contact-person {@code handle} matching case-insensitively with the erasure sentinel
   * (REQ-SEC-062).
   *
   * <p>The column is free text with no user id, so it is matched on text alone and may over-match;
   * the admin reviews the Personensuche hits before granting.
   *
   * @param handle the contact spelling to erase; compared case-insensitively
   * @param sentinel {@code HandleAnonymisation#SENTINEL}
   * @return the number of rows rewritten
   */
  @Modifying
  @Query(
      """
      UPDATE JobOrder o SET o.handle = :sentinel,
        o.moneyInformationVersion = o.moneyInformationVersion + 1
      WHERE lower(o.handle) = lower(:handle) AND o.handle <> :sentinel
      """)
  int anonymiseHandle(@Param("handle") String handle, @Param("sentinel") String sentinel);

  /**
   * Loads what the Lager shows of the given job orders in one read (plan §7.5 P3-5d).
   *
   * @param ids the job orders
   * @return the existing orders' id and running number
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.inventory.api.JobOrderEarmark(
      o.id, o.displayId) FROM JobOrder o WHERE o.id IN :ids
      """)
  List<JobOrderEarmark> findEarmarks(@Param("ids") Collection<UUID> ids);

  /**
   * Replaces the requester handle of the given orders, for the name retention (REQ-DATA-047).
   *
   * @param orderIds the locked orders
   * @param sentinel {@code HandleAnonymisation#SENTINEL}
   * @return the number of orders changed
   */
  @Modifying
  @Query(
      """
      UPDATE JobOrder o SET o.handle = :sentinel,
        o.moneyInformationVersion = o.moneyInformationVersion + 1
      WHERE o.id IN :orderIds AND o.handle <> :sentinel
      """)
  int clearHandles(@Param("orderIds") List<UUID> orderIds, @Param("sentinel") String sentinel);
}
