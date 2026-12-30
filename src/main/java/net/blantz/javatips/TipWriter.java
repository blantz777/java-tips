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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.blantz.cloudchat.CloudChatException;
import net.blantz.cloudchat.CloudChatProvider;
import net.blantz.cloudchat.CloudChatRequest;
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
  static final int ATTEMPTS = 5;

  /** Sentences in an explainer's second panel. */
  static final int ASK_NOTES = 6;

  private static final String COMPARING_LEAD = "Write a Java tip as a before-and-after poster.\n";
  private static final String EXPLAINER_LEAD =
      "Write a Java tip that explains a feature, as a poster: what it is, how to use it, when.\n";

  private static final String CODE_OUTPUT_LEAD =
      "Write a Java tip as a poster of a small program and exactly what it prints.\n";
  private static final String FLOW_LEAD =
      "Write a Java tip as a poster of a flow: steps in a row, each leading to the next.\n";
  private static final String HIERARCHY_LEAD =
      "Write a Java tip as a poster of a type hierarchy: a tree of boxes.\n";

  private static final String COMMON =
      """
      Topic: %1$s. The point: %2$s (area: %3$s).
      %24$s- "headline": one clear line, at most %4$d characters.
      - "point": the idea in one sentence, at most %5$d characters.
      - The picture must show everything the headline, point and post name: never name a method,
        class or feature that the picture does not show.
      """;

  private static final String CODE_RULES =
      """
      Code lines are members of a class (fields, methods, nested types; no statements outside a
      method), written as in a style guide: normal spacing, one statement per line, two-space
      indent, never squeezed together. At most %8$d characters each (a long one is wrapped on the
      poster, so prefer short), and they compile on Java 27 with these packages imported, and no
      others: %23$s.
      Write no import lines. Name the types of those packages and of java.lang by their short
      names (Supplier, never java.util.function.Supplier); name a type of any other package in
      full.
      That class has no name you can use: code that needs a constructor or initialiser blocks
      puts them in a nested "static class" of its own.
      The code uses no files, network, other processes or reflection (nothing of java.io,
      java.nio, java.net or java.lang.reflect); where the idea needs a checked exception, use
      one the imported packages have, such as ParseException or TimeoutException, which takes
      no lines to declare.
      """;

  private static final String COMPARING_PANELS =
      """
      - "before" and "after": each {"label": "Before" or "After" (at most %6$d characters),
        "code": true when the lines are Java, "lines": 3 to %7$d lines, up to %22$d when the idea needs them}.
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
        "lines": 3 to %7$d lines of Java that use the feature, up to %22$d when it needs them}.
      """
          + CODE_RULES
          + """
      - "after": what to know: {"label": "How it works" (at most %6$d characters), "code": false,
        "lines": 3 to %15$d plain sentences, at most %9$d characters each, no code and no Markdown:
        what the feature does, a detail that surprises people, when to reach for it}.
      - "verdict": one line, when to use it, at most %10$d characters.
      """;

  private static final String CODE_OUTPUT_PANELS =
      """
      - "before": the program: {"label": "Code" (at most %6$d characters), "code": true,
        "lines": 3 to %7$d lines (up to %22$d when the idea needs them) that declare a class's members including
        "static void main(String[] args)", which prints with System.out.println. Do not wrap the
        lines in a class declaration: they are put in a class for you}.
      """
          + CODE_RULES
          + """
      The program is run for real: it must finish at once, print something deterministic (no time,
      random numbers, hashCode, identity hash codes or default Object.toString), and use no files, network, threads that
      outlive main, System.exit, System.in or reflection.
      - "after": what it prints: {"label": "Output" (at most %6$d characters), "code": true,
        "lines": 1 to %7$d lines, exactly what the program prints, line for line, nothing added}.
      - "verdict": one line, what to take from it, at most %10$d characters.
      """;

  private static final String FLOW_PANELS =
      """
      - "items": 3 to %16$d steps in order, each {"label": at most %17$d characters, a name of a
        step, "note": at most %18$d characters, what happens there, "depth": 0}. No code.
      - "verdict": one line, the rule to remember, at most %10$d characters.
      """;

  private static final String HIERARCHY_PANELS =
      """
      - "items": 3 to %19$d boxes in tree order (a parent before its children, as in a printed
        outline), each {"label": the real type name, never abbreviated, at most %17$d characters, "note": "",
        "depth": 0 for the one root, 1 for its children, 2 for theirs, at most 3}. The tree has at
        most %20$d leaves; a child's depth is at most one more than the box before it.
      - "verdict": one line, the rule to remember, at most %10$d characters.
      """;

  private static final String PANEL_SCHEMA =
      "{\"headline\": \"...\", \"point\": \"...\", \"before\": {\"label\": \"...\", \"code\": true,"
          + " \"lines\": [\"...\"]}, \"after\": {...}, \"verdict\": \"...\", \"post\": \"...\","
          + " \"preview\": \"\"}";

  private static final String ITEMS_SCHEMA =
      "{\"headline\": \"...\", \"point\": \"...\", \"items\": [{\"label\": \"...\","
          + " \"note\": \"...\", \"depth\": 0}], \"verdict\": \"...\", \"post\": \"...\","
          + " \"preview\": \"\"}";

  /** A line that declares a type: its modifiers, then the keyword and the rest. */
  private static final Pattern TYPE =
      Pattern.compile(
          "^((?:(?:public|protected|private|final|abstract|sealed|non-sealed)\\s+)*)"
              + "((?:class|record|enum|interface)\\s.*)$");

  /**
   * A string literal, or the package before a type that needs none: one of the imported packages or
   * java.lang, followed by the type's capital letter.
   */
  private static final Pattern PACKAGE =
      Pattern.compile(
          "\"(?:\\\\.|[^\"\\\\])*\"|\\b(?:"
              + Stream.concat(CodeCheck.IMPORTS.stream(), Stream.of("java.lang"))
                  .map(Pattern::quote)
                  .collect(Collectors.joining("|"))
              + ")\\.(?=[A-Z])");

  /** A check that cannot fail or cannot pass: it proves nothing. */
  private static final Pattern CONSTANT_CHECK = Pattern.compile("\\bcheck\\(\\s*(true|false)\\s*,");

  private static final String REST =
      """
      - "post": the LinkedIn post, at most %11$d characters, plain text, no hashtag spam.
      - "preview": "" unless the tip uses a preview feature, then its Java version ("Java 25").
      %14$s%12$s%13$s
      JSON: %21$s
      """;

  /** What the model is asked for: less than the poster takes, so a little too much still fits. */
  static final int ASK_HEADLINE = 60;

  static final int ASK_POINT = 130;
  static final int ASK_LINES = 10;

  /** The lines of code a panel is asked for at most, when its idea needs more than the usual. */
  static final int ASK_MOST_LINES = 16;

  static final int ASK_CODE_LINE = 70;
  static final int ASK_TEXT_LINE = 90;
  static final int ASK_VERDICT = 70;

  /** Boxes in a flow, and in a hierarchy, and the leaves a hierarchy may have. */
  static final int ASK_STEPS = 5;

  static final int ASK_BOXES = 10;
  static final int ASK_LEAVES = 8;
  static final int MAX_DEPTH = 3;
  static final int MAX_BOX_LABEL = 24;
  static final int MAX_BOX_NOTE = 80;

  /** The area of the tips about Spring, whose code can't be compiled here (no Spring jars). */
  static final String SPRING = "spring";

  static final int MAX_HEADLINE = 70;
  static final int MAX_POINT = 150;
  static final int MAX_LABEL = 20;

  /** The sentences a panel of plain text may have. */
  static final int MAX_LINES = 12;

  /**
   * How much code a panel may have. It is no count of lines but the room on the poster: the rows
   * the code takes there, where a line longer than {@link #ROW} characters is wrapped and takes a
   * row more for each further {@link #ROW}. This many rows fit a panel in a type size that reads.
   */
  static final int MAX_ROWS = 18;

  /** The characters of code that fit a row of a panel. */
  static final int ROW = 66;

  /** How often a proof is asked for before the poster is refused. */
  static final int PROOF_ATTEMPTS = 3;

  static final int MAX_CODE_LINE = 90;
  static final int MAX_TEXT_LINE = 160;
  static final int MAX_VERDICT = 90;
  static final int MAX_POST = 1300;

  /** What the model is asked for in a post, so one a little over still fits. */
  static final int ASK_POST = 1000;

  static final int MAX_PREVIEW = 12;

  private static final Logger LOG = LoggerFactory.getLogger(TipWriter.class);
  private static final ObjectMapper MAPPER = new ObjectMapper();

  private static final String PROOF_SYSTEM =
      "You write short Java programs that test a claim by running the code. Answer with the Java"
          + " file in one code fence and nothing else.";

  /** What a proof's failing check starts its message with. */
  private static final String FALSE_CLAIM = "AssertionError: FALSE: ";

  private static final Pattern FENCE =
      Pattern.compile("```[a-zA-Z]*\\s*\\n(.*?)```", Pattern.DOTALL);

  private static final String WRITE_SYSTEM =
      "You write Java tips for developers as a poster. Answer with one JSON object and nothing"
          + " else.";

  private static final String CHECK_SYSTEM =
      "You are a careful Java reviewer. Answer OK if everything in the poster is correct;"
          + " otherwise one short sentence naming each mistake. A method, class or feature that"
          + " the headline, point or post names but the panels do not show is a mistake.";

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
    // Every refusal so far is told to the next try, not the last alone: a try that mends one
    // mistake must not bring back an earlier one.
    final List<String> refusals = new ArrayList<>();
    String refused = "";
    for (int i = 0; i < ATTEMPTS; i++) {
      try {
        final Content content = attempt(topic, posterVetoes, String.join("; then: ", refusals));
        return new Written(content, notes(topic, content));
      } catch (final CloudChatException e) {
        return new Written(null, "a model could not be asked: " + e.getMessage());
      } catch (final Refused e) {
        refused = e.why();
        refusals.add(refused);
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
    final Content content =
        shortNames(parse(reply, topic.template()).withTemplate(topic.template()));
    final String shape = shape(content);
    if (!shape.isEmpty()) throw new Refused(shape);
    final boolean output = Content.CODE_OUTPUT.equals(topic.template());
    // What a program prints is not Java: it is compared with a run instead.
    compile(topic, content, content.before());
    if (!output) compile(topic, content, content.after());
    if (output) checkOutput(content);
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
    return prove(topic, content);
  }

  /**
   * The poster with the program that proves it. A code-and-output poster's program was run already,
   * so its proof is the program itself in a class. For another poster the model writes the proof in
   * a second request, kept only if it holds every line of the poster's code, compiles and runs
   * without a check failing. A check that fails means the poster says something false, and the
   * poster is refused. Posters without code to run get no proof.
   */
  private Content prove(final Topic topic, final Content content) {
    final boolean none = SPRING.equals(topic.area()) || !code.available();
    if (none) return content.withProof(List.of());
    if (Content.CODE_OUTPUT.equals(content.template())) {
      return content.withProof(CodeCheck.asProgram(content.before().lines()));
    }
    final List<Content.Panel> panels =
        Stream.of(content.before(), content.after()).filter(Content.Panel::code).toList();
    if (panels.isEmpty()) return content.withProof(List.of());
    String refused = "";
    for (int i = 0; i < PROOF_ATTEMPTS; i++) {
      final String reply =
          chat.send(
                  CloudChatRequest.of(
                          writeModel,
                          PROOF_SYSTEM,
                          List.of(),
                          proofPrompt(content, panels, refused))
                      // No limit on the reply: a proof is as long as it needs to be.
                      .withTemperature(0.2))
              .text();
      final List<String> proof = javaFile(reply);
      refused = proofProblem(content, panels, proof);
      if (refused.isEmpty()) return content.withProof(proof);
      final int claim = refused.indexOf(FALSE_CLAIM);
      if (claim >= 0) {
        throw new Refused(
            "running the poster's code showed that this claim is false, so the poster must say"
                + " what is true instead: "
                + refused.substring(claim + FALSE_CLAIM.length()));
      }
      LOG.info("{}: proof try {} refused, {}", topic.id(), i + 1, refused);
    }
    throw new Refused("no proof program could be written: " + refused);
  }

  /** What is wrong with a proof program, or an empty string. */
  private String proofProblem(
      final Content content, final List<Content.Panel> panels, final List<String> proof) {
    if (proof.isEmpty()) return "the answer has no Java file in a ```java fence";
    if (proof.stream().anyMatch(l -> CONSTANT_CHECK.matcher(l).find())) {
      return "a check tests the constant true or false: test a value the code produced";
    }
    final Set<String> held = proof.stream().map(TipWriter::squeezed).collect(Collectors.toSet());
    for (final Content.Panel panel : panels) {
      for (final String line : panel.lines()) {
        if (line.strip().length() > 2
            && !held.contains(squeezed(line))
            && !held.contains(madeStatic(line))) {
          return "the file does not hold this line of the poster's code unchanged: "
              + line.strip()
              + " (every line of the code panels must be in the file, with check lines added"
              + " between them)";
        }
      }
    }
    return code.runProgram(proof, !content.preview().isBlank())
        .problem()
        .map(p -> "the file failed: " + p)
        .orElse("");
  }

  /**
   * A line that declares a type, squeezed, with {@code static} before its keyword: a class of the
   * poster is nested in the proof, where a writer makes it static to use it from {@code main},
   * which changes nothing the poster shows. Any other line comes back squeezed as it is.
   */
  static String madeStatic(final String line) {
    final Matcher type = TYPE.matcher(line.strip());
    return type.find() ? squeezed(type.group(1) + "static " + type.group(2)) : squeezed(line);
  }

  /** A line without its white space, so that its indent and spacing do not matter. */
  private static String squeezed(final String line) {
    return line.replaceAll("\\s+", "");
  }

  /** The Java file in a reply: what a code fence holds, else the whole reply if it is a class. */
  static List<String> javaFile(final String reply) {
    final Matcher fence = FENCE.matcher(reply);
    final String text = fence.find() ? fence.group(1) : reply.contains("class Proof") ? reply : "";
    final List<String> lines = new ArrayList<>(text.lines().map(String::stripTrailing).toList());
    while (!lines.isEmpty() && lines.getLast().isBlank()) lines.removeLast();
    while (!lines.isEmpty() && lines.getFirst().isBlank()) lines.removeFirst();
    return lines;
  }

  private static String proofPrompt(
      final Content content, final List<Content.Panel> panels, final String refused) {
    final StringBuilder code = new StringBuilder();
    for (final Content.Panel panel : panels) {
      code.append("\n").append(panel.label()).append(" (").append(nested(panel)).append("):\n");
      panel.lines().forEach(l -> code.append(l).append('\n'));
    }
    return """
        A poster for a Java tip says: "%s". %s Its verdict: "%s"
        These are its code panels, whose lines are members of a class:
        %s
        Write a whole Java file that the reader compiles and runs to see that the poster is true.
        Answer with the file in one ```java fence and nothing else. It has the imports it needs,
        then "class Proof" (not public) with "public static void main(String[] args)" and, as
        members of Proof, one "static class" per panel, named as given above, that holds that
        panel's lines unchanged (same text, comments too; white space may differ). Add lines of
        your own between them where you need to: right after a poster line whose comment says
        what a value is or does, a call check(condition, "the claim in words") on that value. Main
        calls the poster's code on sample data. Proof declares: static void check(boolean ok,
        String claim) { if (!ok) throw new AssertionError("FALSE: " + claim);
        System.out.println("ok: " + claim); }
        Check every claim the code can show, each on a value the code produced; a claim no code
        can show is left unchecked. Never write check(true, ...) or check(false, ...): to check
        that something throws, set a boolean in the catch block and check that. If a claim is
        false, say so by letting its check fail; never change the poster's lines. No public
        classes, files, network, threads that outlive main or System.exit. The file may be as
        long as it needs to be.
        %s"""
        .formatted(
            content.headline(),
            content.point(),
            content.verdict(),
            code,
            refused.isEmpty() ? "" : "Your last file was refused: " + refused + ".");
  }

  /** The nested class a panel's lines go into in a proof. */
  private static String nested(final Content.Panel panel) {
    return "static class " + panel.label().replaceAll("[^A-Za-z0-9]", "");
  }

  private void compile(final Topic topic, final Content content, final Content.Panel panel) {
    if (!panel.code() || SPRING.equals(topic.area())) return;
    code.problem(panel.lines(), !content.preview().isBlank())
        .ifPresent(
            p -> {
              throw new Refused(
                  "the code of \""
                      + panel.label()
                      + (p.startsWith(CodeCheck.USES)
                          ? "\" is not allowed: "
                          : "\" does not compile: ")
                      + p);
            });
  }

  /** Runs the program of a code-and-output poster and refuses it when it prints something else. */
  private void checkOutput(final Content content) {
    if (String.join("\n", content.before().lines()).contains("hashCode")) {
      throw new Refused(
          "the program uses hashCode, whose values nobody can predict (a record's is not"
              + " specified): print something else");
    }
    if (!code.available()) return;
    final CodeCheck.Run run = code.run(content.before().lines(), !content.preview().isBlank());
    run.problem()
        .ifPresent(
            p -> {
              throw new Refused("the program could not be run: " + p);
            });
    final List<String> printed = lines(run.output());
    final List<String> claimed = lines(String.join("\n", content.after().lines()));
    if (!printed.equals(claimed)) {
      throw new Refused(
          "the program prints "
              + String.join(" / ", printed)
              + " when run, but the output panel says "
              + String.join(" / ", claimed));
    }
  }

  /** Output lines compared without trailing spaces or trailing empty lines. */
  private static List<String> lines(final String text) {
    final List<String> lines = new ArrayList<>(text.lines().map(String::stripTrailing).toList());
    while (!lines.isEmpty() && lines.getLast().isEmpty()) lines.removeLast();
    return lines;
  }

  /**
   * The poster with the types of the imported packages named without their package. A model often
   * names them in full all the same, which makes a line too long for the poster and says nothing:
   * the code compiles the same either way. What a program prints is left as it is, and so is every
   * string in the code.
   */
  static Content shortNames(final Content c) {
    final Content.Panel after =
        Content.CODE_OUTPUT.equals(c.template()) ? c.after() : shortNames(c.after());
    return new Content(
        c.headline(),
        c.point(),
        shortNames(c.before()),
        after,
        c.verdict(),
        c.post(),
        c.preview(),
        c.template(),
        c.items(),
        c.proof());
  }

  private static Content.Panel shortNames(final Content.Panel p) {
    if (!p.code()) return p;
    return new Content.Panel(
        p.label(), true, p.lines().stream().map(TipWriter::shortNames).toList());
  }

  /** A line of code with the types of the imported packages named without their package. */
  static String shortNames(final String line) {
    return PACKAGE
        .matcher(line)
        .replaceAll(m -> m.group().startsWith("\"") ? Matcher.quoteReplacement(m.group()) : "");
  }

  /** The poster's content in a model's reply, which may come with words or a code fence around. */
  static Content parse(final String reply) {
    return parse(reply, Content.BEFORE_AFTER);
  }

  /** The content of a poster of a template in a model's reply. */
  static Content parse(final String reply, final String template) {
    final int from = reply.indexOf('{');
    final int to = reply.lastIndexOf('}');
    if (from < 0 || to < from) throw new Refused("the answer was not a JSON object");
    try {
      final JsonNode node = MAPPER.readTree(reply.substring(from, to + 1));
      tidy(node);
      final String missing = missing(node, template);
      if (!missing.isEmpty()) throw new Refused("the answer has no " + missing);
      return MAPPER.treeToValue(node, Content.class);
    } catch (final JsonProcessingException | IllegalArgumentException e) {
      throw new Refused("the answer was not the JSON the poster needs", e);
    }
  }

  /**
   * Mends what models get wrong in text: the post's line breaks written as a backslash and an n
   * (code keeps its own), and typographic spaces and hyphens the poster's fonts may lack.
   */
  private static void tidy(final JsonNode node) {
    if (node instanceof ObjectNode object) {
      object
          .properties()
          .forEach(
              e -> {
                if (e.getValue().isTextual()) {
                  String text = e.getValue().asText();
                  if ("post".equals(e.getKey())) text = text.replace("\\n", "\n");
                  object.put(e.getKey(), plain(text));
                } else {
                  tidy(e.getValue());
                }
              });
    } else if (node instanceof ArrayNode array) {
      for (int i = 0; i < array.size(); i++) {
        if (array.get(i).isTextual()) {
          array.set(i, TextNode.valueOf(plain(array.get(i).asText())));
        } else {
          tidy(array.get(i));
        }
      }
    }
  }

  private static String plain(final String text) {
    return text.replaceAll("[\u00a0\u2009\u202f]", " ").replaceAll("[\u2010\u2011]", "-");
  }

  /** The first thing the poster needs that the reply lacks, or an empty string. */
  private static String missing(final JsonNode node, final String template) {
    for (final String field : List.of("headline", "point", "verdict", "post")) {
      if (!node.hasNonNull(field)) return field;
    }
    if (Content.FLOW.equals(template) || Content.HIERARCHY.equals(template)) {
      return node.path("items").isArray() ? "" : "items";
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
      c.diagram() ? items(c) : panel(c.before()),
      c.diagram() ? "" : panel(c.after()),
      crowded(c),
    };
    for (final String why : bad) {
      if (!why.isEmpty()) return why;
    }
    return "";
  }

  /** What is wrong with the boxes of a flow or a hierarchy, or an empty string. */
  static String items(final Content c) {
    final List<Content.Item> items = c.items();
    final boolean flow = Content.FLOW.equals(c.template());
    final int max = flow ? ASK_STEPS : ASK_BOXES;
    if (items.size() < 3 || items.size() > max) {
      return "there are " + items.size() + " boxes, and the poster needs 3 to " + max;
    }
    for (final Content.Item item : items) {
      if (item.label().isBlank()) return "a box has no label";
      if (item.label().length() > MAX_BOX_LABEL) {
        return "the label \"" + item.label() + "\" is over " + MAX_BOX_LABEL + " characters";
      }
      if (item.note().length() > MAX_BOX_NOTE) {
        return "the note of \"" + item.label() + "\" is over " + MAX_BOX_NOTE + " characters";
      }
    }
    return flow ? "" : tree(items);
  }

  /** What is wrong with a tree given in outline order, or an empty string. */
  private static String tree(final List<Content.Item> items) {
    int leaves = 0;
    for (int i = 0; i < items.size(); i++) {
      final int depth = items.get(i).depth();
      final int before = i == 0 ? -1 : items.get(i - 1).depth();
      if (depth < 0 || depth > MAX_DEPTH) return "a depth is not 0 to " + MAX_DEPTH;
      if (i == 0 && depth != 0) return "the first box is not the root, at depth 0";
      if (i > 0 && depth == 0) return "there is more than one root";
      if (depth > before + 1) return "the box \"" + items.get(i).label() + "\" skips a level";
      if (i == items.size() - 1 || items.get(i + 1).depth() <= depth) leaves++;
    }
    return leaves > ASK_LEAVES ? "the tree has " + leaves + " leaves, at most " + ASK_LEAVES : "";
  }

  /**
   * Says so when the two panels together would be set in a type too small to read. A diagram's
   * panels are empty, so it is never crowded.
   */
  private static String crowded(final Content c) {
    final int size = Poster.typeSize(c.before(), c.after());
    return size >= Poster.READABLE
        ? ""
        : "the two panels together hold too much for the poster: its type would be "
            + size
            + " points, and it takes "
            + Poster.READABLE
            + " to read: show less in them";
  }

  private static String panel(final Content.Panel p) {
    if (p.lines().isEmpty()) return "the panel \"" + p.label() + "\" has no lines";
    if (p.code() && rows(p.lines()) > MAX_ROWS) {
      return "the code of \""
          + p.label()
          + "\" takes "
          + rows(p.lines())
          + " rows on the poster, and "
          + MAX_ROWS
          + " fit (a line takes a row for every "
          + ROW
          + " characters): show less";
    }
    if (!p.code() && p.lines().size() > MAX_LINES) {
      return "the panel \""
          + p.label()
          + "\" has "
          + p.lines().size()
          + " lines, at most "
          + MAX_LINES;
    }
    final int max = p.code() ? MAX_CODE_LINE : MAX_TEXT_LINE;
    for (final String line : p.lines()) {
      if (line.length() > max) {
        return "a line of \""
            + p.label()
            + "\" is over "
            + max
            + " characters"
            + (p.code() ? ": break it into shorter lines (" + line.strip() + ")" : "");
      }
    }
    return tooLong("label", p.label(), MAX_LABEL);
  }

  /** The rows that lines of code take on the poster: one each, and one more per {@link #ROW}. */
  static int rows(final List<String> lines) {
    return lines.stream().mapToInt(l -> Math.max(1, (l.length() + ROW - 1) / ROW)).sum();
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
    final String template = topic.template();
    final String lead =
        switch (template) {
          case Content.EXPLAINER -> EXPLAINER_LEAD;
          case Content.CODE_OUTPUT -> CODE_OUTPUT_LEAD;
          case Content.FLOW -> FLOW_LEAD;
          case Content.HIERARCHY -> HIERARCHY_LEAD;
          default -> COMPARING_LEAD;
        };
    final String panels =
        switch (template) {
          case Content.EXPLAINER -> EXPLAINER_PANELS;
          case Content.CODE_OUTPUT -> CODE_OUTPUT_PANELS;
          case Content.FLOW -> FLOW_PANELS;
          case Content.HIERARCHY -> HIERARCHY_PANELS;
          default -> COMPARING_PANELS;
        };
    final boolean diagram = Content.FLOW.equals(template) || Content.HIERARCHY.equals(template);
    return lead.concat(COMMON)
        .concat(panels)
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
            ASK_POST,
            again,
            vetoed,
            SPRING.equals(topic.area())
                ? "Spring's jars are not on the compile path: write its annotations as in an editor"
                    + " and keep the rest plain Java.\n"
                : "",
            ASK_NOTES,
            ASK_STEPS,
            MAX_BOX_LABEL,
            MAX_BOX_NOTE,
            ASK_BOXES,
            ASK_LEAVES,
            diagram ? ITEMS_SCHEMA : PANEL_SCHEMA,
            ASK_MOST_LINES,
            String.join(", ", CodeCheck.IMPORTS),
            facts(topic));
  }

  /** A topic's note as a line of a prompt, or nothing. */
  private static String facts(final Topic topic) {
    return topic.note().isBlank()
        ? ""
        : "Facts to keep to, which are right even where you remember otherwise: "
            + topic.note()
            + "\n";
  }

  private static String checkPrompt(final Topic topic, final Content c) {
    return "Topic: "
        + topic.title()
        + "\n"
        + facts(topic)
        + "Read every label, line and claim of this poster against"
        + " Java and its documentation:\n"
        + MAPPER.valueToTree(c).toPrettyString();
  }
}
