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

package de.greluc.krt.profit.basetool.frontend.blueprint.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.blueprint.client.BlueprintBackendClient;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.RecipeQualityRequest;
import de.greluc.krt.profit.basetool.frontend.blueprint.model.RecipeQualityResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

/** Unit tests for {@link PersonalBlueprintRecipeQualityController} (REQ-INV-075). */
@ExtendWith(MockitoExtension.class)
class PersonalBlueprintRecipeQualityControllerTest {

  @Mock private BackendApiClient backendApiClient;

  @Test
  void recipeQuality_relaysTheBranchAndQualitiesToTheBackend() {
    PersonalBlueprintRecipeQualityController controller =
        new PersonalBlueprintRecipeQualityController(new BlueprintBackendClient(backendApiClient));
    UUID id = UUID.randomUUID();
    RecipeQualityRequest request = new RecipeQualityRequest(List.of(), List.of());
    RecipeQualityResponse response = new RecipeQualityResponse(1, null, List.of(), List.of());
    when(backendApiClient.post(
            eq("/api/v1/personal-blueprints/{id}/recipe/quality"),
            eq(request),
            eq(RecipeQualityResponse.class),
            eq(id)))
        .thenReturn(response);

    ResponseEntity<Object> result = controller.recipeQuality(id, request);

    assertEquals(200, result.getStatusCode().value());
    assertSame(response, result.getBody());
  }
}
