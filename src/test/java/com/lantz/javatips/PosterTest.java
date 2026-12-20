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
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Collections;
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

  /** The width of the verdict's bar that its text may fill: the bar less a margin on each side. */
  private static final int VERDICT_ROOM = Poster.WIDTH - 2 * 48 - 48;

  /** A verdict as wide as the bar allows at the largest type of the verdict (bold, 30). */
  private static String verdictOfExactlyTheRoom() {
    final BufferedImage scratch = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
    final Graphics2D g = scratch.createGraphics();
    g.setRenderingHint(
        java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(
        java.awt.RenderingHints.KEY_TEXT_ANTIALIASING,
        java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    final FontMetrics metrics = g.getFontMetrics(new Font(Font.SANS_SERIF, Font.BOLD, 30));
    g.dispose();
    final int wide = metrics.stringWidth("m");
    final int middle = metrics.stringWidth("n");
    final int narrow = metrics.stringWidth("i");
    for (int a = 0; a < 100; a++) {
      for (int b = 0; b < 100; b++) {
        final int left = VERDICT_ROOM - a * wide - b * middle;
        if (left < 0 || left % narrow != 0) continue;
        final String text = "m".repeat(a) + "n".repeat(b) + "i".repeat(left / narrow);
        if (metrics.stringWidth(text) == VERDICT_ROOM) return text;
      }
    }
    throw new AssertionError("no text is exactly " + VERDICT_ROOM + " wide in this font");
  }

  /** How far the light verdict text reaches across the verdict's bar. */
  private static int verdictReach(final BufferedImage image) {
    int from = Integer.MAX_VALUE;
    int to = -1;
    for (int y = 780; y < 780 + 72; y++) {
      for (int x = 0; x < image.getWidth(); x++) {
        final int rgb = image.getRGB(x, y);
        if ((rgb >> 16 & 0xFF) > 0xC0 && (rgb >> 8 & 0xFF) > 0xC0 && (rgb & 0xFF) > 0xC0) {
          from = Math.min(from, x);
          to = Math.max(to, x);
        }
      }
    }
    return to - from + 1;
  }

  @Test
  void aVerdictExactlyAsWideAsItsRoomKeepsTheLargestTypeAndOneWiderShrinksIt() throws IOException {
    final String exact = verdictOfExactlyTheRoom();
    final Content c = Samples.content();
    final Content with =
        new Content(c.headline(), c.point(), c.before(), c.after(), exact, c.post(), "");
    assertThat(verdictReach(read(poster.png(with)))).isGreaterThan(VERDICT_ROOM - 20);
    final Content wider =
        new Content(c.headline(), c.point(), c.before(), c.after(), exact + "i", c.post(), "");
    assertThat(verdictReach(read(poster.png(wider)))).isLessThan(VERDICT_ROOM - 20);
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

  private static Graphics2D graphics() {
    return new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics();
  }

  private static FontMetrics mono(final int size) {
    return graphics().getFontMetrics(new Font(Font.MONOSPACED, Font.PLAIN, size));
  }

  private static Content.Panel panel(final boolean code, final List<String> lines) {
    return new Content.Panel("L", code, lines);
  }

  @Test
  void aLineIsAQuarterTallerThanItsFont() {
    final FontMetrics metrics = mono(20);
    assertThat(Poster.lineHeight(metrics))
        .isEqualTo((int) (metrics.getHeight() * 1.15))
        .isGreaterThan(metrics.getHeight());
  }

  @Test
  void theTypeIsTheLargestThatFitsAndNeverSmallerThanTheLeastAllowed() {
    final Graphics2D g = graphics();
    assertThat(Poster.fitSize(g, panel(false, List.of("ok")))).isEqualTo(Poster.MAX_TYPE);
    final List<String> sentences =
        Collections.nCopies(
            8, "A sentence that wraps over more than one line of the narrow panel.");
    final int crowded = Poster.fitSize(g, panel(false, sentences));
    assertThat(crowded).isBetween(Poster.MIN_TYPE + 1, Poster.MAX_TYPE - 1);
    assertThat(Poster.fitSize(g, panel(false, Collections.nCopies(30, "x".repeat(200)))))
        .isEqualTo(Poster.MIN_TYPE);
    // Code is set in a monospaced font and sentences in a proportional one: the same words need a
    // different size in each.
    final List<String> words = Collections.nCopies(6, "i ".repeat(45));
    assertThat(Poster.fitSize(g, panel(true, words)))
        .isNotEqualTo(Poster.fitSize(g, panel(false, words)));
  }

  @Test
  void aPanelFitsUpToItsWidthAndItsHeightExactly() {
    final Graphics2D g = graphics();
    final int width = Poster.PANEL_WIDTH - 40;
    int size = 0;
    int chars = 0;
    for (int s = 8; s < 60 && size == 0; s++) {
      g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, s));
      for (int n = 1; n < 150 && size == 0; n++) {
        if (g.getFontMetrics().stringWidth("x".repeat(n)) == width) {
          size = s;
          chars = n;
        }
      }
    }
    assertThat(size).as("a monospaced size with a line exactly the panel's width").isPositive();
    g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, size));
    assertThat(Poster.fits(g, panel(true, List.of("x".repeat(chars))), List.of("x".repeat(chars))))
        .isTrue();
    assertThat(
            Poster.fits(
                g, panel(true, List.of("x".repeat(chars + 1))), List.of("x".repeat(chars + 1))))
        .isFalse();
    // Sentences are wrapped, so a wide line of one is never "too wide".
    assertThat(Poster.fits(g, panel(false, List.of("x")), List.of("x".repeat(chars + 20))))
        .isTrue();

    final int room = Poster.PANEL_HEIGHT - Poster.BAR - 40;
    int lines = 0;
    for (int s = 8; s < 120 && lines == 0; s++) {
      g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, s));
      final int height = Poster.lineHeight(g.getFontMetrics());
      if (room % height == 0 && room / height <= 12) lines = room / height;
    }
    assertThat(lines).as("a size whose lines fill the panel's height exactly").isPositive();
    assertThat(Poster.fits(g, panel(false, List.of("x")), Collections.nCopies(lines, "x")))
        .isTrue();
    assertThat(Poster.fits(g, panel(false, List.of("x")), Collections.nCopies(lines + 1, "x")))
        .isFalse();
  }

  @Test
  void codeIsShownAsWrittenAndSentencesAreBulletedAndWrappedWithinThePanel() {
    final Graphics2D g = graphics();
    assertThat(Poster.shown(g, panel(true, List.of("  a;", "b;")), Font.MONOSPACED, 17))
        .containsExactly("  a;", "b;");
    assertThat(g.getFont().getFamily())
        .isEqualTo(new Font(Font.MONOSPACED, Font.PLAIN, 17).getFamily());
    assertThat(g.getFont().getSize()).isEqualTo(17);
    assertThat(Poster.shown(g, panel(false, List.of("one two")), Font.SANS_SERIF, 20))
        .containsExactly("• one two");
    final List<String> shown =
        Poster.shown(g, panel(false, List.of("word ".repeat(60))), Font.SANS_SERIF, 20);
    final FontMetrics metrics = g.getFontMetrics();
    assertThat(shown).hasSizeGreaterThan(2);
    assertThat(shown.get(0)).startsWith("• ");
    assertThat(shown.subList(1, shown.size())).allSatisfy(l -> assertThat(l).startsWith("   w"));
    assertThat(shown)
        .allSatisfy(
            l ->
                assertThat(metrics.stringWidth(l))
                    .isLessThanOrEqualTo(Poster.PANEL_WIDTH - 40 + 8));
    assertThat(shown.stream().filter(l -> l.startsWith("• ")).map(metrics::stringWidth))
        .allSatisfy(w -> assertThat(w).isLessThanOrEqualTo(Poster.PANEL_WIDTH - 40));
  }

  @Test
  void aLineOfCodeExactlyTheWidthStaysWholeAndAPrefixExactlyTheWidthIsKept() {
    final FontMetrics metrics = mono(20);
    final int four = metrics.stringWidth("aaaa");
    assertThat(Poster.wrapCode("aaaa", metrics, four)).containsExactly("aaaa");
    final int eight = metrics.stringWidth("aaaaaaaa");
    assertThat(Poster.wrapCode("aaaaaaaa bbbb", metrics, eight))
        .containsExactly("aaaaaaaa", "    bbbb");
  }

  @Test
  void aLabelIsBrokenWithAMarginOfEightOnEachSide() {
    final FontMetrics metrics = metrics();
    final int width = metrics.stringWidth("aaa bbb");
    assertThat(Poster.labelLines(metrics, "aaa bbb", width + 16)).containsExactly("aaa bbb");
    assertThat(Poster.labelLines(metrics, "aaa bbb", width + 15)).containsExactly("aaa", "bbb");
  }

  private static boolean fitsSize(
      final Graphics2D g,
      final String text,
      final int style,
      final int size,
      final int width,
      final int height) {
    g.setFont(new Font(Font.SANS_SERIF, style, size));
    final FontMetrics m = g.getFontMetrics();
    final List<String> lines = Poster.wrap(text, m, width);
    return lines.stream().noneMatch(l -> m.stringWidth(l) > width)
        && lines.size() * m.getHeight() <= height;
  }

  @Test
  void textTakesTheLargestSizeThatFitsItsBoxAndNoSmaller() {
    final Graphics2D g = graphics();
    final String text = "A sentence that is long enough to wrap over several lines in a small box";
    final int size = Poster.textSize(g, text, Font.BOLD, 200, 120, 26);
    assertThat(size).isBetween(Poster.MIN_TYPE + 1, 25);
    assertThat(fitsSize(g, text, Font.BOLD, size, 200, 120)).isTrue();
    assertThat(fitsSize(g, text, Font.BOLD, size + 1, 200, 120)).isFalse();
  }

  @Test
  void textThatFitsKeepsTheMaximumAndTextThatNeverFitsTheMinimum() {
    final Graphics2D g = graphics();
    assertThat(Poster.textSize(g, "Short", Font.PLAIN, 400, 200, 22)).isEqualTo(22);
    assertThat(Poster.textSize(g, "word ".repeat(200), Font.PLAIN, 100, 50, 22))
        .isEqualTo(Poster.MIN_TYPE);
  }

  @Test
  void aWordExactlyAsWideAsTheBoxStillFitsAndTheHeightIsInclusive() {
    final Graphics2D g = graphics();
    g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 20));
    final FontMetrics m = g.getFontMetrics();
    final int wide = m.stringWidth("Throwable");
    assertThat(Poster.textSize(g, "Throwable", Font.BOLD, wide, m.getHeight(), 20)).isEqualTo(20);
    assertThat(Poster.textSize(g, "Throwable", Font.BOLD, wide - 1, m.getHeight(), 20))
        .isLessThan(20);
    assertThat(Poster.textSize(g, "Throwable", Font.BOLD, wide, m.getHeight() - 1, 20))
        .isLessThan(20);
  }
}
