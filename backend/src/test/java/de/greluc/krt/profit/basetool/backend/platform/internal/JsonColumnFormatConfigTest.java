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

package de.greluc.krt.profit.basetool.backend.platform.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.joborder.api.MaterialContributionChange;
import de.greluc.krt.profit.basetool.backend.joborder.api.MaterialProvisionEvidence;
import de.greluc.krt.profit.basetool.backend.joborder.api.MaterialProvisionFact;
import de.greluc.krt.profit.basetool.backend.joborder.api.MaterialProvisionFactChange;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.exc.UnrecognizedPropertyException;
import tools.jackson.databind.json.JsonMapper;

/** Pins the stored form of the JSON columns that {@link JsonColumnFormatConfig} fixes. */
class JsonColumnFormatConfigTest {

  private static final JsonMapper MAPPER = JsonColumnFormatConfig.jsonColumnMapper();

  private static final TypeReference<List<MaterialContributionChange>> CHANGES =
      new TypeReference<>() {};

  private static final UUID CREDIT = UUID.fromString("6c45b24e-bb2d-45f1-9622-f7ef9359dc77");

  private static final UUID CLAIM = UUID.fromString("8d7e2b47-d27b-4e0d-9760-7bb502ae02e1");

  @Test
  void writesAContributionChangeWithItsInstantAsAnIsoUtcString() {
    var change =
        new MaterialContributionChange(
            MaterialContributionChange.Reason.PROVISION_CREDITED,
            14.0,
            12.0,
            2.0,
            Instant.parse("2026-11-30T10:15:30.123456789Z"),
            CREDIT);

    assertThat(MAPPER.readTree(MAPPER.writeValueAsString(List.of(change))))
        .isEqualTo(
            MAPPER.readTree(
                """
                [{"reason":"PROVISION_CREDITED","previousAmount":14.0,"amount":12.0,
                  "creditDelta":2.0,"recordedAt":"2026-11-30T10:15:30.123456789Z",
                  "creditId":"6c45b24e-bb2d-45f1-9622-f7ef9359dc77"}]
                """));
  }

  @ParameterizedTest
  @CsvSource({
    "2026-11-30T10:15:30Z, \"2026-11-30T10:15:30Z\"",
    "2026-11-30T10:15:30.120Z, \"2026-11-30T10:15:30.120Z\"",
    "2026-11-30T10:15:30.123456Z, \"2026-11-30T10:15:30.123456Z\""
  })
  void writesTheFractionOfAnInstantInGroupsOfThreeDigits(Instant instant, String stored) {
    assertThat(MAPPER.writeValueAsString(instant))
        .isEqualTo(stored)
        .isEqualTo('"' + instant.toString() + '"');
  }

  @ParameterizedTest
  @CsvSource({
    "1796033730.123456789, 2026-11-30T10:15:30.123456789Z",
    "1796033730.123456000, 2026-11-30T10:15:30.123456Z",
    "1796033730.000000000, 2026-11-30T10:15:30Z",
    "1794560847.977685906, 2026-11-13T09:07:27.977685906Z"
  })
  void readsTheDecimalEpochSecondsJackson2Stored(String stored, Instant expected) {
    List<MaterialContributionChange> changes =
        MAPPER.readValue(
            """
            [{"reason":"PROMISE_CHANGED","previousAmount":14.0,"amount":12.0,"creditDelta":0.0,
              "recordedAt":%s,"creditId":null}]
            """
                .formatted(stored),
            CHANGES);

    assertThat(changes)
        .singleElement()
        .extracting(MaterialContributionChange::recordedAt)
        .isEqualTo(expected);
  }

  @Test
  void readsAFactChangeJackson2Stored() {
    MaterialProvisionFactChange change =
        MAPPER.readValue(
            """
            {"reason":"PROVISION_RECORDED","previous":null,
             "current":{"quantityAmount":3.0,"quantityEvidence":"OBSERVED","suppliedQuality":700,
               "minimumSuppliedQuality":650,"claimId":"%1$s","participationId":"%1$s",
               "claimingOrgUnitId":"%1$s","qualityTierId":"%1$s","creditedAmount":2.0},
             "recordedAt":1796033730.120000000}
            """
                .formatted(CLAIM),
            MaterialProvisionFactChange.class);

    assertThat(change)
        .isEqualTo(
            new MaterialProvisionFactChange(
                MaterialProvisionFactChange.Reason.PROVISION_RECORDED,
                null,
                new MaterialProvisionFact(
                    3.0,
                    MaterialProvisionEvidence.OBSERVED,
                    700,
                    650,
                    CLAIM,
                    CLAIM,
                    CLAIM,
                    CLAIM,
                    2.0),
                Instant.parse("2026-11-30T10:15:30.120Z")));
  }

  @Test
  void writesAndReadsAnEnumByItsNameWhateverItsToString() {
    assertThat(MAPPER.writeValueAsString(new Paint(Shade.DARK))).isEqualTo("{\"shade\":\"DARK\"}");
    assertThat(MAPPER.readValue("{\"shade\":\"DARK\"}", Paint.class))
        .isEqualTo(new Paint(Shade.DARK));
  }

  @Test
  void readsAnExplicitNullPrimitiveAsItsDefault() {
    List<MaterialContributionChange> changes =
        MAPPER.readValue(
            """
            [{"reason":"PROMISE_CHANGED","previousAmount":null,"amount":12.0,"creditDelta":null,
              "recordedAt":"2026-11-30T10:15:30Z","creditId":null}]
            """,
            CHANGES);

    assertThat(changes)
        .singleElement()
        .satisfies(change -> {
          assertThat(change.previousAmount()).isZero();
          assertThat(change.creditDelta()).isZero();
        });
  }

  @Test
  void rejectsAPropertyTheTargetTypeDoesNotDeclare() {
    assertThatThrownBy(() ->
            MAPPER.readValue(
                """
                [{"reason":"PROMISE_CHANGED","amount":12.0,"recordedAt":"2026-11-30T10:15:30Z",
                  "renamedField":1}]
                """,
                CHANGES))
        .isInstanceOf(UnrecognizedPropertyException.class);
  }

  @Test
  void registersNoModule() {
    assertThat(MAPPER.registeredModules()).isEmpty();
  }

  /** An enum whose {@code toString()} differs from its name. */
  enum Shade {
    /** The one constant. */
    DARK;

    @Override
    public String toString() {
      return "dark shade";
    }
  }

  /**
   * A JSON document holding one {@link Shade}.
   *
   * @param shade the stored constant
   */
  record Paint(Shade shade) {}
}
