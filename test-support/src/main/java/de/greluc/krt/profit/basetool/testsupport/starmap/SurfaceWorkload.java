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

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** Streaming, high-entropy surface pack for the intake and retention budgets of ADR-0532. */
public final class SurfaceWorkload {

  private static final long SAMPLE_SEED = 4684L;
  private static final long GUID_PREFIX = 0xabc0_0000_0000_4000L;
  private static final int PAIRS_PER_TIER = 2;
  private static final String ENVELOPE =
      """
      {"format":"p4kx-starmap-surfaces","formatVersion":1,"channel":"LIVE",
      "build":{"branch":"synthetic","version":"0.0.2","build_id":"9002","change_number":"124"},
      "projection":"equirectangular-z-up-north-first-negative-x",
      "width":1024,"height":512,"containsEncryptedSource":false,"bodies":[
      """;
  private static final String BODY =
      """
      {"guid":"%s","system":"%s","kind":"%s","rotationWxyz":[1,0,0,0],
      "container":"synthetic","sources":["noise"],
      """;
  private static final String RELIEF =
      """
      ,"heightMapping":{"scaleMetres":12000,"zeroLevel":0.5,"seaLevelMetres":null,"frozen":false}
      """;

  private final Random samples = new Random(SAMPLE_SEED);
  private final DataOutputStream metadata;
  private final ImageSink images;
  private int bodies;
  private int sampleBytes;
  private int inflatedBytes;
  private int pngBytes;
  private int largestField;

  private SurfaceWorkload(@NotNull OutputStream output) {
    metadata = new DataOutputStream(output);
    images = new ImageSink(output);
  }

  /**
   * Writes two systems with 24 compact maps, twelve native maps and eight relief and mask pairs.
   * Each call owns its random sequence and leaves the caller's stream open.
   *
   * @param output destination for the uncompressed UTF-8 document
   * @return byte counts after the final closing brace
   * @throws IOException if the destination rejects a write
   */
  public static @NotNull Measurements write(@NotNull OutputStream output) throws IOException {
    return new SurfaceWorkload(output).document();
  }

  /**
   * Exact sizes of the reference workload at each representation boundary.
   *
   * @param jsonBytes complete UTF-8 body including all image text
   * @param base64Bytes encoded image data including padding but excluding quotes
   * @param largestFieldBytes longest base64 value
   * @param pngBytes complete decoded files including chunk framing
   * @param inflatedBytes all scanlines including filter bytes
   * @param sampleBytes unfiltered pixel samples
   */
  public record Measurements(
      int jsonBytes,
      int base64Bytes,
      int largestFieldBytes,
      int pngBytes,
      int inflatedBytes,
      int sampleBytes) {}

  private @NotNull Measurements document() throws IOException {
    text(ENVELOPE);
    for (String system : List.of("Violet", "Indigo")) {
      body(system, Kind.STAR, Detail.COMPACT);
      body(system, Kind.GIANT, Detail.NATIVE);
      body(system, Kind.PLANET, Detail.NATIVE);
      body(system, Kind.MOON, Detail.COMPACT);
      for (Detail detail : List.of(Detail.NATIVE, Detail.RELIEF)) {
        for (int pair = 0; pair < PAIRS_PER_TIER; pair++) {
          body(system, Kind.PLANET, detail);
          body(system, Kind.MOON, detail);
        }
      }
    }
    text("]}");
    return new Measurements(
        metadata.size() + images.bytes,
        images.bytes,
        largestField,
        pngBytes,
        inflatedBytes,
        sampleBytes);
  }

  private void body(@NotNull String system, @NotNull Kind kind, @NotNull Detail detail)
      throws IOException {
    if (bodies > 0) {
      text(",\n");
    }
    var guid = new UUID(GUID_PREFIX, Long.MIN_VALUE | ++bodies);
    String type =
        switch (kind) {
          case STAR -> "star";
          case GIANT, PLANET -> "planet";
          case MOON -> "moon";
        };
    text(BODY.formatted(guid, system, type));
    if (kind == Kind.STAR) {
      text("\"radiusMetres\":null,\"method\":\"stellarGranulation\"");
    } else {
      text(
          "\"radiusMetres\":600000,\"method\":\"starmapTexture\",\"gasGiant\":"
              + (kind == Kind.GIANT));
    }
    image(WorkloadPng.COLOUR);
    if (detail == Detail.NATIVE) {
      image(WorkloadPng.NATIVE_COLOUR);
    }
    if (detail == Detail.RELIEF) {
      image(WorkloadPng.HEIGHT);
      text(RELIEF);
      image(WorkloadPng.CLOUDS);
    } else {
      text(",\"heightPng\":null,\"heightMapping\":null,\"cloudsPng\":null");
    }
    text("}");
  }

  private void image(@NotNull WorkloadPng channel) throws IOException {
    text(",\"" + channel.member() + "\":\"");
    int start = images.bytes;
    try (var encoded = Base64.getEncoder().wrap(images)) {
      pngBytes += channel.write(encoded, samples);
    }
    largestField = Math.max(largestField, images.bytes - start);
    inflatedBytes += channel.inflatedBytes();
    sampleBytes += channel.sampleBytes();
    text("\"");
  }

  private void text(@NotNull String value) throws IOException {
    metadata.write(value.getBytes(StandardCharsets.UTF_8));
  }

  /** Material categories exercised in each synthetic system. */
  private enum Kind {
    STAR,
    GIANT,
    PLANET,
    MOON
  }

  /** Optional channels supplied alongside compact colour. */
  private enum Detail {
    COMPACT,
    NATIVE,
    RELIEF
  }

  /** Counts encoded data and isolates the document stream from each base64 encoder's close. */
  @RequiredArgsConstructor
  private static final class ImageSink extends OutputStream {
    private final OutputStream target;
    private int bytes;

    /** Counts the next base64 character after forwarding it. */
    @Override
    public void write(int value) throws IOException {
      target.write(value);
      bytes++;
    }

    /** Forwards a block of encoded image data without buffering it. */
    @Override
    public void write(byte @NotNull [] data, int offset, int length) throws IOException {
      target.write(data, offset, length);
      bytes += length;
    }
  }
}
