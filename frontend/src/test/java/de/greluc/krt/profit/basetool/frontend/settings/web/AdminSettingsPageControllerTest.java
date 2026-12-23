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

package de.greluc.krt.profit.basetool.frontend.settings.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CatalogueCacheEviction;
import de.greluc.krt.profit.basetool.frontend.settings.client.SettingsBackendClient;
import de.greluc.krt.profit.basetool.frontend.settings.model.SystemSettingDto;
import de.greluc.krt.profit.basetool.frontend.settings.model.SystemSettingUpdateDto;
import java.util.Locale;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.http.ResponseEntity;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

/**
 * Unit tests for the job-order intake-SK persistence branch of {@link AdminSettingsPageController}.
 * The four base settings (age thresholds, refinery rounding, transfer fee) always PUT; the intake
 * SK is conditional because the backend setting is {@code @NotBlank} and cannot be cleared to blank
 * through this form.
 */
@ExtendWith(MockitoExtension.class)
class AdminSettingsPageControllerTest {

  @Mock private BackendApiClient backendApiClient;

  private AdminSettingsPageController controller;

  @BeforeEach
  void setUp() {
    controller =
        new AdminSettingsPageController(
            new SettingsBackendClient(backendApiClient),
            new CatalogueCacheEviction(backendApiClient),
            new StaticMessageSource());
  }

  @Test
  void updateSettings_neverTouchesTheDroppedIntakeSetting() {
    RedirectAttributesModelMap ra = new RedirectAttributesModelMap();

    controller.updateSettings("30", 0L, "90", 0L, "UP", 0L, "0.5", 0L, ra);

    verify(backendApiClient, never())
        .put(eq("/api/v1/settings/job_order.intake_special_command_id"), any(), any());
  }

  @Test
  void viewSettings_showsTheDefaultForAStoredRateBeyondTheNumberLimit() {
    when(backendApiClient.get(any(), eq(SystemSettingDto.class))).thenReturn(null);
    when(backendApiClient.get(
            "/api/v1/settings/operation.transfer_fee_rate", SystemSettingDto.class))
        .thenReturn(new SystemSettingDto("operation.transfer_fee_rate", "1E-326", 7L));
    ExtendedModelMap model = new ExtendedModelMap();

    controller.viewSettings(model);

    assertThat(model.get("transferFeePercent")).isEqualTo("0.5");
  }

  @ParameterizedTest
  @CsvSource({"0,0", "0.5,0.005", "0.50000,0.005", "99.99,0.9999"})
  void updateSettings_storesTheTransferFeeAsAFraction(String percent, String stored) {
    controller.updateSettings(
        "30", 0L, "90", 0L, "UP", 0L, percent, 7L, new RedirectAttributesModelMap());

    verify(backendApiClient)
        .put(
            "/api/v1/settings/operation.transfer_fee_rate",
            new SystemSettingUpdateDto(stored, 7L),
            SystemSettingDto.class);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "-0.5",
        "100",
        "0.00001",
        "1E+10000000",
        "1E-10000000",
        "0E+326",
        "0E+2147483647",
        "abc",
        ""
      })
  void updateSettings_refusesATransferFeeItCannotStoreBeforeAnyWrite(String percent) {
    RedirectAttributesModelMap ra = new RedirectAttributesModelMap();

    controller.updateSettings("30", 0L, "90", 0L, "UP", 0L, percent, 0L, ra);

    assertThat(ra.getFlashAttributes().get("errorToast"))
        .isEqualTo("error.settings.invalid.transferFee");
    verifyNoInteractions(backendApiClient);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "-0.5",
        "100",
        "0.00001",
        "1E+10000000",
        "1E-10000000",
        "0E+326",
        "0E+2147483647",
        "abc",
        ""
      })
  void updateSettingsAjax_refusesATransferFeeItCannotStoreBeforeAnyWrite(String percent) {
    var request =
        new AdminSettingsPageController.SettingsAjaxRequest(
            "30", 0L, "90", 0L, "UP", 0L, percent, 0L);

    ResponseEntity<Object> answer = controller.updateSettingsAjax(request, Locale.GERMAN);

    assertThat(answer.getStatusCode().value()).isEqualTo(422);
    assertThat(answer.getBody())
        .asInstanceOf(InstanceOfAssertFactories.MAP)
        .containsEntry("detail", "error.settings.invalid.transferFee");
    verifyNoInteractions(backendApiClient);
  }
}
