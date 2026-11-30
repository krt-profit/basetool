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

package de.greluc.krt.profit.basetool.backend.mission.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.mission.api.MissionDto;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionListDto;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionOperationReferenceDto;
import de.greluc.krt.profit.basetool.backend.operation.internal.OperationReferenceDto;
import io.swagger.v3.oas.annotations.media.Schema;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pins the wire shape of the operation a mission DTO names: exactly the operation's id and name, in
 * the list row and in the detail for admins and peers alike, described by the {@code
 * OperationReferenceDto} schema of the OpenAPI document (REQ-MISSION-034).
 */
class MissionEmbeddedOperationWireShapeTest {

  private static final UUID OPERATION_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

  private static final MissionOperationReferenceDto REFERENCE =
      new MissionOperationReferenceDto(OPERATION_ID, "Op");

  private static final String EXPECTED_JSON =
      "{\"id\":\"11111111-1111-1111-1111-111111111111\",\"name\":\"Op\"}";

  private static final String SCHEMA_REF = "#/components/schemas/OperationReferenceDto";

  private final JsonMapper mapper = JsonMapper.builder().build();

  @Test
  void aListRowNamesItsOperationByIdAndNameOnly() {
    MissionListDto row =
        new MissionListDto(
            UUID.randomUUID(),
            "Mission",
            null,
            null,
            "PLANNED",
            null,
            null,
            null,
            null,
            null,
            Boolean.TRUE,
            REFERENCE,
            null,
            null,
            0L,
            false,
            1L);

    assertThat(operationJson(row)).isEqualTo(EXPECTED_JSON);
  }

  @Test
  void theDetailNamesItsOperationByIdAndNameOnlyForAdminsAndPeersAlike() {
    MissionDto detail = detail();

    assertThat(operationJson(detail)).isEqualTo(EXPECTED_JSON);
    assertThat(operationJson(new MissionPeerRedactor().cleanupMissionForPeer(detail)))
        .isEqualTo(EXPECTED_JSON);
  }

  @Test
  void bothMissionDtosCarryTheReferenceTheirOpenApiSchemaDescribes() throws NoSuchFieldException {
    for (Class<?> dto : List.of(MissionDto.class, MissionListDto.class)) {
      RecordComponent operation = component(dto, "operation");

      assertThat(operation.getType()).isEqualTo(MissionOperationReferenceDto.class);
      assertThat(dto.getDeclaredField("operation").getAnnotation(Schema.class).ref())
          .isEqualTo(SCHEMA_REF);
    }
    assertThat(names(MissionOperationReferenceDto.class))
        .containsExactly("id", "name")
        .isEqualTo(names(OperationReferenceDto.class));
  }

  private String operationJson(Object dto) {
    return mapper.readTree(mapper.writeValueAsString(dto)).get("operation").toString();
  }

  private static MissionDto detail() {
    return new MissionDto(
        UUID.randomUUID(),
        "Mission",
        null,
        null,
        "PLANNED",
        null,
        null,
        null,
        null,
        null,
        Boolean.FALSE,
        null,
        null,
        List.of(),
        REFERENCE,
        null,
        null,
        false,
        false,
        1L,
        1L,
        1L,
        1L,
        0,
        0,
        null,
        1L,
        null,
        null,
        1L,
        List.of(),
        1L,
        List.of(),
        1L,
        null,
        1L);
  }

  private static RecordComponent component(Class<?> type, String name) {
    return Arrays.stream(type.getRecordComponents())
        .filter(c -> c.getName().equals(name))
        .findFirst()
        .orElseThrow();
  }

  private static List<String> names(Class<?> type) {
    return Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName).toList();
  }
}
