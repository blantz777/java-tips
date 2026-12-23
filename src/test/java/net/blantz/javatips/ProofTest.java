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

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProofTest {

  private static final String OK = "OK";
  private static final String CODE = "static int one() { return 1; }";
  private static final String HELPER =
      "static void check(boolean ok, String c) { if (!ok) throw new AssertionError(\"FALSE: \" + c);"
          + " System.out.println(\"ok: \" + c); }";

  private static final String POSTER =
      "{\"headline\": \"H\", \"point\": \"P\", \"before\": {\"label\": \"Before\","
          + " \"code\": true, \"lines\": [\""
          + CODE
          + "\"]}, \"after\": {\"label\": \"After\", \"code\": false, \"lines\": [\"Fine.\"]},"
          + " \"verdict\": \"V\", \"post\": \"X\", \"preview\": \"\"}";

  private static String file(final String... lines) {
    return "Here it is:\n```java\n" + String.join("\n", lines) + "\n```";
  }

  /** A proof that holds the poster's line in a class of its own and checks the claim. */
  private static String proof(final String claim) {
    return file(
        "class Proof {",
        "  " + HELPER,
        "  static class Before {",
        "    " + CODE,
        "  }",
        "  public static void main(String[] args) {",
        "    check(" + claim + ", \"one is one\");",
        "  }",
        "}");
  }

  private static String proofWith(final String... middle) {
    final List<String> lines = new ArrayList<>(List.of("class Proof {", "  static class Before {"));
    lines.add("    " + CODE);
    lines.add("  }");
    lines.addAll(List.of(middle));
    lines.add("  public static void main(String[] args) { }");
    lines.add("}");
    return file(lines.toArray(String[]::new));
  }

  private static TipWriter.Written write(final TipWriterTest.Chat chat) {
    return new TipWriter(chat, "writer", "checker", new CodeCheck())
        .write(Samples.topic(), List.of());
  }

  private static TipWriterTest.Chat chat(final String... proofs) {
    final TipWriterTest.Chat chat = new TipWriterTest.Chat(POSTER, OK);
    chat.proofReplies.addAll(List.of(proofs));
    return chat;
  }

  @Test
  void aPosterIsKeptWithTheProofThatHeldAndTheReviewerDoesNotReadIt() {
    final TipWriterTest.Chat chat = chat(proof("Before.one() == 1"));
    final TipWriter.Written written = write(chat);
    assertThat(written.problem()).isEmpty();
    assertThat(written.content().proof()).contains("class Proof {", "    " + CODE);
    assertThat(chat.asked).hasSize(2);
    assertThat(chat.asked.get(1).userPrompt()).doesNotContain("class Proof");
    assertThat(chat.proofsAsked).hasSize(1);
    assertThat(chat.proofsAsked.getFirst().model()).isEqualTo("writer");
    assertThat(chat.proofsAsked.getFirst().userPrompt())
        .contains("\"H\"", "\"V\"", "Before (static class Before):\n" + CODE + "\n")
        .contains("long as it needs to be.")
        .doesNotContain("At most")
        .doesNotContain("was refused");
  }

  @Test
  void aCheckThatFailsMeansThePosterSaysSomethingFalseAndIsWrittenAgain() {
    final TipWriterTest.Chat chat = new TipWriterTest.Chat(POSTER, OK, POSTER, OK);
    chat.proofReplies.add(
        proofWith("  " + HELPER, "  static { check(Before.one() == 2, \"one is two\"); }"));
    final TipWriter.Written written = write(chat);
    assertThat(written.content()).isNotNull();
    assertThat(chat.proofsAsked).hasSize(2);
    assertThat(chat.asked.get(2).userPrompt())
        .contains(
            "An earlier try was refused: running the poster's code showed that this claim is"
                + " false, so the poster must say what is true instead: one is two.");
  }

  @Test
  void aProofThatDoesNotCompileIsAskedForAgainWithTheCompilersLine() {
    final TipWriterTest.Chat chat = chat(proofWith("  int x = ;"), proof("Before.one() == 1"));
    assertThat(write(chat).content()).isNotNull();
    assertThat(chat.proofsAsked).hasSize(2);
    assertThat(chat.proofsAsked.get(1).userPrompt())
        .contains(
            "Your last file was refused: the file failed: the proof does not compile:"
                + " Proof.java:");
  }

  @Test
  void aReplyWithoutAJavaFileIsAskedForAgain() {
    final TipWriterTest.Chat chat = chat("Sorry, no.", "```java\n```", proof("Before.one() == 1"));
    assertThat(write(chat).content()).isNotNull();
    assertThat(chat.proofsAsked).hasSize(3);
    assertThat(chat.proofsAsked.get(1).userPrompt())
        .contains("the answer has no Java file in a ```java fence");
  }

  @Test
  void aProofThatChangedALineOfThePostersCodeIsAskedForAgainButSpacingMayDiffer() {
    final String changed =
        file(
            "class Proof {",
            "  static class Before { static int one() { return 2; } }",
            "  public static void main(String[] args) { }",
            "}");
    final String spaced =
        file(
            "class Proof {",
            "  static class Before {",
            "     static   int one()   { return 1; }",
            "  }",
            "  public static void main(String[] args) { }",
            "}");
    final TipWriterTest.Chat chat = chat(changed, spaced);
    assertThat(write(chat).content()).isNotNull();
    assertThat(chat.proofsAsked).hasSize(2);
    assertThat(chat.proofsAsked.get(1).userPrompt())
        .contains("does not hold this line of the poster's code unchanged: " + CODE);
  }

  @Test
  void aTypeOfThePosterMayBeMadeStaticInTheProofAndNothingElseMay() {
    assertThat(TipWriter.madeStatic("  class Demo {")).isEqualTo("staticclassDemo{");
    assertThat(TipWriter.madeStatic("public final class Demo {"))
        .isEqualTo("publicfinalstaticclassDemo{");
    assertThat(TipWriter.madeStatic("sealed interface Shape permits A {"))
        .isEqualTo("sealedstaticinterfaceShapepermitsA{");
    assertThat(TipWriter.madeStatic("record P(int x) {}")).isEqualTo("staticrecordP(intx){}");
    assertThat(TipWriter.madeStatic("enum E { A }")).isEqualTo("staticenumE{A}");
    assertThat(TipWriter.madeStatic("int classes = 1;")).isEqualTo("intclasses=1;");
    assertThat(TipWriter.madeStatic("static class Demo {")).isEqualTo("staticclassDemo{");
    assertThat(TipWriter.madeStatic("Class<?> c = int.class;")).isEqualTo("Class<?>c=int.class;");
    // A poster whose code is a class of its own: the proof nests it, static, and is kept.
    final String poster =
        POSTER.replace("\"" + CODE + "\"", "\"class Demo {\", \"  " + CODE + "\", \"}\"");
    final String nested =
        file(
            "class Proof {",
            "  static class Before {",
            "    static class Demo {",
            "      " + CODE,
            "    }",
            "  }",
            "  public static void main(String[] args) { }",
            "}");
    final TipWriterTest.Chat chat = new TipWriterTest.Chat(poster, OK);
    chat.proofReplies.add(nested.replace("static class Demo", "final class Demo"));
    chat.proofReplies.add(nested);
    assertThat(write(chat).content()).isNotNull();
    assertThat(chat.proofsAsked).hasSize(2);
    assertThat(chat.proofsAsked.get(1).userPrompt())
        .contains("does not hold this line of the poster's code unchanged: class Demo {");
    // Left as the poster has it, not static, it is held too.
    final TipWriterTest.Chat plain = new TipWriterTest.Chat(poster, OK);
    plain.proofReplies.add(nested.replace("static class Demo", "class Demo"));
    assertThat(write(plain).content()).isNotNull();
    assertThat(plain.proofsAsked).hasSize(1);
  }

  @Test
  void aProofHasNoLimitOfSizeAndItsReplyNone() {
    final List<String> middle = new ArrayList<>(java.util.Collections.nCopies(500, ""));
    middle.add("//" + "w".repeat(1000));
    final TipWriterTest.Chat chat = chat(proofWith(middle.toArray(String[]::new)));
    final Content content = write(chat).content();
    assertThat(content).isNotNull();
    assertThat(content.proof()).hasSizeGreaterThan(500);
    assertThat(chat.proofsAsked).hasSize(1);
    assertThat(chat.proofsAsked.getFirst().maxTokens()).isNull();
  }

  @Test
  void aCheckOnTheConstantTrueOrFalseProvesNothingAndIsAskedForAgain() {
    final TipWriterTest.Chat chat = chat(proof("true"), proof("false"), proof("Before.one() == 1"));
    assertThat(write(chat).content()).isNotNull();
    assertThat(chat.proofsAsked.get(1).userPrompt())
        .contains("a check tests the constant true or false");
    assertThat(chat.proofsAsked.get(2).userPrompt())
        .contains("a check tests the constant true or false");
  }

  @Test
  void whenNoProofIsEverWrittenThePosterIsWrittenAgain() {
    final TipWriterTest.Chat chat = new TipWriterTest.Chat(POSTER, OK, POSTER, OK);
    chat.proofReplies.addAll(List.of("no", "no", "no"));
    assertThat(write(chat).content()).isNotNull();
    assertThat(chat.proofsAsked).hasSize(TipWriter.PROOF_ATTEMPTS + 1);
    assertThat(chat.asked.get(2).userPrompt())
        .contains("no proof program could be written: the answer has no Java file");
  }

  @Test
  void aPosterWithoutCodeSpringOrACompilerAsksForNoProof() {
    final String text = POSTER.replace("\"code\": true", "\"code\": false");
    final TipWriterTest.Chat none = new TipWriterTest.Chat(text, OK);
    assertThat(write(none).content().proof()).isEmpty();
    assertThat(none.proofsAsked).isEmpty();

    final Topic spring = new Topic("s", "S", "P.", "spring", 1, Content.BEFORE_AFTER);
    final TipWriterTest.Chat sprung = new TipWriterTest.Chat(POSTER, OK);
    final TipWriter writer = new TipWriter(sprung, "writer", "checker", new CodeCheck());
    assertThat(writer.write(spring, List.of()).content().proof()).isEmpty();
    assertThat(sprung.proofsAsked).isEmpty();

    final TipWriterTest.Chat blind = new TipWriterTest.Chat(POSTER, OK);
    final TipWriter unchecked = new TipWriter(blind, "writer", "checker", new CodeCheck(null));
    assertThat(unchecked.write(Samples.topic(), List.of()).content().proof()).isEmpty();
    assertThat(blind.proofsAsked).isEmpty();
  }

  @Test
  void aCodeAndOutputPostersProofIsItsOwnProgramAndAFlowHasNone() {
    final Topic output = new Topic("o", "O", "P.", "core", 1, Content.CODE_OUTPUT);
    final String reply =
        "{\"headline\": \"H\", \"point\": \"P\", \"before\": {\"label\": \"Code\", \"code\": true,"
            + " \"lines\": [\"static void main(String[] a) { System.out.println(2 + 3); }\"]},"
            + " \"after\": {\"label\": \"Output\", \"code\": true, \"lines\": [\"5\"]},"
            + " \"verdict\": \"V\", \"post\": \"X\", \"preview\": \"\"}";
    final TipWriterTest.Chat chat = new TipWriterTest.Chat(reply, OK);
    final TipWriter writer = new TipWriter(chat, "writer", "checker", new CodeCheck());
    final Content content = writer.write(output, List.of()).content();
    assertThat(content.proof())
        .contains("class Proof {", "static void main(String[] a) { System.out.println(2 + 3); }");
    assertThat(new CodeCheck().runProgram(content.proof(), false).output().strip()).isEqualTo("5");
    assertThat(chat.proofsAsked).isEmpty();
    assertThat(chat.asked.get(1).userPrompt()).doesNotContain("class Proof");
  }

  @Test
  void onlyLinesOfThreeCharactersOrMoreOfThePostersCodeMustBeInTheProof() {
    final String poster = POSTER.replace("\"" + CODE + "\"", "\"" + CODE + "\", \"{}\", \"{;}\"");
    final String twoShort =
        file(
            "class Proof {",
            "  static class Before {",
            "    " + CODE,
            "    {;}",
            "  }",
            "  public static void main(String[] a) { }",
            "}");
    final String threeMissing =
        file(
            "class Proof {",
            "  static class Before {",
            "    " + CODE,
            "    {}",
            "  }",
            "  public static void main(String[] a) { }",
            "}");
    final TipWriterTest.Chat chat = new TipWriterTest.Chat(poster, OK);
    chat.proofReplies.addAll(List.of(threeMissing, twoShort));
    assertThat(write(chat).content()).isNotNull();
    assertThat(chat.proofsAsked).hasSize(2);
    assertThat(chat.proofsAsked.get(1).userPrompt())
        .contains("does not hold this line of the poster's code unchanged: {;}");
  }

  @Test
  void aPreviewPostersProofIsCompiledAndRunWithPreviewsOn() {
    final String lazy =
        "static final LazyConstant<String> X = LazyConstant.of(() -> \\\"lazy\\\");";
    final String poster =
        POSTER.replace(CODE, lazy).replace("\"preview\": \"\"", "\"preview\": \"Java 27\"");
    final TipWriterTest.Chat chat = new TipWriterTest.Chat(poster, OK);
    final TipWriter.Written written = write(chat);
    assertThat(written.content()).isNotNull();
    assertThat(chat.proofsAsked).hasSize(1);
    assertThat(written.content().proof()).anyMatch(l -> l.contains("LazyConstant"));
  }

  @Test
  void theJavaFileOfAReplyIsWhatItsFenceHoldsOrTheClassItself() {
    assertThat(TipWriter.javaFile("text\n```java\n\nclass Proof {\n}  \n\n```\nmore"))
        .containsExactly("class Proof {", "}");
    assertThat(TipWriter.javaFile("```\nclass Proof { }\n```")).containsExactly("class Proof { }");
    assertThat(TipWriter.javaFile("class Proof {\n}\n")).containsExactly("class Proof {", "}");
    assertThat(TipWriter.javaFile("\n  \nclass Proof {\n}\n\n"))
        .containsExactly("class Proof {", "}");
    assertThat(TipWriter.javaFile("no class here")).isEmpty();
    assertThat(TipWriter.javaFile("")).isEmpty();
  }

  @Test
  void theProofIsRunWithPreviewsOnlyWhenThePosterNamesAPreviewFeature() {
    final List<Boolean> flags = new ArrayList<>();
    final CodeCheck spy =
        new CodeCheck() {
          @Override
          public Run runProgram(final List<String> lines, final boolean preview) {
            flags.add(preview);
            return super.runProgram(lines, preview);
          }
        };
    final Topic topic = Samples.topic();
    new TipWriter(new TipWriterTest.Chat(POSTER, OK), "writer", "checker", spy)
        .write(topic, List.of());
    new TipWriter(
            new TipWriterTest.Chat(
                POSTER.replace("\"preview\": \"\"", "\"preview\": \"Java 25\""), OK),
            "writer",
            "checker",
            spy)
        .write(topic, List.of());
    assertThat(flags).containsExactly(false, true);
  }
}
