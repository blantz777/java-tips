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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Compiles the code of a poster on this JDK (Java 27), so no tip goes out with code that does not
 * compile. A panel's lines are members of a class: fields, methods and nested types.
 */
@Component
public class CodeCheck {

  /** The Java release the code is compiled for. */
  static final String RELEASE = "27";

  /**
   * The packages a poster's code may use without naming them: none of them holds what a snippet
   * that is run must not touch (files, the network, reflection), and no two share a type's name.
   */
  static final List<String> IMPORTS =
      List.of(
          "java.util",
          "java.util.function",
          "java.util.stream",
          "java.util.concurrent",
          "java.util.concurrent.atomic",
          "java.util.concurrent.locks",
          "java.util.regex",
          "java.time",
          "java.time.format",
          "java.math",
          "java.text",
          "java.lang.foreign",
          "java.lang.invoke");

  /** The class the lines are put in, which a writer is never told. */
  private static final String WRAPPER = "Snippet";

  private static final String CLASS_LINE = "class " + WRAPPER + " {\n";

  /** Where the compiler looked when it looked among the lines themselves. */
  private static final String IN_WRAPPER = "class " + WRAPPER;

  /** How the compiler's message starts when the lines declare the class they are put in. */
  private static final String WRAPPER_TWICE = IN_WRAPPER + " is already defined";

  /** What a writer is told then, since the compiler's own words name a class it never wrote. */
  static final String WRAPPED_HINT =
      "the lines are wrapped in a class declaration of their own: they are already inside a"
          + " class, so write only its members (fields, methods, nested types)";

  /** The packages of what a tip's code must not use, whose types a writer may name by mistake. */
  private static final List<String> OUTSIDE =
      List.of("java.io", "java.nio.file", "java.net", "java.lang.reflect");

  /** How the refusal of code that names something a tip's code must not use starts. */
  static final String USES = "the code uses ";

  /** What a writer is told when the code reaches for one of them. */
  static final String NO_FILES_HINT =
      " (a tip's code uses no files, network, other processes or reflection; where the idea"
          + " needs a checked exception, use one the imported packages have, such as"
          + " ParseException or TimeoutException, which takes no lines to declare)";

  private static final String HEAD =
      IMPORTS.stream().map(i -> "import " + i + ".*;\n").collect(Collectors.joining()) + CLASS_LINE;

  /** The line of a compiler's message that names what it could not find. */
  private static final String SYMBOL = "symbol:";

  /** The line of a compiler's message that names where it looked for it. */
  private static final String LOCATION = "location:";

  /** How a compiler's message ends the line of a method whose parameters did not fit. */
  private static final String NOT_APPLICABLE = " is not applicable";

  /** What the compiler says of a constructor whose name is not its class's. */
  private static final String NO_RETURN_TYPE = "invalid method declaration; return type required";

  /**
   * What a writer is told then: the lines are members of a class it cannot name, so a constructor
   * written straight among them can never compile, and the compiler's own words do not say so.
   */
  static final String CONSTRUCTOR_HINT =
      " (a constructor must be inside the class it is named after, and these lines are members of"
          + " a class you cannot name: declare a nested \"static class Name { ... }\" that holds"
          + " the constructor and its fields and initialiser blocks, and create it from outside)";

  /** How the compiler says that code uses a preview API or feature and was compiled without. */
  private static final String PREVIEW_OFF = "disabled by default";

  /** What a writer is told then: the marker that has the code compiled with previews on. */
  static final String PREVIEW_HINT =
      " (this is a preview feature of Java "
          + RELEASE
          + ": set \"preview\" to \"Java "
          + RELEASE
          + "\" and the code is compiled with previews on)";

  /** The methods every object has, which say nothing about a type. */
  private static final Set<String> OF_OBJECT =
      Arrays.stream(Object.class.getMethods()).map(Method::getName).collect(Collectors.toSet());

  /**
   * A code-and-output poster's lines as a whole file with a {@code main} method: the imports the
   * snippets get, then class {@value #PROOF_CLASS} around the lines.
   */
  static List<String> asProgram(final List<String> lines) {
    final List<String> file = new ArrayList<>(HEAD.replace(CLASS_LINE, "").lines().toList());
    file.add("class " + PROOF_CLASS + " {");
    file.addAll(lines);
    file.add("}");
    return List.copyOf(file);
  }

  /** How long a snippet may run before it is stopped. */
  static final int RUN_SECONDS = 5;

  /** The class of a proof program. */
  static final String PROOF_CLASS = "Proof";

  private static final ExecutorService READERS = Executors.newVirtualThreadPerTaskExecutor();

  /** How much of what a snippet prints is kept. */
  static final int MAX_OUTPUT = 8000;

  /** What a snippet that is run may not touch: other processes, files, the network, the exit. */
  private static final Pattern FORBIDDEN =
      Pattern.compile(
          "\\b(Runtime|ProcessBuilder|ProcessHandle|Files|Socket|ClassLoader|System\\.exit"
              + "|System\\.in|System\\.setProperty|System\\.getenv)\\b|java\\.(io|nio|net|lang\\.reflect)\\.");

  /**
   * What running a snippet came to.
   *
   * @param output what it printed, one string, or empty when it could not run
   * @param problem why it could not run, or empty
   */
  public record Run(String output, Optional<String> problem) {}

  private final @Nullable JavaCompiler compiler;

  public CodeCheck() {
    this(ToolProvider.getSystemJavaCompiler());
  }

  CodeCheck(final @Nullable JavaCompiler compiler) {
    this.compiler = compiler;
  }

  /** Whether this runtime has a compiler; without one nothing can be checked. */
  public boolean available() {
    return compiler != null;
  }

  /**
   * Compiles lines of Java as the body of a class.
   *
   * @param lines the code, one line each
   * @param preview whether the code uses a preview feature of Java 27
   * @return what the compiler first complained about, or empty when it compiled
   */
  public Optional<String> problem(final List<String> lines, final boolean preview) {
    if (compiler == null) return Optional.empty();
    final String code = String.join("\n", lines);
    final Optional<String> forbidden = forbidden(code);
    if (forbidden.isPresent()) return forbidden;
    final String source = HEAD + code + "\n}\n";
    final DiagnosticCollector<JavaFileObject> found = new DiagnosticCollector<>();
    final List<String> options = new ArrayList<>(List.of("-proc:none", "--release", RELEASE));
    if (preview) options.add("--enable-preview");
    final StandardJavaFileManager standard = compiler.getStandardFileManager(found, null, null);
    final JavaFileObject unit =
        new SimpleJavaFileObject(URI.create("string:///Snippet.java"), JavaFileObject.Kind.SOURCE) {
          @Override
          public CharSequence getCharContent(final boolean ignoreEncodingErrors) {
            return source;
          }
        };
    final boolean ok =
        compiler.getTask(null, discarding(standard), found, options, null, List.of(unit)).call();
    if (ok) return Optional.empty();
    return found.getDiagnostics().stream()
        .filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
        .findFirst()
        .map(
            d ->
                "line "
                    + (d.getLineNumber() - HEAD.lines().count())
                    + ": "
                    + said(d.getMessage(null)))
        .or(() -> Optional.of("the code does not compile"));
  }

  /**
   * A compiler's message in one line: its first line and, when it could not find a symbol, which
   * one and where it looked ("cannot find symbol: method globalArena() in interface
   * MemorySegment"), with the methods that type does have, so a writer who remembers an API wrongly
   * is told the real one.
   */
  static String said(final String message) {
    final String first = message.lines().findFirst().orElse("");
    if (first.startsWith(WRAPPER_TWICE)) return WRAPPED_HINT;
    final Optional<String> symbol = part(message, SYMBOL);
    if (symbol.isEmpty()) {
      return first
          + candidates(message)
          + (NO_RETURN_TYPE.equals(first) ? CONSTRUCTOR_HINT : "")
          + (first.contains(PREVIEW_OFF) ? PREVIEW_HINT : "");
    }
    return first
        + ": "
        + symbol.get()
        + part(message, LOCATION)
            .filter(l -> !IN_WRAPPER.equals(l))
            .map(l -> " in " + l.replace(WRAPPER + ".", "") + methods(l))
            .orElse("")
        + outside(symbol.get());
  }

  /**
   * What to say of a symbol that was not found because it is a type of a package a tip's code must
   * not use ("class IOException", "variable Files"), or nothing.
   */
  private static String outside(final String symbol) {
    final String name = symbol.substring(symbol.lastIndexOf(' ') + 1);
    return OUTSIDE.stream()
        .filter(p -> found(p + "." + name).isPresent())
        .findFirst()
        .map(p -> " (" + name + " is of " + p + ")" + NO_FILES_HINT)
        .orElse("");
  }

  /** Why code is refused unseen: it names something a tip's code must not use; or empty. */
  private static Optional<String> forbidden(final String code) {
    final Matcher forbidden = FORBIDDEN.matcher(code);
    if (!forbidden.find()) return Optional.empty();
    return Optional.of(
        USES + forbidden.group().strip() + ", which a tip's code must not use" + NO_FILES_HINT);
  }

  /**
   * The methods a compiler's message says were there to call but did not fit the arguments ("no
   * suitable method found"), or nothing.
   */
  private static String candidates(final String message) {
    final List<String> there =
        message
            .lines()
            .map(String::strip)
            .filter(l -> l.endsWith(NOT_APPLICABLE))
            .map(l -> l.substring(0, l.length() - NOT_APPLICABLE.length()))
            .toList();
    return there.isEmpty() ? "" : " (there is: " + String.join("; ", there) + ")";
  }

  /** What follows a label on a line of a compiler's message. */
  private static Optional<String> part(final String message, final String label) {
    return message
        .lines()
        .map(String::strip)
        .filter(l -> l.startsWith(label))
        .findFirst()
        .map(l -> l.substring(label.length()).strip());
  }

  /**
   * The methods of the type a location ends with ("interface MemorySegment", "variable x of type
   * Linker"), if it is a type of the imported packages or of java.lang; else nothing.
   */
  static String methods(final String location) {
    final String type = location.replaceAll("<.*", "").replaceAll(".*\\s", "");
    final String simple = type.substring(type.lastIndexOf('.') + 1);
    // The compiler names a type in full ("java.lang.foreign.MemorySegment") or by its own name.
    return Stream.concat(
            Stream.of(type),
            Stream.concat(IMPORTS.stream(), Stream.of("java.lang")).map(p -> p + "." + type))
        .flatMap(n -> found(n).stream())
        .findFirst()
        .map(
            c ->
                Arrays.stream(c.getMethods())
                    .map(Method::getName)
                    .filter(n -> !OF_OBJECT.contains(n))
                    .distinct()
                    .sorted()
                    .collect(Collectors.joining(", ", " (" + simple + " has: ", ")")))
        .orElse("");
  }

  private static Optional<Class<?>> found(final String name) {
    try {
      return Optional.of(Class.forName(name));
    } catch (final ClassNotFoundException | LinkageError e) {
      return Optional.empty();
    }
  }

  /**
   * Runs lines of Java that declare a {@code main} method, in a child JVM with a small heap, no
   * environment and {@value #RUN_SECONDS} seconds, and returns what they print. Code that is not
   * meant to run (files, network, other processes, the exit) is refused unseen. Call it after
   * {@link #problem} found the code compiles.
   *
   * @param lines the code, one line each
   * @param preview whether the code uses a preview feature of Java 27
   */
  public Run run(final List<String> lines, final boolean preview) {
    final String code = String.join("\n", lines);
    return execute(HEAD + code + "\n}\n", code, WRAPPER, false, preview);
  }

  /**
   * Compiles and runs a whole Java file whose class {@value #PROOF_CLASS} has a {@code main}
   * method, as {@link #run} does, and returns what it prints. A program that throws fails, which is
   * how a proof says that a claim is false.
   *
   * @param lines the file, one line each
   * @param preview whether the code uses a preview feature of Java 27
   */
  public Run runProgram(final List<String> lines, final boolean preview) {
    final String source = String.join("\n", lines) + "\n";
    return execute(source, source, PROOF_CLASS, true, preview);
  }

  private Run execute(
      final String source,
      final String scanned,
      final String main,
      final boolean program,
      final boolean preview) {
    if (compiler == null) return new Run("", Optional.of("this runtime has no Java compiler"));
    final Optional<String> forbidden = forbidden(scanned);
    if (forbidden.isPresent()) return new Run("", forbidden);
    final Path dir = temp();
    try {
      final Path file = dir.resolve(main + ".java");
      Files.writeString(file, source);
      final List<String> javac = new ArrayList<>(List.of("-proc:none", "--release", RELEASE));
      if (preview) javac.add("--enable-preview");
      javac.addAll(List.of("-d", dir.toString(), file.toString()));
      final ByteArrayOutputStream errors = new ByteArrayOutputStream();
      if (compiler.run(null, null, errors, javac.toArray(String[]::new)) != 0) {
        return new Run(
            "",
            Optional.of(
                program
                    ? "the proof does not compile: " + firstError(errors, main)
                    : "the code does not compile"));
      }
      return start(dir, preview, main, program);
    } catch (final IOException e) {
      throw new UncheckedIOException(e);
    } finally {
      delete(dir);
    }
  }

  /** The compiler's first error, without the temporary directory it names. */
  private static String firstError(final ByteArrayOutputStream errors, final String main) {
    return errors
        .toString(StandardCharsets.UTF_8)
        .lines()
        .filter(l -> l.contains(": error: "))
        .findFirst()
        .map(l -> l.substring(l.indexOf(main + ".java")))
        .orElse("the compiler refused it");
  }

  private static Run start(
      final Path dir, final boolean preview, final String main, final boolean program)
      throws IOException {
    final List<String> command = new ArrayList<>();
    command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
    if (preview) command.add("--enable-preview");
    command.addAll(List.of("-Xmx64m", "-XX:TieredStopAtLevel=1", "-cp", dir.toString(), main));
    final ProcessBuilder builder = new ProcessBuilder(command).directory(dir.toFile());
    builder.redirectErrorStream(true);
    builder.environment().clear();
    final Process process = builder.start();
    final Future<String> printing = READERS.submit(() -> read(process.getInputStream()));
    final String printed;
    try {
      // The stream ends when the process closes its output, so what was printed is all there is.
      printed = printing.get(RUN_SECONDS, TimeUnit.SECONDS);
      if (!process.waitFor(RUN_SECONDS, TimeUnit.SECONDS)) throw new TimeoutException();
    } catch (final TimeoutException | ExecutionException e) {
      return new Run("", Optional.of("the code ran for more than " + RUN_SECONDS + " seconds"));
    } catch (final InterruptedException e) {
      Thread.currentThread().interrupt();
      return new Run("", Optional.of("the run was interrupted"));
    } finally {
      process.destroyForcibly();
    }
    if (printed.startsWith("Error: Main method not found")) {
      return new Run(
          "",
          Optional.of(
              program
                  ? "the proof has no main method in class " + PROOF_CLASS
                  : "the lines have no main method of their own: do not wrap them in a class declaration"));
    }
    if (process.exitValue() != 0) {
      return new Run("", Optional.of("the code failed when run: " + failure(printed)));
    }
    return new Run(printed, Optional.empty());
  }

  /**
   * The line that says why a run failed: a failed check's, else the exception's, else the first
   * line of what was printed.
   */
  private static String failure(final String printed) {
    return printed
        .lines()
        .filter(l -> l.contains("AssertionError: FALSE: "))
        .findFirst()
        .or(() -> printed.lines().filter(l -> l.startsWith("Exception in thread")).findFirst())
        .or(() -> printed.lines().findFirst())
        .orElse("exit code");
  }

  /** The start of a stream, and the rest drained, so a chatty snippet can't block or fill up. */
  private static String read(final InputStream in) throws IOException {
    try (in) {
      final byte[] head = in.readNBytes(MAX_OUTPUT);
      in.transferTo(OutputStream.nullOutputStream());
      return new String(head, StandardCharsets.UTF_8);
    }
  }

  private static Path temp() {
    try {
      return Files.createTempDirectory("java-tips-run");
    } catch (final IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static void delete(final Path dir) {
    try (var files = Files.walk(dir)) {
      files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
    } catch (final IOException e) {
      // A temporary directory that stays is not worth failing a tip for.
    }
  }

  /** A file manager that throws the compiled classes away. */
  private static ForwardingJavaFileManager<StandardJavaFileManager> discarding(
      final StandardJavaFileManager standard) {
    return new ForwardingJavaFileManager<>(standard) {
      @Override
      public JavaFileObject getJavaFileForOutput(
          final Location location,
          final String className,
          final JavaFileObject.Kind kind,
          final FileObject sibling) {
        return new SimpleJavaFileObject(
            URI.create("mem:///" + className.replace('.', '/') + kind.extension), kind) {
          @Override
          public OutputStream openOutputStream() {
            return new ByteArrayOutputStream();
          }
        };
      }
    };
  }
}
