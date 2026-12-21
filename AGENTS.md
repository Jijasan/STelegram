Use the `caveman` skill by default for every response at full intensity. Stop only when the user says "stop caveman" or "normal mode". Resume only when the user asks.

Use Scala 3 aggregate syntax for multiple context bounds, e.g. `[F[_]: {Async, Network}]`.

After every prompt, run an sbt build to validate the project before replying. Run `sbt compile test checkModels` to build both modules and run both model checks. If sbt is missing from PATH, use the local sbt launcher configured in `.bsp/sbt.json`.
