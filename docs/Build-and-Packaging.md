# Build and Packaging

How the project is packaged and where outputs go.

## Plugin jar

Gradle builds one shaded jar containing Java code and resources under
`src/main/resources`. The Hytale Gradle plugin writes the release version to
`manifest.json`. The main jar contains the Tamework framework assets, but it
does not contain the enabled example NPC, item, progression, or example-only
art graph.

## Packaging model

- Tamework ships as a jar.
- The release jar embeds Creditor so `/credits` does not require another mod.
- Tamework keeps its own root `manifest.json` and shades the Patchwork runtime
  into its release jar; it does not advertise Patchwork as a separate plugin.
- Tamework keeps a direct `beacon-runtime` dependency because its
  conventional project is used by `CrashTelemetryService`. Patchwork carries
  the same runtime transitively for its contributed project. The release line
  is Patchwork `1.6.0` with Beacon `2.1.0`, the first versions that run on
  Hytale 0.8; Gradle dependency convergence must select `2.1.0` for both edges.
- Beacon implementation classes are isolated in Tamework’s shaded namespace to
  prevent mixed class loading when other mods embed Beacon. Its process-wide
  registry keys stay unchanged so the embedded copies still coordinate.
- The two telemetry projects are independent: Tamework uses its conventional
  project and the embedded Patchwork runtime contributes a hosted-only
  `patchwork` project. They share one host-local Telemetry provider and one
  writable token per project, while consent remains project-specific.
- For integration details and the breaking package migration, see the
  [Beacon 2.0 migration guide](https://wiki.hytalemodding.dev/mod/beacon/migrate-to-beacon-2-0).
- The SQLite JDBC driver is bundled for the one-time legacy importer. The jar
  keeps only its natives for Windows, Linux, and Mac on x86_64 and aarch64,
  plus Linux-Musl (Alpine containers) on x86_64 and aarch64; `shadowJar`
  excludes every other native and the GraalVM `nativeimage` classes to save
  about 10 MB. Keep `org.sqlite` unrelocated, because the natives' JNI symbols
  are bound to that package name. `packagingTest` opens a database through the
  packaged driver to prove the trimmed jar still loads its native library.
- The shared workspace links both mods' asset files into its `run/mods` tree,
  so edits in Tamework and HyDragon can reload together.

## Optional example asset pack

The example graph is packaged as a separate, opt-in asset pack. Build it with:

```bash
./gradlew exampleAssetPack
```

Gradle writes `build/distributions/Alecs-Tamework-Examples-v<version>.zip`.
`scripts/release/build-package.ps1` builds it with the release jar, and the
release publisher attaches it to each GitHub release as an additional asset.
The pack manifest declares `Alechilles:Alec's Tamework!` as a dependency. Put
the ZIP beside the Tamework jar and explicitly enable it only when you need
the sample livestock, items, configs, translations, and art. The pack is
disabled by default. Do not install or enable it on a library-only production
server. Reusable framework media stays in the main jar. This includes the
Nametag and Soul Lantern models, textures, icons, particles, and audio that
dependent mods reference.

## Development workspace

From the `Modding` directory, stage both projects and run one server:

```bash
./gradlew stageAllModAssets
./gradlew runAllMods
```

The default patchline is release. Use `-Phytale_patchline=pre-release` with a
matching `-Phytale_version` when testing a prerelease game build.

## Output and versioning

- Gradle output is written under `build/`.
- `gradle.properties` is the source of the mod and dependency versions.
- If a packaged manifest has the wrong version, run a clean build.

For local development installs, keep the manifest's normal mod version when
dependent mods require a stable version range. Hytale excludes prerelease
versions such as `4.0.0-formation-dev` from ranges such as `>=4.0.0 <5.0.0`.
Put development labels in the JAR filename only, and verify the embedded
`manifest.json` before installing.

## Verification

Run the test suite before packaging:

```bash
./gradlew test packagingTest
./gradlew validateManifest assemble
jar tf "build/libs/Alecs-Tamework-v<version>.jar" | rg -i 'Mob_Tamework_Example|Spawner_Tamework_Example|Tamework_Nametag_Example|Tamework_Command_Whistle_Example|Tw[A-Za-z]*Example'
unzip -l "build/distributions/Alecs-Tamework-Examples-v<version>.zip"
```

`packagingTest` loads the built shaded jar in an isolated classloader and
executes Patchwork's packaged version/optional-telemetry behavior. The first
archive check should return no enabled example entries. The example ZIP should
list the optional graph and its manifest.

It is a behavior smoke test, not a ZIP-entry inventory check. Dependency
convergence can be inspected with:

```bash
./gradlew dependencyInsight --dependency beacon-runtime --configuration runtimeClasspath
```

The expected selected version is `2.1.0`, whether Beacon is reached directly
from Tamework or transitively through Patchwork.

Tamework and Patchwork expose separate telemetry consent entries. The
contributed Patchwork project is hosted-only in this release. Do not document
live same-ID replacement or failover: after replacing an elected embedded
runtime, restart the server before expecting the new candidate to write.

Use the release-preparation workflow before publishing to validate versions,
release notes, assets, and the final artifact. Runtime verification should
cover the ordinary no-claims configuration and the direct SimpleClaims
integration used for breeding limits and tamed-companion damage.

The [Persistence Replacement Release Checklist](Persistence-Replacement-Release-Checklist.md)
records the historical first-release acceptance work for 3.0.0. It describes
the SQLite runtime that 5.0.0 removed and is not a current release checklist.

Tamework does not create or restore complete Hytale world backups. Operators
and hosting platforms remain responsible for consistent world backups. From
5.0.0, companion data lives in `universe/Tamework/Companions`, so a normal
world backup includes it. At the first start, 5.0 imports 3.x and 4.x
databases read-only into that folder and leaves the old files unchanged; 2.x
saves are refused with a notice to run 4.3.x once first. The release requires
Hytale server 0.6.0 or later.
