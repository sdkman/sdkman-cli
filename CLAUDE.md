# CLAUDE.md

Operational guardrails for sdkman-cli. Keep this concise and operational — architecture and domain details belong in the code.

## Project Overview

SDKMAN! CLI is a bash tool for managing parallel versions of SDKs on Unix-based systems. The bash scripts in `src/main/bash/` are sourced into the user's shell; tests are Groovy (Spock specs and Cucumber features).

The project is in **maintenance mode**: only bug fixes are accepted. New features go to the Rust rewrite (sdkman-cli-native).

## Build & Run

- **Build:** `./gradlew build`
- **Clean:** `./gradlew clean`
- **API environment:** `-Penv=local|beta|stable` (default `local`, which points at `http://localhost:8080/2`; tests stub it with WireMock)

## Validation

Run after every implementation to get immediate feedback:

- **JDK 11 required:** `.sdkmanrc` pins `java=11.0.17-tem`. Prefix every Gradle command with `JAVA_HOME=$HOME/.sdkman/candidates/java/11.0.17-tem`. Never run `sdk env install` or `sdk default`: they prompt and can change the machine's default java.

- **Full suite (verification gate):** `./gradlew clean test` (what CI runs; Spock specs and all Cucumber features)
- **One Spock spec:** `./gradlew test --tests sdkman.specs.EnvCommandSpec`
- **Cucumber features only:** `./gradlew test --tests sdkman.cucumber.RunCukeTests` (all features; features tagged `@manual` or `@review` are excluded)
- **Results:** `build/test-results/test/TEST-*.xml`

## Tests

- **Spock specs:** `src/test/groovy/sdkman/specs/` (e.g. `EnvCommandSpec`), built on `sdkman.support.SdkmanEnvSpecification`, which sets up a throwaway SDKMAN dir, runs bash, and stubs `curl` and `uname` (`CurlStub`, `UnameStub`).
- **Cucumber features:** `src/test/resources/features/*.feature`, steps in `src/test/groovy/sdkman/steps/`. The API is stubbed with WireMock via `src/test/groovy/sdkman/stubs/WebServiceStub.groovy`.
- Never call a real API from a test.
- Cover happy and unhappy paths. Write the test first, and see it fail before the fix.

## Key Conventions

- `src/main/bash/sdkman-main.sh` routes commands; each command lives in its own `sdkman-<command>.sh`. `sdkman-init.sh` does platform detection and shell setup.
- The scripts are sourced into interactive **bash and zsh**, including the macOS system bash 3.2. Use only constructs that work in both shells and in bash 3.2: no associative arrays and no `mapfile`; `${var,,}` / `${var^^}` only behind a `BASH_VERSINFO` check with a fallback (see `sdkman-path-helpers.sh`). Branch on `$zsh_shell` where the shells differ (e.g. `BASH_REMATCH` vs `match`).
- Quote every expansion that holds a path, candidate or version.
- Internal functions are prefixed `__sdkman_`; command entry points are `__sdk_<command>`.

## Git Commit

* Use **fine-grained** atomic Git commits with small incremental changes. **NO BULK COMMITS PLEASE!**
* Use Conventional Commits for well structured commit messages: https://www.conventionalcommits.org/en/v1.0.0/
