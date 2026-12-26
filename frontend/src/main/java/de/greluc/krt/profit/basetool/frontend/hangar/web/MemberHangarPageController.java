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

import de.greluc.krt.profit.basetool.frontend.catalogue.model.LocationDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ManufacturerDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto;
import de.greluc.krt.profit.basetool.frontend.hangar.client.HangarBackendClient;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ConceptLoanerGrants;
import de.greluc.krt.profit.basetool.frontend.hangar.model.HangarEntryKind;
import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerVisibility;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipForm;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipListQuery;
import de.greluc.krt.profit.basetool.frontend.identity.model.UserDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalog;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalogListLoader;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.ParallelPageLoader;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.loadout.client.MemberLoadoutBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.MemberLoadoutMarksDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipLoadoutMark;
import de.greluc.krt.profit.basetool.frontend.orgunit.model.OrgUnitMembershipOptionDto;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Renders the admin member hangar ({@code /admin/members/{userId}/hangar}), the ships of one member
 * with the dialog an admin adds and edits them in (REQ-HANGAR-011); {@link
 * MemberHangarShipProxyController} sends the writes.
 */
@Controller
@UsesLayoutModel
@RequestMapping("/admin/members/{userId}/hangar")
@RequiredArgsConstructor
@Slf4j
@PreAuthorize("hasRole('" + Roles.ADMIN + "')")
public class MemberHangarPageController {

  /** Page sizes the picker offers, the shared REQ-INV-013 trio. */
  private static final List<Integer> PAGE_SIZES = List.of(10, 50, 100);

  /** Page size applied when the request carries none or one outside {@link #PAGE_SIZES}. */
  private static final int DEFAULT_PAGE_SIZE = 50;

  private static final ParameterizedTypeReference<PageResponse<ShipTypeDto>> SHIP_TYPE_PAGE_TYPE =
      new ParameterizedTypeReference<PageResponse<ShipTypeDto>>() {};

  private static final ParameterizedTypeReference<PageResponse<LocationDto>> LOCATION_PAGE_TYPE =
      new ParameterizedTypeReference<PageResponse<LocationDto>>() {};

  private static final ParameterizedTypeReference<PageResponse<ManufacturerDto>>
      MANUFACTURER_PAGE_TYPE = new ParameterizedTypeReference<PageResponse<ManufacturerDto>>() {};

  /** Reads the member's ships, the member and the member's org units, and sends the writes. */
  private final HangarBackendClient hangarClient;

  /** Reads how many loadouts the listed ships have. */
  private final MemberLoadoutBackendClient memberLoadouts;

  /** Runs the page's independent reads in parallel. */
  private final ParallelPageLoader parallelPageLoader;

  /** Reads the cached reference catalogues behind the ship form. */
  private final CachedCatalogListLoader catalogListLoader;

  /** Reads the loaners the concept ship types of the type picker grant (REQ-HANGAR-042). */
  private final LoanerGrantsLoader loanerGrantsLoader;

  /**
   * Renders the member's hangar, paginated, with the ship form's catalogues and the member's org
   * units for the add dialog's owner picker; {@code fragment=results} renders only the ship list.
   *
   * @param userId the member whose hangar is shown
   * @param page zero-based page index; negatives are clamped to 0
   * @param size page size, validated against {@link #PAGE_SIZES}
   * @param search optional ship-type/manufacturer filter of „Meine Schiffe" (REQ-HANGAR-002),
   *     applied by the backend; blank means none
   * @param kind optional kind filter „Alle · Schiffe · Loaner" (REQ-HANGAR-042); an unknown value
   *     means every entry
   * @param hidden {@code true} while the switch „Ausgeblendete Loaner zeigen" lists the hidden
   *     loaners too (REQ-HANGAR-044); anything else leaves them out
   * @param fragment {@code "results"} renders only the ship-list fragment (REQ-FE-005)
   * @param model model populated with the member, the ship page, the search, whether any filter is
   *     active, the kind and hidden-loaner counts, the loadouts of the ships, the form catalogues
   *     and the member's hangar live-sync room
   * @return the {@code hangar/member-hangar} view, or its {@code memberHangarResults} fragment
   */
  @NotNull
  @GetMapping
  public String viewMemberHangar(
      @PathVariable @NotNull UUID userId,
      @RequestParam(required = false) Integer page,
      @RequestParam(required = false) Integer size,
      @RequestParam(required = false) String search,
      @RequestParam(required = false) String kind,
      @RequestParam(required = false) String hidden,
      @RequestParam(required = false) String fragment,
      Model model) {
    int effectiveSize = size != null && PAGE_SIZES.contains(size) ? size : DEFAULT_PAGE_SIZE;
    int effectivePage = page == null || page < 0 ? 0 : page;
    HangarListFilter filter = HangarListFilter.of(search, null, null, kind, null, hidden);
    ShipListQuery listed = filter.query();
    final String baseUrl = filter.baseUrl("/admin/members/" + userId + "/hangar");

    CompletableFuture<Long> listedTotal = new CompletableFuture<>();
    HangarEntryCounter counter =
        new HangarEntryCounter(
            parallelPageLoader, query -> memberShips(userId, 0, 1, query), listed, listedTotal);
    CompletableFuture<Long> shownFuture =
        counter.count(listed.withKind(null).withVisibility(null), "shown entries");
    final CompletableFuture<Long> hiddenFuture =
        counter.count(ShipListQuery.ALL.withVisibility(LoanerVisibility.HIDDEN), "hidden loaners");
    final CompletableFuture<Long> shipKindFuture =
        counter.count(listed.withKind(HangarEntryKind.SHIP), "own ships");
    final CompletableFuture<Long> loanerKindFuture =
        counter.count(listed.withKind(HangarEntryKind.LOANER), "loaners");
    PageResponse<ShipDto> ships = loadShips(userId, effectivePage, effectiveSize, listed, model);
    listedTotal.complete(model.containsAttribute("error") ? null : ships.totalElements());
    Long shown = shownFuture.join();
    model.addAttribute("memberId", userId);
    model.addAttribute("ships", ships.content() != null ? ships.content() : List.of());
    model.addAttribute("shipsPage", ships);
    model.addAttribute("shownCount", shown != null ? shown : ships.totalElements());
    addLoadoutMarks(userId, ships.content(), model);
    model.addAttribute("search", filter.search());
    model.addAttribute("kind", filter.kindParam());
    model.addAttribute("shipKindCount", shipKindFuture.join());
    model.addAttribute("loanerKindCount", loanerKindFuture.join());
    model.addAttribute("showHidden", filter.showHidden());
    model.addAttribute("filtered", filter.active());
    model.addAttribute("hiddenLoanerCount", hiddenFuture.join());
    model.addAttribute("pageSizes", PAGE_SIZES);
    model.addAttribute("pageSize", effectiveSize);
    model.addAttribute("paginationBaseUrl", baseUrl);
    if ("results".equalsIgnoreCase(fragment)) {
      return "hangar/member-hangar :: memberHangarResults";
    }

    CompletableFuture<UserDto> memberFuture =
        parallelPageLoader
            .<UserDto>loadAsync(() -> hangarClient.member(userId))
            .exceptionally(e -> {
              SectionFallback.rethrowHandOff(e);
              log.warn("Failed to read the member for the admin member hangar", e);
              return null;
            });
    CompletableFuture<List<OrgUnitMembershipOptionDto>> unitsFuture =
        parallelPageLoader
            .<List<OrgUnitMembershipOptionDto>>loadAsync(() -> {
              List<OrgUnitMembershipOptionDto> units = hangarClient.memberOrgUnits(userId);
              return units != null ? units : List.of();
            })
            .exceptionally(e -> {
              SectionFallback.rethrowHandOff(e);
              log.warn("Failed to read the member's org units for the admin member hangar", e);
              return List.of();
            });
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
    CompletableFuture<ConceptLoanerGrants> loanerGrantsFuture = loanerGrantsLoader.load();
    CompletableFuture.allOf(
            memberFuture,
            unitsFuture,
            shipTypesFuture,
            locationsFuture,
            manufacturersFuture,
            loanerGrantsFuture)
        .join();

    List<ShipTypeDto> shipTypes = shipTypesFuture.join();
    shipTypes.sort(Comparator.comparing(ShipTypeDto::name, String.CASE_INSENSITIVE_ORDER));
    List<LocationDto> locations = locationsFuture.join();
    locations.sort(Comparator.comparing(LocationDto::name, String.CASE_INSENSITIVE_ORDER));
    List<ManufacturerDto> manufacturers =
        ShipPickerManufacturers.ofShipTypes(manufacturersFuture.join(), shipTypes);

    model.addAttribute("memberName", memberName(memberFuture.join()));
    model.addAttribute("ownerOptions", unitsFuture.join());
    model.addAttribute("shipForm", new ShipForm());
    model.addAttribute("shipTypes", shipTypes);
    model.addAttribute("locations", locations);
    model.addAttribute("manufacturers", manufacturers);
    model.addAttribute("loanerGrants", loanerGrantsFuture.join());
    model.addAttribute("memberHangarLiveSyncTopic", "hangar:" + userId);
    return "hangar/member-hangar";
  }

  /**
   * Adds the loadouts of the listed ships and the member's sharing ban; what cannot be read is left
   * out of the page (REQ-LOADOUT-036).
   *
   * @param userId the member
   * @param ships the listed ships, or {@code null} without a list
   * @param model model that receives {@code loadoutMarks}, the marks by ship, and {@code
   *     sharingBanned}, {@code null} when unknown
   */
  private void addLoadoutMarks(
      @NotNull UUID userId, @Nullable List<ShipDto> ships, @NotNull Model model) {
    List<UUID> shipIds = ships == null ? List.of() : ships.stream().map(ShipDto::id).toList();
    MemberLoadoutMarksDto read =
        SectionFallback.load(
            log, "member-loadouts", () -> memberLoadouts.marks(userId, shipIds), null);
    model.addAttribute(
        "loadoutMarks",
        read == null
            ? Map.of()
            : read.ships().stream()
                .collect(Collectors.toMap(ShipLoadoutMark::shipId, Function.identity())));
    model.addAttribute("sharingBanned", read == null ? null : read.sharingBanned());
  }

  /**
   * Reads one page of the member's ships; a failure renders an empty page with an error alert.
   *
   * @param userId the member
   * @param page zero-based page index
   * @param size page size
   * @param query the search, the kind of entry and the hide marks of the listed page
   * @param model model that receives the {@code error} key on failure
   * @return the page, never {@code null}
   */
  private @NotNull PageResponse<ShipDto> loadShips(
      @NotNull UUID userId,
      int page,
      int size,
      @NotNull ShipListQuery query,
      @NotNull Model model) {
    AtomicReference<PageResponse<ShipDto>> ships = new AtomicReference<>();
    if (!SectionFallback.run(
        log, "member-ships", () -> ships.set(memberShips(userId, page, size, query)))) {
      model.addAttribute("error", "error.hangar.ships.load");
    }
    PageResponse<ShipDto> loaded = ships.get();
    return loaded != null ? loaded : new PageResponse<>(List.of(), page, size, 0L, 0, List.of());
  }

  /**
   * Reads one page of the member's entries under the filters the admin member hangar offers: the
   * search, the kind of entry and the hide marks.
   *
   * @param userId the member
   * @param page zero-based page index
   * @param size page size
   * @param query the filters; its fitted state and origin are not offered on this page
   * @return the page, or {@code null} when the backend sent no body
   */
  private @Nullable PageResponse<ShipDto> memberShips(
      @NotNull UUID userId, int page, int size, @NotNull ShipListQuery query) {
    return hangarClient.memberShips(
        userId, page, size, query.kind(), query.visibility(), query.search());
  }

  /**
   * Picks the name the page head shows for the member.
   *
   * @param member the member, or {@code null} when it could not be read
   * @return the effective name, or {@code null} when none is known
   */
  @Contract("null -> null")
  private static @Nullable String memberName(@Nullable UserDto member) {
    if (member == null) {
      return null;
    }
    return member.effectiveName() != null ? member.effectiveName() : member.username();
  }
}
