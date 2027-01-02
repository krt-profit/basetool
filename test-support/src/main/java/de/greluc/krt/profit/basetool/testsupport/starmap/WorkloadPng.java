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
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import java.util.zip.Adler32;
import java.util.zip.CRC32;
import java.util.zip.CheckedOutputStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** Non-interlaced benchmark PNGs with one stored DEFLATE block per scanline. */
@RequiredArgsConstructor
enum WorkloadPng {
  COLOUR("colourPng", 1024, 3, 8),
  NATIVE_COLOUR("nativeColourPng", 4096, 3, 8),
  HEIGHT("heightPng", 1024, 1, 16),
  CLOUDS("cloudsPng", 1024, 1, 8);

  private static final long SIGNATURE = 0x8950_4e47_0d0a_1a0aL;
  private static final int HEADER_BYTES = 13;
  private static final int TRUECOLOUR = 2;
  private static final int GREYSCALE = 0;
  private static final int ZLIB_NO_COMPRESSION = 0x7801;
  private static final int ZLIB_FRAMING = Short.BYTES + Integer.BYTES;
  private static final int BLOCK_HEADER_BYTES = 1 + 2 * Short.BYTES;
  private static final int FILTER_NONE = 0;

  private final String member;
  private final int width;
  private final int bands;
  private final int depth;

  @NotNull
  String member() {
    return member;
  }

  int sampleBytes() {
    return rowBytes() * height();
  }

  int inflatedBytes() {
    return sampleBytes() + height();
  }

  int write(@NotNull OutputStream output, @NotNull Random samples) throws IOException {
    var png = new DataOutputStream(output);
    var crc = new CRC32();
    var chunk = new DataOutputStream(new CheckedOutputStream(png, crc));
    png.writeLong(SIGNATURE);

    png.writeInt(HEADER_BYTES);
    chunk.writeBytes("IHDR");
    chunk.writeInt(width);
    chunk.writeInt(height());
    chunk.writeByte(depth);
    chunk.writeByte(bands == 1 ? GREYSCALE : TRUECOLOUR);
    chunk.writeByte(0);
    chunk.writeByte(0);
    chunk.writeByte(0);
    png.writeInt((int) crc.getValue());

    crc.reset();
    png.writeInt(ZLIB_FRAMING + BLOCK_HEADER_BYTES * height() + inflatedBytes());
    chunk.writeBytes("IDAT");
    writeRows(chunk, samples);
    png.writeInt((int) crc.getValue());

    crc.reset();
    png.writeInt(0);
    chunk.writeBytes("IEND");
    png.writeInt((int) crc.getValue());
    return png.size();
  }

  private void writeRows(@NotNull DataOutputStream chunk, @NotNull Random samples)
      throws IOException {
    var checksum = new Adler32();
    byte[] row = new byte[rowBytes()];
    int length = row.length + 1;
    // RFC 1951 stored lengths include the PNG filter byte and use little-endian words.
    byte[] prefix =
        ByteBuffer.allocate(BLOCK_HEADER_BYTES + 1)
            .order(ByteOrder.LITTLE_ENDIAN)
            .put((byte) 0)
            .putShort((short) length)
            .putShort((short) ~length)
            .put((byte) FILTER_NONE)
            .array();
    chunk.writeShort(ZLIB_NO_COMPRESSION);
    for (int y = 0; y < height(); y++) {
      prefix[0] = (byte) (y == height() - 1 ? 1 : 0);
      samples.nextBytes(row);
      chunk.write(prefix);
      chunk.write(row);
      checksum.update(FILTER_NONE);
      checksum.update(row);
    }
    chunk.writeInt((int) checksum.getValue());
  }

  private int rowBytes() {
    return width * bands * depth / Byte.SIZE;
  }

  private int height() {
    return width / 2;
  }
}
