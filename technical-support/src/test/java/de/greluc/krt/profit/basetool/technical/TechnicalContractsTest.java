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

package de.greluc.krt.profit.basetool.technical;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.micrometer.common.KeyValue;
import io.micrometer.observation.Observation;
import java.text.Normalizer;
import org.junit.jupiter.api.Test;

/** Preserves the shared normalization and observation privacy contracts. */
class TechnicalContractsTest {
  @Test
  void normalizesNfcBeforeEnforcingTheLengthCap() {
    assertEquals("é", StringNormalization.normalize(" e\u0301 ", 1, false));
    assertEquals("", StringNormalization.normalize(" ", 1, false));
    assertNull(StringNormalization.normalize(" ", 1, true));
    assertNull(StringNormalization.normalize(null, 1, true));
    assertThrows(
        IllegalArgumentException.class, () -> StringNormalization.normalizeAndCap("long", 1));
  }

  @Test
  void preservesOnlyAnExactPrefixWhenNormalizingKeys() {
    String prefix = " tag:";
    assertEquals(" tag:item", StringNormalization.normalizePrefixedKey(" tag: item ", prefix));
    assertEquals("tag:item", StringNormalization.normalizePrefixedKey("tag:item ", prefix));
    assertEquals("tag:item", StringNormalization.normalizePrefixedKey("  tag:item ", prefix));
    assertNull(StringNormalization.normalizePrefixedKey(" tag:   ", prefix));
    assertNull(StringNormalization.normalizePrefixedKey("  ", prefix));
    assertNull(StringNormalization.normalizePrefixedKey(null, prefix));
  }

  @Test
  void countsThePrefixTowardsTheKeyLimitAfterNfcNormalization() {
    String prefix = " tag:";
    String key =
        prefix + "x".repeat(StringNormalization.MAX_FREE_TEXT_LENGTH - prefix.length() - 1);
    String decomposed = Normalizer.normalize(key + "é", Normalizer.Form.NFD);
    assertEquals(key + "é", StringNormalization.normalizePrefixedKey(decomposed, prefix));
    assertThrows(
        IllegalArgumentException.class,
        () -> StringNormalization.normalizePrefixedKey(key + "éx", prefix));
  }

  @Test
  void raisesTheLengthCapOnlyForALargerDeclaredMaximum() {
    assertEquals(StringNormalization.MAX_FREE_TEXT_LENGTH, StringNormalization.capFor(0));
    assertEquals(StringNormalization.MAX_FREE_TEXT_LENGTH, StringNormalization.capFor(255));
    assertEquals(20_000, StringNormalization.capFor(20_000));
  }

  @Test
  void preservesDistinctBlankAndUnicodeStripContracts() {
    assertNull(StringNormalization.blankToNull(null));
    assertNull(StringNormalization.blankToNull("\u2003"));
    assertEquals(" value ", StringNormalization.blankToNull(" value "));
    assertNull(StringNormalization.trimToNull(null));
    assertNull(StringNormalization.trimToNull("\u2003"));
    assertEquals("value", StringNormalization.trimToNull("\u2003value\u2003"));
  }

  @Test
  void scrubsOnlyRequestTargetKeysAndCollapsesIdsAtBothCardinalities() {
    var context = new Observation.Context();
    context.addLowCardinalityKeyValue(KeyValue.of("uri", "/api/42?token=synthetic"));
    context.addLowCardinalityKeyValue(KeyValue.of("method", "GET"));
    context.addLowCardinalityKeyValue(KeyValue.of("http.url", "/api/12?token=synthetic"));
    context.addHighCardinalityKeyValue(KeyValue.of("http.url", "/api/42?token=synthetic"));
    context.addHighCardinalityKeyValue(KeyValue.of("trace", "unchanged"));
    assertSame(context, ObservationPrivacy.map(context));
    assertEquals("/api/{id}", context.getLowCardinalityKeyValue("uri").getValue());
    assertEquals("/api/{id}", context.getLowCardinalityKeyValue("http.url").getValue());
    assertEquals("GET", context.getLowCardinalityKeyValue("method").getValue());
    assertEquals("/api/{id}", context.getHighCardinalityKeyValue("http.url").getValue());
    assertEquals("unchanged", context.getHighCardinalityKeyValue("trace").getValue());
  }

  @Test
  void collapsesTheCodeOfAShareLink() {
    assertEquals("/loadouts/code/{code}", ObservationPrivacy.scrub("/loadouts/code/R1KQ2M9X0D"));
    assertEquals(
        "https://app.example/trade-routes/code/{code}/copy",
        ObservationPrivacy.scrub("https://app.example/trade-routes/code/1234567890/copy?a=1"));
    assertEquals("/loadouts/code", ObservationPrivacy.scrub("/loadouts/code"));
  }

  @Test
  void retainsEmptyAndStableUrlsAndCollapsesUuidSegments() {
    assertNull(ObservationPrivacy.scrub(null));
    assertEquals("", ObservationPrivacy.scrub(""));
    assertEquals("/api/static", ObservationPrivacy.scrub("/api/static"));
    assertEquals(
        "/api/{id}/child/{id}",
        ObservationPrivacy.scrub("/api/12345678-abcd-abcd-abcd-123456789abc/child/23"));
    var context = new Observation.Context();
    context.addLowCardinalityKeyValue(KeyValue.of("uri", "/api/static"));
    context.addHighCardinalityKeyValue(KeyValue.of("http.url", "/api/static"));
    assertSame(context, ObservationPrivacy.map(context));
  }
}
