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

package de.greluc.krt.profit.basetool.frontend.starmap.web;

import static de.greluc.krt.profit.basetool.frontend.starmap.web.FreshAnswers.answered;

import de.greluc.krt.profit.basetool.frontend.starmap.client.StarmapPageBackendClient;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapObjectAddress;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapOverview;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapResponse;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapSystemDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapSystemView;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The reads of the starmap page (REQ-MAP-013): the overview, and each star system on its own. A
 * browser keeps a system and revalidates it with the {@code ETag} of the whole answer, so an
 * unchanged one is a {@code 304} without a body.
 */
@RestController
@RequestMapping(StarmapPageController.PAGE)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class StarmapDataController {

  /** The most objects one read of {@link #shown} asks for: a page of an admin list. */
  static final int SHOWN_PER_READ = 100;

  /** Reads the cached starmap. */
  private final StarmapPageBackendClient starmapClient;

  /** Knows which objects the starmap shows. */
  private final StarmapLinks links;

  /**
   * Reads the star systems with their counts and checksums, and the jump connections.
   *
   * @return the overview
   */
  @GetMapping("/overview")
  @NotNull
  public StarmapOverview overview() {
    return StarmapOverview.of(starmap());
  }

  /**
   * Reads the map objects of one star system.
   *
   * @param id the star system
   * @return the system
   * @throws ResponseStatusException {@code 404} for a system the starmap does not show
   */
  @GetMapping("/systems/{id}")
  @NotNull
  public ResponseEntity<StarmapSystemView> system(@PathVariable @NotNull UUID id) {
    StarmapSystemDto system =
        starmap().systems().stream()
            .filter(candidate -> id.equals(candidate.id()))
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noCache().cachePrivate())
        .body(
            new StarmapSystemView(
                system.id(), system.checksum(), system.objects(), BodyTones.of(system)));
  }

  /**
   * Finds the star system or object a link names, also by the id of one that was merged or moved.
   *
   * @param id the id in the link
   * @return where it lies
   * @throws ResponseStatusException {@code 404} when the starmap shows no such object
   */
  @GetMapping("/objects/{id}")
  @NotNull
  public ResponseEntity<StarmapObjectAddress> object(@PathVariable @NotNull UUID id) {
    StarmapResponse starmap = starmap();
    StarmapObjectAddress address =
        addressIn(starmap, id)
            .or(() -> addressIn(starmap, redirectOf(id)))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(address);
  }

  /**
   * Picks the objects the starmap shows, for a list that links them.
   *
   * @param ids the storage places or map objects
   * @return those a link can open
   * @throws ResponseStatusException {@code 400} for more than {@link #SHOWN_PER_READ}
   */
  @GetMapping("/shown")
  @NotNull
  public ResponseEntity<List<UUID>> shown(@RequestParam("id") @NotNull List<UUID> ids) {
    if (ids.size() > SHOWN_PER_READ) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(ids.stream().filter(links::shows).toList());
  }

  @NotNull
  private static Optional<StarmapObjectAddress> addressIn(
      @NotNull StarmapResponse starmap, @NotNull UUID id) {
    return starmap.systems().stream()
        .filter(system ->
            id.equals(system.id())
                || system.objects().stream().anyMatch(object -> id.equals(object.id())))
        .findFirst()
        .map(system -> new StarmapObjectAddress(id, system.id()));
  }

  @NotNull
  private UUID redirectOf(@NotNull UUID id) {
    return answered(() -> starmapClient.redirect(id)).objectId();
  }

  @NotNull
  private StarmapResponse starmap() {
    return answered(starmapClient::starmap);
  }
}
