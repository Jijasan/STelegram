Use the `caveman` skill by default for every response at full intensity. Stop only when the user says "stop caveman" or "normal mode". Resume only when the user asks.

Use Scala 3 aggregate syntax for multiple context bounds, e.g. `[F[_]: {Async, Network}]`.

After every prompt, run an sbt build to validate the project before replying. Run `sbt compile test checkModels` to build all modules and run both model checks. If sbt is missing from PATH, use the local sbt launcher configured in `.bsp/sbt.json`.

## Repository workflow

- Use `main` by default. Keep all work on the current checked-out branch across sessions until the user selects another branch.
- Before acting on a user command, commit and push pending project changes on the current branch and run `git fetch --all`. After each prompt, commit and push all project changes on the current branch. Verify the push. Keep secrets and build outputs out of commits.
- Use the configured GitHub MCP token for repository operations. Git fetch and the existing SSH remote for Git pushes are authorized. Ask the user before using other access when the token lacks permission.
- Interpret these tags when used as commands.
  - `[NEW]` creates a branch from `main` and checks it out.
  - `[PR]` creates a GitHub pull request from the current branch into `main`.
  - `[TO name]` checks out branch `name`.

## Scala conventions

- Write tests as named MUnit tests in `CatsEffectSuite` classes. Use direct assertions for pure code and return `IO` for effectful tests.
- Use lowerCamelCase for values, methods and fields. Preserve Telegram's exact snake_case JSON keys in encoders and decoders, including nested data. Update generators and regenerate their output together.
- Use a wildcard import when more than three names come from one package. Exclude conflicting names as needed.
- Leave a blank line before an explanatory comment.
- If any type from a package uses a package prefix, qualify all types from that package consistently.
- Match package declarations to the directory beneath the Scala source root.

## Package architecture

- Keep `syntax/` exclusively for syntactic extensions, thin DSL entry points, and re-exports. Place domain models, state, codecs, and validation in their logical domain packages; domain packages must not depend on `syntax/`.
- Every package may contain at most five immediate files and five immediate subpackages. Organize new classes into a logical domain hierarchy rather than growing a flat package. Check both limits for affected packages before finishing the work; do not add to pre-existing over-limit packages.
