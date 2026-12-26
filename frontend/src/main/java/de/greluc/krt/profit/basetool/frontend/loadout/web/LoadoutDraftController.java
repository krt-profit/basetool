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

import de.greluc.krt.profit.basetool.frontend.kernel.web.FragmentController;
import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCandidatesDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCandidatesRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutDraft;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutEditForm;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutEquipmentDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPartsQuery;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.server.ResponseStatusException;

/**
 * Renders the editor with changes that are not saved (REQ-LOADOUT-028, REQ-LOADOUT-032). The page
 * holds the draft and sends it with every edit; nothing here writes.
 */
@Controller
@FragmentController(ShipLoadoutPageController.PAGE + "/{loadoutId}")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class LoadoutDraftController {

  private static final String AJAX = "X-Requested-With=XMLHttpRequest";
  private static final String WORKSPACE = "loadout/fragments/editor :: workspace";

  private final LoadoutBackendClient loadouts;
  private final LoadoutDrafts drafts;
  private final ShipLoadoutPage page;
  private final PartTables partTables;

  /**
   * Makes one edit on a draft, or renders it as it is.
   *
   * @param shipId the ship
   * @param loadoutId the loadout
   * @param request the draft, the edit and what the values are compared with
   * @param locale the page's language
   * @param model receives what {@link ShipLoadoutPage#fillDraft} fills
   * @return the slots, the values and the save bar
   */
  @PostMapping(value = "/draft", headers = AJAX)
  public @NotNull String editDraft(
      @PathVariable @NotNull UUID shipId,
      @PathVariable @NotNull UUID loadoutId,
      @RequestBody @NotNull LoadoutEditForm request,
      @NotNull Locale locale,
      @NotNull Model model) {
    LoadoutDrafts.Edited edited =
        request.edit() == null
            ? new LoadoutDrafts.Edited(request.draft(), List.of())
            : drafts.edit(loadoutId, request.draft(), request.edit());
    page.fillDraft(model, shipId, loadoutId, edited, request.basis(), locale);
    return WORKSPACE;
  }

  /**
   * Puts the changes of a draft on the state another page saved.
   *
   * @param shipId the ship
   * @param loadoutId the loadout
   * @param request the draft and what the values are compared with
   * @param locale the page's language
   * @param model receives what {@link ShipLoadoutPage#fillDraft} fills
   * @return the slots, the values and the save bar
   */
  @PostMapping(value = "/draft/rebase", headers = AJAX)
  public @NotNull String rebaseDraft(
      @PathVariable @NotNull UUID shipId,
      @PathVariable @NotNull UUID loadoutId,
      @RequestBody @NotNull LoadoutEditForm request,
      @NotNull Locale locale,
      @NotNull Model model) {
    LoadoutDraft rebased = LoadoutDrafts.rebase(request.draft(), saved(loadoutId));
    LoadoutDrafts.Edited edited = new LoadoutDrafts.Edited(rebased, List.of());
    page.fillDraft(model, shipId, loadoutId, edited, request.basis(), locale);
    return WORKSPACE;
  }

  /**
   * Names what another page saved since a draft started.
   *
   * @param shipId the ship
   * @param loadoutId the loadout
   * @param draft the draft
   * @param locale the page's language
   * @param model receives {@code elsewhere}
   * @return the notice with its two ways on
   */
  @PostMapping(value = "/draft/conflict", headers = AJAX)
  public @NotNull String conflict(
      @PathVariable @NotNull UUID shipId,
      @PathVariable @NotNull UUID loadoutId,
      @RequestBody @NotNull LoadoutDraft draft,
      @NotNull Locale locale,
      @NotNull Model model) {
    model.addAttribute("elsewhere", page.changedElsewhere(shipId, draft, saved(loadoutId), locale));
    return "loadout/fragments/editor :: conflict";
  }

  /**
   * Lists the parts a slot takes.
   *
   * @param shipId the ship
   * @param request the slot, the slots the member sets and the part the slot holds
   * @param locale the page's language
   * @param model receives {@code parts} and {@code mounted}
   * @return the table of the part dialog
   */
  @PostMapping(value = "/parts", headers = AJAX)
  public @NotNull String parts(
      @PathVariable @NotNull UUID shipId,
      @RequestBody @NotNull LoadoutPartsQuery request,
      @NotNull Locale locale,
      @NotNull Model model) {
    LoadoutCandidatesDto fitting =
        required(
            loadouts.candidates(
                shipId, new LoadoutCandidatesRequest(request.slot(), request.entries())));
    model.addAttribute("parts", partTables.of(fitting.candidates(), locale));
    model.addAttribute("mounted", request.mounted());
    return "loadout/fragments/parts :: parts";
  }

  private @NotNull LoadoutEquipmentDto saved(@NotNull UUID loadoutId) {
    return required(loadouts.equipment(loadoutId));
  }

  private static <T> @NotNull T required(@Nullable T answer) {
    if (answer == null) {
      throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
    }
    return answer;
  }
}
