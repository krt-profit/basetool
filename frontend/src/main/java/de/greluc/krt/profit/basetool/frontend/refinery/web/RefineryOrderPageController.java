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

package de.greluc.krt.profit.basetool.frontend.refinery.web;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.LocationDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.MaterialDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.RefiningMethodDto;
import de.greluc.krt.profit.basetool.frontend.identity.model.UserDto;
import de.greluc.krt.profit.basetool.frontend.identity.web.HomeLocationPreferenceReader;
import de.greluc.krt.profit.basetool.frontend.joborder.model.JobOrderReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.IngestHandoffService;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.ParallelPageLoader;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.LogisticianGate;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.model.HandoffKind;
import de.greluc.krt.profit.basetool.frontend.kernel.model.LocationReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.security.CurrentUser;
import de.greluc.krt.profit.basetool.frontend.kernel.web.LocationFilterView;
import de.greluc.krt.profit.basetool.frontend.kernel.web.RelayParams;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.mission.model.MissionListDto;
import de.greluc.krt.profit.basetool.frontend.orgunit.model.OrgUnitMembershipOptionDto;
import de.greluc.krt.profit.basetool.frontend.refinery.client.RefineryBackendClient;
import de.greluc.krt.profit.basetool.frontend.refinery.client.RefineryBackendClient.OrderQuery;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryGoodDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryGoodForm;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryImportDraftDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderCountsDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderForm;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderListDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderStoreForm;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderStoreItemForm;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryYieldBonusDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

/**
 * Controller rendering the refinery-order pages, their read-only AJAX lookups and the
 * non-persisting import relays; writes live in {@link RefineryOrderWriteController}.
 */
@Controller
@UsesLayoutModel
@RequestMapping("/refinery-orders")
@RequiredArgsConstructor
@Slf4j
public class RefineryOrderPageController {

  /** Selectable page sizes for the order list (shared REQ-INV-013 contract: 10/50/100). */
  private static final List<Integer> PAGE_SIZES = List.of(10, 50, 100);

  /** Page size applied when the request carries none (or a non-whitelisted one). */
  private static final int DEFAULT_PAGE_SIZE = 50;

  /** List segment of every open order, ready ones included; the default. */
  private static final String VIEW_RUNNING = "RUNNING";

  /** List segment of the open orders whose end has passed. */
  private static final String VIEW_READY = "READY";

  /** List segment of the stored orders. */
  private static final String VIEW_COMPLETED = "COMPLETED";

  /** List segment of every order, canceled ones included. */
  private static final String VIEW_ALL = "ALL";

  /** The list segments, in the order the toolbar shows them. */
  private static final List<String> VIEWS =
      List.of(VIEW_RUNNING, VIEW_READY, VIEW_COMPLETED, VIEW_ALL);

  /** Backend sort of the open segments: by the run's end, the next to finish first. */
  private static final String SORT_BY_END = "endsAt,asc";

  /** Backend sort of the closed segments and of an exact status filter: newest start first. */
  private static final String SORT_BY_START = "startedAt,desc";

  /**
   * The detail page's {@code ?fragment=} selector for the edit form / goods editor + action row.
   */
  private static final String FRAGMENT_ORDER = "order";

  /** The detail page's {@code ?fragment=} selector for the Einlagern dialog's form body. */
  private static final String FRAGMENT_STORE = "store";

  /** The refinery domain's typed backend client. */
  private final RefineryBackendClient refineryClient;

  /** Answers the pin-aware Logistician capability of the active context. */
  private final LogisticianGate logisticianGate;

  private final IngestHandoffService ingestHandoffService;
  private final ParallelPageLoader parallelPageLoader;

  /** Reads the caller's home location, where the store dialog stores by default (REQ-PATCH-033). */
  private final HomeLocationPreferenceReader homeLocationReader;

  /**
   * Renders one page of the refinery-order list ({@code /refinery-orders}) for one segment of the
   * run (REQ-REFINERY-019, REQ-UI-027).
   *
   * <p>Every segment is one backend page. {@code RUNNING} (the default) lists every open order and
   * {@code READY} only the open orders whose end has passed or is unknown, both by end ascending;
   * {@code COMPLETED} and {@code ALL} list by start descending. The search is passed to the backend
   * as {@code q}. A {@code status} list without a {@code view} is honoured as an exact filter; the
   * default subsets map onto their segment. One scoped aggregate read supplies every segment total
   * at the chosen place, independently of the search.
   *
   * @param view the segment: {@code RUNNING}, {@code READY}, {@code COMPLETED} or {@code ALL}
   * @param status optional exact status filter, used only when {@code view} is absent
   * @param q optional search over material, refinery, method and owner names
   * @param locationId optional storage place the orders are at (REQ-REFINERY-031); anything but a
   *     UUID means every place
   * @param onlyMine whether to restrict to the caller's own orders
   * @param page zero-based page index, clamped to 0
   * @param size requested page size; only {@link #PAGE_SIZES} are honoured, else the default
   * @param fragment {@code "results"} renders only the results fragment (REQ-FE-005)
   * @param locale the request locale the SCU figures are formatted in
   * @param model model populated with the rows, the page envelope, page sizes, pagination base URL,
   *     the segment counters and the filter state
   * @return the {@code refinery-orders-index} view name, or its {@code refineryOrdersResults}
   *     fragment selector
   */
  @NotNull
  @GetMapping
  @PreAuthorize("isAuthenticated()")
  public String viewOrders(
      @RequestParam(required = false) String view,
      @RequestParam(required = false) List<String> status,
      @RequestParam(required = false) String q,
      @RequestParam(required = false) String locationId,
      @RequestParam(required = false) Boolean onlyMine,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @RequestParam(required = false) String fragment,
      Locale locale,
      Model model) {
    final List<String> exactStatuses = view == null ? exactStatusFilter(status) : null;
    final String segment = resolveView(view, status);
    final String query = q == null || q.isBlank() ? null : q.strip();
    final UUID place = RelayParams.uuidOrNull(locationId);
    final boolean mine = Boolean.TRUE.equals(onlyMine);
    final int effectivePage = page == null || page < 0 ? 0 : page;
    final int effectiveSize = size != null && PAGE_SIZES.contains(size) ? size : DEFAULT_PAGE_SIZE;
    final OrderQuery listQuery =
        exactStatuses != null
            ? new OrderQuery(exactStatuses, false, query, place, SORT_BY_START)
            : segmentQuery(segment, query, place);

    CompletableFuture<PageResponse<RefineryOrderListDto>> listFuture =
        parallelPageLoader.loadAsync(
            () -> fetchOrderPage(mine, listQuery, effectivePage, effectiveSize));
    CompletableFuture<RefineryOrderCountsDto> countsFuture =
        parallelPageLoader.loadAsync(() ->
            SectionFallback.load(
                log, "refinery-order-counts", () -> refineryClient.orderCounts(mine, place), null));
    CompletableFuture<List<LocationReferenceDto>> placesFuture =
        parallelPageLoader.loadAsync(() ->
            SectionFallback.load(
                log,
                "refinery-order-locations",
                () -> refineryClient.orderLocations(mine),
                List.of()));
    SectionFallback.run(
        log,
        "refinery-order-list",
        () -> CompletableFuture.allOf(listFuture, countsFuture, placesFuture).join());
    RefineryOrderCountsDto counts = countsFuture.join();
    model.addAttribute(
        "refineryCounts",
        new RefineryProgress.Counts(
            counts == null ? null : counts.running(),
            counts == null ? null : counts.ready(),
            counts == null ? null : counts.completed(),
            counts == null ? null : counts.all()));

    PageResponse<RefineryOrderListDto> shown = listFuture.join();
    if (shown == null) {
      model.addAttribute("errorToast", "error.refineryorder.load");
    }
    final Instant now = Instant.now();
    List<RefineryListRow> rows =
        contentOf(shown).stream().map(o -> RefineryListRow.of(o, now, locale)).toList();
    model.addAttribute("orderRows", rows);
    model.addAttribute("ordersPage", shown);
    model.addAttribute("pageSizes", PAGE_SIZES);
    model.addAttribute(
        "paginationBaseUrl", buildPaginationBaseUrl(segment, exactStatuses, mine, query, place));
    model.addAttribute("view", segment);
    model.addAttribute("searchQuery", query);
    model.addAttribute(
        LocationFilterView.MODEL_ATTRIBUTE, new LocationFilterView(place, placesFuture.join()));
    model.addAttribute("onlyMine", mine);
    if (fragment != null && "results".equalsIgnoreCase(fragment)) {
      return "refinery/refinery-orders-index :: refineryOrdersResults";
    }
    return "refinery/refinery-orders-index";
  }

  /**
   * Resolves the list segment from the {@code view} parameter, else from a legacy status filter.
   *
   * @param view the requested segment, case-insensitive; an unknown value is ignored
   * @param status the legacy status filter, or {@code null}
   * @return {@code COMPLETED} for a completed-only filter, {@code RUNNING} for an open-only one,
   *     {@code ALL} for any other filter, and {@code RUNNING} when neither parameter is given
   */
  @NotNull
  static String resolveView(@Nullable String view, @Nullable List<String> status) {
    if (view != null) {
      String upper = view.strip().toUpperCase(Locale.ROOT);
      if (VIEWS.contains(upper)) {
        return upper;
      }
    }
    List<String> statuses = knownStatuses(status);
    if (statuses.isEmpty() || RefineryProgress.ACTIVE_STATUSES.containsAll(statuses)) {
      return VIEW_RUNNING;
    }
    if (statuses.equals(List.of("COMPLETED"))) {
      return VIEW_COMPLETED;
    }
    return VIEW_ALL;
  }

  /**
   * The legacy status filter to honour exactly, or {@code null} when it maps onto a segment.
   *
   * <p>The former default ({@code OPEN} + {@code IN_PROGRESS}), {@code COMPLETED} alone and every
   * status together are segments; any other subset, e.g. {@code CANCELED}, stays an exact filter.
   *
   * @param status the {@code status} request parameter, or {@code null}
   * @return the known statuses in canonical order, or {@code null}
   */
  @Nullable
  static List<String> exactStatusFilter(@Nullable List<String> status) {
    List<String> statuses = knownStatuses(status);
    if (statuses.isEmpty()
        || statuses.equals(RefineryProgress.ACTIVE_STATUSES)
        || statuses.equals(List.of("COMPLETED"))
        || statuses.equals(RefineryProgress.ALL_STATUSES)) {
      return null;
    }
    return statuses;
  }

  /**
   * The known statuses of a status parameter, upper-cased, deduplicated, in canonical order.
   *
   * @param status the raw parameter values; each may hold a comma-separated list
   * @return the known statuses; empty when none is given or known
   */
  @NotNull
  private static List<String> knownStatuses(@Nullable List<String> status) {
    if (status == null) {
      return List.of();
    }
    Set<String> given = new LinkedHashSet<>();
    for (String raw : status) {
      if (raw == null) {
        continue;
      }
      for (String part : raw.split(",")) {
        given.add(part.strip().toUpperCase(Locale.ROOT));
      }
    }
    return RefineryProgress.ALL_STATUSES.stream().filter(given::contains).toList();
  }

  /**
   * The backend filter of a segment: {@code RUNNING} and {@code READY} take the open statuses by
   * end ascending, {@code READY} with the ready filter; {@code COMPLETED} and {@code ALL} take
   * their statuses by start descending.
   *
   * @param segment the resolved segment
   * @param query the search text, or {@code null}
   * @param place the storage place, or {@code null} for every place
   * @return the filter
   */
  @NotNull
  static OrderQuery segmentQuery(
      @NotNull String segment, @Nullable String query, @Nullable UUID place) {
    return switch (segment) {
      case VIEW_READY ->
          new OrderQuery(RefineryProgress.ACTIVE_STATUSES, true, query, place, SORT_BY_END);
      case VIEW_COMPLETED ->
          new OrderQuery(List.of("COMPLETED"), false, query, place, SORT_BY_START);
      case VIEW_ALL ->
          new OrderQuery(RefineryProgress.ALL_STATUSES, false, query, place, SORT_BY_START);
      default -> new OrderQuery(RefineryProgress.ACTIVE_STATUSES, false, query, place, SORT_BY_END);
    };
  }

  /**
   * Loads one page of refinery orders; a failure is logged and yields {@code null}.
   *
   * @param mine whether the own-orders endpoint is listed instead of the scoped one
   * @param listQuery the filter
   * @param page the zero-based page index
   * @param size the page size
   * @return the page, or {@code null} on a backend failure
   */
  @Nullable
  private PageResponse<RefineryOrderListDto> fetchOrderPage(
      boolean mine, @NotNull OrderQuery listQuery, int page, int size) {
    return SectionFallback.load(
        log,
        "refinery-order-page",
        () -> refineryClient.orderPage(mine, listQuery, page, size),
        null);
  }

  @NotNull
  private static List<RefineryOrderListDto> contentOf(
      @Nullable PageResponse<RefineryOrderListDto> page) {
    return page == null || page.content() == null ? List.of() : page.content();
  }

  /**
   * Builds the pagination base URL that keeps the segment (or exact status filter), the own-orders
   * toggle, the search and the place.
   *
   * @param segment the resolved segment
   * @param exactStatuses the exact status filter, or {@code null} when the segment applies
   * @param onlyMine the resolved own-orders toggle
   * @param query the search text, or {@code null}
   * @param place the storage place, or {@code null} for every place
   * @return the encoded {@code /refinery-orders?...} URL
   */
  @NotNull
  static String buildPaginationBaseUrl(
      @NotNull String segment,
      @Nullable List<String> exactStatuses,
      boolean onlyMine,
      @Nullable String query,
      @Nullable UUID place) {
    UriComponentsBuilder builder = UriComponentsBuilder.fromPath("/refinery-orders");
    if (exactStatuses != null) {
      exactStatuses.forEach(s -> builder.queryParam("status", s));
    } else {
      builder.queryParam("view", segment);
    }
    if (onlyMine) {
      builder.queryParam("onlyMine", "true");
    }
    if (query != null) {
      builder.queryParam("q", query);
    }
    if (place != null) {
      builder.queryParam("locationId", place);
    }
    return builder.encode().build().toUriString();
  }

  /**
   * Renders the create-order form ({@code /refinery-orders/create}) with the current user as
   * default owner and the reference catalogs for its dropdowns.
   *
   * @param source optional origin marker for the return link after save
   * @param model model populated with the form and reference catalogs
   * @param principal authenticated OIDC user, the default owner
   * @return the {@code refinery-orders-create} view name
   */
  @NotNull
  @GetMapping("/create")
  @PreAuthorize("isAuthenticated()")
  public String viewCreateForm(
      @RequestParam(required = false) String source,
      @RequestParam(required = false) String handoff,
      Model model,
      @AuthenticationPrincipal OidcUser principal) {
    RefineryOrderForm form;
    if (model.containsAttribute("refineryOrderForm")) {
      form = (RefineryOrderForm) model.getAttribute("refineryOrderForm");
      if (form != null && form.getSource() == null) {
        form.setSource(source);
      }
    } else {
      form = new RefineryOrderForm();
      form.setSource(source);
      UUID currentUserId = getCurrentUserId(principal);
      if (currentUserId != null) {
        form.setOwnerId(currentUserId);
      }
      if (handoff != null && !handoff.isBlank()) {
        model.addAttribute("pendingHandoffId", handoff);
      }
    }
    populateCreateFormModel(model, form, principal);
    return "refinery/refinery-orders-create";
  }

  /**
   * Consumes an ingest handoff and maps its staged refinery draft into a pre-filled form, adding
   * the import review attributes to the model.
   *
   * @param handoff the {@code ?handoff=} id from the extractor
   * @param principal the authenticated user, whose subject scopes the staged lookup
   * @param model the model enriched with the review attributes on success
   * @return the pre-filled form, or {@code null} when the handoff is unusable or carries no order
   */
  @Nullable
  private RefineryOrderForm applyRefineryHandoff(String handoff, OidcUser principal, Model model) {
    RefineryImportDraftDto draft =
        ingestHandoffService
            .consume(
                CurrentUser.userIdText(principal),
                handoff,
                HandoffKind.REFINERY,
                RefineryImportDraftDto.class)
            .orElse(null);
    if (draft == null || draft.order() == null) {
      return null;
    }
    model.addAttribute("importIssues", RefineryImportProxyController.generalIssues(draft.issues()));
    model.addAttribute("importRowIssues", RefineryImportProxyController.rowIssues(draft.issues()));
    model.addAttribute("importGoodsMatched", draft.goodsMatched());
    model.addAttribute("importGoodsTotal", draft.goodsTotal());
    model.addAttribute("importRowsSkipped", draft.rowsSkipped());
    return RefineryImportProxyController.toForm(draft.order());
  }

  /**
   * Populates the model with everything the refinery create form renders, shared by {@link
   * #viewCreateForm} and {@link #importExtractAjax}.
   *
   * <p>The yield map is preloaded when the form already has a location.
   *
   * @param model the model to populate
   * @param form the form to bind; {@code null} is replaced by a fresh owner-prefilled form
   * @param principal the authenticated user, for the logistician flag and owner options
   */
  private void populateCreateFormModel(Model model, RefineryOrderForm form, OidcUser principal) {
    if (form == null) {
      form = new RefineryOrderForm();
      UUID currentUserId = getCurrentUserId(principal);
      if (currentUserId != null) {
        form.setOwnerId(currentUserId);
      }
    }
    model.addAttribute("isLogistician", logisticianGate.isGranted());
    model.addAttribute("refineryOrderForm", form);
    final RefineryOrderForm boundForm = form;
    UUID preselectedLocationId = boundForm.getLocationId();
    var materialsFuture = parallelPageLoader.loadAsync(this::fetchMaterials);
    var methodsFuture = parallelPageLoader.loadAsync(this::fetchMethods);
    var locationsFuture = parallelPageLoader.loadAsync(this::fetchLocations);
    var missionsFuture = parallelPageLoader.loadAsync(this::fetchMissions);
    var seedNamesFuture =
        parallelPageLoader.loadAsync(() ->
            resolveSeedUserNames(
                boundForm.getOwnerId() == null ? List.of() : List.of(boundForm.getOwnerId())));
    var roundingFuture = parallelPageLoader.loadAsync(this::fetchRoundingMode);
    var yieldsFuture =
        parallelPageLoader.loadAsync(() -> fetchYieldsForLocation(preselectedLocationId));
    var ownerFuture =
        parallelPageLoader.loadAsync(() -> fetchOwnerPickerOptions(boundForm, principal));
    SectionFallback.run(
        log,
        "refinery-create-form",
        () ->
            CompletableFuture.allOf(
                    materialsFuture,
                    methodsFuture,
                    locationsFuture,
                    missionsFuture,
                    seedNamesFuture,
                    roundingFuture,
                    yieldsFuture,
                    ownerFuture)
                .join());
    model.addAttribute("materials", materialsFuture.join());
    model.addAttribute("methods", methodsFuture.join());
    model.addAttribute("locations", locationsFuture.join());
    model.addAttribute("missions", missionsFuture.join());
    model.addAttribute("seedUserNames", seedNamesFuture.join());
    model.addAttribute("roundingMode", roundingFuture.join());
    model.addAttribute("materialYieldBonuses", yieldsFuture.join());
    model.addAttribute("ownerOptions", ownerFuture.join());
  }

  /**
   * AJAX twin of {@link RefineryImportProxyController#importExtract}: relays the uploaded extract
   * and returns the pre-filled {@code refinery-orders-create :: refineryImportFormBody} fragment;
   * persists nothing.
   *
   * <p>Every failure returns the same fragment with a fresh form and {@code importErrorKey} or
   * {@code importErrorText}.
   *
   * @param file the uploaded {@code RefineryExtract} JSON
   * @param model the model populated with the pre-filled form and review flags, or an error key
   * @param principal the authenticated user, for the form catalogs and owner options
   * @return the create-form fragment view name
   */
  @NotNull
  @PostMapping(
      value = "/import",
      headers = "X-Requested-With=XMLHttpRequest",
      consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @PreAuthorize("isAuthenticated()")
  public String importExtractAjax(
      @RequestParam("file") MultipartFile file,
      Model model,
      @AuthenticationPrincipal OidcUser principal) {
    RefineryOrderForm form = new RefineryOrderForm();
    UUID currentUserId = getCurrentUserId(principal);
    if (currentUserId != null) {
      form.setOwnerId(currentUserId);
    }
    JsonNode extract = RefineryImportProxyController.parseExtractObject(file);
    if (extract == null) {
      model.addAttribute("importErrorKey", "refineryImport.error.invalidFile");
      populateCreateFormModel(model, form, principal);
      return "refinery/refinery-orders-create :: refineryImportFormBody";
    }
    try {
      RefineryImportDraftDto draft = refineryClient.importExtract(extract);
      if (draft == null || draft.order() == null) {
        model.addAttribute("importErrorKey", "refineryImport.error.failed");
      } else {
        form = RefineryImportProxyController.toForm(draft.order());
        model.addAttribute(
            "importIssues", RefineryImportProxyController.generalIssues(draft.issues()));
        model.addAttribute(
            "importRowIssues", RefineryImportProxyController.rowIssues(draft.issues()));
        model.addAttribute("importGoodsMatched", draft.goodsMatched());
        model.addAttribute("importGoodsTotal", draft.goodsTotal());
        model.addAttribute("importRowsSkipped", draft.rowsSkipped());
      }
    } catch (BackendServiceException e) {
      SectionFallback.rethrowHandOff(e);
      String detail = e.getProblemDetail();
      if (detail != null && !detail.isBlank()) {
        model.addAttribute("importErrorText", detail);
      } else {
        model.addAttribute("importErrorKey", "refineryImport.error.failed");
      }
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      RefineryImportProxyController.logRelayFailure(log, "Refinery import relay failed (ajax)", e);
      model.addAttribute("importErrorKey", "refineryImport.error.failed");
    }
    populateCreateFormModel(model, form, principal);
    return "refinery/refinery-orders-create :: refineryImportFormBody";
  }

  /**
   * Consumes a single-use ingest handoff and returns the pre-filled create-form fragment
   * (REQ-INGEST-004).
   *
   * <p>The create page's script posts the id here once, so the navigational {@code GET} never
   * consumes it. A miss renders the fresh form with the {@code ingest.handoff.notFound} notice.
   *
   * @param handoff the handoff id from the {@code ?handoff=} parameter
   * @param model the model populated with the pre-filled form and review flags, or the not-found
   *     key
   * @param principal the authenticated user, whose subject scopes the consume
   * @return the {@code refinery-orders-create :: refineryImportFormBody} fragment view name
   */
  @NotNull
  @PostMapping(value = "/import-handoff", headers = "X-Requested-With=XMLHttpRequest")
  @PreAuthorize("isAuthenticated()")
  public String importHandoff(
      @RequestParam("handoff") String handoff,
      Model model,
      @AuthenticationPrincipal OidcUser principal) {
    RefineryOrderForm form = new RefineryOrderForm();
    UUID currentUserId = getCurrentUserId(principal);
    if (currentUserId != null) {
      form.setOwnerId(currentUserId);
    }
    RefineryOrderForm prefilled =
        principal != null ? applyRefineryHandoff(handoff, principal, model) : null;
    if (prefilled != null) {
      form = prefilled;
    } else {
      model.addAttribute("importErrorKey", "ingest.handoff.notFound");
    }
    populateCreateFormModel(model, form, principal);
    return "refinery/refinery-orders-create :: refineryImportFormBody";
  }

  /**
   * Renders a refinery order's detail page, or only its {@code order} or {@code store} section for
   * an in-place swap (REQ-FE-015).
   *
   * <p>{@code canEdit} holds for logisticians and the owner. An unknown fragment or a failed
   * fragment load renders an inline section error.
   *
   * @param id refinery order id
   * @param fragment {@code "order"} or {@code "store"} renders only that section
   * @param model model populated with the order, flags and dropdown catalogs
   * @param principal authenticated OIDC user, for the owner and logistician flags
   * @return the {@code refinery-orders-details} view name, a section fragment selector, or the
   *     {@code :: fragmentError} selector
   */
  @NotNull
  @GetMapping("/{id}")
  @PreAuthorize("isAuthenticated()")
  public String viewOrderDetail(
      @PathVariable UUID id,
      @RequestParam(required = false) String fragment,
      Model model,
      @AuthenticationPrincipal OidcUser principal) {
    String section = fragment == null ? null : fragment.toLowerCase(Locale.ROOT);
    if (section != null && !FRAGMENT_ORDER.equals(section) && !FRAGMENT_STORE.equals(section)) {
      return "refinery/refinery-orders-details :: fragmentError";
    }
    boolean isLogistician = logisticianGate.isGranted();
    model.addAttribute("isLogistician", isLogistician);

    if ((!model.containsAttribute("refineryOrderForm") || !model.containsAttribute("storeForm"))
        && !SectionFallback.run(
            log,
            "refinery-order-detail",
            () -> addOrderAndForms(id, isLogistician, model, principal))) {
      if (section != null) {
        return "refinery/refinery-orders-details :: fragmentError";
      }
      model.addAttribute("errorToast", "error.refineryorder.load");
      return "redirect:/refinery-orders";
    }
    model.addAttribute("orderId", id);
    RefineryOrderDto storedOrder =
        model.getAttribute("order") instanceof RefineryOrderDto orderInModel ? orderInModel : null;
    model.addAttribute(
        "inputMaterials", RefineryInputMaterials.byId(fetchMaterials(), storedOrder));
    model.addAttribute("methods", fetchMethods());
    model.addAttribute(
        "locations", fetchLocations(storedOrder != null ? storedOrder.location() : null));
    model.addAttribute("allLocations", fetchAllLocations());
    RefineryOrderForm formInModel = (RefineryOrderForm) model.getAttribute("refineryOrderForm");
    if (!FRAGMENT_STORE.equals(section)) {
      UUID preserveMissionId = formInModel != null ? formInModel.getMissionId() : null;
      model.addAttribute("missions", fetchMissions(preserveMissionId));
    }
    Set<UUID> seedIds = new LinkedHashSet<>();
    if (formInModel != null && formInModel.getOwnerId() != null) {
      seedIds.add(formInModel.getOwnerId());
    }
    if (model.getAttribute("storeForm") instanceof RefineryOrderStoreForm storeFormInModel) {
      for (RefineryOrderStoreItemForm storeItem : storeFormInModel.getItems()) {
        if (storeItem.getUserId() != null) {
          seedIds.add(storeItem.getUserId());
        }
      }
    }
    model.addAttribute("seedUserNames", resolveSeedUserNames(seedIds));
    if (!FRAGMENT_ORDER.equals(section)) {
      model.addAttribute("jobOrders", fetchActiveJobOrders());
    }
    model.addAttribute("roundingMode", fetchRoundingMode());

    UUID currentLocationId =
        storedOrder != null && storedOrder.location() != null ? storedOrder.location().id() : null;
    model.addAttribute("materialYieldBonuses", fetchYieldsForLocation(currentLocationId));
    if (FRAGMENT_ORDER.equals(section)) {
      return "refinery/refinery-orders-details :: refineryOrderSection";
    }
    if (FRAGMENT_STORE.equals(section)) {
      return "refinery/refinery-orders-details :: refineryStoreSection";
    }
    return "refinery/refinery-orders-details";
  }

  /**
   * Adds the order, its edit and store flags, and the edit and store forms not already flashed.
   *
   * @param id the refinery order id
   * @param isLogistician whether the caller may edit any order
   * @param model the detail model
   * @param principal the caller, for the owner flag and the store defaults
   */
  private void addOrderAndForms(
      @NotNull UUID id, boolean isLogistician, @NotNull Model model, @Nullable OidcUser principal) {
    RefineryOrderDto orderDto = Objects.requireNonNull(refineryClient.order(id));
    UUID currentUserId = getCurrentUserId(principal);

    boolean isOwner =
        currentUserId != null
            && orderDto.owner() != null
            && orderDto.owner().id() != null
            && orderDto.owner().id().equals(currentUserId);

    boolean canEdit = isLogistician || isOwner;
    model.addAttribute("canEdit", canEdit);
    model.addAttribute("order", orderDto);
    addOrderProgress(model, orderDto);

    List<OrgUnitMembershipOptionDto> storeOrgUnitOptions = fetchUserOrgUnitOptions(currentUserId);
    model.addAttribute("storeOrgUnitOptions", storeOrgUnitOptions);
    UUID activeOrgUnitId = (UUID) model.getAttribute("activeSquadronId");
    UUID storeOrgUnitPreset =
        storeOrgUnitOptions.stream().anyMatch(option -> option.orgUnitId().equals(activeOrgUnitId))
            ? activeOrgUnitId
            : storeOrgUnitOptions.size() == 1 ? storeOrgUnitOptions.getFirst().orgUnitId() : null;

    if (!model.containsAttribute("refineryOrderForm")) {
      RefineryOrderForm form = new RefineryOrderForm();

      if (orderDto.startedAt() != null) {
        form.setStartedAt(orderDto.startedAt().toString());
      }
      if (orderDto.durationMinutes() != null) {
        form.setDurationHours((int) (orderDto.durationMinutes() / 60));
        form.setDurationMinutes((int) (orderDto.durationMinutes() % 60));
      }
      form.setExpenses(orderDto.expenses() != null ? orderDto.expenses() : 0d);
      form.setOtherExpenses(orderDto.otherExpenses() != null ? orderDto.otherExpenses() : 0d);
      form.setOreSales(orderDto.oreSales() != null ? orderDto.oreSales() : 0d);
      if (orderDto.location() != null) {
        form.setLocationId(orderDto.location().id());
      }
      if (orderDto.mission() != null) {
        form.setMissionId(orderDto.mission().id());
      }
      if (orderDto.refiningMethod() != null) {
        form.setRefiningMethodId(orderDto.refiningMethod().id());
      }
      if (orderDto.owner() != null) {
        form.setOwnerId(orderDto.owner().id());
      }
      form.setStatus(orderDto.status());
      form.setGameDataVersion(orderDto.gameDataVersion());
      form.setFinancesVersion(orderDto.financesVersion());
      form.setGameDataChanged(true);
      form.setFinancesChanged(true);
      form.setMissionChanged(true);

      if (orderDto.goods() != null && !orderDto.goods().isEmpty()) {
        List<RefineryGoodForm> goodsForm = new ArrayList<>();
        for (RefineryGoodDto goodDto : orderDto.goods()) {
          RefineryGoodForm goodForm = new RefineryGoodForm();
          goodForm.setId(goodDto.id());
          if (goodDto.inputMaterial() != null) {
            goodForm.setInputMaterialId(goodDto.inputMaterial().id());
          }
          if (goodDto.outputMaterial() != null) {
            goodForm.setOutputMaterialId(goodDto.outputMaterial().id());
          }
          goodForm.setInputQuantity(goodDto.inputQuantity());
          goodForm.setOutputQuantity(goodDto.outputQuantity());
          goodForm.setQuality(goodDto.quality());
          goodsForm.add(goodForm);
        }
        form.setGoods(goodsForm);
      }

      model.addAttribute("refineryOrderForm", form);
    }

    if (!model.containsAttribute("storeForm")) {
      RefineryOrderStoreForm storeForm = new RefineryOrderStoreForm();
      List<RefineryOrderStoreItemForm> storeItems = new ArrayList<>();
      if (orderDto.goods() != null) {
        String roundingMode = fetchRoundingMode();
        UUID storeLocationId =
            homeLocationReader
                .formDefault()
                .orElse(orderDto.location() != null ? orderDto.location().id() : null);
        for (RefineryGoodDto good : orderDto.goods()) {
          if (good.outputMaterial() != null) {
            RefineryOrderStoreItemForm storeItem = new RefineryOrderStoreItemForm();
            storeItem.setMaterialId(good.outputMaterial().id());
            storeItem.setMaterialName(
                good.outputMaterial().displayName(LocaleContextHolder.getLocale()));

            double amount = 0.0;
            String materialQuantityType = good.outputMaterial().quantityType();
            if (good.outputQuantity() != null) {
              if ("PIECE".equals(materialQuantityType)) {
                amount = good.outputQuantity();
              } else {
                RoundingMode rm = parseRoundingMode(roundingMode);
                amount =
                    BigDecimal.valueOf(good.outputQuantity() / 100.0).setScale(3, rm).doubleValue();
              }
              storeItem.setAmountFixed(true);
            } else {
              storeItem.setAmountFixed(false);
            }
            storeItem.setAmount(amount);
            storeItem.setQuantityType("PIECE".equals(materialQuantityType) ? "PIECE" : "SCU");

            storeItem.setQuality(good.quality() != null ? good.quality() : 0);
            storeItem.setLocationId(storeLocationId);
            if (currentUserId != null) {
              storeItem.setUserId(currentUserId);
            }
            storeItem.setOwningOrgUnitId(storeOrgUnitPreset);
            storeItems.add(storeItem);
          }
        }
      }
      storeForm.setItems(storeItems);
      model.addAttribute("storeForm", storeForm);
    }
  }

  /**
   * Parses the configured rounding mode of the SCU conversion.
   *
   * @param name the configured mode name, or {@code null}
   * @return the named mode, or {@link RoundingMode#HALF_UP} when the name is absent or unknown
   */
  @NotNull
  private static RoundingMode parseRoundingMode(@Nullable String name) {
    if (name == null) {
      return RoundingMode.HALF_UP;
    }
    try {
      return RoundingMode.valueOf(name);
    } catch (IllegalArgumentException _) {
      return RoundingMode.HALF_UP;
    }
  }

  /**
   * Adds the run state of an order the detail's status badge, steps and store action draw from.
   *
   * @param model the model to enrich with {@code orderState}, {@code orderEndsAt} and {@code
   *     orderReadySince}
   * @param order the loaded order
   */
  private static void addOrderProgress(@NotNull Model model, @NotNull RefineryOrderDto order) {
    Instant now = Instant.now();
    Instant endsAt = order.getEndsAt();
    RefineryProgress.State state =
        RefineryProgress.state(
            order.status() == null ? null : order.status().name(), endsAt, order.provenance(), now);
    model.addAttribute("orderState", state);
    model.addAttribute("orderEndsAt", endsAt);
    model.addAttribute(
        "orderReadySince",
        state == RefineryProgress.State.READY && endsAt != null
            ? RefineryProgress.formatDuration(RefineryProgress.minutesSince(endsAt, now))
            : null);
  }

  /**
   * Proxies the backend's UEX yield map of a refinery location for the bonus badges.
   *
   * @param locationId target refinery location
   * @return the yield bonus with its 7- and 30-day averages per material UUID; empty on a backend
   *     error
   */
  @GetMapping("/locations/{locationId}/yields")
  @PreAuthorize("isAuthenticated()")
  @ResponseBody
  public Map<String, RefineryYieldBonusDto> getYieldsForLocation(@PathVariable UUID locationId) {
    return fetchYieldsForLocation(locationId);
  }

  /**
   * Proxies the backend's membership lookup so the store dialog's org-unit picker follows the
   * chosen receiver.
   *
   * @param userId the receiving member
   * @return the member's org-unit options; empty on a backend error, never {@code null}
   */
  @GetMapping("/users/{userId}/org-units")
  @PreAuthorize("isAuthenticated()")
  @ResponseBody
  public List<OrgUnitMembershipOptionDto> getUserOrgUnits(@PathVariable UUID userId) {
    return fetchUserOrgUnitOptions(userId);
  }

  /**
   * Fetches the per-material UEX yield map of a location; a {@code null} id or any failure yields
   * an empty map.
   */
  private Map<String, RefineryYieldBonusDto> fetchYieldsForLocation(UUID locationId) {
    if (locationId == null) {
      return Map.of();
    }
    Map<String, RefineryYieldBonusDto> yields =
        SectionFallback.load(
            log, "refinery-location-yields", () -> refineryClient.yields(locationId), null);
    return yields != null ? yields : Map.of();
  }

  @NotNull
  private List<MaterialDto> fetchMaterials() {
    PageResponse<MaterialDto> p =
        SectionFallback.load(log, "refinery-materials", refineryClient::materials, null);
    return p != null && p.content() != null ? new ArrayList<>(p.content()) : new ArrayList<>();
  }

  @NotNull
  private List<RefiningMethodDto> fetchMethods() {
    PageResponse<RefiningMethodDto> p =
        SectionFallback.load(log, "refinery-methods", refineryClient::refiningMethods, null);
    return p != null && p.content() != null ? new ArrayList<>(p.content()) : new ArrayList<>();
  }

  @NotNull
  private List<LocationDto> fetchAllLocations() {
    PageResponse<LocationDto> p =
        SectionFallback.load(log, "refinery-all-locations", refineryClient::allLocations, null);
    return p != null && p.content() != null ? new ArrayList<>(p.content()) : new ArrayList<>();
  }

  private List<LocationDto> fetchLocations() {
    return fetchLocations(null);
  }

  /**
   * Fetches the refinery locations of the "Raffinerie" dropdown: live refinery terminals that are
   * not hidden.
   *
   * @param preserveLocation a location to keep even when the backend omits it, or {@code null}
   * @return mutable list of selectable locations; empty on backend failure
   */
  private List<LocationDto> fetchLocations(LocationDto preserveLocation) {
    List<LocationDto> fetched =
        SectionFallback.load(log, "refinery-locations", refineryClient::refineryLocations, null);
    List<LocationDto> locs = fetched != null ? new ArrayList<>(fetched) : new ArrayList<>();
    return withPreservedLocation(locs, preserveLocation);
  }

  /**
   * Appends {@code preserveLocation} to {@code locations} when its id is missing from the list.
   *
   * @param locations the picker list; mutated and returned
   * @param preserveLocation the location to retain, or {@code null}
   * @return {@code locations}, with the preserved entry appended when it was missing
   */
  static List<LocationDto> withPreservedLocation(
      List<LocationDto> locations, LocationDto preserveLocation) {
    if (preserveLocation == null || preserveLocation.id() == null) {
      return locations;
    }
    if (locations.stream().noneMatch(l -> preserveLocation.id().equals(l.id()))) {
      locations.add(preserveLocation);
    }
    return locations;
  }

  @NotNull
  private List<MissionListDto> fetchMissions() {
    return fetchMissions(null);
  }

  /**
   * Fetches the missions of the last three months (future ones included) for the dropdowns, newest
   * first.
   *
   * @param preserveMissionId a mission to keep regardless of its start, or {@code null}
   * @return mutable list of missions, newest first; empty on backend failure
   */
  @NotNull
  private List<MissionListDto> fetchMissions(UUID preserveMissionId) {
    return SectionFallback.load(
        log,
        "refinery-missions",
        () -> {
          PageResponse<MissionListDto> p = refineryClient.missions();
          if (p == null) {
            return new ArrayList<>();
          }
          Instant cutoff = OffsetDateTime.now(ZoneOffset.UTC).minusMonths(3).toInstant();
          return filterAndSortMissionsForDropdown(p.content(), cutoff, preserveMissionId);
        },
        new ArrayList<>());
  }

  /**
   * Keeps missions with {@code plannedStartTime} on or after {@code cutoff}, sorts them newest
   * first, and appends {@code preserveMissionId}'s mission when it was filtered out.
   *
   * @param all unfiltered mission list; may be {@code null} or empty
   * @param cutoff inclusive lower bound for {@code plannedStartTime}
   * @param preserveMissionId mission id to retain regardless of the cutoff, or {@code null}
   * @return mutable list of missions, newest first
   */
  @NotNull
  static List<MissionListDto> filterAndSortMissionsForDropdown(
      List<MissionListDto> all, Instant cutoff, UUID preserveMissionId) {
    if (all == null || all.isEmpty()) {
      return new ArrayList<>();
    }
    List<MissionListDto> filtered =
        new ArrayList<>(
            all.stream()
                .filter(m -> m.plannedStartTime() != null && !m.plannedStartTime().isBefore(cutoff))
                .sorted(Comparator.comparing(MissionListDto::plannedStartTime).reversed())
                .toList());
    if (preserveMissionId != null
        && filtered.stream().noneMatch(m -> preserveMissionId.equals(m.id()))) {
      all.stream()
          .filter(m -> preserveMissionId.equals(m.id()))
          .findFirst()
          .ifPresent(filtered::add);
    }
    return filtered;
  }

  /**
   * Resolves the owner-picker options of the create form for the form's chosen owner, else the
   * caller.
   *
   * @param form the refinery-order form; may be {@code null}
   * @param principal the caller, used when the form names no owner
   * @return picker options; empty on failure, never {@code null}
   */
  private List<OrgUnitMembershipOptionDto> fetchOwnerPickerOptions(
      RefineryOrderForm form, OidcUser principal) {
    UUID explicitOwnerId = form != null ? form.getOwnerId() : null;
    if (explicitOwnerId == null) {
      if (principal == null) {
        return List.of();
      }
      return fetchMyPickableOrgUnits();
    }
    return fetchUserOrgUnitOptions(explicitOwnerId);
  }

  /**
   * Fetches the caller's pickable owning org units, direct memberships plus leadership reach.
   *
   * @return the caller's pickable options; empty on failure, never {@code null}
   */
  private List<OrgUnitMembershipOptionDto> fetchMyPickableOrgUnits() {
    List<OrgUnitMembershipOptionDto> options =
        SectionFallback.load(
            log, "refinery-pickable-org-units", refineryClient::pickableOrgUnits, null);
    return options != null ? options : List.of();
  }

  /**
   * Fetches a user's org-unit memberships as picker options.
   *
   * @param userId the user; {@code null} yields an empty list
   * @return the options, Staffel first then SK alphabetically; empty on failure, never {@code null}
   */
  private List<OrgUnitMembershipOptionDto> fetchUserOrgUnitOptions(UUID userId) {
    if (userId == null) {
      return List.of();
    }
    List<OrgUnitMembershipOptionDto> options =
        SectionFallback.load(
            log, "refinery-user-org-units", () -> refineryClient.memberships(userId), null);
    return options != null ? options : List.of();
  }

  /**
   * Resolves display names of the users the owner and receiver pickers reference, to seed their
   * preselected options.
   *
   * @param ids the distinct referenced user ids; possibly empty
   * @return user id to display name; unknown or failed ids are absent
   */
  @NotNull
  private Map<UUID, String> resolveSeedUserNames(Collection<UUID> ids) {
    Map<UUID, String> names = new HashMap<>();
    for (UUID id : ids) {
      if (id == null || names.containsKey(id)) {
        continue;
      }
      UserDto user =
          SectionFallback.load(log, "refinery-seed-user", () -> refineryClient.user(id), null);
      if (user != null) {
        names.put(id, user.effectiveName() != null ? user.effectiveName() : user.username());
      }
    }
    return names;
  }

  /**
   * Loads the active job orders for the store dialog's order dropdown from {@code
   * /api/v1/orders/lookup}, whose {@code requiredMaterialIds} covers both order kinds
   * (REQ-ORDERS-018).
   *
   * @return the active job orders visible to the caller; never {@code null}
   */
  @NotNull
  private List<JobOrderReferenceDto> fetchActiveJobOrders() {
    List<JobOrderReferenceDto> content =
        SectionFallback.load(log, "refinery-job-orders", refineryClient::activeJobOrders, null);
    return content != null ? new ArrayList<>(content) : new ArrayList<>();
  }

  private String fetchRoundingMode() {
    return SectionFallback.load(
        log,
        "refinery-rounding-mode",
        () -> Objects.requireNonNull(refineryClient.settings()).roundingMode(),
        "UP");
  }

  @Contract("null -> null")
  @Nullable
  private UUID getCurrentUserId(OidcUser principal) {
    if (principal == null) {
      return null;
    }
    return CurrentUser.userId(principal);
  }
}
