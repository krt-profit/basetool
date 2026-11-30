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

package de.greluc.krt.profit.basetool.frontend.hangar.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.relay;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.LocationDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ManufacturerDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto;
import de.greluc.krt.profit.basetool.frontend.hangar.client.HangarBackendClient;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ConceptLoanerGrants;
import de.greluc.krt.profit.basetool.frontend.hangar.model.HangarEntryKind;
import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerVisibility;
import de.greluc.krt.profit.basetool.frontend.hangar.model.SetHomeLocationRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipForm;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipOrigin;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.SquadronConceptShipDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.SquadronShipOverviewDto;
import de.greluc.krt.profit.basetool.frontend.identity.web.HomeLocationPreferenceReader;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendErrorLogging;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalog;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalogListLoader;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.ParallelPageLoader;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.security.CurrentUser;
import de.greluc.krt.profit.basetool.frontend.kernel.web.ActiveSquadronContext;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.orgunit.model.OrgUnitMembershipOptionDto;
import jakarta.validation.Valid;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Controller for the hangar page and its two tabs, the own ships ({@code /hangar}) and the org-unit
 * overview ({@code /hangar/squadron}). Sorting and filtering happen in the backend
 * (REQ-HANGAR-001/002).
 */
@Controller
@UsesLayoutModel
@RequestMapping("/hangar")
@RequiredArgsConstructor
@Slf4j
@PreAuthorize("isAuthenticated()")
public class HangarPageController {

  /** Reads the hangar pages and sends the ship writes. */
  private final HangarBackendClient hangarClient;

  /** Runs the page's independent reads in parallel. */
  private final ParallelPageLoader parallelPageLoader;

  /** Reads the cached reference catalogues behind the ship form. */
  private final CachedCatalogListLoader catalogListLoader;

  /** Reads the caller's home location, where a new ship starts (REQ-PATCH-033). */
  private final HomeLocationPreferenceReader homeLocationReader;

  /** Reads the loaners the concept ship types of the type picker grant (REQ-HANGAR-042). */
  private final LoanerGrantsLoader loanerGrantsLoader;

  /**
   * Publishes the ship-import upload cap to every hangar view for the client-side size check.
   *
   * @return {@link HangarImportProxyController#MAX_IMPORT_BYTES}, the inclusive byte limit
   */
  @ModelAttribute("hangarImportMaxBytes")
  public long hangarImportMaxBytes() {
    return HangarImportProxyController.MAX_IMPORT_BYTES;
  }

  /**
   * Names the caller's own hangar live-sync room, which the page subscribes to so a connected
   * application's change appears without a reload.
   *
   * @param principal the caller, or {@code null} when anonymous
   * @return {@code hangar:<user id>}, or {@code null} without a caller
   */
  @ModelAttribute("hangarLiveSyncTopic")
  public @Nullable String hangarLiveSyncTopic(
      @AuthenticationPrincipal @Nullable OidcUser principal) {
    String id = CurrentUser.userIdText(principal);
    return id == null ? null : "hangar:" + id;
  }

  /**
   * Renders the hangar page on its „Meine Schiffe" tab, server-side paginated and filtered by
   * search term and fitted flag (REQ-HANGAR-002). The uncached ship page, the ready/total counter
   * and the cached reference catalogs load in parallel; each catalog degrades to an empty list on
   * failure. The add-ship dialog starts at the caller's home location (REQ-PATCH-033).
   *
   * @param page zero-based page index; negatives are clamped to 0
   * @param size page size, validated against {@link #HANGAR_PAGE_SIZES}
   * @param search optional ship-type/manufacturer filter, applied by the backend
   * @param fitted optional fitted filter, {@code true} or {@code false}; anything else means both
   * @param origin optional origin filter (REQ-HANGAR-017); an unknown value means every origin
   * @param kind optional kind filter „Alle · Schiffe · Loaner" (REQ-HANGAR-042); an unknown value
   *     means every entry
   * @param hidden {@code true} while the switch „Ausgeblendete Loaner zeigen" lists the hidden
   *     loaners too (REQ-HANGAR-044); anything else leaves them out
   * @param fragment {@code "results"} renders only the ship-table fragment (REQ-FE-005)
   * @param model model populated with the ship form, ship page, counters, reference catalogs and
   *     pagination state
   * @return the {@code hangar} view name, or its {@code hangarResults} fragment selector
   */
  @NotNull
  @GetMapping
  public String viewHangar(
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @RequestParam(required = false) String search,
      @RequestParam(required = false) String fitted,
      @RequestParam(required = false) String origin,
      @RequestParam(required = false) String kind,
      @RequestParam(required = false) String hidden,
      @RequestParam(required = false) String fragment,
      Model model) {
    int effectiveSize =
        size != null && HANGAR_PAGE_SIZES.contains(size) ? size : HANGAR_DEFAULT_PAGE_SIZE;
    int effectivePage = page == null || page < 0 ? 0 : page;
    return showMine(
        effectivePage,
        effectiveSize,
        HangarListFilter.of(search, fitted, origin, kind, hidden),
        "results".equalsIgnoreCase(fragment),
        model);
  }

  /**
   * Renders the „Meine Schiffe" tab for one page of the caller's ships under the given filters.
   *
   * @param effectivePage the zero-based page index
   * @param effectiveSize the page size, one of {@link #HANGAR_PAGE_SIZES}
   * @param filter the list filters
   * @param fragmentOnly whether only the ship-table fragment renders (REQ-FE-005)
   * @param model model populated with the ship form, ship page, counters, reference catalogs and
   *     pagination state
   * @return the {@code hangar} view name, or its {@code hangarResults} fragment selector
   */
  private @NotNull String showMine(
      int effectivePage,
      int effectiveSize,
      @NotNull HangarListFilter filter,
      boolean fragmentOnly,
      @NotNull Model model) {
    if (!model.containsAttribute("shipForm")) {
      model.addAttribute("shipForm", new ShipForm());
    }
    String effectiveSearch = filter.search();

    AtomicBoolean shipsFailed = new AtomicBoolean(false);

    CompletableFuture<PageResponse<ShipDto>> shipsFuture =
        parallelPageLoader
            .<PageResponse<ShipDto>>loadAsync(() -> {
              PageResponse<ShipDto> p =
                  hangarClient.myShips(
                      effectivePage,
                      effectiveSize,
                      filter.fitted(),
                      filter.origin(),
                      filter.kind(),
                      filter.visibility(),
                      effectiveSearch);
              return p != null
                  ? p
                  : new PageResponse<>(List.of(), effectivePage, effectiveSize, 0L, 0, List.of());
            })
            .exceptionally(e -> {
              SectionFallback.rethrowHandOff(e);
              log.error("Failed to fetch my ships", e);
              shipsFailed.set(true);
              model.addAttribute("error", "error.hangar.ships.load");
              return new PageResponse<>(List.of(), effectivePage, effectiveSize, 0L, 0, List.of());
            });

    CompletableFuture<Long> listedFuture =
        shipsFuture.thenApply(p -> shipsFailed.get() ? null : p.totalElements());
    CompletableFuture<Long> allFuture = entryCount(null, null, null, filter, listedFuture);
    CompletableFuture<Long> readyFuture =
        entryCount(Boolean.TRUE, null, null, filter, listedFuture);
    CompletableFuture<Long> notReadyFuture =
        entryCount(Boolean.FALSE, null, null, filter, listedFuture);
    CompletableFuture<Long> shipKindFuture =
        entryCount(
            filter.fitted(), HangarEntryKind.SHIP, filter.visibility(), filter, listedFuture);
    CompletableFuture<Long> loanerKindFuture =
        entryCount(
            filter.fitted(), HangarEntryKind.LOANER, filter.visibility(), filter, listedFuture);

    CompletableFuture<Long> unknownOriginFuture = countUnknownOrigin();
    CompletableFuture<Long> hiddenLoanerFuture = countHiddenLoaners();
    CompletableFuture<Long> unitTypeCountFuture =
        fragmentOnly ? CompletableFuture.completedFuture(null) : countUnitTypes();

    CompletableFuture<List<ShipTypeDto>> shipTypesFuture =
        parallelPageLoader.loadAsync(() ->
            catalogListLoader.loadPageContent(
                CachedCatalog.SHIP_TYPES_HOLDABLE, SHIP_TYPE_PAGE_TYPE, "ship types"));

    CompletableFuture<List<LocationDto>> locationsFuture =
        parallelPageLoader.loadAsync(() ->
            catalogListLoader.loadPageContent(
                CachedCatalog.LOCATIONS, LOCATION_PAGE_TYPE, "locations"));

    CompletableFuture<List<ManufacturerDto>> manufacturersFuture =
        parallelPageLoader.loadAsync(() ->
            catalogListLoader.loadPageContent(
                CachedCatalog.MANUFACTURERS, MANUFACTURER_PAGE_TYPE, "manufacturers"));

    CompletableFuture<List<LocationDto>> homeLocationsFuture = loadHomeLocations();

    CompletableFuture<Optional<UUID>> shipLocationDefaultFuture =
        fragmentOnly
            ? CompletableFuture.completedFuture(Optional.empty())
            : parallelPageLoader.loadAsync(homeLocationReader::formDefault);

    CompletableFuture<ConceptLoanerGrants> loanerGrantsFuture =
        fragmentOnly
            ? CompletableFuture.completedFuture(ConceptLoanerGrants.NONE)
            : loanerGrantsLoader.load();

    CompletableFuture.allOf(
            shipsFuture,
            allFuture,
            readyFuture,
            notReadyFuture,
            shipKindFuture,
            loanerKindFuture,
            unknownOriginFuture,
            hiddenLoanerFuture,
            unitTypeCountFuture,
            shipTypesFuture,
            locationsFuture,
            manufacturersFuture,
            homeLocationsFuture,
            shipLocationDefaultFuture,
            loanerGrantsFuture)
        .join();

    List<ShipTypeDto> shipTypes = shipTypesFuture.join();
    shipTypes.sort(Comparator.comparing(ShipTypeDto::name, String.CASE_INSENSITIVE_ORDER));

    List<LocationDto> locations = locationsFuture.join();
    locations.sort(Comparator.comparing(LocationDto::name, String.CASE_INSENSITIVE_ORDER));

    List<ManufacturerDto> manufacturers =
        ShipPickerManufacturers.ofShipTypes(manufacturersFuture.join(), shipTypes);

    List<LocationDto> homeLocations = homeLocationsFuture.join();

    PageResponse<ShipDto> myShipsPage = shipsFuture.join();
    Long allShips = allFuture.join();
    long totalShipCount = allShips != null ? allShips : myShipsPage.totalElements();
    Long readyShips = readyFuture.join();
    Long notReadyShips = notReadyFuture.join();
    boolean readinessKnown = !shipsFailed.get() && readyShips != null && notReadyShips != null;

    model.addAttribute("activeTab", TAB_MINE);
    model.addAttribute(
        "myShips", myShipsPage.content() != null ? myShipsPage.content() : List.of());
    model.addAttribute("myShipsPage", myShipsPage);
    model.addAttribute("totalShipCount", totalShipCount);
    model.addAttribute("fittedShipCount", readinessKnown ? readyShips : null);
    model.addAttribute("readinessShipCount", readinessKnown ? readyShips + notReadyShips : null);
    model.addAttribute("mineTabCount", shipsFailed.get() ? null : totalShipCount);
    model.addAttribute("unitTabCount", unitTypeCountFuture.join());
    model.addAttribute("pageSizes", HANGAR_PAGE_SIZES);
    model.addAttribute("pageSize", effectiveSize);
    model.addAttribute("search", effectiveSearch);
    model.addAttribute("fitted", filter.fittedParam());
    model.addAttribute("origin", filter.originParam());
    model.addAttribute("kind", filter.kindParam());
    model.addAttribute("showHidden", filter.showHidden());
    model.addAttribute("hiddenLoanerCount", hiddenLoanerFuture.join());
    model.addAttribute("shipKindCount", shipKindFuture.join());
    model.addAttribute("loanerKindCount", loanerKindFuture.join());
    model.addAttribute("unknownOriginCount", unknownOriginFuture.join());
    model.addAttribute("paginationBaseUrl", filter.baseUrl("/hangar"));
    model.addAttribute("shipTypes", shipTypes);
    model.addAttribute("locations", locations);
    model.addAttribute("manufacturers", manufacturers);
    model.addAttribute("homeLocations", homeLocations);
    model.addAttribute("ownerOptions", fetchCallerMembershipOptions());

    if (fragmentOnly) {
      return "hangar/hangar :: hangarResults";
    }
    model.addAttribute("unitOptions", fetchDirectOrgUnits());
    model.addAttribute("shipLocationDefault", shipLocationDefaultFuture.join().orElse(null));
    model.addAttribute("loanerGrants", loanerGrantsFuture.join());
    return "hangar/hangar";
  }

  /**
   * Counts the caller's ships of unknown origin in parallel, for the hint of REQ-HANGAR-017.
   *
   * @return the count, completing with {@code null} when it could not be read
   */
  private @NotNull CompletableFuture<Long> countUnknownOrigin() {
    return parallelPageLoader
        .<Long>loadAsync(
            () -> totalOf(hangarClient.myShips(0, 1, null, ShipOrigin.UNKNOWN, null, null, null)))
        .exceptionally(e -> {
          SectionFallback.rethrowHandOff(e);
          log.warn("Failed to count my ships of unknown origin", e);
          return null;
        });
  }

  /**
   * Counts the caller's hidden loaners in parallel, for the count beside the switch „Ausgeblendete
   * Loaner zeigen" (REQ-HANGAR-044); it follows none of the list's filters.
   *
   * @return the count, completing with {@code null} when it could not be read
   */
  private @NotNull CompletableFuture<Long> countHiddenLoaners() {
    return parallelPageLoader
        .<Long>loadAsync(() ->
            totalOf(hangarClient.myShips(0, 1, null, null, null, LoanerVisibility.HIDDEN, null)))
        .exceptionally(e -> {
          SectionFallback.rethrowHandOff(e);
          log.warn("Failed to count my hidden loaners", e);
          return null;
        });
  }

  /**
   * Counts the ship types of the org-unit tab in parallel, for its tab count.
   *
   * @return the count, completing with {@code null} when it could not be read
   */
  private @NotNull CompletableFuture<Long> countUnitTypes() {
    return parallelPageLoader
        .<Long>loadAsync(() -> totalOf(hangarClient.squadronOverview(0, 1, null)))
        .exceptionally(e -> {
          SectionFallback.rethrowHandOff(e);
          log.warn("Failed to count the org-unit overview for the hangar tab", e);
          return null;
        });
  }

  /**
   * Loads the curated home locations of the „Home-Location für alle setzen" dialog in parallel.
   *
   * @return the locations, an empty list when the backend fails
   */
  private @NotNull CompletableFuture<List<LocationDto>> loadHomeLocations() {
    return parallelPageLoader
        .<List<LocationDto>>loadAsync(() -> {
          List<LocationDto> hl = hangarClient.homeLocations();
          return hl != null ? new ArrayList<>(hl) : new ArrayList<>();
        })
        .exceptionally(e -> {
          SectionFallback.rethrowHandOff(e);
          log.error("Failed to fetch home locations", e);
          return new ArrayList<>();
        });
  }

  /**
   * Fetches the caller's direct org units for the „Einheit ändern" dialog (REQ-HANGAR-009).
   *
   * @return the options, or an empty list on backend failure; never {@code null}
   */
  private @NotNull List<OrgUnitMembershipOptionDto> fetchDirectOrgUnits() {
    List<OrgUnitMembershipOptionDto> options =
        SectionFallback.load(log, "hangar-unit-options", hangarClient::directOrgUnits, List.of());
    return options != null ? options : List.of();
  }

  /**
   * Counts the caller's entries of one segment of „Alle · Bereit · Nicht bereit" and one kind of
   * „Alle · Schiffe · Loaner" under the search and the origin filter, for the tab count, the
   * readiness counter (REQ-HANGAR-002) and the kind counts (REQ-HANGAR-042): the listed page's
   * total when all three are the active ones, else one single-entry page read. The backend leaves
   * concept ships and hidden loaners out of „Bereit" and „Nicht bereit" (REQ-HANGAR-044).
   *
   * @param fitted the segment, {@code null} for „Alle"
   * @param kind the kind, {@code null} for „Alle"
   * @param visibility which entries the hide marks let through, {@code null} for the shown ones
   * @param filter the active filters
   * @param listedFuture the listed page's total, {@code null} when the page could not be read
   * @return the count, completing with {@code null} when it could not be read
   */
  private @NotNull CompletableFuture<Long> entryCount(
      @Nullable Boolean fitted,
      @Nullable HangarEntryKind kind,
      @Nullable LoanerVisibility visibility,
      @NotNull HangarListFilter filter,
      @NotNull CompletableFuture<Long> listedFuture) {
    if (Objects.equals(fitted, filter.fitted())
        && kind == filter.kind()
        && visibility == filter.visibility()) {
      return listedFuture;
    }
    return parallelPageLoader
        .<Long>loadAsync(() ->
            totalOf(
                hangarClient.myShips(
                    0, 1, fitted, filter.origin(), kind, visibility, filter.search())))
        .exceptionally(e -> {
          SectionFallback.rethrowHandOff(e);
          log.warn("Failed to count my hangar entries for a counter", e);
          return null;
        });
  }

  /**
   * Reads only the total of a backend page, for a tab or readiness counter.
   *
   * @param response the page, usually asking for a single entry, or {@code null}
   * @return the page's {@code totalElements}, or {@code null} when the backend returned no body
   */
  @Contract("null -> null")
  @Nullable
  private static Long totalOf(@Nullable PageResponse<?> response) {
    return response == null ? null : response.totalElements();
  }

  /**
   * Fetches the caller's org-unit memberships for the add-ship owner picker.
   *
   * @return picker options, or an empty list on backend failure; never {@code null}.
   */
  private List<OrgUnitMembershipOptionDto> fetchCallerMembershipOptions() {
    List<OrgUnitMembershipOptionDto> options =
        SectionFallback.load(
            log, "hangar-owner-options", hangarClient::pickableOrgUnits, List.of());
    return options != null ? options : List.of();
  }

  /**
   * Page sizes both hangar pages offer in their pickers — the personal hangar (REQ-HANGAR-002) and
   * the squadron overview (REQ-HANGAR-001), the shared REQ-INV-013 trio (10/50/100). Any other
   * client-supplied {@code size} is snapped back to {@link #HANGAR_DEFAULT_PAGE_SIZE} so a crafted
   * URL cannot request an unbounded page from the backend.
   */
  private static final List<Integer> HANGAR_PAGE_SIZES = List.of(10, 50, 100);

  /** Page size applied when the request carries none (or a non-whitelisted one). */
  private static final int HANGAR_DEFAULT_PAGE_SIZE = 50;

  /** The {@code activeTab} value of the „Meine Schiffe" tab. */
  private static final String TAB_MINE = "mine";

  /** The {@code activeTab} value of the org-unit overview tab. */
  private static final String TAB_UNIT = "unit";

  /** The live-sync room of the org-unit tab when no unit is pinned (ADR-0260). */
  private static final String ALL_UNITS_TOPIC = "hangar-units";

  /** The prefix of one org unit's hangar live-sync room (ADR-0260). */
  private static final String UNIT_TOPIC_PREFIX = "hangar-unit:";

  /**
   * Response type for the cached ship-type catalog page ({@code /ship-types}), unwrapped into the
   * hangar's ship-type dropdown.
   */
  private static final ParameterizedTypeReference<PageResponse<ShipTypeDto>> SHIP_TYPE_PAGE_TYPE =
      new ParameterizedTypeReference<PageResponse<ShipTypeDto>>() {};

  /**
   * Response type for the cached location catalog page ({@code /locations}), unwrapped into the
   * hangar's location dropdown.
   */
  private static final ParameterizedTypeReference<PageResponse<LocationDto>> LOCATION_PAGE_TYPE =
      new ParameterizedTypeReference<PageResponse<LocationDto>>() {};

  /**
   * Response type for the cached manufacturer catalog page ({@code /manufacturers}), unwrapped into
   * the hangar's manufacturer dropdown.
   */
  private static final ParameterizedTypeReference<PageResponse<ManufacturerDto>>
      MANUFACTURER_PAGE_TYPE = new ParameterizedTypeReference<PageResponse<ManufacturerDto>>() {};

  /**
   * Renders the hangar page on its org-unit tab: ship counts per type in the caller's scope,
   * server-side paginated and filtered (REQ-HANGAR-001), with the own-ships tab count beside it and
   * the unpaged box „Nicht flugbereit" of the held concept ships under the same search, which
   * degrades to an empty box when its read fails.
   *
   * @param page zero-based page index; negatives are clamped to 0
   * @param size page size, validated against {@link #HANGAR_PAGE_SIZES}
   * @param search optional ship-type/manufacturer filter, applied by the backend
   * @param fragment {@code "results"} renders only the results + pagination fragment (REQ-FE-005)
   * @param model model populated with the overview page, the concept ships and their total, the tab
   *     counts, the picker options and the pagination base URL
   * @return the {@code hangar} view name, or its {@code squadronResults} fragment selector
   */
  @NotNull
  @GetMapping("/squadron")
  public String viewSquadron(
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @RequestParam(required = false) String search,
      @RequestParam(required = false) String fragment,
      Model model) {
    boolean fragmentOnly = "results".equalsIgnoreCase(fragment);
    int effectiveSize =
        size != null && HANGAR_PAGE_SIZES.contains(size) ? size : HANGAR_DEFAULT_PAGE_SIZE;
    int effectivePage = page == null || page < 0 ? 0 : page;
    HangarListFilter filter = HangarListFilter.searchOnly(search);
    String effectiveSearch = filter.search();

    final CompletableFuture<Long> mineCountFuture =
        fragmentOnly
            ? CompletableFuture.completedFuture(null)
            : parallelPageLoader
                .<Long>loadAsync(
                    () -> totalOf(hangarClient.myShips(0, 1, null, null, null, null, null)))
                .exceptionally(e -> {
                  SectionFallback.rethrowHandOff(e);
                  log.warn("Failed to count my ships for the hangar tab", e);
                  return null;
                });

    final CompletableFuture<List<SquadronConceptShipDto>> conceptShipsFuture =
        parallelPageLoader
            .<List<SquadronConceptShipDto>>loadAsync(() ->
                Objects.requireNonNullElse(
                    hangarClient.squadronConceptShips(effectiveSearch), List.of()))
            .exceptionally(e -> {
              SectionFallback.rethrowHandOff(e);
              log.warn("Failed to load the concept ships of the org-unit overview", e);
              return List.of();
            });

    AtomicReference<PageResponse<SquadronShipOverviewDto>> loaded = new AtomicReference<>();
    if (!SectionFallback.run(
        log,
        "hangar-unit-overview",
        () ->
            loaded.set(
                hangarClient.squadronOverview(effectivePage, effectiveSize, effectiveSearch)))) {
      model.addAttribute("error", "error.hangar.squadron.load");
    }
    PageResponse<SquadronShipOverviewDto> res = loaded.get();
    List<SquadronShipOverviewDto> overview =
        res != null && res.content() != null ? new ArrayList<>(res.content()) : new ArrayList<>();
    List<SquadronConceptShipDto> conceptShips = conceptShipsFuture.join();

    model.addAttribute("activeTab", TAB_UNIT);
    model.addAttribute("overview", overview);
    model.addAttribute("overviewPage", res);
    model.addAttribute("conceptShips", conceptShips);
    model.addAttribute(
        "conceptShipCount", conceptShips.stream().mapToLong(SquadronConceptShipDto::count).sum());
    model.addAttribute("search", effectiveSearch);
    model.addAttribute("pageSizes", HANGAR_PAGE_SIZES);
    model.addAttribute("pageSize", effectiveSize);
    model.addAttribute("paginationBaseUrl", filter.baseUrl("/hangar/squadron"));
    model.addAttribute("mineTabCount", mineCountFuture.join());
    model.addAttribute("unitTabCount", res != null ? Long.valueOf(res.totalElements()) : null);
    if (fragmentOnly) {
      return "hangar/hangar :: squadronResults";
    }
    model.addAttribute("unitLiveSyncTopic", unitLiveSyncTopic(ActiveSquadronContext.get()));
    return "hangar/hangar";
  }

  /**
   * Names the live-sync room of the org-unit tab (ADR-0260): the pinned unit's own room, or the
   * all-units room when no unit is pinned and the tab spans every unit the caller sees.
   *
   * @param pinnedOrgUnitId the active org-unit pin relayed to the backend, or {@code null}
   * @return {@code hangar-unit:<id>} for a pin, otherwise {@code hangar-units}
   */
  static @NotNull String unitLiveSyncTopic(@Nullable UUID pinnedOrgUnitId) {
    return pinnedOrgUnitId == null ? ALL_UNITS_TOPIC : UNIT_TOPIC_PREFIX + pinnedOrgUnitId;
  }

  /**
   * Adds a new ship to the current user's hangar. Validation errors re-render the hangar view
   * inline instead of redirecting.
   *
   * @param form ship form
   * @param bindingResult validation errors carrier
   * @param model Thymeleaf model used for inline re-rendering
   * @param redirectAttributes flash attributes carrier
   * @return inline {@code hangar} view on validation failure, otherwise redirect
   */
  @NotNull
  @PostMapping("/add")
  public String addShip(
      @Valid @ModelAttribute("shipForm") ShipForm form,
      BindingResult bindingResult,
      Model model,
      RedirectAttributes redirectAttributes) {
    ShipOrigin origin = ShipOrigin.choiceOf(form.getOrigin());
    if (origin == null) {
      bindingResult.rejectValue("origin", "ship.validation.origin.required");
    }
    if (origin == null || bindingResult.hasErrors()) {
      model.addAttribute("showShipModal", true);
      model.addAttribute("modalAction", "/hangar/add");
      return showMine(0, HANGAR_DEFAULT_PAGE_SIZE, HangarListFilter.NONE, false, model);
    }

    try {
      ShipRequestDto request =
          new ShipRequestDto(
              form.getName(),
              form.getShipTypeId(),
              form.getInsurance(),
              form.getLocationId(),
              form.isFitted(),
              null,
              form.getOwningOrgUnitId(),
              origin.name());
      hangarClient.createShip(request);
      redirectAttributes.addFlashAttribute("successToast", "notification.success.ship_add");
    } catch (BackendServiceException e) {
      SectionFallback.rethrowHandOff(e);
      BackendErrorLogging.warn(log, "POST /api/v1/hangar/ships", e);
      redirectAttributes.addFlashAttribute("errorToast", "error.hangar.ship.add");
      redirectAttributes.addFlashAttribute("shipForm", form);
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.error("Failed to add ship", e);
      redirectAttributes.addFlashAttribute("errorToast", "error.hangar.ship.add");
      redirectAttributes.addFlashAttribute("shipForm", form);
    }
    return "redirect:/hangar";
  }

  /**
   * Updates an existing ship. Optimistic-locking version travels through the form so the backend
   * can reject concurrent edits.
   *
   * @param id ship id
   * @param form ship form (carries the version field)
   * @param bindingResult validation errors carrier
   * @param model Thymeleaf model used for inline re-rendering
   * @param redirectAttributes flash attributes carrier
   * @return inline {@code hangar} view on validation failure, otherwise redirect
   */
  @NotNull
  @PostMapping("/{id}/update")
  public String updateShip(
      @PathVariable @NotNull UUID id,
      @Valid @ModelAttribute("shipForm") ShipForm form,
      BindingResult bindingResult,
      Model model,
      RedirectAttributes redirectAttributes) {
    if (bindingResult.hasErrors()) {
      log.warn("Validation failed for ship update {}", id);
      model.addAttribute("errorToast", "error.validation.failed");
      model.addAttribute("showShipModal", true);
      model.addAttribute("modalAction", "/hangar/" + id + "/update");
      return showMine(0, HANGAR_DEFAULT_PAGE_SIZE, HangarListFilter.NONE, false, model);
    }

    try {
      ShipRequestDto request =
          new ShipRequestDto(
              form.getName(),
              form.getShipTypeId(),
              form.getInsurance(),
              form.getLocationId(),
              form.isFitted(),
              form.getVersion(),
              null,
              ShipOrigin.nameOf(ShipOrigin.choiceOf(form.getOrigin())));
      hangarClient.updateShip(id, request);
      redirectAttributes.addFlashAttribute("successToast", "notification.success.ship_update");
    } catch (BackendServiceException e) {
      SectionFallback.rethrowHandOff(e);
      BackendErrorLogging.warn(log, "PUT /api/v1/hangar/ships", id, e);
      redirectAttributes.addFlashAttribute("errorToast", "error.hangar.ship.update");
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.error("Failed to update ship", e);
      redirectAttributes.addFlashAttribute("errorToast", "error.hangar.ship.update");
    }
    return "redirect:/hangar";
  }

  /**
   * Deletes a ship from the user's hangar.
   *
   * @param id ship id
   * @param redirectAttributes flash attributes carrier
   * @return redirect to {@code /hangar}
   */
  @NotNull
  @PostMapping("/{id}/delete")
  public String deleteShip(@PathVariable @NotNull UUID id, RedirectAttributes redirectAttributes) {
    try {
      hangarClient.deleteShip(id);
      redirectAttributes.addFlashAttribute("successToast", "notification.success.ship_delete");
    } catch (BackendServiceException e) {
      SectionFallback.rethrowHandOff(e);
      BackendErrorLogging.warn(log, "DELETE /api/v1/hangar/ships", id, e);
      redirectAttributes.addFlashAttribute("errorToast", "error.hangar.ship.delete");
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.error("Failed to delete ship", e);
      redirectAttributes.addFlashAttribute("errorToast", "error.hangar.ship.delete");
    }
    return "redirect:/hangar";
  }

  /**
   * Sets the chosen home location on every ship the caller owns, then redirects to the hangar.
   *
   * @param locationId the curated home location chosen in the modal
   * @param redirectAttributes flash attributes carrier
   * @return redirect to {@code /hangar}
   */
  @NotNull
  @PostMapping("/home-location")
  public String setHomeLocation(
      @RequestParam("locationId") @NotNull UUID locationId, RedirectAttributes redirectAttributes) {
    try {
      hangarClient.setHomeLocation(new SetHomeLocationRequestDto(locationId));
      redirectAttributes.addFlashAttribute(
          "successToast", "notification.success.home_location_set");
    } catch (Exception e) {
      SectionFallback.rethrowHandOff(e);
      log.error("Failed to set home location for ships", e);
      redirectAttributes.addFlashAttribute("errorToast", "error.hangar.home_location.set");
    }
    return "redirect:/hangar";
  }

  /**
   * AJAX twin of {@link #addShip}, selected by {@code X-Requested-With=XMLHttpRequest}: adds a ship
   * and returns {@code 204} for the in-place table swap.
   *
   * @param request the ship payload as JSON ({@code version} is ignored)
   * @return {@code 204} on success, {@code 422} on a missing required field, or the relayed backend
   *     {@code problem+json}
   */
  @PostMapping(value = "/add", headers = "X-Requested-With=XMLHttpRequest")
  @ResponseBody
  public ResponseEntity<Object> addShipAjax(@RequestBody ShipRequestDto request) {
    ShipOrigin origin = request == null ? null : ShipOrigin.choiceOf(request.origin());
    if (request == null
        || request.shipTypeId() == null
        || isBlank(request.insurance())
        || origin == null) {
      return HangarValidationProblem.response();
    }
    return relay(
        log,
        "add ship (ajax)",
        () -> {
          hangarClient.createShip(
              new ShipRequestDto(
                  request.name(),
                  request.shipTypeId(),
                  request.insurance(),
                  request.locationId(),
                  request.fitted(),
                  null,
                  request.owningOrgUnitId(),
                  origin.name()));
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * AJAX twin of {@link #updateShip}: updates a ship and returns {@code 204} for the in-place table
   * swap. {@code owningOrgUnitId} is not changed.
   *
   * @param id ship id
   * @param request the ship payload as JSON, carrying the last-seen {@code version}
   * @return {@code 204} on success, {@code 422} on a missing required field, or the relayed backend
   *     {@code problem+json}
   */
  @PostMapping(value = "/{id}/update", headers = "X-Requested-With=XMLHttpRequest")
  @ResponseBody
  public ResponseEntity<Object> updateShipAjax(
      @PathVariable @NotNull UUID id, @RequestBody ShipRequestDto request) {
    if (request == null || request.shipTypeId() == null || isBlank(request.insurance())) {
      return HangarValidationProblem.response();
    }
    return relay(
        log,
        "update ship (ajax)",
        () -> {
          hangarClient.updateShip(
              id,
              new ShipRequestDto(
                  request.name(),
                  request.shipTypeId(),
                  request.insurance(),
                  request.locationId(),
                  request.fitted(),
                  request.version(),
                  null,
                  ShipOrigin.nameOf(ShipOrigin.choiceOf(request.origin()))));
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * AJAX twin of {@link #deleteShip}: deletes a ship and returns {@code 204}.
   *
   * @param id ship id
   * @return {@code 204} on success, or the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/{id}/delete", headers = "X-Requested-With=XMLHttpRequest")
  @ResponseBody
  public ResponseEntity<Object> deleteShipAjax(@PathVariable @NotNull UUID id) {
    return relay(
        log,
        "delete ship (ajax)",
        () -> {
          hangarClient.deleteShip(id);
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * AJAX twin of {@link #setHomeLocation}: sets the home location on every ship the caller owns and
   * returns {@code 204}.
   *
   * @param request the chosen curated home location id as JSON
   * @return {@code 204} on success, {@code 422} on a missing location, or the relayed backend
   *     {@code problem+json}
   */
  @PostMapping(value = "/home-location", headers = "X-Requested-With=XMLHttpRequest")
  @ResponseBody
  public ResponseEntity<Object> setHomeLocationAjax(
      @RequestBody SetHomeLocationRequestDto request) {
    if (request == null || request.locationId() == null) {
      return HangarValidationProblem.response();
    }
    return relay(
        log,
        "set home location (ajax)",
        () -> {
          hangarClient.setHomeLocation(request);
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * Null/blank guard kept local so the AJAX twins can validate a required string field without
   * dragging in a utility dependency.
   *
   * @param value the value to test
   * @return {@code true} when {@code value} is {@code null} or blank
   */
  private static boolean isBlank(String value) {
    return value == null || value.isBlank();
  }

  @Contract("null -> null")
  @Nullable
  private Long parseLong(Object o) {
    if (o == null) {
      return null;
    }
    try {
      if (o instanceof Number number) {
        return number.longValue();
      }
      return Long.parseLong(o.toString());
    } catch (NumberFormatException _) {
      return null;
    }
  }
}
