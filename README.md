# Java Tips

![Java Tips: a topic becomes before-and-after code, the code is compiled, and the tip becomes a poster](docs/banner.svg)

One Java tip a day (cluster-build#67): the app suggests a tip, the user accepts or vetoes it, an
accepted tip is written, checked and drawn as a poster, and the user posts it on LinkedIn by hand.
A veto brings another suggestion at once; vetoes and their reasons are kept, and a vetoed topic never
comes back. The page is for the home network only: a request that came through the reverse proxy (`X-Forwarded-For`) is refused, and Apache passes nothing on to it.

## The round

1. **Suggest** (`Daily`, 06:00, or the first look at the page): `Suggester` draws a topic from the
   curated pool `src/main/resources/topics.json` that was never offered, with a run of "too basic"
   vetoes raising the level.
2. **Accept or veto** the suggestion (`TipService`). A veto brings the next one.
3. **Write and draw** (`TipWriter`, `Poster`): the write model returns a structured poster
   (headline, point, before and after panels, verdict, post text). It is kept only if its shape fits,
   its code compiles on Java 27 (`CodeCheck`, in-process `javac`, `--enable-preview` for a preview
   tip, marked on the poster), and a second model reading every label and claim answers OK. A try
   that fails is told why to the next, with every earlier refusal, five tries.
   A panel's code is compiled with the packages of `CodeCheck.IMPORTS` imported (the collections,
   streams and concurrency of `java.util`, `java.util.regex`, `java.time`, `java.math`,
   `java.text`, `java.lang.foreign`, `java.lang.invoke`); the prompt names them, and a symbol the
   compiler cannot find is named to the next try. How much code a panel may show is no fixed count
   of lines but the room on the poster: 18 rows, where a line takes a row for every 66 characters
   (`TipWriter.MAX_ROWS`, `ROW`); the writer is asked for 3 to 10 lines, up to 16 when the idea
   needs them. A panel of sentences has at most 12. The two panels together must also leave the
   poster's type at 20 points or more (`Poster.READABLE`), or the poster is refused as too full.
4. **Accept or veto the poster**: a veto asks for a redraw of the same tip (the reason goes to the
   writer) or drops the tip for another.
   A tip whose writing failed can be tried again or given up for another ("Another tip"); one
   given up does not come back.
5. **Post**: copy the picture (`/api/tips/<id>/poster.png`) and the text (`post.txt`); press "I posted it".

The poster is a portrait picture, 1200 x 1500 (4:5, the shape LinkedIn shows largest on a phone).
Its two panels lie one over the other across the full width, so a line of code is seldom broken;
each is as tall as its lines need and they share what is left over. Both are set in one type size,
the largest that fits: up to 26 points, and up to 32 when no line of code would be broken by it.
A flow runs from top to bottom with each step's note beside it, and a hierarchy is an outline, a
box a row, each child indented under its parent.

The poster is set in the app's own fonts, so it looks the same on every host (a container has only
the DejaVu fonts): Noto Sans for the words and JetBrains Mono Medium for the code, in
`src/main/resources/fonts` under the SIL Open Font License (the `OFL-*.txt` files beside them).
After a change of font, redraw the golden posters (`JAVA_TIPS_GOLDEN=update`, see `PosterGoldenTest`).

## Proof

Every poster with code to run comes with a Java file that proves it: on the page, "Download proof",
or `/api/tips/<id>/proof.java`. Run it with `java <file>` (`java --enable-preview --source 27 <file>`
for a preview tip). After the reviewer accepts a poster, the write model is asked in a second
request for a whole file, `class Proof` with a `main`, that holds every line of the poster's code
panels unchanged (white space aside) in a nested class of its own (`Before`, `After`, `Example`) and
adds `check(condition, "claim")` lines on the real values, for example right after a line whose
comment says what a value is or does. The app compiles and runs it (`CodeCheck.runProgram`, the
same sandbox as a code-and-output poster): it is kept only if it compiles, holds the poster's lines
and runs with every check passing, and a check on the constant `true` or `false` is refused. The
file has no limit of size, neither of lines nor of their length nor of the model's reply: it is
there to be run, not to be drawn. A
check that fails means the poster says something false, so the poster is refused and written again
with the failed claim told to the writer. A code-and-output poster's proof is its own program in a
class. Posters with no code to run (flow, hierarchy, text panels, Spring) have none. The picture
and the post text are unchanged by it.

## Proposed topics

The pool grows when the write model proposes topics (`Proposer`): every Monday at 05:00
(`java-tips.propose-cron`) and whenever you press "Ask for more topics" on the page. It is given
every topic that exists or was turned down, and answers six, kept only if they fit the limits
(title 60, point 130 characters, an area of `core`, `spring` or `javaN`, level 1 to 3, one of the
five templates) and are not known already. They wait under "Proposed topics" until you accept or
reject each one; an accepted topic joins the pool (`Topics`), a rejected one is never proposed
again. No more are asked for while eight wait. They are in `proposals.json`. The model writes them
from memory, so read each point for facts before accepting. To see what it proposes:
`JAVA_TIPS_PROPOSE=1 ./gradlew test --rerun --tests '*ProposeLiveTest'`.

All of it is `tips.json` and `proposals.json` in `java-tips.data-dir`; a poster is drawn on request from its content.

## Templates, and what is not built

A topic names its template in `topics.json` (82 topics). A topic may also carry a `note`: facts
the writer and the reviewer are given with it, for an API the write model remembers wrongly (the
Foreign Function and Memory API, which it knows as it was before Java 22). The templates:

- `before-after`: a mistake and its fix, in two panels.
- `explainer`: an example and how it works.
- `code-output`: a small program and what it prints. The program is compiled and run for real in a
  child JVM (small heap, no environment, 5 seconds, output kept to 8,000 characters; code that touches
  files, the network, other processes or the exit is refused unseen), and the tip is refused when
  the output panel differs from what it printed; the next try is told what it did print.
- `flow`: 3 to 5 steps in a row, joined by arrows, each with a note under it.
- `hierarchy`: a tree of up to 10 boxes (at most 8 leaves, 4 levels), given in outline order.

Not built: models adding candidate topics to the pool, Spring snippets compiled against a small
project (a Spring tip is plain sentences for now), posting through LinkedIn's API, the morning
briefing.

The compile check needs a JDK, not a JRE; without a compiler a tip says so in its note, and a
code-and-output tip's output is not checked.

## Build

```bash
./gradlew check       # Spotless, PMD, Error Prone, tests, JaCoCo 95% gates, ArchUnit
./gradlew bootJar && java -jar build/libs/java-tips-1.0.0.jar    # http://localhost:8100
```

`OllamaChat` is a copy of Trivia Quiz's (a candidate for app-commons).
