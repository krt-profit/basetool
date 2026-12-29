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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.channel;

import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberSavedRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.SavedRouteVersions;
import de.greluc.krt.profit.basetool.backend.traderoute.api.SavedRouteView;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.AnswerPriceRanges;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.AnswerStops;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RatedAnswers;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RatingDisclosure;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteContentRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteCreateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteLabelRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteSummary;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;

/** Serves a member's saved routes to any channel through the service the web uses. */
@Service
@Validated
@RequiredArgsConstructor
class ChannelSavedRoutes implements MemberSavedRoutes {

  private final SavedRouteService routes;
  private final CountingLoadouts loadouts;
  private final RatingDisclosure disclosure;
  private final AnswerPriceRanges ranges;

  @NotNull
  @Override
  @Unmodifiable
  public List<SavedRouteView> list(@NotNull UUID memberId) {
    List<SavedRouteContent> stored = routes.contents(memberId);
    Predicate<RouteContent> counting =
        loadouts.in(stored.stream().map(SavedRouteContent::content).toList(), memberId);
    return shown(stored.stream().map(route -> view(route, counting)).toList());
  }

  @NotNull
  @Override
  public SavedRouteView read(@NotNull UUID memberId, @NotNull UUID routeId) {
    return ranges.in(
        view(routes.content(memberId, routeId), memberId),
        (view, change) -> view.withRoute(AnswerStops.route(view.route(), change)));
  }

  @NotNull
  @Override
  public SavedRouteView lock(@NotNull UUID memberId, @NotNull UUID routeId) {
    return view(routes.lockedContent(memberId, routeId), memberId);
  }

  @NotNull
  @Override
  public SavedRouteVersions save(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull RouteBase source,
      @NotNull String name,
      @Nullable String note) {
    return versions(
        routes.save(
            new JobOwner(memberId, channel),
            new SavedRouteCreateRequest(source, name, note, null)));
  }

  @NotNull
  @Override
  public SavedRouteVersions changeLabel(
      @NotNull UUID memberId,
      @NotNull UUID routeId,
      @NotNull String name,
      @Nullable String note,
      long labelVersion) {
    return versions(
        routes.changeLabel(
            memberId, routeId, new SavedRouteLabelRequest(name, note, labelVersion)));
  }

  @NotNull
  @Override
  public SavedRouteVersions replaceContent(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID routeId,
      @NotNull RouteBase source,
      long contentVersion) {
    return versions(
        routes.replaceContent(
            new JobOwner(memberId, channel),
            routeId,
            new SavedRouteContentRequest(source, contentVersion, null)));
  }

  @Override
  public void delete(@NotNull UUID memberId, @NotNull UUID routeId, long contentVersion) {
    routes.delete(memberId, routeId, contentVersion);
  }

  @NotNull
  private SavedRouteView view(@NotNull SavedRouteContent stored, @NotNull UUID memberId) {
    return shown(List.of(view(stored, loadouts.in(List.of(stored.content()), memberId))))
        .getFirst();
  }

  @NotNull
  private static SavedRouteView view(
      @NotNull SavedRouteContent stored, @NotNull Predicate<RouteContent> counting) {
    SavedRouteSummary summary = stored.summary();
    RouteContent content = stored.content();
    return new SavedRouteView(
        summary.id(),
        summary.name(),
        summary.note(),
        summary.labelVersion(),
        summary.contentVersion(),
        summary.lastOpenedAt(),
        content.getRequest(),
        content.getShips(),
        content.getRoute(),
        content.getDataVersion(),
        counting.test(content));
  }

  @NotNull
  private List<SavedRouteView> shown(@NotNull List<SavedRouteView> views) {
    return disclosure.of(
        views,
        (routes, cut) ->
            routes.stream()
                .map(view -> view.withRoute(RatedAnswers.route(view.route(), cut)))
                .toList());
  }

  @NotNull
  private static SavedRouteVersions versions(@NotNull SavedRouteSummary saved) {
    return new SavedRouteVersions(saved.id(), saved.labelVersion(), saved.contentVersion());
  }
}
