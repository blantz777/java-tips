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
package net.blantz.javatips;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
  void aPosterIsAPortraitPictureWithMoreThanABackground() throws IOException {
    final BufferedImage image = read(poster.png(Samples.content()));
    assertThat(image.getWidth()).isEqualTo(Poster.WIDTH);
    assertThat(image.getHeight()).isEqualTo(Poster.HEIGHT).isGreaterThan(Poster.WIDTH);
    assertThat(colours(image)).isGreaterThan(20);
    // The before panel's bar is red, and under that panel the after panel's is green.
    assertThat(image.getRGB(80, 310) & 0xFFFFFF).isEqualTo(0xDC2626);
    assertThat(image.getRGB(80, secondBar(Samples.content())) & 0xFFFFFF).isEqualTo(0x16A34A);
    assertThat(image.getRGB(80, secondBar(Samples.content()) - 20) & 0xFFFFFF)
        .as("between the panels is the background")
        .isNotEqualTo(0x16A34A)
        .isNotEqualTo(0x1E293B);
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
                    "A sentence that is long enough to be wrapped inside the panel of the poster, which is a wide one now, so it goes on for a while.")),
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
    final FontMetrics metrics = g.getFontMetrics(Poster.type(Font.SANS_SERIF, Font.BOLD, 30));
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
    for (int y = 1380; y < 1380 + 72; y++) {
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

  /** A row of pixels inside the bar of a poster's lower panel. */
  private static int secondBar(final Content c) {
    final Graphics2D g = graphics();
    final int size = Poster.stackSize(g, c.before(), c.after());
    return 300 + Poster.firstHeight(g, c.before(), c.after(), size) + Poster.GAP + 10;
  }

  private static FontMetrics metrics() {
    final BufferedImage scratch = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
    return scratch.createGraphics().getFontMetrics(Poster.type(Font.MONOSPACED, Font.PLAIN, 20));
  }

  @Test
  void anExplainerIsDrawnInTheExampleAndExplanationColours() throws IOException {
    final Content comparing = Samples.content();
    final Content explainer = comparing.withTemplate(Content.EXPLAINER);
    final BufferedImage a = read(poster.png(comparing));
    final BufferedImage b = read(poster.png(explainer));
    // the label bars are where the panels' accent colours are
    assertThat(b.getRGB(60, 320)).isNotEqualTo(a.getRGB(60, 320));
    final int lower = secondBar(comparing);
    assertThat(b.getRGB(640, lower)).isNotEqualTo(a.getRGB(640, lower));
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
        scratch.createGraphics().getFontMetrics(Poster.type(Font.MONOSPACED, Font.PLAIN, 20));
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
    return graphics().getFontMetrics(Poster.type(Font.MONOSPACED, Font.PLAIN, size));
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

  /** The most characters of code that fit a panel's width in a type size. */
  private static int fitting(final int size) {
    final FontMetrics metrics = mono(size);
    int chars = 1;
    while (metrics.stringWidth("x".repeat(chars + 1)) <= Poster.PANEL_WIDTH - 40) chars++;
    return chars;
  }

  @Test
  void aPanelNeedsItsBarAndARowForEachLineItShows() {
    final Graphics2D g = graphics();
    assertThat(Poster.needs(g, panel(true, List.of("a;", "b;", "c;")), 20))
        .isEqualTo(Poster.BAR + 40 + 3 * Poster.lineHeight(mono(20)));
    final FontMetrics text = g.getFontMetrics(Poster.type(Font.SANS_SERIF, Font.PLAIN, 20));
    assertThat(Poster.needs(g, panel(false, List.of("one", "two")), 20))
        .isEqualTo(Poster.BAR + 40 + 2 * Poster.lineHeight(text));
    // A line of code too wide for the panel is broken, and takes a row more.
    assertThat(Poster.needs(g, panel(true, List.of("x".repeat(fitting(20)) + " y")), 20))
        .isEqualTo(Poster.BAR + 40 + 2 * Poster.lineHeight(mono(20)));
  }

  @Test
  void theTypeIsTheLargestInWhichBothPanelsFitOneOverTheOther() {
    final Graphics2D g = graphics();
    final Content.Panel few = panel(false, List.of("ok"));
    assertThat(Poster.stackSize(g, few, few)).isEqualTo(Poster.BIG_TYPE);
    assertThat(Poster.typeSize(few, few)).isEqualTo(Poster.BIG_TYPE);
    final Content.Panel sentences =
        panel(false, Collections.nCopies(12, "A sentence that takes its room. ".repeat(4)));
    assertThat(Poster.stackSize(g, sentences, few))
        .isEqualTo(Poster.stackSize(g, few, sentences))
        .isEqualTo(Poster.typeSize(sentences, few))
        .isBetween(Poster.MIN_TYPE + 1, Poster.MAX_TYPE - 1);
    final Content.Panel hopeless = panel(false, Collections.nCopies(60, "x".repeat(200)));
    assertThat(Poster.stackSize(g, hopeless, few)).isEqualTo(Poster.MIN_TYPE);
  }

  @Test
  void theTwoPanelsFitUpToTheHeightExactly() {
    final Graphics2D g = graphics();
    final int room = Poster.PANEL_HEIGHT - Poster.GAP - 2 * (Poster.BAR + 40);
    int size = 0;
    int rows = 0;
    for (int s = Poster.MIN_TYPE + 1; s < Poster.BIG_TYPE && size == 0; s++) {
      final int height =
          Poster.lineHeight(g.getFontMetrics(Poster.type(Font.SANS_SERIF, Font.PLAIN, s)));
      if (room % height == 0) {
        size = s;
        rows = room / height;
      }
    }
    assertThat(size).as("a size whose lines fill the two panels exactly").isPositive();
    final Content.Panel one = panel(false, List.of("x"));
    assertThat(Poster.stackSize(g, one, panel(false, Collections.nCopies(rows - 1, "x"))))
        .isEqualTo(size);
    assertThat(Poster.stackSize(g, one, panel(false, Collections.nCopies(rows, "x"))))
        .isLessThan(size);
  }

  @Test
  void typeLargerThanTheUsualIsOnlyForCodeThatStaysWhole() {
    final Graphics2D g = graphics();
    final String wide = "x".repeat(fitting(Poster.MAX_TYPE));
    final Content.Panel few = panel(false, List.of("ok"));
    // The largest type in which that line is still whole: a size or two over the usual.
    int whole = Poster.MAX_TYPE;
    while (fitting(whole + 1) >= wide.length()) whole++;
    assertThat(whole).isLessThan(Poster.BIG_TYPE);
    assertThat(Poster.wraps(g, panel(true, List.of(wide)), whole)).isFalse();
    assertThat(Poster.wraps(g, panel(true, List.of(wide)), whole + 1)).isTrue();
    // Sentences are always wrapped, so they never hold the type back.
    assertThat(Poster.wraps(g, panel(false, List.of(wide + " " + wide)), Poster.BIG_TYPE))
        .isFalse();
    assertThat(Poster.stackSize(g, panel(true, List.of(wide)), few)).isEqualTo(whole);
    assertThat(Poster.stackSize(g, few, panel(true, List.of(wide)))).isEqualTo(whole);
    assertThat(Poster.stackSize(g, panel(true, List.of("int a = 1;")), few))
        .isEqualTo(Poster.BIG_TYPE);
    // Below the usual size a broken line is accepted: the type only follows the height.
    final Content.Panel wider = panel(true, List.of(wide + " " + wide));
    assertThat(Poster.wraps(g, wider, Poster.MAX_TYPE)).isTrue();
    assertThat(Poster.stackSize(g, wider, few)).isEqualTo(Poster.MAX_TYPE);
  }

  @Test
  void theUpperPanelTakesWhatItNeedsAndHalfOfWhatIsLeftOver() {
    final Graphics2D g = graphics();
    final Content.Panel a = panel(true, List.of("a;", "b;"));
    final Content.Panel b = panel(false, List.of("one"));
    final int spare =
        Poster.PANEL_HEIGHT - Poster.GAP - Poster.needs(g, a, 20) - Poster.needs(g, b, 20);
    assertThat(spare).isPositive();
    assertThat(Poster.firstHeight(g, a, b, 20)).isEqualTo(Poster.needs(g, a, 20) + spare / 2);
    // Panels that do not fit get no less than they need.
    final Content.Panel hopeless = panel(true, Collections.nCopies(80, "x;"));
    assertThat(Poster.firstHeight(g, hopeless, b, 20)).isEqualTo(Poster.needs(g, hopeless, 20));
  }

  @Test
  void codeIsShownAsWrittenAndSentencesAreBulletedAndWrappedWithinThePanel() {
    final Graphics2D g = graphics();
    assertThat(Poster.shown(g, panel(true, List.of("  a;", "b;")), Font.MONOSPACED, 17))
        .containsExactly("  a;", "b;");
    assertThat(g.getFont().getFamily())
        .isEqualTo(Poster.type(Font.MONOSPACED, Font.PLAIN, 17).getFamily());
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
    g.setFont(Poster.type(Font.SANS_SERIF, style, size));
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
    g.setFont(Poster.type(Font.SANS_SERIF, Font.BOLD, 20));
    final FontMetrics m = g.getFontMetrics();
    final int wide = m.stringWidth("Throwable");
    assertThat(Poster.textSize(g, "Throwable", Font.BOLD, wide, m.getHeight(), 20)).isEqualTo(20);
    assertThat(Poster.textSize(g, "Throwable", Font.BOLD, wide - 1, m.getHeight(), 20))
        .isLessThan(20);
    assertThat(Poster.textSize(g, "Throwable", Font.BOLD, wide, m.getHeight() - 1, 20))
        .isLessThan(20);
  }

  @Test
  void thePosterSetsItsOwnFacesSoEveryHostDrawsItTheSame() {
    assertThat(Poster.type(Font.SANS_SERIF, Font.PLAIN, 20).getFontName())
        .isEqualTo("Noto Sans Regular");
    assertThat(Poster.type(Font.SANS_SERIF, Font.BOLD, 20).getFontName())
        .isEqualTo("Noto Sans Bold");
    assertThat(Poster.type(Font.MONOSPACED, Font.PLAIN, 20).getFontName())
        .isEqualTo("JetBrains Mono Medium");
    assertThat(Poster.type(Font.MONOSPACED, Font.BOLD, 20).getFontName())
        .isEqualTo("JetBrains Mono Medium");
    assertThat(Poster.type(Font.SANS_SERIF, Font.BOLD, 31).getSize()).isEqualTo(31);
  }

  @Test
  void aFontFileThatIsMissingOrIsNoFontIsSaidPlainly() {
    assertThat(Poster.face("NotoSans-Bold.ttf").getFontName()).isEqualTo("Noto Sans Bold");
    assertThatThrownBy(() -> Poster.face("none.ttf"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("no font none.ttf");
    assertThatThrownBy(() -> Poster.face("OFL-NotoSans.txt"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("font OFL-NotoSans.txt cannot be read");
  }
}
