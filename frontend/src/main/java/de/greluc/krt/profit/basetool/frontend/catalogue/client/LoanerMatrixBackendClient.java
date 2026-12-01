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

package de.greluc.krt.profit.basetool.frontend.catalogue.client;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerImpactDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixOverviewDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixReadResultDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixRevisionDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixTextDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixTextsDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixWaitingDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerPairOverrideRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerPairWriteResultDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerPairsDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerRollbackResultDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerShipTypeOptionDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextConfirmationRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextConfirmationResultDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextIgnoreRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextMappingRequest;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;

/**
 * Typed backend client of the page „Loaner-Matrix": the reads and revisions of the RSI loaner
 * article, "read now", the texts with their mappings, the waiting revision and its release past the
 * half-rows threshold, the rollback with its dry run and the pair overrides (REQ-HANGAR-025…033,
 * REQ-HANGAR-038…040).
 */
@Service
@RequiredArgsConstructor
public class LoanerMatrixBackendClient {

  private static final String LOANER_MATRIX_URI = "/api/v1/catalog/admin/loaner-matrix";

  private static final ParameterizedTypeReference<List<LoanerShipTypeOptionDto>> OPTIONS =
      new ParameterizedTypeReference<>() {};

  /** The backend seam every loaner matrix call goes through. */
  private final BackendApiClient backendApiClient;

  /**
   * Reads the last read, the next scheduled read, the kept revisions and the newest revision's open
   * texts.
   *
   * @return the tab „Revisionen", or {@code null} when the backend sent no body
   */
  @Nullable
  public LoanerMatrixOverviewDto overview() {
    return backendApiClient.get(LOANER_MATRIX_URI, LoanerMatrixOverviewDto.class);
  }

  /**
   * Reads the RSI loaner article at once; the backend answers {@code 409} while a sync runs.
   *
   * @return what the read came to, or {@code null} when the backend sent no body
   */
  @Nullable
  public LoanerMatrixReadResultDto readNow() {
    return backendApiClient.post(
        LOANER_MATRIX_URI + "/read", null, LoanerMatrixReadResultDto.class);
  }

  /**
   * Reads the revision that waits, for the banner „Loaner-Matrix wartet".
   *
   * @return the waiting revision with its reason, or {@code null} when none waits
   */
  @Nullable
  public LoanerMatrixWaitingDto waiting() {
    return backendApiClient.get(LOANER_MATRIX_URI + "/waiting", LoanerMatrixWaitingDto.class);
  }

  /**
   * Applies the revision that waits past the half-rows threshold; the backend answers {@code 409}
   * when it no longer waits for an administrator.
   *
   * @param id the revision the administrator confirmed
   * @return the revision, now in force, or {@code null} when the backend sent no body
   */
  @Nullable
  public LoanerMatrixRevisionDto applyRevision(@NotNull UUID id) {
    return backendApiClient.post(
        LOANER_MATRIX_URI + "/revisions/{id}/apply", null, LoanerMatrixRevisionDto.class, id);
  }

  /**
   * Computes what putting an earlier kept revision in force again would do now; the backend answers
   * {@code 409} for a revision that cannot be applied again.
   *
   * @param id the revision
   * @return the dry run, or {@code null} when the backend sent no body
   */
  @Nullable
  public LoanerImpactDto rollbackImpact(@NotNull UUID id) {
    return backendApiClient.get(
        LOANER_MATRIX_URI + "/revisions/{id}/impact", LoanerImpactDto.class, id);
  }

  /**
   * Puts an earlier kept revision in force again; the backend answers {@code 409} for a revision
   * that cannot be applied again.
   *
   * @param id the revision the administrator confirmed
   * @return the revision with what the rollback did, or {@code null} when the backend sent no body
   */
  @Nullable
  public LoanerRollbackResultDto rollback(@NotNull UUID id) {
    return backendApiClient.post(
        LOANER_MATRIX_URI + "/revisions/{id}/rollback", null, LoanerRollbackResultDto.class, id);
  }

  /**
   * Reads every granting type with its pairs, for the tab „Paare".
   *
   * @return the tab, or {@code null} when the backend sent no body
   */
  @Nullable
  public LoanerPairsDto pairs() {
    return backendApiClient.get(LOANER_MATRIX_URI + "/pairs", LoanerPairsDto.class);
  }

  /**
   * Sets or clears the override of one pair.
   *
   * @param request the pair, the setting and the counter the page last showed
   * @return the pair after the write with its effect, or {@code null} when the backend sent no body
   */
  @Nullable
  public LoanerPairWriteResultDto setPairOverride(@NotNull LoanerPairOverrideRequest request) {
    return backendApiClient.put(
        LOANER_MATRIX_URI + "/pairs", request, LoanerPairWriteResultDto.class);
  }

  /**
   * Reads every text with its mapping, proposal and state, and the counts per state.
   *
   * @return the tab „Texte", or {@code null} when the backend sent no body
   */
  @Nullable
  public LoanerMatrixTextsDto texts() {
    return backendApiClient.get(LOANER_MATRIX_URI + "/texts", LoanerMatrixTextsDto.class);
  }

  /**
   * Searches the ship types a text of a kind may map to.
   *
   * @param kind {@code SHIP} or {@code LOANER}
   * @param query the part of the name typed
   * @return the matching ship types by name, empty when the backend sent no body
   */
  @NotNull
  public List<LoanerShipTypeOptionDto> shipTypes(@NotNull String kind, @NotNull String query) {
    return Objects.requireNonNullElse(
        backendApiClient.get(
            LOANER_MATRIX_URI + "/ship-types?kind={kind}&query={query}", OPTIONS, kind, query),
        List.of());
  }

  /**
   * Maps a text to ship types: confirms an open text, changes a confirmed one or maps an ignored
   * one.
   *
   * @param id the text
   * @param request the ship types and the text's counter the page last showed
   * @return the text after the write, or {@code null} when the backend sent no body
   */
  @Nullable
  public LoanerMatrixTextDto mapText(@NotNull UUID id, @NotNull LoanerTextMappingRequest request) {
    return backendApiClient.put(
        LOANER_MATRIX_URI + "/texts/{id}/mapping", request, LoanerMatrixTextDto.class, id);
  }

  /**
   * Sets a text to ignore.
   *
   * @param id the text
   * @param request the text's counter the page last showed
   * @return the text after the write, or {@code null} when the backend sent no body
   */
  @Nullable
  public LoanerMatrixTextDto ignoreText(
      @NotNull UUID id, @NotNull LoanerTextIgnoreRequest request) {
    return backendApiClient.post(
        LOANER_MATRIX_URI + "/texts/{id}/ignore", request, LoanerMatrixTextDto.class, id);
  }

  /**
   * Confirms the selected open texts in one step.
   *
   * @param request the selected texts with their mappings and counters
   * @return how many texts were confirmed, or {@code null} when the backend sent no body
   */
  @Nullable
  public LoanerTextConfirmationResultDto confirmTexts(
      @NotNull LoanerTextConfirmationRequest request) {
    return backendApiClient.post(
        LOANER_MATRIX_URI + "/texts/confirm", request, LoanerTextConfirmationResultDto.class);
  }
}
