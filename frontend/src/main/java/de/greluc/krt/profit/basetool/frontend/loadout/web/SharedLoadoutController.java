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

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutShareBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.BasisChoice;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SharedLoadoutDto;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The page behind the code of a shared loadout (REQ-LOADOUT-037, REQ-LOADOUT-038). Every member
 * with the code reads it.
 */
@Controller
@UsesLayoutModel
@RequestMapping(SharedLoadoutController.PAGE)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class SharedLoadoutController {

  /** The path of the page. */
  static final String PAGE = "/loadouts/code/{code}";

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

  private @Nullable SharedLoadoutDto open(@NotNull String code, @Nullable UUID basisLoadoutId) {
    try {
      return shares.shared(code, basisLoadoutId);
    } catch (BackendServiceException refused) {
      SectionFallback.rethrowHandOff(refused);
      if (refused.getStatusCode() == HttpStatus.NOT_FOUND.value()) {
        return null;
      }
      throw refused;
    }
  }
}
