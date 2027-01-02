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
import static org.assertj.core.api.Assertions.within;

import de.greluc.krt.profit.basetool.testsupport.starmap.SurfaceRasters.Channel;
import java.awt.image.Raster;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

/** Checks reproducible v1 PNG headers and independently decoded samples (REQ-MAP-038). */
class SurfaceRastersTest {

  private static final long PNG_SIGNATURE = 0x8950_4e47_0d0a_1a0aL;
  private static final int IHDR = 0x4948_4452;
  private static final int GREYSCALE = 0;
  private static final int TRUECOLOUR = 2;
  private static final int COMPACT_WIDTH = 1024;
  private static final int COMPACT_HEIGHT = 512;

  /** Compact colour starts at orange in the north-west. */
  @Test
  void compactColourStartsWithRedAtFullIntensity() throws IOException {
    Raster pixels = decode(Channel.COLOUR, COMPACT_WIDTH, COMPACT_HEIGHT, 8, TRUECOLOUR);
    assertColourRamp(pixels, 255, 0);
  }

  /** The native ramp has independent dimensions and exchanges red and blue. */
  @Test
  void nativeColourStartsWithBlueAtFullIntensity() throws IOException {
    Raster pixels = decode(Channel.NATIVE_COLOUR, 4096, 2048, 8, TRUECOLOUR);
    assertColourRamp(pixels, 0, 255);
  }

  /** Adjacent big-endian grey samples preserve a one-metre difference below sea level. */
  @Test
  void reliefKeepsTheLowByteAndTheTerrainBelowWater() throws IOException {
    Raster pixels = decode(Channel.HEIGHT, COMPACT_WIDTH, COMPACT_HEIGHT, 16, GREYSCALE);
    int first = pixels.getSample(0, 0, 0);
    int second = pixels.getSample(1, 0, 0);

    assertThat(first).isEqualTo(0x1234);
    assertThat(second).isEqualTo(0x1235);
    assertThat(elevationMetres(first)).isCloseTo(-11723.75, within(1e-9));
    assertThat(elevationMetres(second)).isCloseTo(-11722.75, within(1e-9));
    assertThat(pixels.getSample(0, COMPACT_HEIGHT - 1, 0)).isEqualTo(0x1633);
    assertThat(pixels.getSample(COMPACT_WIDTH - 1, COMPACT_HEIGHT - 1, 0)).isEqualTo(first);
  }

  /** Coverage spans the entire unsigned byte range without an sRGB transfer. */
  @Test
  void cloudsUseLinearCoverage() throws IOException {
    Raster pixels = decode(Channel.CLOUDS, COMPACT_WIDTH, COMPACT_HEIGHT, 8, GREYSCALE);
    int first = pixels.getSample(0, 0, 0);
    int firstClearColumn = 514;

    assertThat(first).isEqualTo(128);
    assertThat(first / 255.0).isCloseTo(0.5019607843137255, within(1e-15));
    assertThat(pixels.getSample(firstClearColumn - 1, 0, 0)).isEqualTo(255);
    assertThat(pixels.getSample(firstClearColumn, 0, 0)).isZero();
    assertThat(pixels.getSample(0, COMPACT_HEIGHT - 1, 0)).isEqualTo(127);
  }

  private static double elevationMetres(int sample) {
    double zeroLevel = 0.25;
    double scaleMetres = 65535;
    return (sample / 65535.0 - zeroLevel) * scaleMetres;
  }

  private static void assertColourRamp(@NotNull Raster pixels, int red, int blue) {
    int east = pixels.getWidth() - 1;
    int equator = pixels.getHeight() / 2;
    int[] rgb = new int[pixels.getNumBands()];
    assertThat(pixels.getPixel(0, 0, rgb)).containsExactly(red, 128, blue);
    double green = rgb[1] / 255.0;
    assertThat(Math.pow((green + 0.055) / 1.055, 2.4))
        .isCloseTo(0.21586050011389926, within(1e-15));
    assertThat(pixels.getPixel(east, equator - 1, rgb)).containsExactly(blue, 128, red);
    assertThat(pixels.getPixel(0, equator, rgb)).containsExactly(blue, 128, red);
    assertThat(pixels.getPixel(east, pixels.getHeight() - 1, rgb)).containsExactly(red, 128, blue);
  }

  private static @NotNull Raster decode(
      @NotNull Channel channel, int width, int height, int depth, int colourType)
      throws IOException {
    byte[] png = SurfaceRasters.png(channel);
    assertThat(Arrays.mismatch(png, SurfaceRasters.png(channel)))
        .as("first differing byte on repeat encoding of %s", channel)
        .isEqualTo(-1);
    var reader = ImageIO.getImageReadersByFormatName("png").next();
    try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(png))) {
      assertThat(input.readLong()).as("PNG signature").isEqualTo(PNG_SIGNATURE);
      assertThat(input.readInt()).as("IHDR length").isEqualTo(13);
      assertThat(input.readInt()).as("first chunk").isEqualTo(IHDR);
      assertThat(input.readInt()).as("IHDR width").isEqualTo(width);
      assertThat(input.readInt()).as("IHDR height").isEqualTo(height);
      assertThat(input.readUnsignedByte()).as("sample depth").isEqualTo(depth);
      assertThat(input.readUnsignedByte()).as("colour type").isEqualTo(colourType);
      assertThat(input.readUnsignedByte()).as("deflate compression").isZero();
      assertThat(input.readUnsignedByte()).as("PNG filter method").isZero();
      assertThat(input.readUnsignedByte()).as("non-interlaced samples").isZero();
      input.seek(0);
      reader.setInput(input);
      Raster pixels = reader.read(0).getRaster();
      assertThat(pixels.getWidth()).isEqualTo(width);
      assertThat(pixels.getHeight()).isEqualTo(height);
      assertThat(pixels.getNumBands()).isEqualTo(colourType == TRUECOLOUR ? 3 : 1);
      return pixels;
    } finally {
      reader.dispose();
    }
  }
}
