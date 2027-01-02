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

package de.greluc.krt.profit.basetool.testsupport.starmap;

import java.util.Base64;
import java.util.List;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** Invented two-system exports for the standalone surface contract. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class SurfacePacks {

  /** Valid exports with the same Build and stable object identities. */
  public enum Variant {
    COMPACT,
    NATIVE,
    MIXED,
    SINGLE_SYSTEM,
    PARTIAL,
    ADDITIVE,
    LEGACY
  }

  static final String BUILD =
      """
      {"branch":"synthetic","version":"0.0.1","public_patch":"sample",
       "change_number":"123","build_id":"9001"}
      """;

  static final String HEIGHT_MAPPING =
      """
      {"scaleMetres":65535,"zeroLevel":0.25,"seaLevelMetres":0,"frozen":false}
      """;

  private static final String ENVELOPE =
      """
      {
        "format":"p4kx-starmap-surfaces","formatVersion":1,"channel":"LIVE",
        "build":%s,
        "projection":"equirectangular-z-up-north-first-negative-x",
        "width":1024,"height":512,"containsEncryptedSource":%s,
        %s"bodies":[%s]
      }
      """;

  /**
   * Renders one deterministic v1 document from synthetic ramps and numeric profiles.
   *
   * @param variant the coverage, detail or compatibility case
   * @return the standalone JSON, ready for UTF-8 encoding
   */
  public static @NotNull String json(@NotNull Variant variant) {
    var worlds =
        switch (variant) {
          case SINGLE_SYSTEM -> List.of(World.SUN, World.OCEAN, World.MOON);
          case PARTIAL -> List.of(World.OCEAN);
          case LEGACY -> List.of(World.SUN, World.CLIMATE, World.HEMISPHERE, World.GRADIENT);
          case COMPACT, NATIVE, MIXED, ADDITIVE ->
              List.of(World.SUN, World.OCEAN, World.MOON, World.SECOND_SUN, World.GAS, World.CITY);
        };
    String origin =
        switch (variant) {
          case LEGACY -> "null";
          case SINGLE_SYSTEM -> "true";
          case COMPACT, NATIVE, MIXED, PARTIAL, ADDITIVE -> "false";
        };
    String additions = variant == Variant.ADDITIVE ? "\"extension\":[{\"extra\":true}]," : "";
    String bodies =
        worlds.stream().map(world -> world.json(variant)).collect(Collectors.joining(","));
    return ENVELOPE.formatted(BUILD, origin, additions, bodies);
  }

  /** The fixture catalogue, with legacy materials bound to the corresponding current identities. */
  @RequiredArgsConstructor
  private enum World {
    SUN(1, "Amber", "star", "stellarGranulation"),
    OCEAN(2, "Amber", "planet", "starmapTexture"),
    MOON(3, "Amber", "moon", "starmapTexture"),
    SECOND_SUN(4, "Jade", "star", "stellarGranulation"),
    GAS(5, "Jade", "planet", "starmapTexture"),
    CITY(6, "Jade", "planet", "starmapTexture"),
    CLIMATE(2, "Amber", "planet", "climatePalette"),
    HEMISPHERE(3, "Amber", "moon", "hemispherePalette"),
    GRADIENT(5, "Jade", "planet", "cloudGradient");

    private final int id;
    private final String system;
    private final String kind;
    private final String method;

    private @NotNull String json(@NotNull Variant variant) {
      boolean terrain = this == OCEAN || this == CLIMATE;
      boolean star = this == SUN || this == SECOND_SUN;
      String fields = variant == Variant.ADDITIVE ? "\"future\":{\"values\":[0,null]}," : "";
      if (!star && variant != Variant.LEGACY) {
        fields += "\"gasGiant\":" + (this == GAS) + ",";
        if (variant == Variant.NATIVE || (variant == Variant.MIXED && this == OCEAN)) {
          fields += "\"nativeColourPng\":" + Native.COLOUR + ",";
        }
      }
      if (this == OCEAN || this == GAS) {
        fields += "\"atmosphere\":" + atmosphere(this == GAS) + ",";
      }
      String template =
          """
          {
            "guid":"abcd1234-5000-4000-8000-00000000000%s","system":"%s","kind":"%s",
            "rotationWxyz":[1,0,0,0],"radiusMetres":%s,"container":"example-%s",
            "sources":["example-source"],"method":"%s",
            %s"colourPng":%s,"heightPng":%s,"heightMapping":%s,"cloudsPng":%s
          }
          """;
      return template.formatted(
          id,
          system,
          kind,
          star ? "null" : "600000",
          id,
          method,
          fields,
          Compact.COLOUR,
          terrain ? Compact.HEIGHT : "null",
          terrain ? HEIGHT_MAPPING : "null",
          terrain ? Compact.CLOUDS : "null");
    }
  }

  private static @NotNull String atmosphere(boolean disabledAbsorption) {
    String profile =
        """
        {
          "geometry":{"heightKm":100},
          "rayleigh":{"scaleHeightKm":8,"betaPerKm":[0.005,0.01,0.02]},
          "mie":{"scaleHeightKm":2,"betaPerKm":[0.003,0.003,0.003]%s},
          "absorption":{"layerHeightKm":20,"thicknessKm":%s,"betaPerKm":[0.001,0.002,0.003]},
          "shading":{"inscatterTint":[1,0.8,0.6]},
          "cloudLayer":{"baseKm":0,"topKm":4}
        }
        """;
    return profile.formatted(
        disabledAbsorption ? "" : ",\"anisotropy\":0.75", disabledAbsorption ? 0 : 10);
  }

  private static @NotNull String image(@NotNull SurfaceRasters.Channel channel) {
    return "\"" + Base64.getEncoder().encodeToString(SurfaceRasters.png(channel)) + "\"";
  }

  /** Compact samples shared by the synthetic exports. */
  private static final class Compact {
    private static final String COLOUR = image(SurfaceRasters.Channel.COLOUR);
    private static final String HEIGHT = image(SurfaceRasters.Channel.HEIGHT);
    private static final String CLOUDS = image(SurfaceRasters.Channel.CLOUDS);
  }

  /** Loads the larger colour ramp only for a fixture that exercises native detail. */
  private static final class Native {
    private static final String COLOUR = image(SurfaceRasters.Channel.NATIVE_COLOUR);
  }
}
