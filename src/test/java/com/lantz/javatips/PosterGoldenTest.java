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

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * Posters drawn pixel for pixel against pictures kept in {@code src/test/resources/golden}: a
 * change to anything the poster draws (a colour, a position, a type size, a wrapped line) shows.
 * The pictures are the ones this machine's fonts draw; after a deliberate change to the look, or a
 * new JDK or fonts, redraw them with {@code JAVA_TIPS_GOLDEN=update ./gradlew test --tests
 * '*PosterGoldenTest'} and look at them before committing.
 */
class PosterGoldenTest {

  private static final Path GOLDEN = Path.of("src/test/resources/golden");
  private final Poster poster = new Poster();

  private static Content.Panel code(final String... lines) {
    return new Content.Panel("Before", true, List.of(lines));
  }

  private static Content.Panel text(final String label, final String... lines) {
    return new Content.Panel(label, false, List.of(lines));
  }

  private static Content content(
      final Content.Panel before, final Content.Panel after, final String verdict) {
    return new Content(
        "A headline long enough to be broken over two lines of the poster for sure",
        "A point that is long enough to be broken over two lines as well, which it must be.",
        before,
        after,
        verdict,
        "post",
        "");
  }

  @Test
  void aComparingPosterWithAPreviewBadge() throws IOException {
    final Content c =
        content(
                code(
                    "record Point(int x, int y) {}",
                    "",
                    "String describe(Object o) {",
                    "  if (o instanceof Point) {",
                    "    Point p = (Point) o;",
                    "    return \"x=\" + p.x() + \", y=\" + p.y() + \" and a long tail that wraps\";",
                    "  }",
                    "  return \"unknown\";",
                    "}"),
                text(
                    "After",
                    "A record pattern takes the value apart in the test itself.",
                    "No cast, no accessors."),
                "Say what you mean.")
            .withTemplate(Content.BEFORE_AFTER);
    final Content withBadge =
        new Content(
            c.headline(), c.point(), c.before(), c.after(), c.verdict(), c.post(), "Java 25");
    matches("comparing", poster.png(withBadge));
  }

  @Test
  void anExplainerPoster() throws IOException {
    final Content c =
        content(
                code("var names = List.of(\"a\", \"b\");", "names.forEach(System.out::println);"),
                text(
                    "How it works",
                    "A method reference names a method instead of wrapping it in a lambda.",
                    "Use it when the lambda only forwards its arguments.",
                    "It is a plain expression."),
                "Prefer it when it reads better.")
            .withTemplate(Content.EXPLAINER);
    matches("explainer", poster.png(c));
  }

  @Test
  void codeThatCrowdsItsPanelShrinksTheTypeOfBothAndALongVerdictShrinksToo() throws IOException {
    final List<String> lines =
        Collections.nCopies(11, "  int value = compute(alpha, beta, gamma);");
    final Content c =
        content(
            new Content.Panel("Before", true, lines),
            text("After", "Short."),
            "A verdict so long that it can not be set in one line of the largest type of the verdict"
                + " and so is made smaller until it fits the bar.");
    matches("crowded-code", poster.png(c));
  }

  @Test
  void sentencesThatCrowdTheirPanelShrinkTheTypeOfBoth() throws IOException {
    final List<String> notes =
        Collections.nCopies(
            8, "A sentence that wraps over more than one line of the narrow panel it is set in.");
    final Content c = content(code("int x = 1;"), new Content.Panel("After", false, notes), "Ok.");
    matches("crowded-text", poster.png(c));
  }

  @Test
  void aVerdictTooLongForTheLeastTypeSizeIsSetAtThatSizeAndRunsOver() throws IOException {
    final Content c =
        content(code("int x = 1;"), text("After", "Fine."), "A very long verdict. ".repeat(20));
    matches("overlong-verdict", poster.png(c));
  }

  private static void matches(final String name, final byte[] png) throws IOException {
    final Path file = GOLDEN.resolve(name + ".png");
    if ("update".equals(System.getenv("JAVA_TIPS_GOLDEN"))) {
      Files.createDirectories(GOLDEN);
      Files.write(file, png);
      return;
    }
    final BufferedImage expected = ImageIO.read(file.toFile());
    final BufferedImage actual = ImageIO.read(new ByteArrayInputStream(png));
    assertThat(actual.getWidth()).isEqualTo(expected.getWidth());
    assertThat(actual.getHeight()).isEqualTo(expected.getHeight());
    for (int y = 0; y < expected.getHeight(); y++) {
      for (int x = 0; x < expected.getWidth(); x++) {
        if (expected.getRGB(x, y) != actual.getRGB(x, y)) {
          final Path out = Path.of("build/golden-actual");
          Files.createDirectories(out);
          Files.write(out.resolve(name + ".png"), png);
          throw new AssertionError(
              name + ": first differing pixel at (" + x + ", " + y + "); see build/golden-actual");
        }
      }
    }
  }
}
