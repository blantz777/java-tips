/*
 * Copyright (C) 2026 Brian Lantz
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
 * PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */
package com.lantz.javatips;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class PosterTest {

  private final Poster poster = new Poster();

  private static BufferedImage read(final byte[] png) throws IOException {
    return ImageIO.read(new ByteArrayInputStream(png));
  }

  private static int colours(final BufferedImage image) {
    final Set<Integer> seen = new HashSet<>();
    for (int y = 0; y < image.getHeight(); y += 7) {
      for (int x = 0; x < image.getWidth(); x += 7) seen.add(image.getRGB(x, y));
    }
    return seen.size();
  }

  @Test
  void aPosterIsALandscapePictureWithMoreThanABackground() throws IOException {
    final BufferedImage image = read(poster.png(Samples.content()));
    assertThat(image.getWidth()).isEqualTo(Poster.WIDTH);
    assertThat(image.getHeight()).isEqualTo(Poster.HEIGHT);
    assertThat(colours(image)).isGreaterThan(20);
    // The before panel's bar is red, the after panel's green.
    assertThat(image.getRGB(80, 310) & 0xFFFFFF).isEqualTo(0xDC2626);
    assertThat(image.getRGB(650, 310) & 0xFFFFFF).isEqualTo(0x16A34A);
  }

  @Test
  void aPreviewTipCarriesItsBadgeAndTheTextPanelsWrapTheirLines() throws IOException {
    final Content plain = Samples.content();
    final Content preview =
        new Content(
            plain.headline() + " and a headline long enough to need a second line to be read",
            plain.point(),
            new Content.Panel("Before", true, List.of("int a;", "int b;")),
            new Content.Panel(
                "After",
                false,
                List.of(
                    "A long sentence that has to be wrapped inside its panel to be read at all.")),
            plain.verdict(),
            plain.post(),
            "Java 25");
    final BufferedImage withBadge = read(poster.png(preview));
    assertThat(withBadge.getRGB(Poster.WIDTH - 60, 40) & 0xFFFFFF).isEqualTo(0xF59E0B);
    assertThat(read(poster.png(plain)).getRGB(Poster.WIDTH - 60, 40) & 0xFFFFFF)
        .isNotEqualTo(0xF59E0B);
  }

  @Test
  void typeShrinksToFitAPanelAndAVerdictTooLongForOneSize() throws IOException {
    final Content c = Samples.content();
    final Content crowded =
        new Content(
            c.headline(),
            c.point(),
            new Content.Panel("Before", true, List.of("x".repeat(TipWriter.MAX_CODE_LINE))),
            new Content.Panel(
                "After",
                false,
                java.util.Collections.nCopies(
                    TipWriter.MAX_LINES,
                    "A sentence that is long enough to be wrapped inside the narrow panel of the poster.")),
            "v".repeat(TipWriter.MAX_VERDICT),
            c.post(),
            "");
    final BufferedImage image = read(poster.png(crowded));
    assertThat(image.getWidth()).isEqualTo(Poster.WIDTH);
    assertThat(colours(image)).isGreaterThan(20);
    final Content impossible =
        new Content(
            c.headline(),
            c.point(),
            new Content.Panel("Before", true, java.util.Collections.nCopies(60, "x".repeat(200))),
            c.after(),
            "v".repeat(400),
            c.post(),
            "");
    assertThat(read(poster.png(impossible)).getHeight()).isEqualTo(Poster.HEIGHT);
  }

  private static FontMetrics metrics() {
    final BufferedImage scratch = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
    return scratch.createGraphics().getFontMetrics(new Font(Font.MONOSPACED, Font.PLAIN, 20));
  }

  @Test
  void anExplainerIsDrawnInTheExampleAndExplanationColours() throws IOException {
    final Content comparing = Samples.content();
    final Content explainer = comparing.withTemplate(Content.EXPLAINER);
    final BufferedImage a = read(poster.png(comparing));
    final BufferedImage b = read(poster.png(explainer));
    // the label bars are where the panels' accent colours are
    assertThat(b.getRGB(60, 320)).isNotEqualTo(a.getRGB(60, 320));
    assertThat(b.getRGB(640, 320)).isNotEqualTo(a.getRGB(640, 320));
  }

  @Test
  void aLongLineOfCodeIsBrokenAtASpaceAndTheRestIndented() {
    final FontMetrics metrics = metrics();
    final int width = metrics.stringWidth("  int total = a + b + c;");
    final List<String> lines =
        Poster.wrapCode("  int total = alpha + beta + gamma + delta;", metrics, width);
    assertThat(lines.get(0)).startsWith("  int total =");
    assertThat(lines.get(1)).startsWith("      ");
    assertThat(lines)
        .allSatisfy(l -> assertThat(metrics.stringWidth(l)).isLessThanOrEqualTo(width));
    assertThat(String.join(" ", lines).trim().split("\\s+"))
        .containsExactly("int", "total", "=", "alpha", "+", "beta", "+", "gamma", "+", "delta;");
  }

  @Test
  void aLineWithNoSpaceToBreakAtIsCutWhereItMust() {
    final FontMetrics metrics = metrics();
    final int width = metrics.stringWidth("xxxxxxxx");
    final List<String> lines = Poster.wrapCode("y".repeat(30), metrics, width);
    assertThat(lines).hasSizeGreaterThan(2);
    assertThat(lines)
        .allSatisfy(l -> assertThat(metrics.stringWidth(l)).isLessThanOrEqualTo(width));
    assertThat(Poster.wrapCode("short", metrics, width)).containsExactly("short");
  }

  @Test
  void textIsBrokenAtSpacesAndAWordTooWideIsKeptWhole() {
    final BufferedImage scratch = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
    final FontMetrics metrics =
        scratch.createGraphics().getFontMetrics(new Font(Font.MONOSPACED, Font.PLAIN, 20));
    final int width = metrics.stringWidth("aaaa bbbb");
    assertThat(Poster.wrap("aaaa bbbb cccc", metrics, width)).containsExactly("aaaa bbbb", "cccc");
    assertThat(Poster.wrap("  one   two ", metrics, width)).containsExactly("one two");
    assertThat(Poster.wrap("supercalifragilistic x", metrics, 10))
        .containsExactly("supercalifragilistic", "x");
    assertThat(Poster.wrap("", metrics, width)).containsExactly("");
  }
}
