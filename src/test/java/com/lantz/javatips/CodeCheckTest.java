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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;

class CodeCheckTest {

  private final CodeCheck check = new CodeCheck();

  @Test
  void codeThatCompilesHasNoProblem() {
    assertThat(check.available()).isTrue();
    assertThat(
            check.problem(
                List.of(
                    "static List<String> names() { return List.of(\"a\"); }",
                    "static int twice(int x) { return x * 2; }"),
                false))
        .isEmpty();
  }

  @Test
  void codeThatDoesNotCompileNamesTheLineAndTheMistake() {
    final var problem =
        check.problem(
            List.of("static int one() { return 1; }", "static int two() { return \"2\"; }"), false);
    assertThat(problem).hasValueSatisfying(p -> assertThat(p).startsWith("line 2: "));
  }

  @Test
  void aWarningBeforeTheErrorIsNotTheProblem() {
    final var problem =
        check.problem(
            List.of(
                "static Integer a() { return new Integer(1); }",
                "static int b() { return \"x\"; }"),
            false);
    assertThat(problem).hasValueSatisfying(p -> assertThat(p).startsWith("line 2: "));
  }

  @Test
  void codeCompilesWithPreviewsOnToo() {
    assertThat(check.problem(List.of("static void main() { }"), true)).isEmpty();
  }

  @Test
  void withoutACompilerNothingCanBeChecked() {
    final CodeCheck none = new CodeCheck(null);
    assertThat(none.available()).isFalse();
    assertThat(none.problem(List.of("this is not java"), false)).isEmpty();
  }

  @Test
  void aFailureWithoutAnErrorStillCountsAsAProblem() {
    final JavaCompiler real = ToolProvider.getSystemJavaCompiler();
    final JavaCompiler compiler = mock(JavaCompiler.class);
    final JavaCompiler.CompilationTask task = mock(JavaCompiler.CompilationTask.class);
    when(compiler.getStandardFileManager(any(), isNull(), isNull()))
        .thenReturn(real.getStandardFileManager(null, null, null));
    when(compiler.getTask(isNull(), any(), any(), anyIterable(), isNull(), anyIterable()))
        .thenReturn(task);
    when(task.call()).thenReturn(false);
    assertThat(new CodeCheck(compiler).problem(List.of("int x;"), false))
        .contains("the code does not compile");
  }

  private static final String PRINTS =
      "static void main(String[] a) { System.out.println(\"hi\"); System.out.println(2 + 3); }";

  @Test
  void aProgramIsRunAndWhatItPrintsIsReturned() {
    final CodeCheck.Run run = check.run(List.of(PRINTS), false);
    assertThat(run.problem()).isEmpty();
    assertThat(run.output())
        .isEqualTo("hi" + System.lineSeparator() + "5" + System.lineSeparator());
  }

  @Test
  void aProgramThatUsesAPreviewFeatureIsRunWithPreviewsOn() {
    final CodeCheck.Run run =
        check.run(List.of("void main() { System.out.println(\"preview\"); }"), true);
    assertThat(run.problem()).isEmpty();
    assertThat(run.output().strip()).isEqualTo("preview");
  }

  @Test
  void aProgramThatDoesNotCompileIsNotRun() {
    final CodeCheck.Run run =
        check.run(List.of("static void main(String[] a) { int x = \"s\"; }"), false);
    assertThat(run.problem()).contains("the code does not compile");
    assertThat(run.output()).isEmpty();
  }

  @Test
  void aProgramThatFailsIsReportedWithItsFirstLine() {
    final CodeCheck.Run run =
        check.run(
            List.of("static void main(String[] a) { throw new IllegalStateException(\"boom\"); }"),
            false);
    assertThat(run.problem())
        .hasValueSatisfying(
            p -> assertThat(p).startsWith("the code failed when run: Exception in thread"));
  }

  @Test
  void aProgramThatNeverEndsIsStopped() {
    final CodeCheck.Run run =
        check.run(List.of("static void main(String[] a) { while (true) { } }"), false);
    assertThat(run.problem())
        .contains("the code ran for more than " + CodeCheck.RUN_SECONDS + " seconds");
  }

  @Test
  void aProgramThatPrintsTooMuchIsKeptToItsStart() {
    final CodeCheck.Run run =
        check.run(
            List.of(
                "static void main(String[] a) {",
                "  for (int i = 0; i < 5000; i++) System.out.println(\"0123456789\");",
                "}"),
            false);
    assertThat(run.problem()).isEmpty();
    assertThat(run.output()).hasSize(CodeCheck.MAX_OUTPUT).startsWith("0123456789");
  }

  @Test
  void codeThatTouchesFilesTheNetworkOrTheExitIsNeverRun() {
    for (final String forbidden :
        List.of(
            "Runtime.getRuntime()",
            "new ProcessBuilder(\"ls\")",
            "java.io.File f",
            "java.nio.file.Path p",
            "java.net.URI u",
            "Files.list(null)",
            "System.exit(1)",
            "System.getenv()",
            "System.in.read()",
            "System.setProperty(\"a\", \"b\")",
            "java.lang.reflect.Method m")) {
      final CodeCheck.Run run =
          check.run(List.of("static void main(String[] a) { " + forbidden + "; }"), false);
      assertThat(run.problem()).as(forbidden).isPresent();
      assertThat(run.problem().orElseThrow()).startsWith("the code uses ");
    }
    final CodeCheck.Run info =
        check.run(
            List.of("static void main(String[] a) { System.out.println(\"System.info\"); }"),
            false);
    assertThat(info.problem()).as("System.info is not System.in").isEmpty();
  }

  @Test
  void withoutACompilerNothingIsRun() {
    final CodeCheck none = new CodeCheck(null);
    assertThat(none.run(List.of(PRINTS), false).problem())
        .contains("this runtime has no Java compiler");
  }

  @Test
  void linesWrappedInAClassOfTheirOwnHaveNoMainToRun() {
    final CodeCheck.Run run =
        check.run(
            List.of(
                "class Demo {",
                "  public static void main(String[] a) { System.out.println(1); }",
                "}"),
            false);
    assertThat(run.problem())
        .contains(
            "the lines have no main method of their own: do not wrap them in a class declaration");
  }

  /** A preview API of Java 27: it compiles and runs only with previews enabled. */
  private static final String LAZY =
      "static final LazyConstant<String> X = LazyConstant.of(() -> \"lazy\");";

  private static final List<String> LAZY_PROGRAM =
      List.of(LAZY, "static void main(String[] a) { System.out.println(X.get()); }");

  @Test
  void aPreviewApiCompilesOnlyWithPreviewsOn() {
    assertThat(check.problem(LAZY_PROGRAM, false)).isPresent();
    assertThat(check.problem(LAZY_PROGRAM, true)).isEmpty();
  }

  @Test
  void aPreviewProgramIsRunOnlyWithPreviewsOn() {
    assertThat(check.run(LAZY_PROGRAM, false).problem()).contains("the code does not compile");
    final CodeCheck.Run run = check.run(LAZY_PROGRAM, true);
    assertThat(run.problem()).isEmpty();
    assertThat(run.output().strip()).isEqualTo("lazy");
  }

  @Test
  void aProgramRunsWithNoEnvironment() {
    final CodeCheck.Run run =
        check.run(
            List.of(
                "static void main(String[] a) { System.out.println(System",
                "  .getenv().size()); }"),
            false);
    assertThat(Integer.parseInt(run.output().strip())).isLessThan(5);
  }

  private static long runDirectories() throws java.io.IOException {
    try (var files =
        java.nio.file.Files.list(java.nio.file.Path.of(System.getProperty("java.io.tmpdir")))) {
      return files.filter(p -> p.getFileName().toString().startsWith("java-tips-run")).count();
    }
  }

  @Test
  void theTemporaryFolderOfARunIsRemoved() throws java.io.IOException {
    final long before = runDirectories();
    assertThat(check.run(List.of(PRINTS), false).problem()).isEmpty();
    assertThat(runDirectories()).isEqualTo(before);
  }

  @Test
  void compilingLeavesNoClassFileBehind() {
    final java.nio.file.Path stray = java.nio.file.Path.of("Snippet.class");
    assertThat(check.problem(List.of("static int one() { return 1; }"), false)).isEmpty();
    assertThat(stray).doesNotExist();
  }

  @Test
  void aRunThatIsInterruptedSaysSoAndKeepsTheInterrupt() throws Exception {
    final java.util.concurrent.atomic.AtomicReference<CodeCheck.Run> run =
        new java.util.concurrent.atomic.AtomicReference<>();
    final java.util.concurrent.atomic.AtomicBoolean kept =
        new java.util.concurrent.atomic.AtomicBoolean();
    final Thread runner =
        new Thread(
            () -> {
              run.set(
                  check.run(
                      List.of(
                          "static void main(String[] a) throws Exception { Thread.sleep(4000); }"),
                      false));
              kept.set(Thread.currentThread().isInterrupted());
            });
    runner.start();
    // Once it is compiled, the program is about to run: interrupt the wait for it.
    final long until = System.currentTimeMillis() + 20_000;
    while (!compiled() && System.currentTimeMillis() < until) Thread.sleep(50);
    Thread.sleep(500);
    runner.interrupt();
    runner.join();
    assertThat(run.get().problem()).contains("the run was interrupted");
    assertThat(kept.get()).isTrue();
  }

  private static boolean compiled() throws java.io.IOException {
    try (var files =
        java.nio.file.Files.list(java.nio.file.Path.of(System.getProperty("java.io.tmpdir")))) {
      return files.anyMatch(
          p ->
              p.getFileName().toString().startsWith("java-tips-run")
                  && java.nio.file.Files.exists(p.resolve("Snippet.class")));
    }
  }
}
