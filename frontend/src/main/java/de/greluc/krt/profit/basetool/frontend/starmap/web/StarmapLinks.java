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

import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.starmap.client.StarmapPageBackendClient;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapResponse;
import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * Tells templates which places the starmap shows, so that only those get its symbol (REQ-MAP-034).
 *
 * <p>Exposed as the {@code starmapLinks} bean. A page asks for each of its rows, so a page that
 * could not read the starmap goes without symbols and does not ask again.
 */
@Slf4j
@Component("starmapLinks")
@RequiredArgsConstructor
public class StarmapLinks {

  private static final String REQUEST_KEY = StarmapLinks.class.getName();

  /** Reads the cached starmap. */
  private final StarmapPageBackendClient starmapClient;

  private final AtomicReference<StarmapObjectIds> lastRead =
      new AtomicReference<>(StarmapObjectIds.NONE);

  /**
   * Whether the starmap shows an object.
   *
   * @param objectId the storage place or map object, or {@code null}
   * @return {@code true} when a link can open it
   */
  public boolean shows(@Nullable UUID objectId) {
    return objectId != null && ids().objects().contains(objectId);
  }

  /**
   * Finds the map object a terminal stands at.
   *
   * @param terminalId the UEX terminal, or {@code null}
   * @return the object, or {@code null} when the starmap shows none
   */
  public @Nullable UUID placeOfTerminal(@Nullable UUID terminalId) {
    return terminalId == null ? null : ids().objectOfTerminal().get(terminalId);
  }

  /**
   * Whether the starmap shows the place of at least one terminal.
   *
   * @param terminalIds the UEX terminals
   * @return {@code true} when it shows one
   */
  public boolean showsAnyTerminal(@NotNull Collection<UUID> terminalIds) {
    return terminalIds.stream().anyMatch(id -> placeOfTerminal(id) != null);
  }

  private @NotNull StarmapObjectIds ids() {
    RequestAttributes request = RequestContextHolder.getRequestAttributes();
    if (request == null) {
      return read();
    }
    if (request.getAttribute(REQUEST_KEY, RequestAttributes.SCOPE_REQUEST)
        instanceof StarmapObjectIds known) {
      return known;
    }
    StarmapObjectIds ids = read();
    request.setAttribute(REQUEST_KEY, ids, RequestAttributes.SCOPE_REQUEST);
    return ids;
  }

  private @NotNull StarmapObjectIds read() {
    StarmapResponse starmap =
        SectionFallback.load(log, "starmap-links", starmapClient::starmap, null);
    return starmap == null
        ? StarmapObjectIds.NONE
        : lastRead.updateAndGet(known -> StarmapObjectIds.of(starmap, known));
  }
}
