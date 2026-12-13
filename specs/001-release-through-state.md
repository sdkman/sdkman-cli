---
id: "001"
title: "Release Through State"
status: draft
created: 2026-12-06
depends_on: []
---

# Release Through State

The bash CLI's releases are recorded in two places. Today only one of them is written: the
release workflows set `betaCliVersion` and `stableCliVersion` in the Mongo `application`
document, and every reader of the CLI's version reads that. Phase 3 of the MongoDB to
PostgreSQL move makes the CLI a State candidate, `sdkcli`, with one `UNIVERSAL` row per
release and two tags: `latest` for the beta channel and `stable` for the stable one. The
candidate, its vendor login and the current release `5.24.0` are already in State.

The bash release process also differs from the native CLI's. Every push to `master` cuts a
beta called `latest+<hash>` that overwrites a single rolling GitHub release, and a stable
release is a separate build from a version typed by hand. State's version rules refuse
`latest+<hash>`, a row's URL must stay valid for good, and a stable build should be one that
beta users ran.

This spec makes the release workflows write State as well as Mongo, and moves this
repository onto the native CLI's process, which is specified the same way in
`sdkman-cli-native`
([`specs/003-release-through-state.md`](../../sdkman-cli-native/specs/003-release-through-state.md)
there). A beta is the only build. Promoting it to stable moves a tag and never rebuilds.

*Reference: [`application-end-game.md`](../../../docs/specs/application-end-game.md) §3 and
§4, and [`application-execution-plan.md`](../../../docs/specs/application-execution-plan.md)
step 6, in the meta repo. Grilled on 2026-12-05.*

**Key Properties:**
- Two workflows, `beta.yml` and `promote.yml`, both started by hand only. A push to `master`
  releases nothing.
- A beta bumps the version, builds, publishes a GitHub prerelease and moves `latest`.
- A promote moves `stable` to an existing beta, turns its prerelease into a release and
  announces it. Nothing is rebuilt.
- Every build is the same build: it points at `api.sdkman.io` whichever channel it is for.
- Every release writes Mongo and State. Either write failing fails the release.
- The writes run in their own job, so a failed write is retried without a new version.
- Both writes live once, in a composite action in the shared `sdkman/.github` repository, and
  both CLIs use it.

## Behaviour

### Beta

`beta.yml` ("Beta") is started from the Actions tab with a level, `patch`, `minor` or `major`
(default `patch`). It no longer runs on a push. `release.yml` is removed. Every job fails unless the run was started from `master` (`github.ref` is
`refs/heads/master`). The jobs
run in order:

1. **version**: takes the newest git tag of the form `X.Y.Z` (today `5.24.0`), bumps it at
   the given level, and fails if that tag already exists. Tags are not prefixed with `v`.
2. **build**: runs the tests, then builds the zip with that version, baking in the stable
   APIs (`https://api.sdkman.io/2` and `https://broker.sdkman.io`).
3. **release**: tags the commit and publishes the GitHub release `<version>` with
   `sdkman-cli-<version>.zip`, marked as a **prerelease**. It never replaces another
   version's release. Nothing is announced.
4. **publish**: writes the release (see [Publishing](#publishing)).

Beta and Promote share one concurrency group, so a second run waits for the first.
`release` fails if the tag exists on another commit. If it exists on this commit, `release`
completes the missing release and never replaces an uploaded asset.

### Promote

`promote.yml` ("Promote") is started from the Actions tab with an optional `version`. Every job fails unless the run was started from `master` (`github.ref` is
`refs/heads/master`).

1. **resolve**: works out the target and the kind of promote.
   - The target is the given version, or, when none is given, the version State's `latest`
     tag points at on `UNIVERSAL`. A given version must be a bare `X.Y.Z`. Before any write,
     `resolve` fails unless State answers `200` for the target's `UNIVERSAL` row and the
     GitHub release `<target>` exists.
   - The current stable is the version State's `stable` tag points at on `UNIVERSAL`.
   - The kind is **forward** when the target is newer than the current stable, **no-op**
     when it is the same, and **rollback** when it is older, comparing versions as semver.
2. **publish**: writes the promote (see [Publishing](#publishing)).
3. **release**: for a forward promote, or for a no-op promote whose target is still a GitHub
   prerelease. It turns the prerelease into a full release, marks it latest and announces it
   on Mastodon and Bluesky. A target that is already a full release is left alone and not
   announced. It replaces the release's notes with the commits since the stable version
   `resolve` found, so the announced changelog covers every beta in between.

A no-op promote rewrites the same values in both stores and announces nothing. A rollback moves `stable` back and announces nothing; its GitHub release is left as it is.

### Publishing

Both workflows end their writes in a `publish` job, which runs the `cli-publish` action (see
[The `cli-publish` action](#the-cli-publish-action)). In order:

1. **Mongo.** Sets `betaCliVersion` (beta) or `stableCliVersion` (promote) to the version as
   it is, with no `latest+` prefix.
2. **State.** Logs in as `sdkcli@sdkman.io`, then:
   - for a beta, posts the `UNIVERSAL` row with `tags: ["latest"]`;
   - for a promote, assigns `stable` to the target's `UNIVERSAL` row.

Before writing, `publish` reads State. A beta's `publish` fails if `latest` points at a
newer version. A promote's `publish` fails if `stable` no longer points where `resolve`
found it. Re-running is harmless only while nothing newer has shipped. If either fails, the job fails, and GitHub's "Re-run failed jobs" retries `publish` alone for the
same version, using the outputs of the jobs that passed.

The row's URL is
`https://github.com/sdkman/sdkman-cli/releases/download/<version>/sdkman-cli-<version>.zip`.

### The `cli-publish` action

Both CLIs' release writes live once, as a composite action at `actions/cli-publish` in
`sdkman/.github`, beside the reusable workflows both CLIs already call. Each CLI uses it as
steps of its own jobs, pinned to a release tag (`@v1`), so a push to `sdkman/.github` never
changes how a CLI releases. The action carries its own scripts and tests. Its credentials
are passed in as inputs from the calling repository's secrets.

It runs only in GitHub Actions, never from a shell, so the working agreement's
local-by-default rule does not apply to it: it always targets `https://state.sdkman.io`.

| Command | Does | Expects |
|---|---|---|
| `beta <candidate> <version> <PLATFORM>=<url>...` | reads State's `latest`; sets the beta field in Mongo; logs in and `POST /versions` per row with `visible: true` and `tags: ["latest"]` | `204` per row |
| `promote <candidate> <version> <expected-stable> <PLATFORM>...` | reads State's `stable`; sets the stable field in Mongo; logs in and `POST /versions/tags` assigning `stable` per platform | `204` per platform |
| `resolve <candidate> <tag> <PLATFORM>` | prints the version the tag points at, from State's public read | `200` |

The Mongo field follows from the candidate and the channel: `betaCliVersion` and
`stableCliVersion` for `sdkcli`, `betaNativeCliVersion` and `stableNativeCliVersion` for
`sdkrs`. Any other candidate fails before any write. `bin/release-binary.sh` is removed.

## Business Rules

1. **Fail loudly.** A missing argument or variable fails before any request. Any status other than the expected one, or no answer at all, makes the
   script exit `1`. It prints the status, or the connection error, and State's answer on
   stderr.
   The password is never printed. The Mongo write likewise fails before any write when a
   parameter is missing, and fails when the `mongo` shell does, or when the update does not
   match exactly one `application` document. A failed Mongo write stops the action before
   it writes State.
2. **A beta moves `latest` only.** Posting the row with `tags: ["latest"]` moves `latest` off
   the previous beta. `stable` stays where it is until a promote.
3. **A promote adds `stable` and nothing else.** It assigns the one tag, so the row keeps
   `latest` if it still has it. The tag route needs no URL and changes nothing but that one
   tag. Re-posting a row adds the tags it lists and removes none, but it moves each tag it
   lists, so a re-post tagged `latest` takes `latest` from any newer beta.
4. **One build for both channels.** The channel a user is on lives in their config
   (`sdkman_beta_channel`), and `sdk selfupdate` already picks the beta or stable URLs from
   it. The API host baked into the build plays no part, so every build bakes the stable one,
   and a promoted beta is fit for stable users as it is. `beta.sdkman.io` stays the beta
   install URL.
5. **Fresh reads.** `resolve` adds a cache-buster, because State's public reads are cached at
   the edge for up to ten minutes and a promote often follows its beta closely.
6. **Login rate limit.** State allows five logins per client address a minute. A `429` on
   login waits out the minute once and tries again.
7. **Repository secrets, no environment.** `SDKCLI_PASSWORD` and the `MONGO_*` secrets are
   repository secrets; no job declares an environment. The `master` check on every job
   guards against releasing by accident, not against someone with write access.

## Design Decisions

*Resolved in a grilling session on 2026-12-05.*

- **One process for both CLIs.** The native model of a beta that is promoted already matches
  State's tags, so this repository moves onto it rather than the other way round.
- **Betas by hand, versioned from the tag.** A beta per push would leave a row and a GitHub
  release per commit, for good. The dispatch takes the same levels as the native CLI's, and
  the newest tag is the version source, so no version file is needed.
- **Writes in their own job.** Re-running a whole beta would bump again and cut a new
  version. A separate `publish` job retries only the writes.
- **Promote defaults to State's `latest`.** It promotes what beta users actually run. The
  newest git tag could be a beta whose publish failed.
- **One shared copy, as a composite action.** `sdkman/.github` already holds reusable
  workflows both CLIs call, so both writes live there once rather than as two copies that can
  drift (the two `bin/release-binary.sh` already had). A composite action rather than a
  reusable workflow: it runs as steps of the caller's job and ships its own scripts. When
  Mongo goes in step 12, its write is removed in one place and both CLIs move to `@v2`.
- **No environment.** An environment's only use here was limiting the secrets to `master`,
  and that limit was never set. Repository secrets are simpler, at the cost that anyone
  with write access could read them from a workflow on a branch. `MONGO_*` is duplicated
  across the two CLIs rather than shared at org level, until step 12 removes it (2026-12-13).
- **Mongo until step 12.** The Mongo write stays until every reader of `application` has
  moved to State (execution plan step 12), when it and its secrets are removed.

## Examples

Starting point: in State, `5.24.0` carries `stable` and `latest`. In Mongo, stable is
`5.24.0` and beta is the `latest+<hash>` of the last push to `master`.

| Run | State afterwards | Mongo afterwards | GitHub |
|---|---|---|---|
| Beta, `patch` | `5.24.1` tagged `latest`; `5.24.0` keeps `stable` | beta `5.24.1`, stable `5.24.0` | prerelease `5.24.1` |
| Promote, no version | `5.24.1` carries `stable` and `latest` | beta `5.24.1`, stable `5.24.1` | `5.24.1` is a release, announced |
| Beta, `minor` | `5.25.0` tagged `latest`; `5.24.1` keeps `stable` | beta `5.25.0`, stable `5.24.1` | prerelease `5.25.0` |
| Promote `5.24.1` | unchanged (no-op) | unchanged | unchanged, nothing announced |
| Promote `5.24.0` | `5.24.0` carries `stable` again (rollback) | stable `5.24.0` | unchanged, nothing announced |
| Beta whose State write answers `503` | unchanged; `publish` fails | beta written | prerelease exists; re-run `publish` |

## Out of Scope

- Stopping the push-triggered beta now: disable `Beta Release` in the Actions tab, an
  operations step before any further push to `master`. Mongo's bash beta stays
  `latest+<hash>` until the first new beta writes `5.24.1`.
- Storing `SDKCLI_PASSWORD` and `MONGO_*` as repository secrets: an operations step before
  this merges (execution plan step 6). The `Production` environment is deleted once this has
  released through both writes.
- Creating the `sdkcli` vendor login: done in step 5.
- Building the `cli-publish` action in `sdkman/.github`: built and tagged `v1` before this
  merges, to the behaviour described here.
- The rolling `latest` GitHub release that betas used to overwrite. It stays as it is.
- The CLI's own code. Only the workflows, the build's API host and the two release scripts
  change.
- Removing the Mongo write: execution plan step 12.
- Who reads the State rows: Broker 2 (step 7) and hooks (step 8).

## Acceptance Criteria

- [ ] `release.yml` is gone; `beta.yml` and `promote.yml` are started by hand only, and a push
      to `master` starts neither.
- [ ] A run started from any other branch fails before tagging or writing.
- [ ] A beta's version is the newest `X.Y.Z` tag bumped at the given level, and an existing
      tag fails the run before anything is published.
- [ ] Every build bakes `https://api.sdkman.io/2` and `https://broker.sdkman.io`.
- [ ] A beta publishes a GitHub prerelease `<version>` with `sdkman-cli-<version>.zip` and
      announces nothing.
- [ ] A beta's `publish` sets `betaCliVersion` to the plain version and posts the `sdkcli`
      `UNIVERSAL` row tagged `latest`.
- [ ] A promote with no version promotes the version State's `latest` points at on `UNIVERSAL`.
- [ ] A forward promote assigns `stable`, sets `stableCliVersion`, turns the prerelease into
      the latest release and announces it.
- [ ] A no-op or rollback promote writes both stores and neither changes the GitHub release
      nor announces.
- [ ] A promote never removes `latest` from any row.
- [ ] No job declares an environment; the credentials are repository secrets.
- [ ] This repository writes Mongo and State only through `sdkman/.github`'s `cli-publish`
      action, pinned to a release tag; `bin/release-binary.sh` is gone.
- [ ] `cli-publish` fails on a missing argument, a missing variable, an unexpected answer or
      an unknown candidate, never writes State after a failed Mongo write, and never prints
      a password.
- [ ] `cli-publish` has automated tests against a stub State and a stub Mongo, run on every
      pull request in `sdkman/.github`.
- [ ] The version bump and the promote kind are computed by a script whose tests run on every
      pull request. They cover patch, minor and major bumps, and forward, no-op and rollback
      promotes, including `5.25.10` against `5.25.9`.
