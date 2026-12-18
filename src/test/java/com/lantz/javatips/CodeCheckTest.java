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
}
