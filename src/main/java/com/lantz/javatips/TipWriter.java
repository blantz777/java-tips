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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lantz.cloudchat.CloudChatException;
import com.lantz.cloudchat.CloudChatProvider;
import com.lantz.cloudchat.CloudChatRequest;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Writes the poster of an accepted tip, and checks it before anyone sees it: its shape fits the
 * poster, its code compiles on Java 27, and a second model that reads every label and claim against
 * Java finds nothing wrong. A try that fails a check is told why to the next.
 */
public class TipWriter {

  /** How often a poster is asked for before the tip is given up on. */
  static final int ATTEMPTS = 3;

  /** Sentences in an explainer's second panel. */
  static final int ASK_NOTES = 6;

  private static final String COMPARING_LEAD = "Write a Java tip as a before-and-after poster.\n";
  private static final String EXPLAINER_LEAD =
      "Write a Java tip that explains a feature, as a poster: what it is, how to use it, when.\n";

  private static final String COMMON =
      """
      Topic: %1$s. The point: %2$s (area: %3$s).
      - "headline": one clear line, at most %4$d characters.
      - "point": the idea in one sentence, at most %5$d characters.
      """;

  private static final String CODE_RULES =
      """
      Code lines are members of a class (fields, methods, nested types; no statements outside a
      method), written as in a style guide: normal spacing, one statement per line, two-space
      indent, never squeezed together. At most %8$d characters each (a long one is wrapped on the
      poster, so prefer short), and they compile on Java 27 with java.util, java.util.function,
      java.util.stream and java.util.concurrent imported.
      """;

  private static final String COMPARING_PANELS =
      """
      - "before" and "after": each {"label": "Before" or "After" (at most %6$d characters),
        "code": true when the lines are Java, "lines": 3 to %7$d lines, never more}.
      """
          + CODE_RULES
          + """
      Use "code": false and short plain sentences, at most %9$d characters each, when the idea has
      no short code (Spring).
      - "verdict": one line, the rule to remember, at most %10$d characters.
      """;

  private static final String EXPLAINER_PANELS =
      """
      - "before": the example: {"label": "Example" (at most %6$d characters), "code": true,
        "lines": 3 to %7$d lines of Java that use the feature}.
      """
          + CODE_RULES
          + """
      - "after": what to know: {"label": "How it works" (at most %6$d characters), "code": false,
        "lines": 3 to %15$d plain sentences, at most %9$d characters each, no code and no Markdown:
        what the feature does, a detail that surprises people, when to reach for it}.
      - "verdict": one line, when to use it, at most %10$d characters.
      """;

  private static final String REST =
      """
      - "post": the LinkedIn post, at most %11$d characters, plain text, no hashtag spam.
      - "preview": "" unless the tip uses a preview feature, then its Java version ("Java 25").
      %14$s%12$s%13$s
      JSON: {"headline": "...", "point": "...", "before": {"label": "...", "code": true,
      "lines": ["..."]}, "after": {...}, "verdict": "...", "post": "...", "preview": ""}
      """;

  /** What the model is asked for: less than the poster takes, so a little too much still fits. */
  static final int ASK_HEADLINE = 60;

  static final int ASK_POINT = 130;
  static final int ASK_LINES = 10;
  static final int ASK_CODE_LINE = 70;
  static final int ASK_TEXT_LINE = 90;
  static final int ASK_VERDICT = 70;

  /** The area of the tips about Spring, whose code can't be compiled here (no Spring jars). */
  static final String SPRING = "spring";

  static final int MAX_HEADLINE = 70;
  static final int MAX_POINT = 150;
  static final int MAX_LABEL = 20;
  static final int MAX_LINES = 12;
  static final int MAX_CODE_LINE = 90;
  static final int MAX_TEXT_LINE = 160;
  static final int MAX_VERDICT = 90;
  static final int MAX_POST = 1300;
  static final int MAX_PREVIEW = 12;

  private static final Logger LOG = LoggerFactory.getLogger(TipWriter.class);
  private static final ObjectMapper MAPPER = new ObjectMapper();

  private static final String WRITE_SYSTEM =
      "You write Java tips for developers as a poster. Answer with one JSON object and nothing"
          + " else.";

  private static final String CHECK_SYSTEM =
      "You are a careful Java reviewer. Answer OK if everything in the poster is correct;"
          + " otherwise one short sentence naming each mistake.";

  /**
   * What a write came to.
   *
   * @param content the poster's content, or null when no try passed
   * @param problem why no try passed, or a note on what could not be checked
   */
  public record Written(@Nullable Content content, String problem) {}

  private final CloudChatProvider chat;
  private final String writeModel;
  private final String checkModel;
  private final CodeCheck code;

  public TipWriter(
      final CloudChatProvider chat,
      final String writeModel,
      final String checkModel,
      final CodeCheck code) {
    this.chat = chat;
    this.writeModel = writeModel;
    this.checkModel = checkModel;
    this.code = code;
  }

  /**
   * Writes a tip.
   *
   * @param topic what it is about
   * @param posterVetoes why earlier posters of it were vetoed, so the next one answers them
   */
  public Written write(final Topic topic, final List<String> posterVetoes) {
    String refused = "";
    for (int i = 0; i < ATTEMPTS; i++) {
      try {
        final Content content = attempt(topic, posterVetoes, refused);
        return new Written(content, notes(topic, content));
      } catch (final CloudChatException e) {
        return new Written(null, "a model could not be asked: " + e.getMessage());
      } catch (final Refused e) {
        refused = e.why();
        LOG.info("{}: try {} refused, {}", topic.id(), i + 1, refused);
      }
    }
    return new Written(null, "no try passed its checks; the last was refused: " + refused);
  }

  /** What could not be checked: no compiler here, or Spring's jars not on the compile path. */
  private String notes(final Topic topic, final Content content) {
    final boolean anyCode = content.before().code() || content.after().code();
    if (!anyCode) return "";
    if (SPRING.equals(topic.area())) return "Spring code is not compiled";
    return code.available() ? "" : "this runtime has no Java compiler: code not compiled";
  }

  /** A try that failed a check. */
  private static final class Refused extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final String why;

    Refused(final String why) {
      this(why, null);
    }

    Refused(final String why, final @Nullable Throwable cause) {
      super(why, cause, false, false);
      this.why = why;
    }

    String why() {
      return why;
    }
  }

  private Content attempt(
      final Topic topic, final List<String> posterVetoes, final String refused) {
    final String reply =
        chat.send(
                CloudChatRequest.of(
                        writeModel,
                        WRITE_SYSTEM,
                        List.of(),
                        writePrompt(topic, posterVetoes, refused))
                    .withMaxTokens(4000)
                    .withTemperature(0.4))
            .text();
    final Content content = parse(reply).withTemplate(topic.template());
    final String shape = shape(content);
    if (!shape.isEmpty()) throw new Refused(shape);
    for (final Content.Panel panel : List.of(content.before(), content.after())) {
      if (panel.code() && !SPRING.equals(topic.area())) {
        code.problem(panel.lines(), !content.preview().isBlank())
            .ifPresent(
                p -> {
                  throw new Refused("the code of \"" + panel.label() + "\" does not compile: " + p);
                });
      }
    }
    final String verdict =
        chat.send(
                CloudChatRequest.of(
                        checkModel, CHECK_SYSTEM, List.of(), checkPrompt(topic, content))
                    .withMaxTokens(1000)
                    .withTemperature(0.0))
            .text();
    if (!verdict.strip().toUpperCase(Locale.ROOT).startsWith("OK")) {
      throw new Refused("a reviewer found: " + verdict.strip());
    }
    return content;
  }

  /** The poster's content in a model's reply, which may come with words or a code fence around. */
  static Content parse(final String reply) {
    final int from = reply.indexOf('{');
    final int to = reply.lastIndexOf('}');
    if (from < 0 || to < from) throw new Refused("the answer was not a JSON object");
    try {
      final JsonNode node = MAPPER.readTree(reply.substring(from, to + 1));
      final String missing = missing(node);
      if (!missing.isEmpty()) throw new Refused("the answer has no " + missing);
      return MAPPER.treeToValue(node, Content.class);
    } catch (final JsonProcessingException | IllegalArgumentException e) {
      throw new Refused("the answer was not the JSON the poster needs", e);
    }
  }

  /** The first thing the poster needs that the reply lacks, or an empty string. */
  private static String missing(final JsonNode node) {
    for (final String field : List.of("headline", "point", "verdict", "post")) {
      if (!node.hasNonNull(field)) return field;
    }
    for (final String side : List.of("before", "after")) {
      final JsonNode panel = node.path(side);
      if (!panel.hasNonNull("label") || !panel.path("lines").isArray()) return side + " panel";
    }
    return "";
  }

  /** What is wrong with a content's shape, or an empty string. */
  static String shape(final Content c) {
    final String[] bad = {
      tooLong("headline", c.headline(), MAX_HEADLINE),
      tooLong("point", c.point(), MAX_POINT),
      tooLong("verdict", c.verdict(), MAX_VERDICT),
      tooLong("post", c.post(), MAX_POST),
      tooLong("preview", c.preview(), MAX_PREVIEW),
      panel(c.before()),
      panel(c.after()),
    };
    for (final String why : bad) {
      if (!why.isEmpty()) return why;
    }
    return "";
  }

  private static String panel(final Content.Panel p) {
    if (p.lines().isEmpty() || p.lines().size() > MAX_LINES) {
      return "the panel \""
          + p.label()
          + "\" has "
          + p.lines().size()
          + " lines, and needs 1 to "
          + MAX_LINES;
    }
    final int max = p.code() ? MAX_CODE_LINE : MAX_TEXT_LINE;
    for (final String line : p.lines()) {
      if (line.length() > max)
        return "a line of \"" + p.label() + "\" is over " + max + " characters";
    }
    return tooLong("label", p.label(), MAX_LABEL);
  }

  private static String tooLong(final String what, final String text, final int max) {
    if (text.length() > max) return "the " + what + " is over " + max + " characters";
    if (text.isBlank() && !"preview".equals(what)) return "the " + what + " is empty";
    return "";
  }

  private static String writePrompt(
      final Topic topic, final List<String> posterVetoes, final String refused) {
    final String again = refused.isEmpty() ? "" : "An earlier try was refused: " + refused + ".\n";
    final String vetoed =
        posterVetoes.isEmpty()
            ? ""
            : "The user vetoed earlier posters of this tip, saying: "
                + String.join("; ", posterVetoes)
                + ". Make this one different.\n";
    final boolean explainer = Content.EXPLAINER.equals(topic.template());
    return (explainer ? EXPLAINER_LEAD : COMPARING_LEAD)
        .concat(COMMON)
        .concat(explainer ? EXPLAINER_PANELS : COMPARING_PANELS)
        .concat(REST)
        .formatted(
            topic.title(),
            topic.point(),
            topic.area(),
            ASK_HEADLINE,
            ASK_POINT,
            MAX_LABEL,
            ASK_LINES,
            ASK_CODE_LINE,
            ASK_TEXT_LINE,
            ASK_VERDICT,
            MAX_POST,
            again,
            vetoed,
            SPRING.equals(topic.area())
                ? "Spring's jars are not on the compile path: write its annotations as in an editor"
                    + " and keep the rest plain Java.\n"
                : "",
            ASK_NOTES);
  }

  private static String checkPrompt(final Topic topic, final Content c) {
    return "Topic: "
        + topic.title()
        + "\nRead every label, line and claim of this poster against"
        + " Java and its documentation:\n"
        + MAPPER.valueToTree(c).toPrettyString();
  }
}
