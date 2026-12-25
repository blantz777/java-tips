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
  void aConstructorAmongTheLinesIsAnsweredWithWhereItBelongs() {
    final var problem =
        check.problem(
            List.of(
                "static { System.out.println(\"static\"); }",
                "Order() { System.out.println(\"constructor\"); }",
                "public static void main(String[] args) { new Order(); }"),
            false);
    assertThat(problem)
        .hasValue(
            "line 2: invalid method declaration; return type required"
                + CodeCheck.CONSTRUCTOR_HINT);
    assertThat(CodeCheck.CONSTRUCTOR_HINT).contains("nested \"static class Name { ... }\"");
    // In its own nested class the same constructor compiles.
    assertThat(
            check.problem(
                List.of(
                    "static class Order {",
                    "  static { System.out.println(\"static\"); }",
                    "  Order() { System.out.println(\"constructor\"); }",
                    "}",
                    "public static void main(String[] args) { new Order(); }"),
                false))
        .isEmpty();
    assertThat(CodeCheck.said("another message")).isEqualTo("another message");
  }

  @Test
  void aSymbolThatIsNotFoundIsNamed() {
    final var problem =
        check.problem(
            List.of("static int one() { return 1; }", "static Path two() { return null; }"), false);
    assertThat(problem)
        .hasValue(
            "line 2: cannot find symbol: class Path (Path is of java.nio.file)"
                + CodeCheck.NO_FILES_HINT);
    assertThat(CodeCheck.said("only this")).isEqualTo("only this");
    assertThat(CodeCheck.said("")).isEmpty();
    assertThat(CodeCheck.said("not found\n  symbol:   variable x\n  symbol: class Y"))
        .isEqualTo("not found: variable x");
    assertThat(CodeCheck.said("a\n  the symbol: b")).isEqualTo("a");
    assertThat(CodeCheck.said("a\n  location: class Arena")).isEqualTo("a");
  }

  @Test
  void theClassTheLinesArePutInIsNeverNamed() {
    assertThat(check.problem(List.of("static int one() { return two; }"), false))
        .hasValue("line 1: cannot find symbol: variable two");
    assertThat(
            check.problem(
                List.of("static class Inner {", "  int one() { return two; }", "}"), false))
        .hasValue("line 2: cannot find symbol: variable two in class Inner");
    assertThat(CodeCheck.said("x\n  symbol: variable y\n  location: class Snippets"))
        .isEqualTo("x: variable y in class Snippets");
  }

  @Test
  void aTypeOfAPackageATipMustNotUseIsAnsweredWithTheRule() {
    assertThat(check.problem(List.of("static void read() throws IOException { }"), false))
        .hasValue(
            "line 1: cannot find symbol: class IOException (IOException is of java.io)"
                + CodeCheck.NO_FILES_HINT);
    assertThat(CodeCheck.said("x\n  symbol: variable Files\n  location: class Snippet"))
        .isEqualTo("x: variable Files (Files is of java.nio.file)" + CodeCheck.NO_FILES_HINT);
    assertThat(CodeCheck.said("x\n  symbol: class URI\n  location: class Snippet"))
        .isEqualTo("x: class URI (URI is of java.net)" + CodeCheck.NO_FILES_HINT);
    assertThat(CodeCheck.said("x\n  symbol: class Method\n  location: class Snippet"))
        .isEqualTo("x: class Method (Method is of java.lang.reflect)" + CodeCheck.NO_FILES_HINT);
    assertThat(CodeCheck.said("x\n  symbol: method size(Object)\n  location: class Snippet"))
        .isEqualTo("x: method size(Object)");
  }

  @Test
  void codeThatNamesAForbiddenPackageInFullIsRefusedBeforeItIsCompiled() {
    assertThat(
            check.problem(
                List.of("static void read() throws java.io.IOException { int x = \"s\"; }"), false))
        .hasValue(
            "the code uses java.io., which a tip's code must not use" + CodeCheck.NO_FILES_HINT);
    assertThat(new CodeCheck(null).problem(List.of("java.io.File f;"), false)).isEmpty();
  }

  @Test
  void linesThatDeclareTheClassTheyArePutInAreToldTheyAreInsideOne() {
    assertThat(check.problem(List.of("class Snippet {", "  int one() { return 1; }", "}"), false))
        .hasValue("line 1: " + CodeCheck.WRAPPED_HINT);
    assertThat(CodeCheck.said("class Snippets is already defined in package unnamed package"))
        .isEqualTo("class Snippets is already defined in package unnamed package");
    assertThat(CodeCheck.said("variable x is already defined in class Snippet"))
        .isEqualTo("variable x is already defined in class Snippet");
  }

  @Test
  void aPreviewApiUsedWithoutTheMarkerIsAnsweredWithTheMarker() {
    final List<String> scope =
        List.of(
            "static void run() throws Exception {",
            "  try (var scope = StructuredTaskScope.open()) {",
            "    scope.join();",
            "  }",
            "}");
    assertThat(check.problem(scope, false))
        .hasValue(
            "line 2: java.util.concurrent.StructuredTaskScope is a preview API and is disabled by"
                + " default."
                + CodeCheck.PREVIEW_HINT);
    assertThat(CodeCheck.PREVIEW_HINT).contains("set \"preview\" to \"Java 27\"");
    assertThat(check.problem(scope, true)).isEmpty();
    assertThat(CodeCheck.said("incompatible types")).isEqualTo("incompatible types");
  }

  @Test
  void aMethodThatATypeDoesNotHaveIsAnsweredWithTheOnesItHas() {
    final var problem =
        check.problem(
            List.of(
                "static final Arena ALL = MemorySegment.globalArena();",
                "static int one() { return 1; }"),
            false);
    assertThat(problem)
        .hasValueSatisfying(
            p ->
                assertThat(p)
                    .startsWith(
                        "line 1: cannot find symbol: method globalArena() in interface"
                            + " java.lang.foreign.MemorySegment (MemorySegment has: ")
                    .contains(", asSlice, ", ", ofArray, ")
                    .doesNotContain("getClass", "hashCode", "equals", "asSlice, asSlice")
                    .endsWith(")"));
    assertThat(CodeCheck.methods("variable linker of type Linker"))
        .isEqualTo(
            " (Linker has: canonicalLayouts, defaultLookup, downcallHandle, nativeLinker,"
                + " upcallStub)");
    assertThat(CodeCheck.methods("class Optional<T>"))
        .startsWith(" (Optional has: empty, filter, flatMap, get, ifPresent,");
    assertThat(CodeCheck.methods("class String")).contains("(String has: ", ", strip, ");
    assertThat(CodeCheck.methods("interface java.util.function.Supplier<T>"))
        .isEqualTo(" (Supplier has: get)");
    assertThat(CodeCheck.methods("class Snippet")).isEmpty();
    assertThat(CodeCheck.methods("class Snippet.Inner")).isEmpty();
  }

  @Test
  void codeOfTheImportedPackagesCompilesWithoutNamingThem() {
    assertThat(
            check.problem(
                List.of(
                    "static long length(String s) throws Throwable {",
                    "  Linker linker = Linker.nativeLinker();",
                    "  MethodHandle strlen = linker.downcallHandle(",
                    "      linker.defaultLookup().find(\"strlen\").orElseThrow(),",
                    "      FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));",
                    "  try (Arena arena = Arena.ofConfined()) {",
                    "    return (long) strlen.invokeExact(arena.allocateFrom(s));",
                    "  }",
                    "}",
                    "static final AtomicInteger COUNT = new AtomicInteger();",
                    "static final Lock LOCK = new ReentrantLock();",
                    "static final Pattern WORD = Pattern.compile(\"\\\\w+\");",
                    "static final Duration WAIT = Duration.ofSeconds(1);",
                    "static final DateTimeFormatter DAY = DateTimeFormatter.ISO_DATE;",
                    "static final BigDecimal PRICE = new BigDecimal(\"1.10\");",
                    "static final NumberFormat MONEY = NumberFormat.getInstance(Locale.ROOT);",
                    "static final List<Date> DATES = List.of();",
                    "static final Map<String, Optional<Function<String, Stream<Future<Year>>>>> M = Map.of();"),
                false))
        .isEmpty();
    assertThat(CodeCheck.asProgram(List.of("int x;")))
        .hasSize(CodeCheck.IMPORTS.size() + 3)
        .startsWith("import java.util.*;")
        .contains("import java.lang.invoke.*;", "class Proof {")
        .endsWith("}");
  }

  @Test
  void aCallThatFitsNoMethodIsAnsweredWithTheMethodsThereAre() {
    final var problem =
        check.problem(
            List.of("static final SymbolLookup C = SymbolLookup.libraryLookup(\"c\");"), false);
    assertThat(problem)
        .hasValue(
            "line 1: no suitable method found for libraryLookup(java.lang.String) (there is: method"
                + " java.lang.foreign.SymbolLookup.libraryLookup(java.lang.String,java.lang.foreign.Arena);"
                + " method java.lang.foreign.SymbolLookup.libraryLookup(java.nio.file.Path,java.lang.foreign.Arena))");
    assertThat(CodeCheck.said("a\n  method b is not applicable\n  it is not applicable here"))
        .isEqualTo("a (there is: method b)");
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
  void theTemporaryFolderOfAWholeFileRunIsRemovedWhetherItRanOrNot() throws java.io.IOException {
    final long before = runDirectories();
    assertThat(check.runProgram(PROOF, false).problem()).isEmpty();
    assertThat(check.runProgram(List.of("class Proof { int x = ; }"), false).problem()).isPresent();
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

  private static final List<String> PROOF =
      List.of(
          "import java.util.*;",
          "class Proof {",
          "  public static void main(String[] args) {",
          "    List<String> list = new ArrayList<>(Arrays.asList(\"a\", \"b\"));",
          "    list.add(\"c\");",
          "    System.out.println(\"size \" + list.size());",
          "  }",
          "}");

  @Test
  void aWholeFileIsCompiledAndRunAndWhatItPrintsIsReturned() {
    final CodeCheck.Run run = check.runProgram(PROOF, false);
    assertThat(run.problem()).isEmpty();
    assertThat(run.output().strip()).isEqualTo("size 3");
  }

  @Test
  void aFileThatDoesNotCompileNamesTheLineAndTheMistake() {
    final CodeCheck.Run run =
        check.runProgram(
            List.of(
                "class Proof {",
                "  public static void main(String[] args) { int x = \"no\"; }",
                "}"),
            false);
    assertThat(run.output()).isEmpty();
    assertThat(run.problem().orElseThrow())
        .startsWith("the proof does not compile: Proof.java:2: error: ")
        .doesNotContain("java-tips-run");
  }

  @Test
  void aFileWithoutAMainMethodIsReportedAsSuch() {
    final CodeCheck.Run run = check.runProgram(List.of("class Proof { }"), false);
    assertThat(run.problem()).hasValue("the proof has no main method in class Proof");
  }

  @Test
  void aFailedCheckIsReportedByItsExceptionAndNotByTheOkLinesBeforeIt() {
    final CodeCheck.Run run =
        check.runProgram(
            List.of(
                "class Proof {",
                "  public static void main(String[] args) {",
                "    System.out.println(\"ok: first\");",
                "    throw new AssertionError(\"FALSE: second\");",
                "  }",
                "}"),
            false);
    assertThat(run.problem())
        .hasValue(
            "the code failed when run: Exception in thread \"main\" java.lang.AssertionError:"
                + " FALSE: second");
  }

  @Test
  void aFileThatTouchesFilesIsNeverRunAndWithoutACompilerNothingIs() {
    final CodeCheck.Run run =
        check.runProgram(
            List.of(
                "class Proof {", "  public static void main(String[] a) { System.getenv(); }", "}"),
            false);
    assertThat(run.problem().orElseThrow()).startsWith("the code uses System.getenv");
    assertThat(new CodeCheck(null).runProgram(PROOF, false).problem())
        .hasValue("this runtime has no Java compiler");
  }

  @Test
  void aFileThatUsesAPreviewFeatureIsRunWithPreviewsOn() {
    final List<String> lazy =
        List.of(
            "class Proof {",
            "  static final LazyConstant<String> X = LazyConstant.of(() -> \"lazy\");",
            "  public static void main(String[] a) { System.out.println(X.get()); }",
            "}");
    assertThat(check.runProgram(lazy, false).problem()).isPresent();
    assertThat(check.runProgram(lazy, true).output().strip()).isEqualTo("lazy");
  }

  @Test
  void aCodeAndOutputProgramBecomesAWholeFileThatRuns() {
    final List<String> file = CodeCheck.asProgram(List.of(PRINTS));
    assertThat(file).contains("import java.util.*;", "class Proof {", PRINTS, "}");
    assertThat(file.getLast()).isEqualTo("}");
    assertThat(check.runProgram(file, false).output().strip())
        .isEqualTo("hi" + System.lineSeparator() + "5");
  }

  @Test
  void aFailureIsReportedByTheFailedCheckThenTheException() {
    final CodeCheck.Run initializer =
        check.runProgram(
            List.of(
                "class Proof {",
                "  static { System.out.println(\"before\"); if (true) throw new AssertionError(\"FALSE: x\"); }",
                "  public static void main(String[] a) { }",
                "}"),
            false);
    assertThat(initializer.problem().orElseThrow()).endsWith("AssertionError: FALSE: x");
    final CodeCheck.Run plain =
        check.runProgram(
            List.of(
                "class Proof {",
                "  public static void main(String[] a) {",
                "    System.out.println(\"before\");",
                "    throw new IllegalStateException(\"boom\");",
                "  }",
                "}"),
            false);
    assertThat(plain.problem().orElseThrow())
        .isEqualTo(
            "the code failed when run: Exception in thread \"main\" java.lang.IllegalStateException: boom");
  }

  /** A warning that javac reports before the error of the class after it. */
  private static final String WARNS = "static void w() { synchronized (Integer.valueOf(1)) { } }";

  @Test
  void aWarningThatComesBeforeTheErrorIsNotTheProblemEither() {
    final var problem =
        check.problem(List.of(WARNS, "}", "class Later { static int d() { return \"x\"; }"), false);
    assertThat(problem).hasValueSatisfying(p -> assertThat(p).startsWith("line 3: incompatible"));
  }

  @Test
  void aWarningThatComesBeforeTheErrorOfAFileIsNotTheFirstErrorEither() {
    final CodeCheck.Run run =
        check.runProgram(
            List.of(
                "class Proof {",
                "  " + WARNS,
                "  public static void main(String[] a) { }",
                "}",
                "class Later { static int d() { return \"x\"; } }"),
            false);
    assertThat(run.problem().orElseThrow())
        .startsWith("the proof does not compile: Proof.java:5: error: incompatible");
  }

  @Test
  void aFailedCheckPrintedIsTheReasonEvenWhenTheExceptionSaysSomethingElse() {
    final CodeCheck.Run run =
        check.runProgram(
            List.of(
                "class Proof {",
                "  public static void main(String[] a) {",
                "    System.out.println(\"before\");",
                "    System.out.println(\"java.lang.AssertionError: FALSE: shown\");",
                "    throw new IllegalStateException(\"boom\");",
                "  }",
                "}"),
            false);
    assertThat(run.problem())
        .hasValue("the code failed when run: java.lang.AssertionError: FALSE: shown");
  }

  @Test
  void aFailureWithNoExceptionLineIsReportedByWhatWasPrintedFirst() {
    final CodeCheck.Run run =
        check.runProgram(
            List.of(
                "class Proof {",
                "  public static void main(String[] a) {",
                "    Thread.setDefaultUncaughtExceptionHandler(",
                "        (t, e) -> System.out.println(\"handled \" + e.getMessage()));",
                "    throw new IllegalStateException(\"boom\");",
                "  }",
                "}"),
            false);
    assertThat(run.problem()).hasValue("the code failed when run: handled boom");
  }
}
