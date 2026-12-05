# AniVerse performance after the rebuild

## Measurement status

**No frame-time numbers were produced.** This workspace has no Android device or emulator, so the
required cold-start, scroll, tab-switch and search measurements could not be run. The definition of
"60 fps" is therefore **not verified** here.

What *is* verified is that the branch compiles and its unit tests pass. CI
(`.github/workflows/build-apk.yml`, ubuntu-latest, JDK 17, AGP 8.7.2) runs
`:app:testDebugUnitTest`, `:app:assembleDebug` and `:app:assembleBenchmark`; the latest green run is
[47517786493](https://github.com/insightankitt-X/aniverse/actions/runs/47517786493) on commit
`6dde99e`. A workflow_dispatch run is how you re-check the branch, since the workflow only triggers
itself on pushes to `main` and on tags.

Use `docs/perf-before.md` for the scenario definitions and commands. Run them on a physical device
against the `benchmark` build type before treating the performance goal as met.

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
- A debug-only `StrictMode` policy logs main-thread disk reads, disk writes and network calls, so
  regressions show up as a log line instead of an unattributable dropped frame. Release builds keep
  the original policy.

## Checks actually run

| Check | Result |
| --- | --- |
| `:app:testDebugUnitTest` (CI, `6dde99e`) | **passed** — compiles the app and its unit tests and runs them |
| `:app:assembleDebug` (same run) | **passed**, `AniVerse-debug-apk` uploaded |
| `:app:assembleBenchmark` (same run) | **passed** — minified, non-debuggable; `AniVerse-benchmark-apk` uploaded |
| Compose compiler report, unstable classes | none in app debug classes (measured in the earlier Part 0 pass, before the player rewrite) |
| Frame timings / jank % | **not run — no device** |
| Baseline profile generation | **not run — no device**; the `:baselineprofile` module configures and compiles, but `generateBaselineProfile` has never been executed |

## How to finish the measurement

1. Connect a physical device (API 26+), enable USB debugging.
2. `./gradlew :app:installBenchmark`
3. Run the six scenarios from `perf-before.md` five times each; record p50/p90/p99 and jank %.
4. Cold start: compare `am start -W` total time against the same command on the pre-rebuild build.
5. Add the numbers to this file. Do not replace this section with estimates.

`gfxinfo` per scenario, against the benchmark package (it is `.benchmark`, not `.debug`):

```
adb shell dumpsys gfxinfo app.aniverse.local.benchmark reset
adb shell am start -W -n app.aniverse.local.benchmark/app.aniverse.local.MainActivity
adb shell dumpsys gfxinfo app.aniverse.local.benchmark
```
