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

package de.greluc.krt.profit.basetool.backend.refinery.web;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationReferenceDto;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.kernel.PageResponse;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.platform.api.PaginationUtil;
import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryOrderCountsDto;
import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryOrderDto;
import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryOrderListDto;
import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryOrderStatus;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryAccessPolicy;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryOrder;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryOrderCreateRequest;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryOrderFilter;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryOrderMapper;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryOrderQueryService;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryOrderService;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryOrderStoreDto;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryOrderStoreService;
import de.greluc.krt.profit.basetool.backend.refinery.internal.RefineryOrderUpdateRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST surface for refinery orders: user endpoints that derive the caller from the JWT, and
 * admin/officer endpoints under {@code /all} and {@code /users/{userId}} that take the target user
 * from the URL.
 */
@RestController
@RequestMapping("/api/v1/refinery-orders")
@RequiredArgsConstructor
@Transactional
public class RefineryOrderController {

  /** Sort keys of the order lists; {@code endsAt} is the run's end, computed by the database. */
  private static final Set<String> LIST_SORT_FIELDS =
      Set.of("startedAt", "endsAt", "durationMinutes", "expenses", "id");

  private final RefineryOrderService refineryOrderService;
  private final RefineryOrderQueryService refineryOrderQueryService;
  private final RefineryOrderStoreService refineryOrderStoreService;
  private final UserService userService;
  private final RefineryOrderMapper mapper;
  private final RefineryAccessPolicy refineryAccessPolicy;

  /**
   * Returns the segment totals under the selected owner or tenant scope.
   *
   * @param jwt the calling member's token
   * @param onlyMine whether only the caller's orders are counted
   * @param locationId optional storage place the counted orders are at (REQ-REFINERY-031)
   * @return the four segment totals
   */
  @GetMapping("/counts")
  @PreAuthorize("isAuthenticated()")
  @Transactional(readOnly = true)
  public RefineryOrderCountsDto counts(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "false") boolean onlyMine,
      @RequestParam(required = false) UUID locationId) {
    return refineryOrderQueryService.countSegments(
        userService.getUserIdFromJwt(jwt), onlyMine, locationId);
  }

  /**
   * Returns the storage places of the orders under the selected owner or tenant scope, the choice
   * of the list's location filter (REQ-REFINERY-031).
   *
   * @param jwt the calling member's token
   * @param onlyMine whether only the caller's orders count
   * @return each place once, by name
   */
  @GetMapping("/locations")
  @PreAuthorize("isAuthenticated()")
  @Transactional(readOnly = true)
  public List<LocationReferenceDto> listLocations(
      @AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "false") boolean onlyMine) {
    return refineryOrderQueryService.getListLocations(userService.getUserIdFromJwt(jwt), onlyMine);
  }

  /**
   * Lists the calling user's own refinery orders, one page under the list filters
   * (REQ-REFINERY-019).
   *
   * @param jwt the caller's token, whose user owns the listed orders
   * @param status optional status filter; absent means every status
   * @param ready {@code true} keeps only orders whose end is unknown or at or before now
   * @param q optional case-insensitive substring search over the owner's names, the location, the
   *     refining method and the goods' input and output materials
   * @param locationId optional storage place the orders are at (REQ-REFINERY-031)
   * @param page zero-based page index
   * @param size page size
   * @param sort {@code field,asc|desc} over {@code startedAt}, {@code endsAt}, {@code
   *     durationMinutes}, {@code expenses} and {@code id}; default {@code startedAt}
   * @return paged refinery-order list DTOs
   */
  @GetMapping("/my-orders")
  @PreAuthorize("isAuthenticated()")
  @Transactional(readOnly = true)
  public PageResponse<RefineryOrderListDto> getMyRefineryOrders(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) List<RefineryOrderStatus> status,
      @RequestParam(required = false) Boolean ready,
      @RequestParam(required = false) String q,
      @RequestParam(required = false) UUID locationId,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @RequestParam(required = false) String sort) {
    Pageable pageable =
        PaginationUtil.createPageRequest(page, size, sort, LIST_SORT_FIELDS, "startedAt");
    Page<RefineryOrder> p =
        refineryOrderQueryService.getMyRefineryOrders(
            userService.getUserIdFromJwt(jwt),
            new RefineryOrderFilter(status, Boolean.TRUE.equals(ready), q, locationId),
            pageable);
    return PageResponse.of(p.map(this::toListDto));
  }

  /**
   * Fetches a single refinery order. Read access is gated entirely by the {@code @PreAuthorize}
   * SpEL ({@code @refineryAccessPolicy.canSeeRefineryOrder(#id)}); the body just maps the resolved
   * order to its DTO, enriched with the per-material yield bonus for the order's location.
   *
   * @return the refinery-order DTO
   */
  @GetMapping("/{id}")
  @PreAuthorize("isAuthenticated() and @refineryAccessPolicy.canSeeRefineryOrder(#id)")
  @Transactional(readOnly = true)
  public RefineryOrderDto getRefineryOrder(@PathVariable @NotNull UUID id) {
    RefineryOrder order = refineryOrderQueryService.getRefineryOrder(id);
    return mapper.toDto(
        order, refineryOrderQueryService.getYieldBonusByMaterialForLocation(order.getLocation()));
  }

  /**
   * Lists refinery orders linked to a mission: a caller sees their own orders and every order of
   * the units in which they are Logistician.
   *
   * <p>Refinery is strict-staffel, so a foreign squadron's orders stay hidden even on a mission
   * that is visible to other squadrons.
   *
   * @return list of refinery-order list DTOs
   */
  @GetMapping
  @PreAuthorize("isAuthenticated()")
  @Transactional(readOnly = true)
  public List<RefineryOrderListDto> getMissionRefineryOrders(
      @AuthenticationPrincipal Jwt jwt, @RequestParam @NotNull UUID missionId) {
    return refineryOrderQueryService
        .getMissionRefineryOrdersForCaller(missionId, userService.getUserIdFromJwt(jwt))
        .stream()
        .map(this::toListDto)
        .toList();
  }

  /**
   * Creates a refinery order owned by the caller. Creating for another member goes through {@link
   * #createUserRefineryOrder}, whose per-target gate reads the member from the path (REQ-SEC-005).
   *
   * @param jwt the caller's token, whose user owns the order
   * @param request the order to create
   * @return the persisted DTO
   */
  @PostMapping
  @PreAuthorize("isAuthenticated()")
  public RefineryOrderDto createMyRefineryOrder(
      @AuthenticationPrincipal Jwt jwt,
      @RequestBody @Valid @NotNull RefineryOrderCreateRequest request) {
    RefineryOrder saved =
        refineryOrderService.createRefineryOrder(
            userService.getUserIdFromJwt(jwt), mapper.toEntity(request), request.owningOrgUnitId());
    return mapper.toDto(
        saved, refineryOrderQueryService.getYieldBonusByMaterialForLocation(saved.getLocation()));
  }

  /**
   * Updates a refinery order for its owner or a Logistician of its unit, the rule of the gate
   * (REQ-REFINERY-019). The order is row-locked before it is read, and a caller who is no
   * Logistician of it must still own the locked row.
   *
   * @param jwt the caller's token
   * @param id the order to update
   * @param request the new values, the parts to write and the echoed section counters
   * @return the persisted DTO
   */
  @PutMapping("/{id}")
  @PreAuthorize("isAuthenticated() and @refineryAccessPolicy.canEditRefineryOrder(#id)")
  public RefineryOrderDto updateMyRefineryOrder(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable @NotNull UUID id,
      @RequestBody @Valid @NotNull RefineryOrderUpdateRequest request) {
    UUID callerId = userService.getUserIdFromJwt(jwt);
    RefineryOrder existing = refineryOrderService.lockRefineryOrder(id);

    boolean isLogistician = refineryAccessPolicy.isLogisticianOfOrder(id);

    UUID targetUserId = callerId;
    if (isLogistician) {
      if (existing.getOwner() != null) {
        targetUserId = existing.getOwner().getId();
      }
    } else {
      if (existing.getOwner() == null || !existing.getOwner().getId().equals(callerId)) {
        throw new AccessDeniedException("Access denied: You do not own this refinery order");
      }
    }

    RefineryOrder saved = update(targetUserId, id, request, isLogistician);
    return mapper.toDto(
        saved, refineryOrderQueryService.getYieldBonusByMaterialForLocation(saved.getLocation()));
  }

  /**
   * Cancels (soft-deletes) a refinery order. Same owner-vs-logistician rule as {@link
   * #updateMyRefineryOrder}; the order is row-locked before it is read.
   */
  @DeleteMapping("/{id}")
  @PreAuthorize("isAuthenticated() and @refineryAccessPolicy.canEditRefineryOrder(#id)")
  public void deleteMyRefineryOrder(
      @AuthenticationPrincipal Jwt jwt, @PathVariable @NotNull UUID id) {
    UUID callerId = userService.getUserIdFromJwt(jwt);
    refineryOrderService.deleteRefineryOrder(callerId, id, lockAndCheckLogistician(id));
  }

  /**
   * Completes a refinery order by storing the refined output as inventory items at the chosen
   * target location; the order is row-locked before it is read.
   */
  @PostMapping("/{id}/store")
  @PreAuthorize("isAuthenticated() and @refineryAccessPolicy.canEditRefineryOrder(#id)")
  public void storeMyRefineryOrder(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable @NotNull UUID id,
      @RequestBody @Valid @NotNull RefineryOrderStoreDto dto) {
    UUID callerId = userService.getUserIdFromJwt(jwt);
    refineryOrderStoreService.storeRefineryOrder(callerId, id, dto, lockAndCheckLogistician(id));
  }

  /**
   * Lists the refinery orders in the caller's org-unit scope, one page under the list filters
   * (REQ-REFINERY-019). Open to all authenticated callers (read-only).
   *
   * @param status optional status filter; absent means every status
   * @param ready {@code true} keeps only orders whose end is unknown or at or before now
   * @param q optional case-insensitive substring search over the owner's names, the location, the
   *     refining method and the goods' input and output materials
   * @param locationId optional storage place the orders are at (REQ-REFINERY-031)
   * @param page zero-based page index
   * @param size page size
   * @param sort {@code field,asc|desc} over {@code startedAt}, {@code endsAt}, {@code
   *     durationMinutes}, {@code expenses} and {@code id}; default {@code startedAt}
   * @return paged refinery-order list DTOs
   */
  @GetMapping("/all")
  @PreAuthorize("isAuthenticated()")
  @Transactional(readOnly = true)
  public PageResponse<RefineryOrderListDto> getAllRefineryOrders(
      @RequestParam(required = false) List<RefineryOrderStatus> status,
      @RequestParam(required = false) Boolean ready,
      @RequestParam(required = false) String q,
      @RequestParam(required = false) UUID locationId,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @RequestParam(required = false) String sort) {
    Pageable pageable =
        PaginationUtil.createPageRequest(page, size, sort, LIST_SORT_FIELDS, "startedAt");
    Page<RefineryOrder> p =
        refineryOrderQueryService.getAllRefineryOrders(
            new RefineryOrderFilter(status, Boolean.TRUE.equals(ready), q, locationId), pageable);
    return PageResponse.of(p.map(this::toListDto));
  }

  /**
   * Lists a specific user's refinery orders.
   *
   * <p>The {@code canViewUserRefineryOrders} gate is a coarse user-level pre-check; the returned
   * page is then filtered per row to the caller's effective org-unit scope, so a logistician
   * sharing only one of the target's Staffeln never sees orders of the other (REQ-ORG-017).
   *
   * @param userId target user id
   * @return paged refinery-order list DTOs
   */
  @GetMapping("/users/{userId}")
  @PreAuthorize(
      "hasRole('"
          + Roles.LOGISTICIAN
          + "') and @refineryAccessPolicy.canViewUserRefineryOrders(#userId)")
  @Transactional(readOnly = true)
  public PageResponse<RefineryOrderListDto> getUserRefineryOrders(
      @PathVariable @NotNull UUID userId,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @RequestParam(required = false) String sort) {
    Pageable pageable =
        PaginationUtil.createPageRequest(
            page,
            size,
            sort,
            Set.of("startedAt", "durationMinutes", "expenses", "id"),
            "startedAt");
    Page<RefineryOrder> p = refineryOrderQueryService.getUserRefineryOrdersScoped(userId, pageable);
    return PageResponse.of(p.map(this::toListDto));
  }

  /**
   * Creates a refinery order on behalf of a target user. Allowed for an admin, the target user, or
   * a logistician whose strict org-unit scope covers a unit the target belongs to.
   *
   * @param userId the member who will own the order
   * @param request the order to create
   * @return the persisted DTO
   */
  @PostMapping("/users/{userId}")
  @PreAuthorize(
      "hasRole('"
          + Roles.LOGISTICIAN
          + "') and @refineryAccessPolicy.canManageUserRefineryOrders(#userId)")
  public RefineryOrderDto createUserRefineryOrder(
      @PathVariable @NotNull UUID userId,
      @RequestBody @Valid @NotNull RefineryOrderCreateRequest request) {
    RefineryOrder saved =
        refineryOrderService.createRefineryOrderOnBehalf(
            userId, mapper.toEntity(request), request.owningOrgUnitId());
    return mapper.toDto(
        saved, refineryOrderQueryService.getYieldBonusByMaterialForLocation(saved.getLocation()));
  }

  /**
   * Logistician-only: updates a target user's refinery order.
   *
   * @param userId the member whose order is updated
   * @param orderId the order to update
   * @param request the new values, the parts to write and the echoed section counters
   * @return the persisted DTO
   */
  @PutMapping("/users/{userId}/{orderId}")
  @PreAuthorize(
      "hasRole('"
          + Roles.LOGISTICIAN
          + "') and @refineryAccessPolicy.canEditRefineryOrder(#orderId)"
          + " and @refineryAccessPolicy.isLogisticianOfOrder(#orderId)")
  public RefineryOrderDto updateUserRefineryOrder(
      @PathVariable @NotNull UUID userId,
      @PathVariable @NotNull UUID orderId,
      @RequestBody @Valid @NotNull RefineryOrderUpdateRequest request) {
    RefineryOrder saved = update(userId, orderId, request, true);
    return mapper.toDto(
        saved, refineryOrderQueryService.getYieldBonusByMaterialForLocation(saved.getLocation()));
  }

  /** Logistician-only: cancels a target user's refinery order. */
  @DeleteMapping("/users/{userId}/{orderId}")
  @PreAuthorize(
      "hasRole('"
          + Roles.LOGISTICIAN
          + "') and @refineryAccessPolicy.canEditRefineryOrder(#orderId)"
          + " and @refineryAccessPolicy.isLogisticianOfOrder(#orderId)")
  public void deleteUserRefineryOrder(
      @PathVariable @NotNull UUID userId, @PathVariable @NotNull UUID orderId) {
    refineryOrderService.deleteRefineryOrder(userId, orderId, true);
  }

  /**
   * Maps an order to its list row with the caller's edit right.
   *
   * @param order the order to project
   * @return the list-row DTO
   */
  private RefineryOrderListDto toListDto(RefineryOrder order) {
    return mapper.toListDto(order, refineryAccessPolicy.canEditRefineryOrder(order));
  }

  /**
   * Row-locks the order in this request's transaction and then decides whether the caller is a
   * logistician of its unit, so no read of the order precedes the lock (REQ-REFINERY-029).
   *
   * @param orderId the order
   * @return whether the caller is a logistician of the order's unit
   */
  private boolean lockAndCheckLogistician(UUID orderId) {
    refineryOrderService.lockRefineryOrder(orderId);
    return refineryAccessPolicy.isLogisticianOfOrder(orderId);
  }

  /**
   * Writes the parts an update request names against their section counters (REQ-REFINERY-029).
   *
   * @param userId the member acting, or the owner when a logistician acts
   * @param orderId the order to update
   * @param request the update request
   * @param isLogistician whether the caller is a logistician of the order's unit
   * @return the saved order
   */
  private RefineryOrder update(
      UUID userId, UUID orderId, RefineryOrderUpdateRequest request, boolean isLogistician) {
    return refineryOrderService.updateRefineryOrderParts(
        userId, orderId, mapper.toUpdate(request), request.parts(), isLogistician);
  }
}
