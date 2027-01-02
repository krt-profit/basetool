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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import de.greluc.krt.profit.basetool.testsupport.starmap.SurfaceFailure;
import de.greluc.krt.profit.basetool.testsupport.starmap.SurfaceFailure.Category;
import de.greluc.krt.profit.basetool.testsupport.starmap.SurfacePacks;
import de.greluc.krt.profit.basetool.testsupport.starmap.SurfacePacks.Variant;
import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.HashSet;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Cross-checks the invented wire vectors independently of the surface reader (REQ-MAP-038). */
class SurfacePacksTest {

  private static final JsonMapper JSON =
      JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();

  @ParameterizedTest
  @EnumSource
  void stableEnvelopeAndDistinctIdentities(@NotNull Variant variant) {
    var pack = read(variant);
    assertThat(pack).isEqualTo(read(variant));
    assertThat(pack.get("format").stringValue()).isEqualTo("p4kx-starmap-surfaces");
    assertThat(pack.get("formatVersion").intValue()).isEqualTo(1);
    assertThat(pack.get("channel").stringValue()).isEqualTo("LIVE");
    assertThat(pack.get("projection").stringValue())
        .isEqualTo("equirectangular-z-up-north-first-negative-x");
    assertThat(pack.get("width").intValue()).isEqualTo(1024);
    assertThat(pack.get("height").intValue()).isEqualTo(512);
    assertThat(pack.at("/build/build_id").stringValue()).isEqualTo("9001");
    assertThat(pack.at("/build/change_number").stringValue()).isEqualTo("123");
    assertThat(pack.at("/build/branch").stringValue()).isEqualTo("synthetic");
    assertThat(pack.at("/build/version").stringValue()).isEqualTo("0.0.1");
    assertThat(pack.at("/build/public_patch").stringValue()).isEqualTo("sample");
    var seen = new HashSet<UUID>();
    for (JsonNode body : pack.get("bodies")) {
      assertThat(seen.add(UUID.fromString(body.get("guid").stringValue()))).isTrue();
      assertThat(body.get("rotationWxyz")).isEqualTo(JSON.readTree("[1,0,0,0]"));
      if (variant != Variant.LEGACY) {
        String kind = body.get("kind").stringValue();
        assertThat(kind).isIn("star", "planet", "moon");
        assertThat(body.get("method").stringValue())
            .isEqualTo(kind.equals("star") ? "stellarGranulation" : "starmapTexture");
      }
      assertImage(body.get("colourPng"), 1024, 512, 8, 2);
    }
    int expected =
        switch (variant) {
          case SINGLE_SYSTEM -> 3;
          case PARTIAL -> 1;
          case LEGACY -> 4;
          case COMPACT, NATIVE, MIXED, ADDITIVE -> 6;
        };
    assertThat(seen).hasSize(expected);
  }

  @Test
  void optionalDetailPreservesTheCompactDocument() {
    var compact = read(Variant.COMPACT);
    for (Variant variant : new Variant[] {Variant.NATIVE, Variant.MIXED, Variant.ADDITIVE}) {
      var pack = read(variant);
      boolean additive = variant == Variant.ADDITIVE;
      assertThat(pack.remove("extension") != null).isEqualTo(additive);
      for (JsonNode body : pack.get("bodies")) {
        var object = (ObjectNode) body;
        assertThat(object.remove("future") != null).isEqualTo(additive);
        var detail = object.remove("nativeColourPng");
        boolean eligible =
            variant == Variant.NATIVE && !body.get("kind").stringValue().equals("star")
                || variant == Variant.MIXED && body.get("heightPng").isString();
        if (eligible) {
          assertImage(detail, 4096, 2048, 8, 2);
        } else {
          assertThat(detail).isNull();
        }
      }
      assertThat(pack).isEqualTo(compact);
    }
  }

  @Test
  void subsetsRetainIdentityAndAllThreeOriginStatesAreDistinct() {
    var full = read(Variant.COMPACT);
    var single = read(Variant.SINGLE_SYSTEM);
    assertThat(full.get("containsEncryptedSource").booleanValue()).isFalse();
    assertThat(single.get("containsEncryptedSource").booleanValue()).isTrue();
    var legacy = read(Variant.LEGACY);
    assertThat(legacy.get("containsEncryptedSource").isNull()).isTrue();
    for (int i = 0; i < 3; i++) {
      var body = single.get("bodies").get(i);
      assertThat(body).isEqualTo(full.get("bodies").get(i));
      assertThat(body.get("system").stringValue()).isEqualTo("Amber");
    }
    assertThat(read(Variant.PARTIAL).at("/bodies/0")).isEqualTo(full.at("/bodies/1"));
    assertThat(full.at("/bodies/4/system").stringValue()).isEqualTo("Jade");
    assertThat(legacy.get("bodies").values())
        .extracting(b -> b.get("method").stringValue())
        .containsExactly(
            "stellarGranulation", "climatePalette", "hemispherePalette", "cloudGradient");
    for (JsonNode body : legacy.get("bodies")) {
      assertThat(body.has("nativeColourPng") || body.has("gasGiant") || body.has("atmosphere"))
          .isFalse();
    }
  }

  @Test
  void starAndWorldCombinationsKeepOmissionDistinctFromNull() {
    var pack = read(Variant.NATIVE);
    var star = pack.at("/bodies/0");
    assertThat(star.has("gasGiant") || star.has("nativeColourPng") || star.has("atmosphere"))
        .isFalse();
    assertThat(star.get("radiusMetres").isNull()).isTrue();
    var moon = pack.at("/bodies/2");
    assertThat(moon.get("kind").stringValue()).isEqualTo("moon");
    assertThat(moon.has("atmosphere")).isFalse();
    var gas = pack.at("/bodies/4");
    assertThat(gas.get("gasGiant").booleanValue()).isTrue();
    assertThat(gas.at("/atmosphere/cloudLayer/topKm").intValue()).isEqualTo(4);
    assertThat(gas.at("/atmosphere/absorption/thicknessKm").intValue()).isZero();
    assertThat(gas.requiredAt("/atmosphere/mie").has("anisotropy")).isFalse();
    var city = pack.at("/bodies/5");
    assertThat(city.get("gasGiant").booleanValue()).isFalse();
    assertThat(city.has("atmosphere")).isFalse();
    for (JsonNode body : new JsonNode[] {star, moon, gas, city}) {
      assertThat(body.get("heightMapping").isNull()).isTrue();
      assertThat(body.get("heightPng").isNull()).isTrue();
      assertThat(body.get("cloudsPng").isNull()).isTrue();
    }
  }

  @Test
  void elevationAndAtmosphereHaveIndependentNumericReferences() {
    var ocean = read(Variant.NATIVE).at("/bodies/1");
    assertImage(ocean.get("heightPng"), 1024, 512, 16, 0);
    assertImage(ocean.get("cloudsPng"), 1024, 512, 8, 0);
    var mapping = ocean.get("heightMapping");
    assertThat(mapping.get("seaLevelMetres").doubleValue()).isZero();
    assertThat(mapping.get("frozen").booleanValue()).isFalse();
    assertThat(
            (0x1234 / 65535.0 - mapping.get("zeroLevel").doubleValue())
                * mapping.get("scaleMetres").doubleValue())
        .isCloseTo(-11723.75, within(1e-9));
    var profile = ocean.get("atmosphere");
    assertThat(ocean.get("radiusMetres").doubleValue() + metres(profile, "/geometry/heightKm"))
        .isEqualTo(700000);
    assertThat(metres(profile, "/rayleigh/scaleHeightKm")).isEqualTo(8000);
    assertThat(metres(profile, "/mie/scaleHeightKm")).isEqualTo(2000);
    assertThat(profile.at("/mie/anisotropy").doubleValue()).isEqualTo(0.75);
    assertThat(metres(profile, "/absorption/layerHeightKm")).isEqualTo(20000);
    assertThat(metres(profile, "/absorption/thicknessKm")).isEqualTo(10000);
    assertThat(metres(profile, "/cloudLayer/baseKm")).isZero();
    assertThat(metres(profile, "/cloudLayer/topKm")).isEqualTo(4000);
    assertThat(profile.at("/shading/inscatterTint")).isEqualTo(JSON.readTree("[1,0.8,0.6]"));
    assertDepth(profile.get("rayleigh"), 8, 0.04, 0.08, 0.16);
    assertDepth(profile.get("mie"), 2, 0.006, 0.006, 0.006);
    assertDepth(profile.get("absorption"), 10, 0.01, 0.02, 0.03);
  }

  @ParameterizedTest
  @EnumSource
  void failureVectorsHaveTheDocumentedDefect(@NotNull SurfaceFailure failure) {
    String json = failure.json();
    if (failure == SurfaceFailure.DUPLICATE_KEY) {
      assertThatThrownBy(() -> JSON.readTree(json))
          .isInstanceOf(JacksonException.class)
          .hasMessageContaining("baseKm");
      assertThat(failure.getCategory()).isEqualTo(Category.MALFORMED);
      return;
    }
    var pack = JSON.readTree(json);
    var star = pack.at("/bodies/0");
    var ocean = pack.at("/bodies/1");
    Category expected =
        switch (failure) {
          case BAD_VERSION -> pack.get("formatVersion").intValue() == 2 ? Category.VERSION : null;
          case BAD_PROJECTION ->
              pack.get("projection").stringValue().equals("flat") ? Category.SEMANTICS : null;
          case BAD_METHOD ->
              star.get("method").stringValue().equals("unknownMethod") ? Category.SEMANTICS : null;
          case BAD_KIND ->
              pack.at("/bodies/2/kind").stringValue().equals("comet") ? Category.SEMANTICS : null;
          case WRONG_TYPE -> pack.get("width").isString() ? Category.MALFORMED : null;
          case BAD_VECTOR ->
              ocean.at("/atmosphere/shading/inscatterTint").size() == 2 ? Category.MALFORMED : null;
          case MISSING_MARKER -> !pack.has("containsEncryptedSource") ? Category.MALFORMED : null;
          case MISSING_RADIUS -> !star.has("radiusMetres") ? Category.MALFORMED : null;
          case NULL_NATIVE -> ocean.get("nativeColourPng").isNull() ? Category.MALFORMED : null;
          case NULL_ATMOSPHERE ->
              pack.at("/bodies/2/atmosphere").isNull() ? Category.MALFORMED : null;
          case STAR_GAS_FLAG -> star.has("gasGiant") ? Category.COMBINATION : null;
          case GAS_WITH_TERRAIN ->
              ocean.get("gasGiant").booleanValue() && ocean.get("heightPng").isString()
                  ? Category.COMBINATION
                  : null;
          case INCOMPLETE_RELIEF ->
              ocean.get("heightMapping").isNull() && ocean.get("heightPng").isString()
                  ? Category.COMBINATION
                  : null;
          case DUPLICATE_GUID ->
              UUID.fromString(ocean.get("guid").stringValue())
                      .equals(UUID.fromString(pack.at("/bodies/4/guid").stringValue()))
                  ? Category.AMBIGUOUS
                  : null;
          case UNKNOWN_BUILD -> pack.get("build").isNull() ? Category.UNVERIFIED : null;
          case UNKNOWN_CHANNEL -> pack.get("channel").isNull() ? Category.UNVERIFIED : null;
          case DUPLICATE_KEY -> throw new AssertionError();
        };
    assertThat(failure.getCategory()).isEqualTo(expected);
  }

  private static void assertImage(
      @NotNull JsonNode image, int width, int height, int depth, int colour) {
    ByteBuffer png = ByteBuffer.wrap(Base64.getDecoder().decode(image.stringValue()));
    assertThat(png.getLong()).isEqualTo(0x89504e470d0a1a0aL);
    assertThat(png.getInt(16)).isEqualTo(width);
    assertThat(png.getInt(20)).isEqualTo(height);
    assertThat(png.get(24)).isEqualTo((byte) depth);
    assertThat(png.get(25)).isEqualTo((byte) colour);
  }

  private static double metres(@NotNull JsonNode profile, @NotNull String pointer) {
    return profile.requiredAt(pointer).doubleValue() * 1000;
  }

  private static void assertDepth(
      @NotNull JsonNode component, double km, double @NotNull ... expected) {
    var beta = component.get("betaPerKm");
    assertThat(beta.size()).isEqualTo(3);
    for (int i = 0; i < 3; i++) {
      assertThat(beta.get(i).doubleValue() * km).isCloseTo(expected[i], within(1e-12));
    }
  }

  private static @NotNull ObjectNode read(@NotNull Variant variant) {
    return (ObjectNode) JSON.readTree(SurfacePacks.json(variant));
  }
}
