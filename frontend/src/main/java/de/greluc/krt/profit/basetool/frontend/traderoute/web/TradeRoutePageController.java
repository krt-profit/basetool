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

package de.greluc.krt.profit.basetool.frontend.traderoute.web;

import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.livesync.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.frontend.kernel.security.CurrentUser;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.FlightBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.StoredRouteBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.UnitRouteBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.UnitRouteSummary;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.UnitRouteTarget;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;

/**
 * The pages of the route tool: the planner, the list "Routen", the page of a unit or a shared route
 * and the stop ratings (REQ-TRADE-072, REQ-TRADE-107, REQ-TRADE-108, REQ-TRADE-129). While the tool
 * is switched off each of them answers 404 with the reason (REQ-TRADE-168).
 */
@Controller
@UsesLayoutModel
@RequestMapping("/trade-routes")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER', 'ADMIN')")
public class TradeRoutePageController {

  /** The tab with the routes the member shares. */
  static final String TAB_SHARED = "shared";

  /** The tab with the routes of the units the member reads. */
  static final String TAB_UNIT = "unit";

  /** The tab with the member's ended flights. */
  static final String TAB_FLIGHTS = "flights";

  /** The tabs of the routes beside the first one. */
  private static final Set<String> FURTHER_TABS = Set.of(TAB_SHARED, TAB_UNIT, TAB_FLIGHTS);

  /** How many ended flights the backend keeps for a member (REQ-TRADE-150). */
  private static final int FLIGHT_HISTORY_LIMIT = 100;

  /** The tab with the member's saved routes, shown first. */
  static final String TAB_SAVED = "saved";

  /** The tab with the rated places, shown first. */
  static final String TAB_PLACES = "places";

  /** The tab with the member's own reports. */
  static final String TAB_MINE = "mine";

  private final StoredRouteBackendClient routes;
  private final UnitRouteBackendClient unitRoutes;
  private final FlightBackendClient flights;
  private final TradeRouteFeatureState featureState;

  /**
   * Refuses every page while the tool is switched off, and names the member's live-sync room.
   *
   * @param principal the signed-in member
   * @return the room, or {@code null} without a member id
   */
  @ModelAttribute("routesLiveSyncTopic")
  public @Nullable String liveSyncTopic(@AuthenticationPrincipal @Nullable OidcUser principal) {
    if (!featureState.isOn()) {
      throw new TradeRoutesSwitchedOffException();
    }
    String memberId = CurrentUser.userIdText(principal);
    return memberId == null ? null : LiveSyncTopicClass.TRADE_ROUTES_OWN.topic(memberId);
  }

  /**
   * Renders the planner.
   *
   * @param saved the saved route to open, or {@code null} to go on with the tab's working state
   * @param flown the ended flight whose stops to plan anew, or {@code null}
   * @param model the model
   * @return the {@code traderoute/planner} view
   */
  @NotNull
  @GetMapping
  public String planner(
      @RequestParam(required = false) @Nullable UUID saved,
      @RequestParam(required = false) @Nullable UUID flown,
      @NotNull Model model) {
    model.addAttribute("savedRoute", saved);
    model.addAttribute("flownFlight", flown);
    return "traderoute/planner";
  }

  /**
   * Renders the member's saved routes, the units' routes, the shared ones and the ended flights.
   *
   * @param tab {@code unit} for the units' routes, {@code shared} for the shared ones, {@code
   *     flights} for the ended flights, anything else for the saved ones
   * @param fragment {@code results} renders only the tabs with their list
   * @param model the model
   * @return the {@code traderoute/routes} view or its {@code routeLists} fragment
   */
  @NotNull
  @GetMapping("/routes")
  public String routes(
      @RequestParam(required = false) @Nullable String tab,
      @RequestParam(required = false) @Nullable String fragment,
      @NotNull Model model) {
    model.addAttribute("activeTab", tab != null && FURTHER_TABS.contains(tab) ? tab : TAB_SAVED);
    model.addAttribute("savedRoutes", routes.saved());
    List<UnitRouteSummary> listed = unitRoutes.list();
    List<UnitRouteTarget> targets = unitRoutes.targets();
    model.addAttribute("unitRoutes", listed);
    model.addAttribute("unitRouteTargets", targets);
    model.addAttribute("unitRouteTopics", topicsOf(listed, targets));
    model.addAttribute("sharedRoutes", routes.shared());
    model.addAttribute("endedFlights", flights.ended());
    model.addAttribute("endedFlightLimit", FLIGHT_HISTORY_LIMIT);
    model.addAttribute("savedRouteLimit", featureState.savedRouteLimit());
    return "results".equalsIgnoreCase(fragment)
        ? "traderoute/routes :: routeLists"
        : "traderoute/routes";
  }

  /**
   * Names the live-sync rooms of the unit routes the page shows, separated by blanks: one for all
   * units for a member who reads every unit, otherwise one per unit.
   */
  @NotNull
  private String topicsOf(
      @NotNull List<UnitRouteSummary> listed, @NotNull List<UnitRouteTarget> targets) {
    if (unitRoutes.readsEveryUnit()) {
      return LiveSyncTopicClass.TRADE_ROUTES_UNITS.prefix();
    }
    return Stream.concat(
            listed.stream().map(route -> route.unit().id()),
            targets.stream().map(target -> target.unit().id()))
        .distinct()
        .map(unitId -> LiveSyncTopicClass.TRADE_ROUTES_UNIT.topic(unitId.toString()))
        .collect(Collectors.joining(" "));
  }

  /**
   * Renders the page of a unit route, which the page itself opens.
   *
   * @param routeId the unit route
   * @param model the model
   * @return the {@code traderoute/stored-route} view
   */
  @NotNull
  @GetMapping("/unit/{routeId}")
  public String unitRoute(@PathVariable @NotNull UUID routeId, @NotNull Model model) {
    model.addAttribute("unitRoute", routeId);
    return "traderoute/stored-route";
  }

  /**
   * Renders the page of a shared route. The page itself opens the code, which costs a lookup.
   *
   * @param code the share code
   * @param model the model
   * @return the {@code traderoute/stored-route} view
   */
  @NotNull
  @GetMapping("/code/{code}")
  public String shared(@PathVariable @NotNull String code, @NotNull Model model) {
    model.addAttribute("shareCode", code);
    return "traderoute/stored-route";
  }

  /**
   * Renders the stop ratings; the page reads the places and the reports itself.
   *
   * @param tab {@code mine} for the member's own reports, anything else for the places
   * @param model the model
   * @return the {@code traderoute/ratings} view
   */
  @NotNull
  @GetMapping("/ratings")
  public String ratings(
      @RequestParam(required = false) @Nullable String tab, @NotNull Model model) {
    model.addAttribute("activeTab", TAB_MINE.equals(tab) ? TAB_MINE : TAB_PLACES);
    return "traderoute/ratings";
  }

  /**
   * Renders the reports about one place and its terminals.
   *
   * @param placeId the place, or the terminal when it stands at no known place
   * @param model the model
   * @return the {@code traderoute/rating-place} view
   */
  @NotNull
  @GetMapping("/ratings/places/{placeId}")
  public String ratedPlace(@PathVariable @NotNull UUID placeId, @NotNull Model model) {
    model.addAttribute("placeId", placeId);
    return "traderoute/rating-place";
  }

  /**
   * Answers a page while the tool is switched off.
   *
   * @return the 404 page with the reason
   */
  @NotNull
  @ExceptionHandler(TradeRoutesSwitchedOffException.class)
  public ModelAndView switchedOff() {
    ModelAndView page = new ModelAndView("error/404", HttpStatus.NOT_FOUND);
    page.addObject("lostReasonKey", "error.traderoute.disabled");
    return page;
  }
}
