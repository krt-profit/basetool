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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.relay;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutShareBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.BasisChoice;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutShareReportForm;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutShareReportRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutTakeOverForm;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutTakeOverRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharedLoadoutDto;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The page behind the code of a shared loadout with its two writes (REQ-LOADOUT-037 to
 * REQ-LOADOUT-041). Every member with the code reads it.
 */
@Controller
@UsesLayoutModel
@RequestMapping("/loadouts/code/{code}")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Slf4j
public class SharedLoadoutController {

  private static final String AJAX = "X-Requested-With=XMLHttpRequest";

  /** The {@code fragment} value that renders only the share, for the in-place swap. */
  private static final String SHARE_FRAGMENT = "share";

  private final LoadoutShareBackendClient shares;
  private final SharedLoadoutPage page;

  /**
   * Renders the page, or with {@code fragment=share} only the share. A code that opens nothing
   * shows the lost signal: with 404 as a page, and as a fragment that replaces the ended share.
   *
   * @param code the code
   * @param fragment {@code share} for the share alone; anything else renders the page
   * @param basis what the values are compared with, or {@code null} for the default loadout
   * @param compared {@code false} for no comparison
   * @param locale the page's language
   * @param model receives what {@link SharedLoadoutPage} fills; {@code shared} is absent for a code
   *     that opens nothing
   * @param response receives the status
   * @return {@code loadout/shared-loadout}, or its share fragment
   */
  @GetMapping
  public @NotNull String page(
      @PathVariable @NotNull String code,
      @Nullable @RequestParam(required = false) String fragment,
      @Nullable @RequestParam(required = false) BasisChoice basis,
      @RequestParam(defaultValue = "true") boolean compared,
      @NotNull Locale locale,
      @NotNull Model model,
      @NotNull HttpServletResponse response) {
    boolean alone = SHARE_FRAGMENT.equals(fragment);
    BasisChoice choice = compared ? Objects.requireNonNullElse(basis, BasisChoice.PRESET) : null;
    SharedLoadoutDto shared = open(code, choice == null ? null : choice.loadoutId());
    if (shared != null) {
      page.fill(model, shared, choice, locale);
    } else if (!alone) {
      response.setStatus(HttpStatus.NOT_FOUND.value());
    }
    return alone ? "loadout/shared-loadout :: " + SHARE_FRAGMENT : "loadout/shared-loadout";
  }

  /**
   * Copies the shared loadout onto one of the caller's ships.
   *
   * @param code the code
   * @param form the ship and the name
   * @return the new loadout, or the relayed refusal
   */
  @PostMapping(value = "/take-over", headers = AJAX)
  public ResponseEntity<Object> takeOverLoadout(
      @PathVariable @NotNull String code, @RequestBody @NotNull LoadoutTakeOverForm form) {
    return relay(
        log,
        "take over shared loadout (ajax)",
        () ->
            ResponseEntity.status(HttpStatus.CREATED)
                .body(
                    shares.takeOver(new LoadoutTakeOverRequest(code, form.shipId(), form.name()))));
  }

  /**
   * Reports the shared loadout to the administrators.
   *
   * @param code the code
   * @param form the sentence
   * @return {@code 204}, or the relayed refusal
   */
  @PostMapping(value = "/reports", headers = AJAX)
  public ResponseEntity<Object> reportLoadout(
      @PathVariable @NotNull String code, @RequestBody @NotNull LoadoutShareReportForm form) {
    return relay(
        log,
        "report shared loadout (ajax)",
        () -> {
          shares.report(new LoadoutShareReportRequest(code, form.text()));
          return ResponseEntity.noContent().build();
        });
  }

  private @Nullable SharedLoadoutDto open(@NotNull String code, @Nullable UUID basisLoadoutId) {
    try {
      return shares.shared(code, basisLoadoutId);
    } catch (BackendServiceException refused) {
      if (refused.getStatusCode() == HttpStatus.NOT_FOUND.value()) {
        return null;
      }
      throw refused;
    }
  }
}
