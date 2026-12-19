# Java Tips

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
   that fails is told why to the next, three tries.
4. **Accept or veto the poster**: a veto asks for a redraw of the same tip (the reason goes to the
   writer) or drops the tip for another.
5. **Post**: copy the picture (`/api/tips/<id>/poster.png`) and the text (`post.txt`); press "I posted it".

All of it is `tips.json` in `java-tips.data-dir`; a poster is drawn on request from its content.

## First slice, and what is not built

Built: the round, the pool (39 topics), one template (before and after), Java2D lettering (every word
set by the app, no browser needed), the compile check, the second-model check, the page.

Not built: more templates (flow, hierarchy, code with output), models adding candidate topics to the
pool, running code that claims an output (needs cluster-build#51), Spring snippets compiled against a
small project (a Spring tip is plain sentences for now), posting through LinkedIn's API,
the morning briefing, `run.sh`/launchd/container deploy, an entry in cluster-build and CI.

The compile check needs a JDK, not a JRE; without a compiler a tip says so in its note.

## Build

```bash
./gradlew check       # Spotless, PMD, Error Prone, tests, JaCoCo 95% gates, ArchUnit
./gradlew bootJar && java -jar build/libs/java-tips-1.0.0.jar    # http://localhost:8100
```

`OllamaChat` is a copy of Trivia Quiz's (a candidate for app-commons).
