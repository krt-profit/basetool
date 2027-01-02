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
import static org.assertj.core.api.Assertions.assertThatIOException;

import de.greluc.krt.profit.basetool.testsupport.starmap.SurfaceWorkload;
import java.io.IOException;
import java.io.OutputStream;
import java.util.UUID;
import java.util.zip.CRC32;
import java.util.zip.CheckedOutputStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.json.JsonMapper;

/** Checks the synthetic intake without retaining any image value (REQ-MAP-039). */
class SurfaceWorkloadTest {

  private static final int MIB = 1024 * 1024;
  private static final int PART_BYTES = 8 * MIB;
  private static final long REFERENCE_CRC32 = 0xb6a0_834eL;
  private static final int MAX_DOCUMENT_BYTES = 512 * MIB;
  private static final int MAX_PNG_BYTES = 376 * MIB;
  private static final int MAX_SINGLE_FIELD = 36 * MIB;
  private static final int MAX_INFLATED_BYTES = 1024 * MIB;

  /** The multipart-free document leaves room for growth at every representation boundary. */
  @Test
  void streamsTheFullReferencePackWithHeadroom() throws IOException {
    var probe = new Probe();
    var crc = new CRC32();
    var sizes = SurfaceWorkload.write(new CheckedOutputStream(probe, crc));

    assertThat(probe.closed).isFalse();
    assertThat(probe.largestWrite).isLessThanOrEqualTo(64 * 1024);
    assertThat(probe.total).isEqualTo(sizes.jsonBytes()).isGreaterThanOrEqualTo(400_000_000);
    assertThat(sizes.sampleBytes()).isEqualTo(336 * MIB);
    assertThat(sizes.inflatedBytes()).isEqualTo(352_366_592).isLessThan(MAX_INFLATED_BYTES);
    assertThat(sizes.pngBytes()).isEqualTo(352_595_148).isLessThan(MAX_PNG_BYTES);
    assertThat(sizes.base64Bytes()).isEqualTo(470_126_896);
    assertThat(sizes.largestFieldBytes()).isEqualTo(33_570_900).isLessThan(MAX_SINGLE_FIELD);
    assertThat(sizes.jsonBytes() - sizes.base64Bytes()).isEqualTo(7_957);
    assertThat(MAX_DOCUMENT_BYTES - probe.total).isEqualTo(66_736_059);
    assertThat(Math.ceilDiv(probe.total, PART_BYTES)).isEqualTo(57);
    assertThat(probe.total % PART_BYTES).isEqualTo(372_805);
    assertLayout(probe.summary.toString());
    assertThat(crc.getValue()).isEqualTo(REFERENCE_CRC32);
  }

  /** A rejected sink stops generation inside an image, leaving the stream with its owner. */
  @Test
  void propagatesAnInterruptedTransfer() {
    var failure = new IOException("Synthetic transfer interrupted");
    var sink =
        new OutputStream() {
          private int remaining = 1024;

          /**
           * Fails as soon as the synthetic transfer reaches the interruption point.
           *
           * @param value next byte
           * @throws IOException on reaching the interruption point
           */
          @Override
          public void write(int value) throws IOException {
            if (--remaining == 0) {
              throw failure;
            }
          }
        };
    assertThatIOException().isThrownBy(() -> SurfaceWorkload.write(sink)).isSameAs(failure);
  }

  private static void assertLayout(@NotNull String summary) {
    var root =
        JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build()
            .readTree(summary);
    assertThat(root.get("format").stringValue()).isEqualTo("p4kx-starmap-surfaces");
    assertThat(root.get("formatVersion").intValue()).isOne();
    assertThat(root.get("channel").stringValue()).isEqualTo("LIVE");
    var all = root.required("bodies").values();
    assertThat(all)
        .hasSize(24)
        .extracting(body -> UUID.fromString(body.required("guid").stringValue()))
        .doesNotHaveDuplicates()
        .doesNotContain(new UUID(0, 0));
    for (String system : new String[] {"Violet", "Indigo"}) {
      var bodies =
          all.stream()
              .filter(body -> system.equals(body.required("system").stringValue()))
              .toList();
      assertThat(bodies)
          .hasSize(12)
          .allMatch(body -> body.required("colourPng").asInt() == 2_101_332);
      assertThat(bodies)
          .filteredOn(body -> "star".equals(body.get("kind").stringValue()))
          .singleElement()
          .satisfies(star -> {
            assertThat(star.get("method").stringValue()).isEqualTo("stellarGranulation");
            assertThat(star.get("radiusMetres").isNull()).isTrue();
            assertThat(star.has("gasGiant") || star.has("nativeColourPng")).isFalse();
          });
      assertThat(bodies).filteredOn(body -> body.path("gasGiant").asBoolean(false)).hasSize(1);
      assertThat(bodies)
          .filteredOn(body -> "moon".equals(body.get("kind").stringValue()))
          .hasSize(5);
      assertThat(bodies)
          .filteredOn(body -> body.has("nativeColourPng"))
          .hasSize(6)
          .allMatch(body -> body.get("nativeColourPng").asInt() == 33_570_900);
      assertThat(bodies)
          .filteredOn(body -> body.get("heightPng").isString())
          .hasSize(4)
          .allSatisfy(body -> {
            assertThat(body.get("heightPng").asInt()).isEqualTo(1_402_284);
            assertThat(body.get("cloudsPng").asInt()).isEqualTo(703_232);
            assertThat(body.get("heightMapping").isObject()).isTrue();
            assertThat(body.get("gasGiant").booleanValue()).isFalse();
          });
      assertThat(bodies)
          .filteredOn(body -> body.get("heightPng").isNull())
          .hasSize(8)
          .allMatch(body -> body.get("heightMapping").isNull() && body.get("cloudsPng").isNull());
    }
  }

  /** Replaces each base64 string with its length and caps the retained JSON framing. */
  private static final class Probe extends OutputStream {
    private static final String IMAGE_START = "Png\":\"";
    private static final int SUMMARY_LIMIT = 16 * 1024;
    private final StringBuilder summary = new StringBuilder();
    private int total;
    private int largestWrite;
    private int imageLength = -1;
    private boolean closed;

    /**
     * Counts a byte while retaining only framing and image lengths.
     *
     * @param value next ASCII byte
     */
    @Override
    public void write(int value) {
      total++;
      if (imageLength >= 0) {
        if (value != '"') {
          imageLength++;
          return;
        }
        summary.append(imageLength);
        imageLength = -1;
      }
      if (summary.length() >= SUMMARY_LIMIT) {
        throw new AssertionError("Unexpected workload framing");
      }
      summary.append((char) value);
      int suffix = summary.length() - IMAGE_START.length();
      if (value == '"' && suffix >= 0 && summary.indexOf(IMAGE_START, suffix) == suffix) {
        imageLength = 0;
      }
    }

    /**
     * Records the largest streaming write and checks its contents.
     *
     * @param data source buffer
     * @param offset first byte to inspect
     * @param length number of bytes
     */
    @Override
    public void write(byte @NotNull [] data, int offset, int length) {
      largestWrite = Math.max(largestWrite, length);
      for (int index = offset; index < offset + length; index++) {
        write(data[index]);
      }
    }

    /** Records unexpected closure of the caller-owned stream. */
    @Override
    public void close() {
      closed = true;
    }
  }
}
