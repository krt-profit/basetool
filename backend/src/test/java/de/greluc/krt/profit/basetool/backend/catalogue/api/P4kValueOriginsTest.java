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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link P4kValueOrigins} and {@link P4kValueOrigin}: a column keeps its origin only while it holds
 * the value the P4K states, and p4kx's marker reads fail-closed (REQ-P4K-085).
 */
class P4kValueOriginsTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  @Test
  void aStoredValueTheP4kStates_keepsTheStatedOrigin() {
    P4kValueOrigins origins =
        P4kValueOrigins.NONE.confirm("mass", 12.5, 12.5, P4kValueOrigin.UNENCRYPTED);

    assertThat(origins.originOf("mass", 12.5)).isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void aValueAnotherWriterStoredLater_hasNoOrigin() {
    P4kValueOrigins origins =
        P4kValueOrigins.NONE.confirm("name", "AllStop", "AllStop", P4kValueOrigin.UNENCRYPTED);

    assertThat(origins.originOf("name", "All Stop")).isNull();
    assertThat(origins.originOf("name", null)).isNull();
    assertThat(origins.originOf("mass", "AllStop")).isNull();
  }

  @Test
  void aStoredValueThatDiffersFromTheStatedOne_losesItsAttestation() {
    P4kValueOrigins attested =
        P4kValueOrigins.NONE.confirm("name", "AllStop", "AllStop", P4kValueOrigin.UNENCRYPTED);

    P4kValueOrigins origins =
        attested.confirm("name", "Wiki name", "AllStop", P4kValueOrigin.UNENCRYPTED);

    assertThat(origins.originOf("name", "AllStop")).isNull();
    assertThat(origins.columns()).isEmpty();
  }

  @Test
  void anAbsentStoredOrStatedValue_isNeverAttested() {
    assertThat(P4kValueOrigins.NONE.confirm("mass", null, 1.0, P4kValueOrigin.UNENCRYPTED))
        .isSameAs(P4kValueOrigins.NONE);
    assertThat(P4kValueOrigins.NONE.confirm("mass", 1.0, null, P4kValueOrigin.UNENCRYPTED))
        .isSameAs(P4kValueOrigins.NONE);
  }

  @Test
  void anEncryptedOrigin_isKeptAsSuch() {
    P4kValueOrigins origins =
        P4kValueOrigins.NONE.confirm("size_class", 2, 2, P4kValueOrigin.ENCRYPTED);

    assertThat(origins.originOf("size_class", 2)).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void anEntityCountsByItsId() {
    UUID id = UUID.randomUUID();
    Manufacturer stored = manufacturer(id);

    P4kValueOrigins origins =
        P4kValueOrigins.NONE.confirm(
            "manufacturer_id", stored, manufacturer(id), P4kValueOrigin.UNENCRYPTED);

    assertThat(origins.originOf("manufacturer_id", manufacturer(id)))
        .isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(origins.originOf("manufacturer_id", manufacturer(UUID.randomUUID()))).isNull();
    assertThat(
            P4kValueOrigins.NONE.confirm(
                "manufacturer_id",
                new Manufacturer(),
                new Manufacturer(),
                P4kValueOrigin.UNENCRYPTED))
        .isSameAs(P4kValueOrigins.NONE);
  }

  @Test
  void anUnchangedAttestation_returnsTheSameOrigins() {
    P4kValueOrigins origins =
        P4kValueOrigins.NONE.confirm("grade", "A", "A", P4kValueOrigin.UNENCRYPTED);

    assertThat(origins.confirm("grade", "A", "A", P4kValueOrigin.UNENCRYPTED)).isSameAs(origins);
    assertThat(origins.confirm("grade", "A", "A", P4kValueOrigin.ENCRYPTED).originOf("grade", "A"))
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void theStoredForm_isAColumnMapAndReadsBackEqual() {
    P4kValueOrigins origins =
        P4kValueOrigins.NONE
            .confirm("mass", 12.5, 12.5, P4kValueOrigin.UNENCRYPTED)
            .confirm("name", "AllStop", "AllStop", P4kValueOrigin.ENCRYPTED);

    String json = MAPPER.writeValueAsString(origins);

    assertThat(MAPPER.readTree(json).get("mass").get("origin").stringValue())
        .isEqualTo("UNENCRYPTED");
    assertThat(MAPPER.readValue(json, P4kValueOrigins.class)).isEqualTo(origins);
    assertThat(MAPPER.writeValueAsString(P4kValueOrigins.NONE)).isEqualTo("{}");
    assertThat(MAPPER.readValue("{}", P4kValueOrigins.class)).isSameAs(P4kValueOrigins.NONE);
  }

  @Test
  void theMarker_readsUnencryptedOnlyForFalse() {
    assertThat(P4kValueOrigin.ofMarker(false)).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(P4kValueOrigin.ofMarker(true)).isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(P4kValueOrigin.ofMarker(null)).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void aValueBuiltFromTwo_isUnencryptedOnlyWhenBothAre() {
    assertThat(P4kValueOrigin.UNENCRYPTED.and(P4kValueOrigin.UNENCRYPTED))
        .isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(P4kValueOrigin.UNENCRYPTED.and(P4kValueOrigin.ENCRYPTED))
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
    assertThat(P4kValueOrigin.ENCRYPTED.and(P4kValueOrigin.UNENCRYPTED))
        .isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  private static Manufacturer manufacturer(UUID id) {
    Manufacturer manufacturer = new Manufacturer();
    manufacturer.setId(id);
    return manufacturer;
  }
}
