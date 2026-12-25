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

import de.greluc.krt.profit.basetool.frontend.kernel.layout.UsesLayoutModel;
import de.greluc.krt.profit.basetool.frontend.kernel.livesync.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutReportBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValueKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ReportedValue;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The admin page „Loadout-Meldungen" (REQ-LOADOUT-043): reported shares, reported values and
 * sharing bans, one tab each. Its writes go through {@link AdminLoadoutReportsRelayController},
 * after which the tab renders in place.
 */
@Controller
@UsesLayoutModel
@RequestMapping(AdminLoadoutReportsPageController.PAGE)
@RequiredArgsConstructor
@PreAuthorize("hasRole('" + Roles.ADMIN + "')")
@Slf4j
public class AdminLoadoutReportsPageController {

  /** The page's path, also the base of its relay endpoints. */
  static final String PAGE = "/admin/loadout-reports";

  private static final String VIEW = "loadout/admin/loadout-reports";
  private static final String PANEL = "panel";

  private final LoadoutReportBackendClient reports;

  /** The tabs of the page; the name in lower case is the {@code tab} parameter. */
  public enum Tab {
    /** Shared loadouts members reported. */
    SHARES,
    /** Values of the calculator members reported. */
    VALUES,
    /** Members who may not share by code. */
    BANS;

    static @NotNull Tab of(@Nullable String parameter) {
      for (Tab tab : values()) {
        if (tab.parameter().equals(parameter)) {
          return tab;
        }
      }
      return SHARES;
    }

    /**
     * Names the tab in an address.
     *
     * @return the parameter's value
     */
    public @NotNull String parameter() {
      return name().toLowerCase(Locale.ROOT);
    }
  }

  /**
   * Renders one tab of the page, or with {@code fragment=panel} only the tab.
   *
   * @param tab {@code shares}, {@code values} or {@code bans}; anything else is the first
   * @param page the page of its list, from 0
   * @param fragment {@code panel} for the tab alone
   * @param model receives {@code tabs}, {@code tab}, {@code rows}, {@code null} when they could not
   *     be read, and {@code reportsTopic}
   * @return {@code loadout/admin/loadout-reports}, or its panel fragment
   */
  @GetMapping
  public @NotNull String page(
      @Nullable @RequestParam(required = false) String tab,
      @RequestParam(defaultValue = "0") int page,
      @Nullable @RequestParam(required = false) String fragment,
      @NotNull Model model) {
    Tab shown = Tab.of(tab);
    model.addAttribute("tabs", Tab.values());
    model.addAttribute("tab", shown);
    model.addAttribute("reportsTopic", LiveSyncTopicClass.LOADOUT_ADMIN.prefix());
    model.addAttribute(
        "rows",
        SectionFallback.load(
            log,
            "loadout-reports",
            () ->
                switch (shown) {
                  case SHARES -> reports.shares(page);
                  case VALUES -> reports.values(page);
                  case BANS -> reports.bans(page);
                },
            null));
    return PANEL.equals(fragment) ? VIEW + " :: " + PANEL : VIEW;
  }

  /**
   * Renders the open reports of one value for the page's dialog.
   *
   * @param shipTypeId the ship type
   * @param value the value
   * @param buildVersion the Build
   * @param formulaVersion the version of the formula contract
   * @param model receives {@code valueReports}
   * @return the fragment with the reports
   */
  @GetMapping("/values")
  public @NotNull String valueReports(
      @RequestParam @NotNull UUID shipTypeId,
      @RequestParam @NotNull LoadoutValueKind value,
      @RequestParam @NotNull String buildVersion,
      @RequestParam int formulaVersion,
      @NotNull Model model) {
    model.addAttribute(
        "valueReports",
        reports.reportsOf(new ReportedValue(shipTypeId, value, buildVersion, formulaVersion)));
    return VIEW + " :: valueReports";
  }
}
