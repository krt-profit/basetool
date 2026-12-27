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

package de.greluc.krt.profit.basetool.backend.traderoute.web;

import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightDevice;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteAlternativesRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCandidatesRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOptimiseRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteReplanRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteEdits;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteSearches;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Starts, reads and stops the caller's route jobs from the web (REQ-TRADE-039). Every computation
 * answers with a job at once; the pages fetch its state.
 */
@RestController
@RequestMapping("/api/v1/trade-routes/jobs")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER','ADMIN')")
@Tag(name = "Trade routes", description = "Trade routes over the commodity terminals.")
@SecurityRequirement(name = "bearer-jwt")
public class RouteJobsController {

  private final RouteSearches searches;
  private final RouteEdits edits;
  private final RouteJobs jobs;

  /**
   * Starts a search. It replaces the caller's older search from the web.
   *
   * @param request the request
   * @param memberId the caller
   * @return the job
   */
  @PostMapping("/search")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @Operation(summary = "Start a search for the best trade routes.")
  @ApiResponses({
    @ApiResponse(responseCode = "202", description = "The job, waiting, running or answered."),
    @ApiResponse(responseCode = "400", description = "The request cannot be answered."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The route tool is switched off."),
    @ApiResponse(responseCode = "429", description = "The caller started too many jobs."),
    @ApiResponse(responseCode = "503", description = "No search can be taken on right now.")
  })
  public RouteJob startRouteSearch(
      @Valid @RequestBody RouteRequest request, @CurrentUserId UUID memberId) {
    return searches.search(request, ownerOf(memberId));
  }

  /**
   * Plans the cargo of given stops, anew or as far as it still works.
   *
   * @param request the edit
   * @param device the kind of device the page names, or {@code null}
   * @param memberId the caller
   * @return the job
   */
  @PostMapping("/replan")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @Operation(summary = "Plan the cargo of given stops.")
  @ApiResponses({
    @ApiResponse(responseCode = "202", description = "The job, waiting, running or answered."),
    @ApiResponse(
        responseCode = "400",
        description = "The stops, the marks or the request do not fit."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(
        responseCode = "404",
        description = "Unknown or expired base, or the tool is off."),
    @ApiResponse(responseCode = "409", description = "The base or what was taken does not fit."),
    @ApiResponse(responseCode = "429", description = "The caller started or runs too many jobs."),
    @ApiResponse(responseCode = "503", description = "Too many routes are being edited right now.")
  })
  public RouteJob startRouteReplan(
      @Valid @RequestBody RouteReplanRequest request,
      @Parameter(
              description = "The kind of device: PHONE or DESKTOP; anything else counts as none.")
          @RequestHeader(name = FlightDevice.HEADER, required = false)
          @Nullable
          String device,
      @CurrentUserId UUID memberId) {
    return edits.replan(request, ownerOf(memberId), FlightDevice.of(device));
  }

  /**
   * Searches better stops around the pinned ones. It replaces the caller's older search.
   *
   * @param request the edit
   * @param device the kind of device the page names, or {@code null}
   * @param memberId the caller
   * @return the job
   */
  @PostMapping("/optimise")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @Operation(summary = "Search better stops around the pinned ones.")
  @ApiResponses({
    @ApiResponse(responseCode = "202", description = "The job, waiting, running or answered."),
    @ApiResponse(
        responseCode = "400",
        description = "The stops, the marks or the request do not fit."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(
        responseCode = "404",
        description = "Unknown or expired base, or the tool is off."),
    @ApiResponse(responseCode = "409", description = "The base or what was taken does not fit."),
    @ApiResponse(responseCode = "429", description = "The caller started too many jobs."),
    @ApiResponse(responseCode = "503", description = "No search can be taken on right now.")
  })
  public RouteJob startRouteOptimisation(
      @Valid @RequestBody RouteOptimiseRequest request,
      @Parameter(
              description = "The kind of device: PHONE or DESKTOP; anything else counts as none.")
          @RequestHeader(name = FlightDevice.HEADER, required = false)
          @Nullable
          String device,
      @CurrentUserId UUID memberId) {
    return edits.optimise(request, ownerOf(memberId), FlightDevice.of(device));
  }

  /**
   * Finds the best terminals for one more stop.
   *
   * @param request the edit
   * @param memberId the caller
   * @return the job
   */
  @PostMapping("/candidates")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @Operation(summary = "Find the best terminals for one more stop.")
  @ApiResponses({
    @ApiResponse(responseCode = "202", description = "The job, waiting, running or answered."),
    @ApiResponse(
        responseCode = "400",
        description = "The stops, the position, the marks or the request do not fit."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(
        responseCode = "404",
        description = "Unknown or expired base, or the tool is off."),
    @ApiResponse(responseCode = "409", description = "The base or what was taken does not fit."),
    @ApiResponse(responseCode = "429", description = "The caller started or runs too many jobs."),
    @ApiResponse(responseCode = "503", description = "Too many routes are being edited right now.")
  })
  public RouteJob startRouteCandidates(
      @Valid @RequestBody RouteCandidatesRequest request, @CurrentUserId UUID memberId) {
    return edits.candidates(request, ownerOf(memberId));
  }

  /**
   * Finds what else a stop can load while the rest of the plan stays.
   *
   * @param request the edit
   * @param memberId the caller
   * @return the job
   */
  @PostMapping("/alternatives")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @Operation(summary = "Find what else a stop can load while the rest stays.")
  @ApiResponses({
    @ApiResponse(responseCode = "202", description = "The job, waiting, running or answered."),
    @ApiResponse(
        responseCode = "400",
        description = "The stops, the position, the marks or the request do not fit."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(
        responseCode = "404",
        description = "Unknown or expired base, or the tool is off."),
    @ApiResponse(responseCode = "409", description = "The base or what was taken does not fit."),
    @ApiResponse(responseCode = "429", description = "The caller started or runs too many jobs."),
    @ApiResponse(responseCode = "503", description = "Too many routes are being edited right now.")
  })
  public RouteJob startRouteAlternatives(
      @Valid @RequestBody RouteAlternativesRequest request, @CurrentUserId UUID memberId) {
    return edits.alternatives(request, ownerOf(memberId));
  }

  /**
   * Reads a job of the caller.
   *
   * @param jobId the job
   * @param memberId the caller
   * @return the job with its result so far
   */
  @GetMapping("/{jobId}")
  @Operation(summary = "Read one of the caller's route jobs.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The job with its result so far."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "Unknown or expired job, or the tool is off.")
  })
  public RouteJob readRouteJob(@PathVariable UUID jobId, @CurrentUserId UUID memberId) {
    return jobs.read(jobId, ownerOf(memberId));
  }

  /**
   * Ends a job of the caller and keeps the best it found.
   *
   * @param jobId the job
   * @param memberId the caller
   * @return the ended job
   */
  @PostMapping("/{jobId}/stop")
  @Operation(summary = "Stop one of the caller's route jobs and keep the best route found.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The ended job."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "Unknown or expired job, or the tool is off.")
  })
  public RouteJob stopRouteJob(@PathVariable UUID jobId, @CurrentUserId UUID memberId) {
    return jobs.stop(jobId, ownerOf(memberId));
  }

  @NotNull
  private static JobOwner ownerOf(@NotNull UUID memberId) {
    return new JobOwner(memberId, RouteJobChannel.WEB);
  }
}
