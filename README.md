# MusicVerse Native

> **MusicVerse Native** is the planned cross-platform, native-first
> evolution of MusicVerse, built around Kotlin Multiplatform and Compose
> Multiplatform.

-   **Status:** Migration planning
-   **Legacy baseline:** MusicVerse `0.5.54.7`
-   **Primary target:** Android
-   **Additional targets:** iOS, Windows, Linux

## Project vision

Build a maintainable, high-performance application with shared Kotlin
code wherever practical, while retaining platform-native integrations
where the operating system requires them.

The migration will progressively replace the existing React, TypeScript,
Vite, and Capacitor application layer. It is not a one-shot rewrite. The
long-term goal is to remove the legacy web runtime from shipped native
applications only after feature parity, reliability, and platform
validation.

## Target platforms

  -----------------------------------------------------------------------
  Platform                Planned technology      Notes
  ----------------------- ----------------------- -----------------------
  Android                 Kotlin, Compose         Primary platform and
                          Multiplatform, Android  first validation target
                          APIs                    

  iOS                     Kotlin Multiplatform,   Full builds, signing,
                          Compose Multiplatform,  and release require
                          iOS APIs                macOS and Xcode

  Windows                 Compose Multiplatform   Validate packaging and
                          Desktop                 desktop integration

  Linux                   Compose Multiplatform   Validate packaging per
                          Desktop                 distribution
  -----------------------------------------------------------------------

### Shared code and platform-specific code

Prefer sharing: - Domain models, business rules, application state, and
use cases - Networking and API clients - Persistence abstractions and
repositories - Playback queue and playlist logic - UI components and
design tokens where supported

Keep platform-specific implementations when required: - Audio output,
background playback, media sessions, and audio focus - Notifications and
system media controls - File access, permissions, and downloads - OS
lifecycle, widgets, and platform integrations - Desktop packaging and
window behavior

Do not force a shared implementation where platform APIs or user
experience require native code.

## Repository layout

The exact structure may evolve during the architecture phase. Create
modules only when the chosen Kotlin Multiplatform template and
architecture call for them.

``` text
MusicVerse-Native/
├── README.md
├── ROADMAP.md
├── docs/
│   ├── catatan/              (semua catatan, termasuk MUSICVERSE_PROGRESS.md)
│   ├── architecture/
│   ├── decisions/
│   └── checkpoints/
├── composeApp/
├── shared/
├── androidApp/
├── iosApp/
├── desktopApp/
└── gradle/
```

## Migration principles

1.  **Preserve the legacy project.** Treat MusicVerse `0.5.54.7` as the
    behavioral reference until replacements are verified.
2.  **Migrate incrementally.** Work in small, reviewable phases from
    `ROADMAP.md`.
3.  **Understand before changing.** Audit existing behavior,
    dependencies, APIs, data formats, and platform-specific code first.
4.  **Prevent regressions.** Record existing behavior and acceptance
    criteria before replacing a feature.
5.  **Build and test continuously.** Every phase must include explicit
    validation results.
6.  **Keep platform boundaries clear.** Shared code must not depend
    directly on Android-only APIs.
7.  **Do not start with broad UI migration.** Establish architecture,
    data contracts, and critical playback foundations first.
8.  **Do not delete legacy code early.** Remove React, TypeScript, Vite,
    or Capacitor components only after replacements are validated and
    cutover is approved.
9.  **Document decisions.** Record important architecture choices and
    trade-offs in `docs/decisions/`.
10. **Protect credentials.** Never commit API keys, tokens, signing
    keys, private certificates, or personal data.

## Development workflow

### Branch strategy

-   `main`: stable, reviewed project state.
-   `development`: integration branch for completed work.
-   `phase-XX-short-name`: isolated work for a roadmap phase or bounded
    task.

Example:

``` bash
git switch development
git pull
git switch -c phase-01-project-audit
```

Merge completed and tested phase branches into `development`; promote
tested milestones to `main`. Do not let multiple AI sessions edit the
same branch concurrently. For a handoff, push the current branch first
and identify the exact commit to continue from.

### Commit guidance

Use small, descriptive commits:

``` text
docs: add native migration roadmap
chore: establish Kotlin Multiplatform project structure
feat(playback): add shared queue model
test(playback): cover queue transition rules
fix(android): handle audio focus loss
```

Do not commit generated build output, local IDE state, secrets, or
machine-specific configuration.

## AI-assisted development handoff

Every AI coding session must:

1.  Read `README.md`, `ROADMAP.md`, and `docs/catatan/MUSICVERSE_PROGRESS.md` before
    changing code.
2.  Inspect the current Git branch and working tree.
3.  Read the relevant existing implementation before replacing it.
4.  Work only on the assigned phase and agreed scope.
5.  Avoid silently skipping requirements or changing unrelated features.
6.  Run relevant tests and builds; report commands and actual results.
7.  Update `docs/catatan/MUSICVERSE_PROGRESS.md` with completed work, changed files,
    test results, known issues, and exact next steps.
8.  Commit and push only when repository access is configured and the
    user has authorized it.
9.  If interrupted by a usage limit, save work, update the checkpoint,
    and report uncommitted changes. Never claim work was pushed if it
    was not.

### Required checkpoint contents

`docs/catatan/MUSICVERSE_PROGRESS.md` should record: - Current roadmap phase and
subtask - Current branch and latest known commit - Completed items -
Files created, modified, or deleted - Tests/builds run and their actual
outcomes - Known bugs, blockers, and unfinished work - Exact next action
for the next session - Decisions requiring user approval

A new AI session must inspect the repository and checkpoint before
continuing. A checkpoint is guidance, not proof that code works.

## Quality gates

A phase is complete only when its acceptance criteria are met. Depending
on the phase, this may include: - Project configuration and dependency
verification - Successful compilation for relevant targets - Unit and
integration tests - Playback and lifecycle tests on real devices where
needed - UI behavior and accessibility checks - Performance and memory
checks - Documentation and checkpoint updates

Do not report a platform as supported merely because shared code
compiles. Validate the actual target build and required platform
integrations.

## Build environment

Requirements depend on the selected Kotlin Multiplatform toolchain: - A
JDK compatible with the project's Gradle and Kotlin versions - The
committed Gradle wrapper - Android SDK for Android builds - macOS and
Xcode for iOS builds, signing, and release validation - Supported
desktop toolchain and packaging dependencies for Windows and Linux

Use versions pinned by the project. Do not upgrade Kotlin, Gradle,
Compose, or major dependencies without checking compatibility and
documenting the change.

## Security

-   Keep secrets out of Git history.
-   Use ignored local configuration or an appropriate secret-management
    mechanism.
-   Revoke and rotate any credential accidentally committed.
-   Do not include user account data, private API responses, or personal
    files in test fixtures.
-   Review permissions and network behavior before release.

## Documentation map

  -----------------------------------------------------------------------
  File or folder                      Purpose
  ----------------------------------- -----------------------------------
  `README.md`                         Project overview and working
                                      agreements

  `ROADMAP.md`                        Multi-phase migration plan and
                                      acceptance criteria

  `docs/catatan/MUSICVERSE_PROGRESS.md`  Current phase status and handoff
                                      checkpoint

  `docs/architecture/`                Architecture diagrams and module
                                      boundaries

  `docs/decisions/`                   Architecture Decision Records

  `docs/checkpoints/`                 Optional archived phase reports
  -----------------------------------------------------------------------

## Current status

MusicVerse is in the planning and preparation stage for a gradual
migration from the existing codebase to Kotlin Multiplatform and Compose
Multiplatform. No migration phase is complete until its implementation,
tests, and acceptance criteria have been verified in the repository.

## License

Choose and add the project's license before public distribution. Until a
license is selected, do not assume third parties have permission to
reuse or redistribute this code.
