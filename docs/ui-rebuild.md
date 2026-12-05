# AniVerse UI rebuild

## Structure

```
Home ──────────────── hero pager, Continue watching, Top Airing, Trending, Latest, per-source rows
Schedule ──────────── My List's old Updates data, week strip + grouped release cards
My List ───────────── old Library, segmented (All / Watching / Downloaded / categories), grid or list
Profile ───────────── Downloads, Extensions, Repositories, History, Settings, Appearance, About
Search ────────────── top bar on Home; pinned field, recent searches, filters, aggregated poster grid
Details ───────────── parallax artwork header, palette tint, poster overlap, episodes, related
```

Bottom navigation is exactly four tabs. Search is not a tab. Notifications open Schedule, which is
where new episode/extension activity is shown.

## Design system

`ui/components` contains the shared kit: `AniTopBar`, `AniLargeHeader`, `PosterCard`, `PosterGrid`,
`PosterRow`, `ContinueWatchingCard`, `SectionHeader`, `PillButton`, `GenreChip`, `StatusChip`,
`EpisodeRow`, `SegmentedToggle`, `AniBottomSheet`, `EmptyState`, `ErrorState`, `LoadingState`,
`PosterGridSkeleton`. Colors and shapes come from `MaterialTheme`; the only fixed colors live in
`ui/theme/Palette.kt` (`AniRatingYellow`, the white rating chip, HD chip) and are exposed through
`LocalAniColors`.

All screens use the same dark-first scheme. Light mode uses white/very light surfaces with the same
accent. Posters are 12 dp, cards 16 dp, buttons and chips pill-shaped, sheets 28 dp top corners.

## Theme engine

`ThemePalette` (in `domain/model/Models.kt`) is the single registry:

| Entry | Character |
| --- | --- |
| `CRIMSON` | default vivid red |
| `MIDNIGHT` | blue-violet |
| `SAKURA` | pink |
| `OCEAN` | teal/cyan |
| `FOREST` | green |
| `SUNSET` | orange |
| `MONOCHROME` | neutral greys |
| `DYNAMIC` | Material You, Android 12+ only |

Each palette derives a full dark and light Material 3 scheme from a seed in `ui/theme/Palette.kt`,
with `contrastOn()` choosing black or white text by measured contrast. `ThemeContrastTest` checks
primary, background, surface, surfaceVariant, primaryContainer, secondaryContainer, error and
errorContainer pairs for WCAG AA (4.5:1) in both modes.

`ThemeRepository` persists palette, mode, AMOLED, accent ARGB and reduce motion in DataStore. The
splash is held until the first settings emission. Theme changes animate via `animateColorAsState` in
`AniVerseTheme`.

The five static Plus Jakarta Sans weights are fetched by `.github/workflows/build-apk.yml` before
Gradle runs, so the built APK always bundles them while the repository stays source-only. The SIL
Open Font License is committed at `docs/licenses/PlusJakartaSans-OFL.txt`.

### Add a theme

1. Add one entry to `ThemePalette` and one case to `PaletteSpec` in `ui/theme/Palette.kt`
   (`lightPrimary`, `darkPrimary`, plus optional secondary/tertiary/tint seeds).
2. That's it — `ThemePalette.entries` drives the Appearance picker, and the scheme builder and
   contrast test pick it up automatically.

## Motion

`ui/theme/Motion.kt` holds the durations and springs. `MotionSpec` exposes fade-through/slide
transitions for nav, press scale, and staggered entrance. `AnimatedContent` handles loading/empty/
error/content swaps. Tabs use shared-axis transitions; lists key their items so removals animate.
`LocalReduceMotion` and the in-app toggle disable entrance/press animations while keeping state
changes instant.

## Audio variants: Sub, Dub and Raw

Extensions describe audio in incompatible ways, so the app normalises it once:

- `domain/model/Models.kt` defines `AudioLanguage { SUB, DUB, RAW, UNKNOWN }` and
  `AudioVariant(language, languageTag, evidence)`.
- `data/AudioVariantDetector` decides the variant with a fixed priority: explicit audio-track tags,
  then the extension's hint, then a whole-token keyword in the video/hoster title, then the episode
  name, and only a `dub` suffix on the series title last. Matching is token-based, so "Subaru" is not
  Sub and "Dubai" is not Dub.
- `domain/VideoSelector` ranks links by audio tier first, then the extension's `preferred` flag, then
  resolution, then https. A manual quality pick narrows the ranking but still never returns a link
  whose audio obviously mismatches the choice.
- The extension API (`source-api` `Video`) gained optional `audioTracks`, `audioVariant`, `preferred`
  and `timestamps` fields. `AniyomiBridge` maps Aniyomi's `audioTracks`/`timestamps` into them, so
  existing extensions keep working unchanged.

Persistence:

- Global preference: `Settings.preferredAudio` (`SUB`, `DUB`, `ASK`), `preferredSubtitleLanguage`
  and `autoSubtitleWhenForeign`, stored through `SettingsCodec` in DataStore.
- Per series: `series_preferences` table (schema v3, `MIGRATION_2_3`, no destructive fallback). The
  player writes it whenever the viewer switches variant, and it wins over the global preference for
  that series.
- Downloads: `downloads.audioVariant` records the variant of the queued episode.

Where the viewer sees it:

- Player: a Sub / Dub / Raw chip row appears only when the source actually offered more than one
  variant. Switching swaps the media item and keeps the playback position, then remembers the choice
  for that series.
- Downloads rows expose the recorded variant through `DownloadItem.audioVariant`.

Not done yet (tracked, not faked): the Details Sub|Dub segmented toggle and the Settings picker for
`preferredAudio` / subtitle language. Until those land, the global preference defaults to `ASK` and
the variant is chosen by `VideoSelector` plus the remembered per-series choice, which the player can
change at any time.

## Player

The player was rebuilt on one ExoPlayer per screen:

- The player and its `OkHttpClient` (`PlayerHttpClient`) are created once, not per selected link.
  `setMediaItem(item, position)` replaces the old rebuild-on-link-change flow, so switching
  quality/variant keeps the position and reuses the connection pool and buffers.
- `DefaultLoadControl` is tuned to 30 s / 120 s with 1 s/2 s start/rebuffer thresholds; a bounded
  200 MB `SimpleCache` (`LeastRecentlyUsedCacheEvictor`) backs remote playback and is released when
  the screen leaves.
- `MappingTrackSelector` is the default; subtitle selection is applied through
  `TrackSelectionParameters` (preferred text language, subtitles off, select undetermined), so the
  viewer's subtitle preference survives a variant switch.
- `AudioAttributes(USAGE_MEDIA, CONTENT_TYPE_MOVIE)` with audio focus, plus
  `setHandleAudioBecomingNoisy(true)` for headphone unplug.
- Gestures: double-tap left/right seeks ±10 s, long-press plays at 2x for four seconds, the left and
  right 40 dp edges swipe brightness and volume with a percentage overlay, and a lock button hides
  every control. PiP uses the activity's `supportsPictureInPicture` mode declared in the manifest.
- Skip markers from `Video.timestamps` become a "Skip intro" button while the playhead is inside an
  opening/intro marker.
- Progress saves on the existing 5 s interval and on stop/back/dispose; the next-episode countdown is
  unchanged.

## Data AniVerse does not have

These elements are deliberately **absent**, not faked:

- Age rating and HD badges — the source API has no rating/quality field, so `RatingChip`/`HdChip`
  render only when a future source supplies the value.
- Release year and season — not exposed by the extension API, so the metadata row and year filter
  hide. Search's filter sheet says so explicitly.
- Episode progress percentage and per-episode watched time — episode rows show watched state from the
  library, and Continue watching uses the real playback position.
- Accounts / profiles — there is no account system, so Profile only lists real destinations.
- Plan to Watch / Completed / Favorites segments — library entries have no status field, so My List
  offers All, Watching (real continue-watching history) and Downloaded (completed local downloads).
- A second audio stream muxed into the same media item — the extension API returns separate links or
  audio-track metadata, not multiplexed tracks, so switching variant loads the matching link.
- Background audio / MediaSessionService — not added, because the app still stops playback when the
  player screen is left.

## Verification status

Every change on `feat/anilab-hybrid` was made through the GitHub API without the Android SDK, so none
of it has been compiled, unit-tested or seen on a device. The intended checks are
`./gradlew :app:testDebugUnitTest` and `./gradlew :app:assembleBenchmark`; see `docs/perf-after.md`
for the current status.
