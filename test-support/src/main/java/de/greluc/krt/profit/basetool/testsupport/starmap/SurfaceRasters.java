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

import java.awt.image.BufferedImage;
import java.awt.image.WritableRaster;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** Synthetic surface ramps with opposite directions in the two hemispheres. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class SurfaceRasters {

  private static final int COMPACT_WIDTH = 1024;
  private static final int NATIVE_WIDTH = 4096;
  private static final int MAX_BYTE = 255;
  private static final int MID_BYTE = 128;
  private static final int FIRST_HEIGHT = 0x1234;

  /** Image roles with distinct sample layouts or colour ramps. */
  enum Channel {
    COLOUR,
    NATIVE_COLOUR,
    HEIGHT,
    CLOUDS
  }

  /**
   * Encodes a 2:1 ramp in memory without colour conversion of the linear samples.
   *
   * @param channel the surface image to generate
   * @return the complete PNG with full sample precision
   * @throws IllegalStateException if the runtime lacks a PNG writer
   * @throws UncheckedIOException if PNG encoding fails
   */
  static byte @NotNull [] png(@NotNull Channel channel) {
    var bytes = new ByteArrayOutputStream();
    try (var output = new MemoryCacheImageOutputStream(bytes)) {
      if (!ImageIO.write(ramp(channel), "png", output)) {
        throw new IllegalStateException("No PNG writer available");
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return bytes.toByteArray();
  }

  private static @NotNull BufferedImage ramp(@NotNull Channel channel) {
    int width = channel == Channel.NATIVE_COLOUR ? NATIVE_WIDTH : COMPACT_WIDTH;
    int type =
        switch (channel) {
          case COLOUR, NATIVE_COLOUR -> BufferedImage.TYPE_3BYTE_BGR;
          case HEIGHT -> BufferedImage.TYPE_USHORT_GRAY;
          case CLOUDS -> BufferedImage.TYPE_BYTE_GRAY;
        };
    var image = new BufferedImage(width, width / 2, type);
    WritableRaster raster = image.getRaster();
    int equator = image.getHeight() / 2;
    int[] samples = new int[raster.getNumBands()];
    for (int x = 0; x < width; x++) {
      int level = x * MAX_BYTE / (width - 1);
      samples[0] =
          switch (channel) {
            case COLOUR -> MAX_BYTE - level;
            case NATIVE_COLOUR -> level;
            case HEIGHT -> FIRST_HEIGHT + x;
            case CLOUDS -> (MID_BYTE + level) & MAX_BYTE;
          };
      if (type == BufferedImage.TYPE_3BYTE_BGR) {
        samples[1] = MID_BYTE;
        samples[2] = MAX_BYTE - samples[0];
      }
      raster.setPixel(x, 0, samples);
      raster.setPixel(width - 1 - x, equator, samples);
    }
    repeatRow(raster, 0, equator);
    repeatRow(raster, equator, image.getHeight());
    return image;
  }

  private static void repeatRow(@NotNull WritableRaster raster, int start, int end) {
    int width = raster.getWidth();
    Object row = raster.getDataElements(0, start, width, 1, null);
    for (int y = start + 1; y < end; y++) {
      raster.setDataElements(0, y, width, 1, row);
    }
  }
}
