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

import static org.assertj.core.api.Assertions.assertThat;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Validates PNG checksums and inflates one stored row at a time (REQ-MAP-039). */
class WorkloadPngTest {

  private static final long SEED = 4684L;
  private static final int MIB = 1024 * 1024;
  private static final int BLOCK_HEADER_BYTES = 5;

  /** Every channel fits its file budget with complete, unfiltered, seeded samples. */
  @ParameterizedTest
  @CsvSource({
    "COLOUR,        1024,  8, 2,  1575999,  2",
    "NATIVE_COLOUR, 4096,  8, 2, 25178175, 26",
    "HEIGHT,        1024, 16, 0,  1051711,  2",
    "CLOUDS,        1024,  8, 0,   527423,  1"
  })
  void fileMatchesItsProfile(
      @NotNull WorkloadPng channel, int width, int depth, int type, int bytes, int limitMib)
      throws Exception {
    try (var worker = Executors.newVirtualThreadPerTaskExecutor();
        var input = new PipedInputStream(64 * 1024)) {
      var output = new PipedOutputStream(input);
      var written =
          worker.submit(() -> {
            try (output) {
              return channel.write(output, new Random(SEED));
            }
          });
      var crc = new CRC32();
      var png = new DataInputStream(new CheckedInputStream(input, crc));
      assertThat(png.readLong()).isEqualTo(0x8950_4e47_0d0a_1a0aL);
      assertChunk(png, crc, "IHDR", 13);
      assertThat(png.readInt()).isEqualTo(width);
      assertThat(png.readInt()).isEqualTo(width / 2);
      assertThat(png.readUnsignedByte()).isEqualTo(depth);
      assertThat(png.readUnsignedByte()).isEqualTo(type);
      assertThat(png.readNBytes(3)).containsExactly(0, 0, 0);
      assertChecksum(png, crc);

      int rowBytes = width * (type == 2 ? 3 : 1) * depth / Byte.SIZE;
      int dataBytes = 2 + (rowBytes + 1 + BLOCK_HEADER_BYTES) * (width / 2) + 4;
      assertChunk(png, crc, "IDAT", dataBytes);
      assertScanlines(png, rowBytes, width / 2);
      assertChecksum(png, crc);
      assertChunk(png, crc, "IEND", 0);
      assertChecksum(png, crc);
      assertThat(png.read()).isEqualTo(-1);
      assertThat(written.get()).isEqualTo(bytes).isLessThan(limitMib * MIB);
    }
  }

  private static void assertChunk(
      @NotNull DataInputStream png, @NotNull CRC32 crc, @NotNull String type, int length)
      throws IOException {
    assertThat(png.readInt()).as("%s length", type).isEqualTo(length);
    crc.reset();
    assertThat(png.readNBytes(4)).isEqualTo(type.getBytes(StandardCharsets.US_ASCII));
  }

  private static void assertChecksum(@NotNull DataInputStream png, @NotNull CRC32 crc)
      throws IOException {
    int computed = (int) crc.getValue();
    assertThat(png.readInt()).as("PNG chunk CRC").isEqualTo(computed);
  }

  private static void assertScanlines(@NotNull DataInputStream png, int rowBytes, int rows)
      throws IOException, DataFormatException {
    var samples = new Random(SEED);
    byte[] expected = new byte[rowBytes];
    byte[] row = new byte[rowBytes + 1];
    byte[] block = new byte[BLOCK_HEADER_BYTES + row.length];
    try (var inflater = new Inflater()) {
      inflater.setInput(png.readNBytes(2));
      assertThat(inflater.inflate(row)).as("zlib header").isZero();
      for (int y = 0; y < rows; y++) {
        png.readFully(block);
        inflater.setInput(block);
        assertThat(inflater.inflate(row)).isEqualTo(row.length);
        assertThat(row[0]).as("row filter").isZero();
        samples.nextBytes(expected);
        assertThat(Arrays.mismatch(row, 1, row.length, expected, 0, expected.length))
            .as("first differing byte on row %d", y)
            .isEqualTo(-1);
      }
      inflater.setInput(png.readNBytes(4));
      assertThat(inflater.inflate(row)).as("zlib checksum").isZero();
      assertThat(inflater.finished()).isTrue();
    }
  }
}
