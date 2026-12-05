# AniVerse performance after the rebuild

## Measurement status

**No frame-time numbers were produced.** This workspace has no Android device or emulator, so the
required cold-start, scroll, tab-switch and search measurements could not be run. The definition of
"60 fps" is therefore **not verified** here.

What was verified is listed below, with the exact checks.

Use `docs/perf-before.md` for the scenario definitions and commands. Run them on a physical device
against the `benchmark` build type before treating the performance goal as met.

## Status of `feat/anilab-hybrid`

Everything in this branch was written through the GitHub API from an environment without the Android
SDK, Gradle cache or a device. **No commit on this branch has been compiled, unit-tested, profiled or
installed.** Treat the table at the bottom as the last verified state of `main`, not as a result for
this branch. The specific things that need a machine:

| Item | State on this branch |
| --- | --- |
| Kotlin compilation of the new code | **not run** |
| `:app:testDebugUnitTest` (incl. new `VideoSelector`, `AudioVariantDetector`, `SettingsCodec` tests) | **not run** |
| Baseline profile generation (`:baselineprofile:generateBaselineProfile`) | **generator committed, never executed — needs a device** |
| `baseline-prof.txt` in `app/src/main/` | **not committed — it can only be produced by a device run** |
| Compose compiler stability report | **not run** |
| Frame timings / jank % on the benchmark APK | **not run — no device** |

### What to run first

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleBenchmark
./gradlew :app:installBenchmark
./gradlew :baselineprofile:generateBaselineProfile   # device attached, benchmark build installed
```

The generator writes `baseline-prof.txt` next to `BaselineProfileGenerator.kt` (it is configured with
`saveInSrc = true`); copy the generated file into `app/src/main/baseline-prof.txt` and commit it only
after it has been produced by a real device run. Do not hand-write it.

### Frame timing commands

The benchmark APK has its own application id, so the package in the commands must match it:

```bash
adb shell dumpsys gfxinfo app.aniverse.local.benchmark reset
adb shell am start -W -n app.aniverse.local.benchmark/app.aniverse.local.MainActivity
# repeat the six scenarios in docs/perf-before.md, then:
adb shell dumpsys gfxinfo app.aniverse.local.benchmark
```

The debug APK (`app.aniverse.local`) is debuggable and therefore much slower. Judge smoothness only on
the benchmark/release-like APK; the CI workflow publishes it as `AniVerse-benchmark-apk`.

## Changes made

### Composition cost

- `Series`, `Episode`, `Category`, `DownloadItem`, `DownloadGroup`, `ContinueWatchingItem`,
  `HistoryEntry`, `RepoExtension`, `InstalledExtension`, `UpdateItem`, `UpdateGroup` and `Settings`
  are annotated `@Immutable` (the repository never mutates these lists in place).
- Strong skipping is enabled in `app/build.gradle.kts`; the generated report
  `app/build/compose_compiler/app_debug-classes.txt` contains **no unstable classes**.
- Lazy rows, grids and episode lists pass stable `key`s and `contentType`s. Library list and grid
  share one model list; episode rows key by episode id.
- Scroll-linked work uses `graphicsLayer` / lazy-list scroll offsets instead of recomposing the
  screen: the Home top bar and the Details header parallax read the list state inside modifiers.
- State is collected with `collectAsStateWithLifecycle`; screens expose render-ready state from their
  ViewModels.

### Images

- One shared Coil loader with a 180 ms crossfade, a memory cache capped at 20% of app memory and a
  256 MiB disk cache (`AniVerseApp`).
- Poster/grid images are measured by their composable size (Coil's default request sizing), so the
  loader does not decode at source resolution. The hero is the one intentionally large request.

### Work off the main thread

- Repository mapping, extension calls and database streams stay in `viewModelScope`/IO, as before.
- Search debounces 300 ms and runs at most **three source searches concurrently** with a
  `Semaphore`; a new keystroke cancels the previous search job.
- Home source fan-out is capped at three concurrent loads, with per-source error isolation.

### Visual cost

- No blur in scrolling content; scrims are gradients and the circular card buttons are flat
  translucent fills.
- Gradients are drawn in a single `Modifier.background` per layer, not nested composables.
- No legacy M2 components remain in the Compose UI; the only `androidx.compose.material` imports are
  `material.icons`, which are vectors and do not bring the M2 design system.

### Startup

- The splash screen is held until the DataStore settings flow emits, so the first composition already
  has the correct mode, palette, AMOLED and accent. There is no second full theme swap at startup.
- The app is edge-to-edge; system bar icon contrast is applied by `applySystemBars`.

### Added on this branch

- `:baselineprofile` is a `com.android.test` module targeting `:app`, with a
  `BaselineProfileGenerator` that walks Home, My List, tabs, search and Details, and a
  `Macrobenchmarks` class with six `@Macrobenchmark` scenarios (cold start, home scroll, My List grid
  scroll, tab switching, search typing, open Details and play).
- CI builds and uploads the minified `benchmark` variant as `AniVerse-benchmark-apk`, and attaches it
  to GitHub releases alongside the debug APK.
- Debug builds install a logging-only `StrictMode` (`AniVerseApp`), so accidental disk or network
  access on the main thread shows up in logcat during development without changing release behavior.
- R8 keeps were narrowed to the extension API, OkHttp/Okio, Room generated code and the extension
  reflection entry points, which gives R8 more to shrink in the benchmark build.

### Player work that affects start latency

- One `ExoPlayer` per player screen instead of one per selected link, built with a shared
  `OkHttpClient` (`PlayerHttpClient`) instead of a new client per link.
- `DefaultLoadControl` buffers 30 s / 120 s, a 200 MB `SimpleCache` backs remote playback, and the
  cache is released with the screen.

## Checks actually run

These are the results recorded on `main` before this branch (see the status table above for what is
unverified here):

| Check | Result |
| --- | --- |
| `:app:compileDebugKotlin` | passed |
| `:app:compileBenchmarkKotlin` | passed (release-like, non-debuggable variant) |
| `ThemeContrastTest` (all palettes, both modes, custom accents) | passed |
| Compose compiler report, unstable classes | none in app debug classes |
| Frame timings / jank % | **not run — no device** |
| Baseline profile generation | **not run — no device** |

## How to finish the measurement

1. Connect a physical device (API 26+), enable USB debugging.
2. `./gradlew :app:installBenchmark`
3. Run the six scenarios from `perf-before.md` five times each; record p50/p90/p99 and jank %.
4. Cold start: compare `am start -W` total time against the same command on the pre-rebuild build.
5. Add the numbers to this file. Do not replace this section with estimates.
