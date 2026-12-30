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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import net.blantz.cloudchat.CloudChatException;
import net.blantz.cloudchat.CloudChatProvider;
import net.blantz.cloudchat.CloudChatRequest;
import net.blantz.cloudchat.CloudChatResponse;
import org.junit.jupiter.api.Test;

class TipWriterTest {

  /** Answers with what it is given, in turn; an exception given is thrown. */
  static final class Chat implements CloudChatProvider {
    final Deque<Object> replies = new ArrayDeque<>();
    final List<CloudChatRequest> asked = new ArrayList<>();

    List<CloudChatRequest> asked() {
      return asked;
    }

    Chat(final Object... replies) {
      this.replies.addAll(List.of(replies));
    }

    @Override
    public String name() {
      return "test";
    }

    /** The proofs asked for, and the replies to them; a proof not answered is built for them. */
    final List<CloudChatRequest> proofsAsked = new ArrayList<>();

    final Deque<String> proofReplies = new ArrayDeque<>();

    @Override
    public CloudChatResponse send(final CloudChatRequest request) {
      if (request.system() != null && request.system().startsWith("You write short Java")) {
        proofsAsked.add(request);
        return new CloudChatResponse(
            proofReplies.isEmpty() ? holdingProof(request.userPrompt()) : proofReplies.remove(),
            "stop");
      }
      asked.add(request);
      final Object reply = replies.remove();
      if (reply instanceof CloudChatException e) throw e;
      return new CloudChatResponse((String) reply, "stop");
    }
  }

  /** A proof that holds the panels' lines as the prompt gave them and checks nothing. */
  static String holdingProof(final String prompt) {
    final StringBuilder file =
        new StringBuilder(
            "import java.util.*;\nimport java.util.function.*;\nimport java.util.stream.*;\n"
                + "import java.util.concurrent.*;\nclass Proof {\n");
    final List<String> lines = prompt.lines().toList();
    for (int i = 0; i < lines.size(); i++) {
      final java.util.regex.Matcher heading =
          java.util.regex.Pattern.compile("^.* \\((static class \\w+)\\):$").matcher(lines.get(i));
      if (!heading.matches()) continue;
      file.append("  ").append(heading.group(1)).append(" {\n");
      for (int j = i + 1; j < lines.size() && !lines.get(j).isBlank(); j++) {
        file.append(lines.get(j)).append('\n');
      }
      file.append("  }\n");
    }
    return "```java\n" + file + "  public static void main(String[] args) { }\n}\n```";
  }

  private static final String OK = "OK";

  private static final String GOOD =
      "{\"headline\": \"H\", \"point\": \"P\", \"before\": {\"label\": \"Before\", \"code\": true,"
          + " \"lines\": [\"static int one() { return 1; }\"]}, \"after\": {\"label\": \"After\","
          + " \"code\": false, \"lines\": [\"Fine.\"]}, \"verdict\": \"V\", \"post\": \"X\","
          + " \"preview\": \"\"}";

  private static TipWriter writer(final Chat chat) {
    return new TipWriter(chat, "writer", "checker", new CodeCheck());
  }

  @Test
  void aPosterIsWrittenByOneModelAndReadByAnotherAsACheck() {
    final Chat chat =
        new Chat("Here it is:\n```json\n" + GOOD + "\n```", OK + ", all of it correct.");
    final TipWriter.Written written = writer(chat).write(Samples.topic(), List.of());
    assertThat(written.problem()).isEmpty();
    assertThat(written.content()).isNotNull();
    assertThat(written.content().headline()).isEqualTo("H");
    assertThat(chat.asked).hasSize(2);
    assertThat(chat.asked.get(0).model()).isEqualTo("writer");
    assertThat(chat.asked.get(0).userPrompt()).contains("Topic: A one. The point: The point.");
    assertThat(chat.asked.get(1).model()).isEqualTo("checker");
    assertThat(chat.asked.get(1).userPrompt()).contains("\"headline\" : \"H\"");
  }

  @Test
  void aVetoedPostersReasonsAreToldToTheWriter() {
    final Chat chat = new Chat(GOOD, OK);
    writer(chat).write(Samples.topic(), List.of("dull", "cluttered"));
    assertThat(chat.asked.get(0).userPrompt())
        .contains("saying: dull; cluttered. Make this one different.");
  }

  @Test
  void aReviewerWhoFindsAMistakeSendsTheWriterBackWithWhatWasFound() {
    final Chat chat = new Chat(GOOD, "The verdict is wrong.", GOOD, "OK");
    final TipWriter.Written written = writer(chat).write(Samples.topic(), List.of());
    assertThat(written.content()).isNotNull();
    assertThat(chat.asked.get(2).userPrompt())
        .contains("An earlier try was refused: a reviewer found: The verdict is wrong.");
  }

  @Test
  void codeThatDoesNotCompileIsRefused() {
    final String broken = GOOD.replace("return 1;", "return \\\"x\\\";");
    final Chat chat = new Chat(broken, GOOD, OK);
    assertThat(writer(chat).write(Samples.topic(), List.of()).content()).isNotNull();
    assertThat(chat.asked.get(1).userPrompt())
        .contains("the code of \"Before\" does not compile: line 1: ");
  }

  @Test
  void aPreviewTipIsCompiledWithPreviewsOn() {
    final String preview =
        GOOD.replace("static int one() { return 1; }", "static void main() { }")
            .replace("\"preview\": \"\"", "\"preview\": \"Java 25\"");
    final TipWriter.Written written =
        writer(new Chat(preview, OK)).write(Samples.topic(), List.of());
    assertThat(written.content()).isNotNull();
    assertThat(written.content().preview()).isEqualTo("Java 25");
  }

  @Test
  void aPanelThatIsNotCodeIsNotCompiled() {
    final String text =
        GOOD.replace("\"code\": true", "\"code\": false")
            .replace("static int one() { return 1; }", "not java");
    assertThat(writer(new Chat(text, OK)).write(Samples.topic(), List.of()).content()).isNotNull();
  }

  @Test
  void aSpringTipsCodeIsNotCompiledAndTheNoteSaysSo() {
    final Topic spring = new Topic("s", "S", "p", "spring", 2, "before-after");
    final String annotated =
        GOOD.replace("static int one() { return 1; }", "@Transactional void save() { }");
    final Chat chat = new Chat(annotated, OK);
    final TipWriter.Written written = writer(chat).write(spring, List.of());
    assertThat(written.content()).isNotNull();
    assertThat(written.problem()).isEqualTo("Spring code is not compiled");
    assertThat(chat.asked.get(0).userPrompt())
        .contains("Spring's jars are not on the compile path");
  }

  @Test
  void anExplainerIsAskedForAnExampleAndNotesAndKeepsItsTemplate() {
    final Topic feature = new Topic("f", "F", "The point.", "core", 1, Content.EXPLAINER);
    final Chat chat = new Chat(GOOD, OK);
    final TipWriter.Written written = writer(chat).write(feature, List.of());
    assertThat(written.content().template()).isEqualTo(Content.EXPLAINER);
    assertThat(chat.asked.get(0).userPrompt())
        .contains("explains a feature")
        .contains("\"label\": \"Example\"")
        .contains("when to use it");
    final TipWriter.Written compared = writer(new Chat(GOOD, OK)).write(Samples.topic(), List.of());
    assertThat(compared.content().template()).isEqualTo(Content.BEFORE_AFTER);
  }

  @Test
  void aTipWithNoCodeHasNothingToNote() {
    final String text = GOOD.replace("\"code\": true", "\"code\": false");
    assertThat(writer(new Chat(text, OK)).write(Samples.topic(), List.of()).problem()).isEmpty();
  }

  @Test
  void withoutACompilerTheCodeIsNotCheckedAndTheTipSaysSo() {
    final TipWriter noCompiler =
        new TipWriter(new Chat(GOOD, OK), "writer", "checker", new CodeCheck(null));
    assertThat(noCompiler.write(Samples.topic(), List.of()).problem()).contains("no Java compiler");
  }

  @Test
  void aReplyThatIsNotThePosterIsRefusedAndAskedAgain() {
    final Chat chat =
        new Chat("no json here", "{ not json }", "x", "y", "{\"headline\": 3}", GOOD, OK);
    // Five tries, all refused: the sixth reply is not read. The fifth has no point.
    final TipWriter.Written written = writer(chat).write(Samples.topic(), List.of());
    assertThat(written.content()).isNull();
    assertThat(written.problem())
        .isEqualTo("no try passed its checks; the last was refused: the answer has no point");
    assertThat(chat.asked).hasSize(TipWriter.ATTEMPTS).hasSize(5);
    assertThat(chat.asked.get(0).userPrompt()).doesNotContain("refused");
    assertThat(chat.asked.get(1).userPrompt())
        .contains("An earlier try was refused: the answer was not a JSON object.\n");
    // Every refusal so far is told, in order, not the last alone.
    assertThat(chat.asked.get(2).userPrompt())
        .contains(
            "refused: the answer was not a JSON object; then: the answer was not the JSON the"
                + " poster needs.\n");
  }

  @Test
  void aReplyWithPiecesMissingIsRefusedForWhatIsMissing() {
    final String noHeadline = GOOD.replace("\"headline\": \"H\", ", "");
    final String noLabel = GOOD.replace("\"label\": \"Before\", ", "");
    final String linesNotAList = GOOD.replace("\"lines\": [\"Fine.\"]", "\"lines\": \"Fine.\"");
    final Chat chat = new Chat(noHeadline, noLabel, linesNotAList, "x", "y");
    assertThat(writer(chat).write(Samples.topic(), List.of()).content()).isNull();
    assertThat(chat.asked.get(1).userPrompt()).contains("refused: the answer has no headline.");
    assertThat(chat.asked.get(2).userPrompt())
        .contains("refused: the answer has no headline; then: the answer has no before panel.");
  }

  @Test
  void aReplyWithoutAPreviewMarkerHasABlankOne() {
    final TipWriter.Written written =
        writer(new Chat(GOOD.replace(", \"preview\": \"\"", ""), OK))
            .write(Samples.topic(), List.of());
    assertThat(written.content().preview()).isEmpty();
  }

  @Test
  void braceslessOrBackwardsBracesAreNotAnObject() {
    final Chat chat = new Chat("} then {", "}{", "x", "x", "x");
    assertThat(writer(chat).write(Samples.topic(), List.of()).problem())
        .contains("not a JSON object");
  }

  @Test
  void aShapeThatDoesNotFitThePosterIsRefused() {
    final String longLine = "x".repeat(TipWriter.MAX_CODE_LINE + 1);
    final List<String> cases =
        List.of(
            GOOD.replace("\"H\"", "\"" + "h".repeat(TipWriter.MAX_HEADLINE + 1) + "\""),
            GOOD.replace("\"headline\": \"H\"", "\"headline\": \" \""),
            GOOD.replace("\"Before\"", "\"" + "b".repeat(TipWriter.MAX_LABEL + 1) + "\""),
            GOOD.replace("\"lines\": [\"Fine.\"]", "\"lines\": []"),
            GOOD.replace(
                "\"lines\": [\"Fine.\"]",
                "\"lines\": [" + "\"a\",".repeat(TipWriter.MAX_LINES) + "\"a\"]"),
            GOOD.replace("static int one() { return 1; }", longLine),
            GOOD.replace(
                "\"static int one() { return 1; }\"",
                "\"int a;\",".repeat(TipWriter.MAX_ROWS) + "\"int b;\""),
            GOOD.replace("Fine.", "y".repeat(TipWriter.MAX_TEXT_LINE + 1)),
            GOOD.replace(
                "\"preview\": \"\"",
                "\"preview\": \"" + "p".repeat(TipWriter.MAX_PREVIEW + 1) + "\""));
    final List<String> why =
        List.of(
            "the headline is over 70 characters",
            "the headline is empty",
            "the label is over 20 characters",
            "the panel \"After\" has no lines",
            "the panel \"After\" has 13 lines, at most 12",
            "a line of \"Before\" is over 90 characters: break it into shorter lines ("
                + longLine
                + ")",
            "the code of \"Before\" takes 19 rows on the poster, and 18 fit (a line takes a row for"
                + " every 66 characters): show less",
            "a line of \"After\" is over 160 characters",
            "the preview is over 12 characters");
    for (int i = 0; i < cases.size(); i++) {
      final Chat chat = new Chat(cases.get(i), GOOD, OK);
      assertThat(writer(chat).write(Samples.topic(), List.of()).content())
          .as(why.get(i))
          .isNotNull();
      assertThat(chat.asked.get(1).userPrompt())
          .as(why.get(i))
          .contains("refused: " + why.get(i) + ".");
    }
  }

  private static Content panels(final int code, final int sentences) {
    final Content c = Samples.content();
    return new Content(
        c.headline(),
        c.point(),
        new Content.Panel("Before", true, Collections.nCopies(code, "int a;")),
        new Content.Panel("After", false, Collections.nCopies(sentences, "Fine.")),
        c.verdict(),
        c.post(),
        "");
  }

  @Test
  void panelsThatTogetherNeedTypeTooSmallToReadAreRefused() {
    // Each panel is within its own limit; together they are refused below the readable size.
    Content readable = null;
    Content small = null;
    for (int code = 1; code <= TipWriter.MAX_ROWS; code++) {
      for (int sentences = 1; sentences <= TipWriter.MAX_LINES; sentences++) {
        final Content c = panels(code, sentences);
        final int size = Poster.typeSize(c.before(), c.after());
        if (size == Poster.READABLE) readable = c;
        if (size == Poster.READABLE - 1) small = c;
      }
    }
    assertThat(readable).as("panels set in exactly the readable size").isNotNull();
    assertThat(small).as("panels set in a size under the readable one").isNotNull();
    assertThat(TipWriter.shape(readable)).isEmpty();
    assertThat(TipWriter.shape(small))
        .isEqualTo(
            "the two panels together hold too much for the poster: its type would be "
                + (Poster.READABLE - 1)
                + " points, and it takes "
                + Poster.READABLE
                + " to read: show less in them");
    assertThat(TipWriter.shape(panels(1, 1))).isEmpty();
  }

  @Test
  void theOtherLimitsAreEnforcedToo() {
    for (final String field : List.of("point", "verdict", "post")) {
      final String cut =
          GOOD.replaceFirst(
              "\"" + field + "\": \"[^\"]*\"", "\"" + field + "\": \"" + "z".repeat(2000) + "\"");
      final Chat chat = new Chat(cut, GOOD, OK);
      assertThat(writer(chat).write(Samples.topic(), List.of()).content()).isNotNull();
      assertThat(chat.asked.get(1).userPrompt()).contains("the " + field + " is over");
    }
  }

  @Test
  void whenAModelCantBeAskedThereIsNoPoster() {
    final TipWriter.Written written =
        writer(new Chat(new CloudChatException("down", null))).write(Samples.topic(), List.of());
    assertThat(written.content()).isNull();
    assertThat(written.problem()).isEqualTo("a model could not be asked: down");
  }

  private static String poster(final boolean beforeCode, final boolean afterCode) {
    return "{\"headline\": \"H\", \"point\": \"P\", \"before\": {\"label\": \"Before\","
        + " \"code\": "
        + beforeCode
        + ", \"lines\": [\"static int one() { return 1; }\"]}, \"after\": {\"label\":"
        + " \"After\", \"code\": "
        + afterCode
        + ", \"lines\": [\"static int two() { return 2; }\"]}, \"verdict\": \"V\","
        + " \"post\": \"X\", \"preview\": \"\"}";
  }

  private static String noteFor(final String area, final CodeCheck code, final String reply) {
    final Topic topic = new Topic("t", "T", "P.", area, 1, Content.BEFORE_AFTER);
    return new TipWriter(new Chat(reply, OK), "writer", "checker", code)
        .write(topic, List.of())
        .problem();
  }

  @Test
  void theNoteNamesWhatWasNotCompiledWhicheverPanelHoldsTheCode() {
    final CodeCheck none = new CodeCheck(null);
    for (final boolean[] panels : new boolean[][] {{true, false}, {false, true}, {true, true}}) {
      final String reply = poster(panels[0], panels[1]);
      assertThat(noteFor("spring", new CodeCheck(), reply))
          .isEqualTo("Spring code is not compiled");
      assertThat(noteFor("core", none, reply)).contains("no Java compiler");
    }
    assertThat(noteFor("spring", new CodeCheck(), poster(false, false))).isEmpty();
    assertThat(noteFor("core", none, poster(false, false))).isEmpty();
    assertThat(noteFor("core", new CodeCheck(), poster(true, true))).isEmpty();
  }

  @Test
  void theCompilerIsToldWhetherTheTipUsesAPreviewFeature() {
    final List<Boolean> flags = new ArrayList<>();
    final CodeCheck spy =
        new CodeCheck() {
          @Override
          public Optional<String> problem(final List<String> lines, final boolean preview) {
            flags.add(preview);
            return Optional.empty();
          }
        };
    noteFor("core", spy, poster(true, false));
    noteFor(
        "core", spy, poster(true, false).replace("\"preview\": \"\"", "\"preview\": \"Java 25\""));
    assertThat(flags).containsExactly(false, true);
  }

  @Test
  void aSecondTryIsToldWhyTheFirstWasRefusedAndAFirstIsNot() {
    final Chat chat = new Chat("no json at all", GOOD, OK);
    writer(chat).write(Samples.topic(), List.of());
    assertThat(chat.asked.get(0).userPrompt()).doesNotContain("An earlier try was refused");
    assertThat(chat.asked.get(1).userPrompt())
        .contains("An earlier try was refused: the answer was not a JSON object.");
  }

  @Test
  void earlierPosterVetoesAreInThePromptOnlyWhenThereAreSome() {
    final Chat none = new Chat(GOOD, OK);
    writer(none).write(Samples.topic(), List.of());
    assertThat(none.asked.get(0).userPrompt()).doesNotContain("vetoed");
    final Chat some = new Chat(GOOD, OK);
    writer(some).write(Samples.topic(), List.of("too wordy", "dull"));
    assertThat(some.asked.get(0).userPrompt())
        .contains("The user vetoed earlier posters of this tip, saying: too wordy; dull.");
  }

  @Test
  void aComparingTipAndAnExplainerAreAskedForDifferentPosters() {
    final Chat comparing = new Chat(GOOD, OK);
    writer(comparing).write(Samples.topic(), List.of());
    assertThat(comparing.asked.get(0).userPrompt())
        .contains("before-and-after poster")
        .contains("\"label\": \"Before\" or \"After\"")
        .doesNotContain("explains a feature")
        .doesNotContain("How it works")
        .doesNotContain("Spring's jars");
    final Chat explainer = new Chat(GOOD, OK);
    writer(explainer).write(new Topic("f", "F", "P.", "core", 1, Content.EXPLAINER), List.of());
    assertThat(explainer.asked.get(0).userPrompt())
        .contains("explains a feature")
        .contains("How it works")
        .doesNotContain("before-and-after poster");
  }

  @Test
  void aReplyMissingAPanelsLabelOrItsLinesIsRefusedNamingThePanel() {
    final String noLabel = GOOD.replace("\"label\": \"Before\", ", "");
    assertThatThrownBy(() -> TipWriter.parse(noLabel)).hasMessageContaining("before panel");
    final String noLines = GOOD.replace("\"lines\": [\"Fine.\"]", "\"lines\": \"Fine.\"");
    assertThatThrownBy(() -> TipWriter.parse(noLines)).hasMessageContaining("after panel");
  }

  private static Content shaped(
      final String headline, final Content.Panel before, final Content.Panel after) {
    return new Content(headline, "P", before, after, "V", "X", "");
  }

  private static Content.Panel panelOf(final boolean code, final String... lines) {
    return new Content.Panel("L", code, List.of(lines));
  }

  @Test
  void theLimitsOfAPosterAreInclusive() {
    final Content.Panel fine = panelOf(false, "ok");
    assertThat(TipWriter.shape(shaped("h".repeat(TipWriter.MAX_HEADLINE), fine, fine))).isEmpty();
    assertThat(TipWriter.shape(shaped("h".repeat(TipWriter.MAX_HEADLINE + 1), fine, fine)))
        .contains("headline is over " + TipWriter.MAX_HEADLINE);
    final String[] most = Collections.nCopies(TipWriter.MAX_LINES, "ok").toArray(String[]::new);
    assertThat(TipWriter.shape(shaped("h", panelOf(false, most), fine))).isEmpty();
    final String[] over = Collections.nCopies(TipWriter.MAX_LINES + 1, "ok").toArray(String[]::new);
    assertThat(TipWriter.shape(shaped("h", panelOf(false, over), fine))).contains("has 13 lines");
    // Code is measured in rows of the poster, not in lines: more short lines than sentences fit.
    final String[] rows = Collections.nCopies(TipWriter.MAX_ROWS, "ok").toArray(String[]::new);
    assertThat(TipWriter.shape(shaped("h", panelOf(true, rows), fine))).isEmpty();
    final String[] tall = Collections.nCopies(TipWriter.MAX_ROWS + 1, "ok").toArray(String[]::new);
    assertThat(TipWriter.shape(shaped("h", panelOf(true, tall), fine))).contains("takes 19 rows");
    assertThat(TipWriter.shape(shaped("h", panelOf(false, tall), fine))).contains("19 lines");
  }

  @Test
  void aLineOfCodeTakesARowForEverySixtyCharacters() {
    final String row = "x".repeat(TipWriter.ROW);
    assertThat(TipWriter.rows(List.of(""))).isEqualTo(1);
    assertThat(TipWriter.rows(List.of("x", row))).isEqualTo(2);
    assertThat(TipWriter.rows(List.of(row + "x"))).isEqualTo(2);
    assertThat(TipWriter.rows(List.of(row + row, row + row + "x"))).isEqualTo(5);
    // Nine wrapped lines fill the panel, and a tenth is too much.
    final String[] wrapped = Collections.nCopies(9, row + "x").toArray(String[]::new);
    assertThat(TipWriter.shape(shaped("h", panelOf(true, wrapped), panelOf(false, "ok"))))
        .isEmpty();
    final String[] more = Collections.nCopies(10, row + "x").toArray(String[]::new);
    assertThat(TipWriter.shape(shaped("h", panelOf(true, more), panelOf(false, "ok"))))
        .contains("takes 20 rows");
  }

  @Test
  void aTopicsNoteIsToldToTheWriterAndTheReviewerAndNoNoteIsNoLine() {
    final Topic noted = new Topic("x", "X", "P.", "core", 1, Content.BEFORE_AFTER, "Use Arena.");
    final Chat chat = new Chat(GOOD, OK);
    writer(chat).write(noted, List.of());
    final String facts =
        "Facts to keep to, which are right even where you remember otherwise: Use Arena.\n";
    assertThat(chat.asked.get(0).userPrompt())
        .contains("(area: core).\n" + facts + "- \"headline\"");
    assertThat(chat.asked.get(1).userPrompt()).startsWith("Topic: X\n" + facts + "Read every");
    final Topic blank = new Topic("x", "X", "P.", "core", 1, Content.BEFORE_AFTER, " ");
    final Chat plain = new Chat(GOOD, OK);
    writer(plain).write(blank, List.of());
    assertThat(plain.asked.get(0).userPrompt())
        .contains("(area: core).\n- \"headline\"")
        .doesNotContain("Facts to keep");
    assertThat(plain.asked.get(1).userPrompt()).startsWith("Topic: X\nRead every");
  }

  @Test
  void thePromptNamesTheImportedPackagesAndTheRoomForCode() {
    final Chat chat = new Chat(GOOD, OK);
    writer(chat).write(Samples.topic(), List.of());
    assertThat(chat.asked.getFirst().userPrompt())
        .contains("java.util, java.util.function, ")
        .contains("java.lang.foreign, java.lang.invoke.\n")
        .contains("up to " + TipWriter.ASK_MOST_LINES + " when");
  }

  @Test
  void aTypeOfAnImportedPackageLosesItsPackage() {
    assertThat(
            TipWriter.shortNames(
                "java.util.function.Supplier<java.util.ArrayList<String>> ctor ="
                    + " java.util.ArrayList::new;"))
        .isEqualTo("Supplier<ArrayList<String>> ctor = ArrayList::new;");
    assertThat(TipWriter.shortNames("java.util.concurrent.atomic.AtomicInteger n;"))
        .isEqualTo("AtomicInteger n;");
    assertThat(TipWriter.shortNames("java.lang.ScopedValue<java.lang.String> USER;"))
        .isEqualTo("ScopedValue<String> USER;");
    assertThat(TipWriter.shortNames("java.lang.foreign.Arena a = java.util.Map.Entry.class;"))
        .isEqualTo("Arena a = Map.Entry.class;");
  }

  @Test
  void otherPackagesStringsAndLookalikesKeepTheirNames() {
    for (final String same :
        List.of(
            "java.io.File f;",
            "java.util.zip.CRC32 c;",
            "String s = \"java.util.List\" + x;",
            "String s = \"a \\\" java.util.List\";",
            "myjava.util.List l;",
            "javaxutil.List l;",
            "var p = java.util.x;")) {
      assertThat(TipWriter.shortNames(same)).isEqualTo(same);
    }
    assertThat(TipWriter.shortNames("String s = \"$1 java.util.List\"; java.util.List<String> l;"))
        .isEqualTo("String s = \"$1 java.util.List\"; List<String> l;");
  }

  @Test
  void onlyCodeIsShortenedAndNeverWhatAProgramPrints() {
    final Content.Panel code =
        new Content.Panel("Code", true, List.of("java.util.List<String> l;"));
    final Content.Panel text = new Content.Panel("Notes", false, List.of("Use java.util.List."));
    final Content compared = TipWriter.shortNames(shaped("h", text, code));
    assertThat(compared.before()).isEqualTo(text);
    assertThat(compared.after().lines()).containsExactly("List<String> l;");
    assertThat(compared.after().label()).isEqualTo("Code");
    assertThat(compared.after().code()).isTrue();
    final Content printed =
        TipWriter.shortNames(shaped("h", code, code).withTemplate(Content.CODE_OUTPUT));
    assertThat(printed.before().lines()).containsExactly("List<String> l;");
    assertThat(printed.after()).isEqualTo(code);
    assertThat(printed.template()).isEqualTo(Content.CODE_OUTPUT);
    final Content whole = TipWriter.shortNames(Samples.content("Java 25").withProof(List.of("x")));
    assertThat(whole).isEqualTo(Samples.content("Java 25").withProof(List.of("x")));
  }

  @Test
  void aLineTooLongOnlyForItsPackagesIsShortenedAndNotRefused() {
    final String full =
        "static java.util.function.Supplier<java.util.ArrayList<String>> f4 ="
            + " () -> new java.util.ArrayList<>();";
    assertThat(full.length()).isGreaterThan(TipWriter.MAX_CODE_LINE);
    final Chat chat = new Chat(GOOD.replace("static int one() { return 1; }", full), OK);
    final TipWriter.Written written = writer(chat).write(Samples.topic(), List.of());
    assertThat(written.problem()).isEmpty();
    assertThat(written.content().before().lines())
        .containsExactly("static Supplier<ArrayList<String>> f4 = () -> new ArrayList<>();");
    assertThat(chat.asked.get(1).userPrompt()).doesNotContain("java.util");
  }

  @Test
  void thePromptAsksForShortNames() {
    final Chat chat = new Chat(GOOD, OK);
    writer(chat).write(Samples.topic(), List.of());
    assertThat(chat.asked.getFirst().userPrompt())
        .contains("(Supplier, never java.util.function.Supplier)");
  }

  @Test
  void theLimitsOfALineAreInclusive() {
    final Content.Panel fine = panelOf(false, "ok");
    assertThat(
            TipWriter.shape(shaped("h", panelOf(true, "x".repeat(TipWriter.MAX_CODE_LINE)), fine)))
        .isEmpty();
    assertThat(
            TipWriter.shape(
                shaped("h", panelOf(true, "x".repeat(TipWriter.MAX_CODE_LINE + 1)), fine)))
        .endsWith(
            "over "
                + TipWriter.MAX_CODE_LINE
                + " characters: break it into shorter lines ("
                + "x".repeat(TipWriter.MAX_CODE_LINE + 1)
                + ")");
    assertThat(
            TipWriter.shape(shaped("h", fine, panelOf(false, "x".repeat(TipWriter.MAX_TEXT_LINE)))))
        .isEmpty();
    assertThat(
            TipWriter.shape(
                shaped("h", fine, panelOf(false, "x".repeat(TipWriter.MAX_TEXT_LINE + 1)))))
        .endsWith("over " + TipWriter.MAX_TEXT_LINE + " characters");
  }

  @Test
  void aPostWithBackslashNInsteadOfLineBreaksAndOddSpacesIsMended() {
    final String reply =
        "{\"headline\":\"Java\u202f11\\u0020tips\",\"point\":\"a\u00a0b\u2009c\","
            + "\"before\":{\"label\":\"B\",\"lines\":[\"print(\\\"x\\\\n\\\");\",\"a\u00a0b\"]},"
            + "\"after\":{\"label\":\"A\u2011\u2010x\",\"lines\":[\"y\"]},"
            + "\"verdict\":\"v\\\\nw\",\"post\":\"one\\\\n\\\\ntwo\\\\nthree\u2011four\"}";
    final Content c = TipWriter.parse(reply);
    assertThat(c.headline()).isEqualTo("Java 11 tips");
    assertThat(c.point()).isEqualTo("a b c");
    assertThat(c.post()).isEqualTo("one\n\ntwo\nthree-four");
    // A program's own backslash-n is code, not a line break.
    assertThat(c.before().lines()).containsExactly("print(\"x\\n\");", "a b");
    assertThat(c.verdict()).isEqualTo("v\\nw");
    assertThat(c.after().label()).isEqualTo("A--x");
  }

  @Test
  void textInsideBoxesIsMendedToo() {
    final String reply =
        "{\"headline\":\"h\",\"point\":\"p\",\"verdict\":\"v\",\"post\":\"q\","
            + "\"items\":[{\"label\":\"A\u202fB\",\"note\":\"n\u2011m\",\"depth\":0}]}";
    final Content c = TipWriter.parse(reply, Content.FLOW);
    assertThat(c.items().getFirst().label()).isEqualTo("A B");
    assertThat(c.items().getFirst().note()).isEqualTo("n-m");
  }
}
