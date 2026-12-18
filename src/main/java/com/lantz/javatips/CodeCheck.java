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

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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

  private static final String HEAD =
      "import java.util.*;\nimport java.util.function.*;\n"
          + "import java.util.stream.*;\nimport java.util.concurrent.*;\nclass Snippet {\n";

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
    final String source = HEAD + String.join("\n", lines) + "\n}\n";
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
                    + d.getMessage(null).lines().findFirst().orElse(""))
        .or(() -> Optional.of("the code does not compile"));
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
