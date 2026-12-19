# Changelog

All notable changes to stack-bottom-sheet are documented here.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [0.3.1] - 2026-12-19

### Fixed
- Addressed full Cloudflare security audit findings across SheetConfig,
  SheetDetent, SheetMorph, SheetStackHost, SheetStackState, and
  StackBottomSheet.
- Added Gradle wrapper distribution checksum.
- Expanded unit tests (60 passing).

## [0.3.0] - 2026-12-19

### Added
- `pushForResult<T>` — coroutine-based sheet API for pickers, filters, and
  confirmations; the caller suspends until the sheet returns a result.
- IME handling — sheets can auto-expand when the keyboard opens, and a
  downward drag hides the IME first before collapsing.
- Dynamic `SheetOptions` — detents can change while a sheet is open
  (for example WrapContent growing to segmented detents).

## [0.2.0] - 2026-12-19

### Added
- Custom `dragHandle` slot.
- Predictive back support (expanded).
- `confirmDismiss`, drag hooks, `maxWidth`, stateful handle.
- Stack navigation helpers: `pushIfAbsent`, `popUntil`.
- `SheetOptions` presets.
- Inset flags.
- Config validation tests; unit tests expanded to 52.

## [0.1.0] - 2026-12-17

First JitPack-resolvable release. Version 0.0.1 was tagged but its JitPack
build failed because the Paparazzi plugin requires JVM 21 while JitPack
defaults to JDK 17; this release adds `jitpack.yml` pinning OpenJDK 21.

### Added
- Stackable bottom sheets: push/pop/dismiss, only the top sheet interactive,
  lower sheets peek, one scrim, back-press per layer.
- Critically damped spring motion, no bounce; close only via scrim tap,
  handle tap, drag past threshold, or fling after a minimum distance.
- Flexible detents (fraction / fixed dp / wrap-content, any count),
  segmented sizing.
- Dynamic content: content receives live height state and interpolates with
  sheet height.
- Non-modal mode, opt-in nested scrolling.
- Morph: sheet grows from the tapped element and shrinks back into it.
- Theme-agnostic core on raw Compose Foundation; optional Material3 wrapper
  mapping MaterialTheme tokens.
- Android-only, minSdk 34.
