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

import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The code-and-output, flow and hierarchy posters: what they ask for, check and refuse. */
class TemplatesTest {

  private static final Topic OUTPUT = new Topic("o", "O", "P.", "core", 1, Content.CODE_OUTPUT);
  private static final Topic FLOW = new Topic("f", "F", "P.", "core", 1, Content.FLOW);
  private static final Topic TREE = new Topic("t", "T", "P.", "core", 1, Content.HIERARCHY);

  private static final String MAIN =
      "static void main(String[] a) { System.out.println(\\\"hi\\\"); System.out.println(2 + 3); }";

  private static String output(final String code, final String printed) {
    return "{\"headline\": \"H\", \"point\": \"P\", \"before\": {\"label\": \"Code\", \"code\": true,"
        + " \"lines\": [\""
        + code
        + "\"]}, \"after\": {\"label\": \"Output\", \"code\": true, \"lines\": ["
        + printed
        + "]}, \"verdict\": \"V\", \"post\": \"X\", \"preview\": \"\"}";
  }

  private static String items(final String items) {
    return "{\"headline\": \"H\", \"point\": \"P\", \"items\": ["
        + items
        + "], \"verdict\": \"V\", \"post\": \"X\"}";
  }

  private static String item(final String label, final int depth) {
    return "{\"label\": \"" + label + "\", \"note\": \"n\", \"depth\": " + depth + "}";
  }

  private static final String THREE_STEPS =
      items(String.join(",", item("A", 0), item("B", 0), item("C", 0)));

  private static final String TREE_REPLY =
      items(String.join(",", item("R", 0), item("X", 1), item("Y", 2), item("Z", 1)));

  private static TipWriter writer(final TipWriterTest.Chat chat) {
    return new TipWriter(chat, "writer", "checker", new CodeCheck());
  }

  @Test
  void aProgramThatPrintsWhatThePosterSaysIsAccepted() {
    final var chat = new TipWriterTest.Chat(output(MAIN, "\"hi\", \"5\""), "OK");
    final TipWriter.Written written = writer(chat).write(OUTPUT, List.of());
    assertThat(written.content()).isNotNull();
    assertThat(written.content().template()).isEqualTo(Content.CODE_OUTPUT);
    assertThat(chat.asked.get(0).userPrompt())
        .contains("what it prints")
        .contains("is run for real")
        .contains("JSON: {\"headline\"")
        .contains("\"before\"");
  }

  @Test
  void aProgramThatPrintsSomethingElseIsRefusedWithWhatItPrinted() {
    final var chat =
        new TipWriterTest.Chat(output(MAIN, "\"hi\", \"6\""), output(MAIN, "\"hi\", \"5\""), "OK");
    assertThat(writer(chat).write(OUTPUT, List.of()).content()).isNotNull();
    assertThat(chat.asked.get(1).userPrompt())
        .contains("the program prints hi / 5 when run, but the output panel says hi / 6");
  }

  @Test
  void trailingSpacesAndEmptyLinesOfOutputAreNotADifference() {
    final var chat = new TipWriterTest.Chat(output(MAIN, "\"hi  \", \"5\", \"\""), "OK");
    assertThat(writer(chat).write(OUTPUT, List.of()).content()).isNotNull();
  }

  @Test
  void aProgramThatFailsOrIsNotAllowedToRunIsRefusedForThat() {
    final String throwing = "static void main(String[] a) { throw new IllegalStateException(); }";
    final var chat =
        new TipWriterTest.Chat(
            output(throwing, "\"x\""),
            output("static void main(String[] a) { System.exit(0); }", "\"x\""),
            output(MAIN, "\"hi\", \"5\""),
            "OK");
    assertThat(writer(chat).write(OUTPUT, List.of()).content()).isNotNull();
    assertThat(chat.asked.get(1).userPrompt())
        .contains("the program could not be run: the code failed when run: Exception in thread");
    assertThat(chat.asked.get(2).userPrompt())
        .contains("the code of \"Code\" is not allowed: the code uses System.exit");
  }

  @Test
  void theOutputPanelIsNotCompiledButTheProgramIs() {
    final var accepted = new TipWriterTest.Chat(output(MAIN, "\"hi\", \"5\""), "OK");
    assertThat(writer(accepted).write(OUTPUT, List.of()).content()).isNotNull();
    final var chat =
        new TipWriterTest.Chat(
            output("static int x() { return \\\"s\\\"; }", "\"hi\""),
            output(MAIN, "\"hi\", \"5\""),
            "OK");
    assertThat(writer(chat).write(OUTPUT, List.of()).content()).isNotNull();
    assertThat(chat.asked.get(1).userPrompt())
        .contains("the code of \"Code\" does not compile: line 1: ");
  }

  @Test
  void bothPanelsOfAComparingPosterAreCompiled() {
    final String good =
        "{\"headline\": \"H\", \"point\": \"P\", \"before\": {\"label\": \"Before\", \"code\": true,"
            + " \"lines\": [\"static int one() { return 1; }\"]}, \"after\": {\"label\": \"After\","
            + " \"code\": true, \"lines\": [\"static int two() { return AFTER; }\"]},"
            + " \"verdict\": \"V\", \"post\": \"X\", \"preview\": \"\"}";
    final var chat =
        new TipWriterTest.Chat(
            good.replace("AFTER", "\\\"x\\\""), good.replace("AFTER", "2"), "OK");
    assertThat(writer(chat).write(Samples.topic(), List.of()).content()).isNotNull();
    assertThat(chat.asked.get(1).userPrompt())
        .contains("the code of \"After\" does not compile: line 1: ");
  }

  private static final String LAZY_MAIN =
      "static final LazyConstant<String> X = LazyConstant.of(() -> \\\"lazy\\\");\", \"static void main(String[] a)"
          + " { System.out.println(X.get()); }";

  @Test
  void aPreviewProgramIsRunWithPreviewsOnAndRefusedWithoutThem() {
    final String lazy =
        output(LAZY_MAIN, "\"lazy\"").replace("\"preview\": \"\"", "\"preview\": \"Java 27\"");
    final var on = new TipWriterTest.Chat(lazy, "OK");
    assertThat(writer(on).write(OUTPUT, List.of()).content()).isNotNull();
    final var off = new TipWriterTest.Chat(output(LAZY_MAIN, "\"lazy\""), lazy, "OK");
    assertThat(writer(off).write(OUTPUT, List.of()).content()).isNotNull();
    assertThat(off.asked.get(1).userPrompt()).contains("does not compile");
  }

  private static final String BLANKS =
      "static void main(String[] a) {\", \"System.out.println(\\\"a\\\"); System.out.println();\", \"System.out.println(\\\"b\\\");"
          + " System.out.println(); System.out.println(); }";

  @Test
  void blankLinesInTheMiddleOfOutputCountButTrailingOnesDoNot() {
    final var ok = new TipWriterTest.Chat(output(BLANKS, "\"a\", \"\", \"b\""), "OK");
    assertThat(writer(ok).write(OUTPUT, List.of()).content()).isNotNull();
    final var chat =
        new TipWriterTest.Chat(
            output(BLANKS, "\"a\", \"b\""), output(BLANKS, "\"a\", \"\", \"b\", \"\""), "OK");
    assertThat(writer(chat).write(OUTPUT, List.of()).content()).isNotNull();
    assertThat(chat.asked.get(1).userPrompt()).contains("the program prints a /  / b when run");
  }

  @Test
  void aProgramThatPrintsNothingMatchesAnEmptyOutputPanel() {
    final var chat =
        new TipWriterTest.Chat(output("static void main(String[] a) { }", "\"\""), "OK");
    assertThat(writer(chat).write(OUTPUT, List.of()).content()).isNotNull();
  }

  @Test
  void theOneArgumentParseReadsAPosterOfPanels() {
    final Content content = TipWriter.parse(output(MAIN, "\"hi\""));
    assertThat(content.headline()).isEqualTo("H");
    assertThat(content.template()).isEqualTo(Content.BEFORE_AFTER);
    assertThat(content.before().label()).isEqualTo("Code");
  }

  @Test
  void withoutACompilerTheOutputIsNotChecked() {
    final var chat = new TipWriterTest.Chat(output(MAIN, "\"anything\""), "OK");
    final TipWriter writer = new TipWriter(chat, "w", "c", new CodeCheck(null));
    final TipWriter.Written written = writer.write(OUTPUT, List.of());
    assertThat(written.content()).isNotNull();
    assertThat(written.problem()).contains("no Java compiler");
  }

  @Test
  void aFlowIsAskedForStepsAndNotPanels() {
    final var chat = new TipWriterTest.Chat(THREE_STEPS, "OK");
    final Content content = writer(chat).write(FLOW, List.of()).content();
    assertThat(content).isNotNull();
    assertThat(content.items()).extracting(Content.Item::label).containsExactly("A", "B", "C");
    assertThat(content.before().lines()).isEmpty();
    assertThat(content.diagram()).isTrue();
    assertThat(chat.asked.get(0).userPrompt())
        .contains("a flow: steps in a row")
        .contains("\"items\"")
        .doesNotContain("\"before\"");
  }

  @Test
  void aHierarchyIsAskedForATreeInOutlineOrder() {
    final var chat = new TipWriterTest.Chat(TREE_REPLY, "OK");
    final Content content = writer(chat).write(TREE, List.of()).content();
    assertThat(content).isNotNull();
    assertThat(content.items()).extracting(Content.Item::depth).containsExactly(0, 1, 2, 1);
    assertThat(chat.asked.get(0).userPrompt())
        .contains("type hierarchy")
        .doesNotContain("\"before\"")
        .contains("\"items\"")
        .contains("8 leaves")
        .contains("at most 3");
  }

  @Test
  void aReplyWithoutItemsIsRefusedForThem() {
    final String none = items("").replace("\"items\": []", "\"things\": []");
    assertThatThrownBy(() -> TipWriter.parse(none, Content.FLOW)).hasMessageContaining("no items");
    assertThat(TipWriter.parse(items(""), Content.FLOW).items()).isEmpty();
  }

  private static Content flow(final String template, final Content.Item... items) {
    return new Content("H", "P", null, null, "V", "X", "", template, List.of(items));
  }

  private static Content.Item box(final String label, final String note, final int depth) {
    return new Content.Item(label, note, depth);
  }

  @Test
  void theBoxesOfAFlowAreCountedAndLimited() {
    final Content.Item ok = box("A", "n", 0);
    assertThat(TipWriter.shape(flow(Content.FLOW, ok, ok, ok))).isEmpty();
    assertThat(TipWriter.shape(flow(Content.FLOW, ok, ok, ok, ok, ok))).isEmpty();
    assertThat(TipWriter.shape(flow(Content.FLOW, ok, ok)))
        .isEqualTo("there are 2 boxes, and the poster needs 3 to 5");
    assertThat(TipWriter.shape(flow(Content.FLOW, ok, ok, ok, ok, ok, ok)))
        .isEqualTo("there are 6 boxes, and the poster needs 3 to 5");
  }

  @Test
  void aBoxLabelAndNoteHaveLimits() {
    final Content.Item ok = box("A", "n", 0);
    final String longest = "l".repeat(TipWriter.MAX_BOX_LABEL);
    assertThat(TipWriter.shape(flow(Content.FLOW, ok, ok, box(longest, "n", 0)))).isEmpty();
    assertThat(TipWriter.shape(flow(Content.FLOW, ok, ok, box(longest + "l", "n", 0))))
        .contains("is over " + TipWriter.MAX_BOX_LABEL + " characters");
    assertThat(TipWriter.shape(flow(Content.FLOW, ok, ok, box(" ", "n", 0))))
        .isEqualTo("a box has no label");
    final String note = "n".repeat(TipWriter.MAX_BOX_NOTE);
    assertThat(TipWriter.shape(flow(Content.FLOW, ok, ok, box("B", note, 0)))).isEmpty();
    assertThat(TipWriter.shape(flow(Content.FLOW, ok, ok, box("B", note + "n", 0))))
        .isEqualTo("the note of \"B\" is over " + TipWriter.MAX_BOX_NOTE + " characters");
  }

  private static String tree(final int... depths) {
    final Content.Item[] items = new Content.Item[depths.length];
    for (int i = 0; i < depths.length; i++) items[i] = box("B" + i, "", depths[i]);
    return TipWriter.shape(flow(Content.HIERARCHY, items));
  }

  @Test
  void aTreeMustBeInOutlineOrderWithOneRoot() {
    assertThat(tree(0, 1, 2, 1)).isEmpty();
    assertThat(tree(0, 1, 2, 3)).isEmpty();
    assertThat(tree(0, 1, 2, 4)).isEqualTo("a depth is not 0 to 3");
    assertThat(tree(0, 1, -1)).isEqualTo("a depth is not 0 to 3");
    assertThat(tree(1, 1, 1)).isEqualTo("the first box is not the root, at depth 0");
    assertThat(tree(0, 1, 0)).isEqualTo("there is more than one root");
    assertThat(tree(0, 1, 3)).isEqualTo("the box \"B2\" skips a level");
  }

  @Test
  void aTreeHasAtMostEightLeavesAndTenBoxes() {
    assertThat(tree(0, 1, 1, 1, 1, 1, 1, 1, 1)).isEmpty();
    assertThat(tree(0, 1, 1, 1, 1, 1, 1, 1, 1, 1)).isEqualTo("the tree has 9 leaves, at most 8");
    final int[] eleven = new int[11];
    assertThat(
            TipWriter.shape(
                flow(
                    Content.HIERARCHY,
                    Collections.nCopies(11, box("A", "", 0)).toArray(Content.Item[]::new))))
        .isEqualTo("there are 11 boxes, and the poster needs 3 to 10");
    assertThat(eleven).hasSize(11);
  }

  @Test
  void aDiagramHasNoPanelsToCheck() {
    assertThat(
            TipWriter.shape(flow(Content.FLOW, box("A", "", 0), box("B", "", 0), box("C", "", 0))))
        .isEmpty();
    assertThat(TipWriter.shape(new Content("H", "P", null, null, "V", "X", "")))
        .contains("has no lines");
  }

  @Test
  void aStoredTipWithoutItemsOrPanelsStillReads() throws Exception {
    final var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    final Content old =
        mapper.readValue(
            "{\"headline\": \"H\", \"point\": \"P\", \"verdict\": \"V\", \"post\": \"X\"}",
            Content.class);
    assertThat(old.items()).isEmpty();
    assertThat(old.before().lines()).isEmpty();
    assertThat(old.template()).isEqualTo(Content.BEFORE_AFTER);
    assertThat(old.diagram()).isFalse();
    assertThat(flow(Content.HIERARCHY).diagram()).isTrue();
  }

  @Test
  void onlyDiagramsAreAskedForItemsAndOnlyOthersForPanels() {
    for (final String template :
        List.of(Content.BEFORE_AFTER, Content.EXPLAINER, Content.CODE_OUTPUT)) {
      final var chat =
          new TipWriterTest.Chat(
              Collections.nCopies(2 * TipWriter.ATTEMPTS, output(MAIN, "\"hi\", \"5\"")).toArray());
      writer(chat).write(new Topic("x", "X", "P.", "core", 1, template), List.of());
      assertThat(chat.asked.get(0).userPrompt())
          .as(template)
          .contains("\"before\": {\"label\"")
          .doesNotContain("\"items\": [{");
    }
    for (final Topic topic : List.of(FLOW, TREE)) {
      final var chat =
          new TipWriterTest.Chat(
              Collections.nCopies(2 * TipWriter.ATTEMPTS, THREE_STEPS).toArray());
      writer(chat).write(topic, List.of());
      assertThat(chat.asked.get(0).userPrompt())
          .as(topic.template())
          .contains("\"items\": [{")
          .doesNotContain("\"before\": {\"label\"");
    }
  }

  @Test
  void aProgramThatPrintsAHashCodeIsRefusedBeforeItIsRun() {
    final String hashing =
        "static void main(String[] a) { System.out.println(\\\"x\\\".hashCode()); }";
    final var chat =
        new TipWriterTest.Chat(output(hashing, "\"120\""), output(MAIN, "\"hi\", \"5\""), "OK");
    assertThat(writer(chat).write(OUTPUT, List.of()).content()).isNotNull();
    assertThat(chat.asked.get(1).userPrompt())
        .contains("the program uses hashCode, whose values nobody can predict");
    assertThat(chat.asked.get(0).userPrompt()).contains("hashCode, identity hash codes");
  }

  @Test
  void theProgramIsRunWithPreviewsOnlyWhenThePosterNamesAPreviewFeature() {
    final List<Boolean> flags = new java.util.ArrayList<>();
    final CodeCheck spy =
        new CodeCheck() {
          @Override
          public Run run(final List<String> lines, final boolean preview) {
            flags.add(preview);
            return super.run(lines, preview);
          }
        };
    final String plain = output(MAIN, "\"hi\", \"5\"");
    new TipWriter(new TipWriterTest.Chat(plain, "OK"), "writer", "checker", spy)
        .write(OUTPUT, List.of());
    new TipWriter(
            new TipWriterTest.Chat(
                plain.replace("\"preview\": \"\"", "\"preview\": \"Java 25\""), "OK"),
            "writer",
            "checker",
            spy)
        .write(OUTPUT, List.of());
    assertThat(flags).containsExactly(false, true);
  }
}
