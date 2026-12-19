# stack-bottom-sheet

Stackable bottom sheets for Jetpack Compose, raw Compose Foundation
only — no Material3, no design-system tokens, no bundled colours or
fonts. Extracted from the Xiaoxiaohui `:xxh` module; that module now
consumes this library through a thin themed wrapper.

Sheets come in three flavours, all stackable and all riding the same
critically damped springs:

- **Wrap-content** (default): classic sheet sized by its content.
- **Expandable / flexible**: detents (resting heights) the handle drags
  between continuously, with the content layout following the live
  height; segmented sizing such as 0.3 / 0.6 / 0.92 of the available
  height, modal or non-modal, optionally cooperating with scrollable
  content via nested scrolling.
- **Morph** (container transform): the sheet grows out of the tapped
  element's bounds and shrinks back into it on dismiss.

Consume it through a composite build from a local checkout (below), or
via JitPack once a release is tagged:

```kotlin
repositories { maven("https://jitpack.io") }
dependencies {
    implementation("com.github.pkok1099.stack-bottom-sheet:stack-bottom-sheet:v0.3.1")
}
```

## Artifacts

| Artifact | Use when |
| --- | --- |
| `stack-bottom-sheet` | Always. Core stack, springs, detents, morph. Raw Compose Foundation, theme-agnostic: you supply colours/shape through `SheetConfig`. |
| `stack-bottom-sheet-material3` | Optional. Your app already uses Material3 and you want sheets to follow `MaterialTheme` automatically via `rememberMaterial3SheetConfig()` / `Material3SheetStackHost`. Depends on the core plus material3; skip it for a custom design system. |

```kotlin
// Material3 apps only, in addition to the core:
implementation("com.github.pkok1099.stack-bottom-sheet:stack-bottom-sheet-material3:v0.3.1")
```

Package: `com.onlasdan.sheetstack` · Version: `0.3.1` · minSdk 34 ·
compileSdk 37

## Usage

```kotlin
@Composable
fun App() {
    val sheets = rememberSheetStackState()
    SheetStackHost(state = sheets) {
        // Base content. Sheets stack over everything in here,
        // including bottom navigation placed inside the host.
        Button(onClick = {
            sheets.push {
                Text("Sheet one")
                Button(onClick = {
                    sheets.push { Text("Sheet two, stacked") }
                }) { Text("Open sheet two") }
            }
        }) { Text("Open sheet") }
    }
}
```

Push from anywhere that can reach the state — including from inside a
sheet, which is how stacking normally happens. `sheets.pop()` dismisses
the top sheet, `sheets.dismissAll()` clears the stack,
`sheets.depth` / `sheets.isEmpty` / `sheets.isTopModal` observe it in
composition.

Content lambdas are stored by the state, not re-created by the caller.
Capture snapshot state (or stable holder objects) in them, not plain
values: state read inside the content recomposes the sheet when it
changes, a captured plain value stays as it was at push time.
Composition locals are read fresh inside the content, so theme changes
apply to open sheets. The stack is in-memory only and not saveable
across process death.

### Expandable / flexible sheets (detents)

Per-sheet behaviour is `SheetOptions`; styling/springs stay in the
shared `SheetConfig`. A detent is a resting height:
`SheetDetent.Fraction(f)` of the available height (host height minus
the keyboard inset, so 0.92 keeps its top gap with the IME open),
`SheetDetent.Fixed(dp)`, or `SheetDetent.WrapContent` (measured natural
content height). List detents smallest first; `initialDetentIndex`
picks the opening detent. `SheetOptions.segmented(...)` is shorthand
for fraction detents.

```kotlin
// Segmented flexible sheet, opening at 0.3.
sheets.push(options = SheetOptions.segmented(0.3f, 0.6f, 0.92f)) { height ->
    // `height: SheetHeightState` is live every drag/spring frame.
    Text("Detent ${height.nearestDetentIndex + 1} of 3")
}

// Expandable sheet whose layout interpolates with the height.
sheets.push(options = SheetOptions.segmented(0.38f, 0.92f)) { height ->
    Box(Modifier.fillMaxWidth().height(height.lerp(150.dp, 300.dp))) // poster
    Text("Plum blossom rain", fontSize = height.lerp(20f, 30f).sp)
    Text(longText, Modifier.alpha(0.25f + 0.75f * height.progress))
}
```

`SheetHeightState` carries `currentHeight`, `availableHeight`,
`fraction` (height / available), `progress` (0 at the lowest detent,
1 at the highest), `lowerDetentIndex` + `segmentProgress` (position
between adjacent detents), `nearestDetentIndex`, resolved
`detentHeights`, and `lerp(start, end)` helpers for `Float` and `Dp`.
The entry also publishes it as `entry.heightState` and
`entry.currentDetentIndex`; `entry.animateToDetent(index)` springs to a
detent programmatically.

Drag behaviour: the handle moves the height 1:1 with the finger
(rubber-banding above the highest detent). On release the sheet springs
critically damped, inheriting the finger velocity (capped so it cannot
overshoot the target), to the nearest detent — or one detent in the
fling direction when the release velocity exceeds
`SheetConfig.detentFlingVelocityThreshold` (400 dp/s). Dragging below
the lowest detent dismisses once past the dismiss distance (25% of the
lowest detent or 96 dp, whichever first) or on a downward fling beyond
`flingVelocityThreshold` (700 dp/s) from the lowest detent; a fast
fling from a higher detent only collapses one detent. Detents resolve
against the current available height, so rotation/IME changes move a
settled sheet to its detent's new height. A wrap-content detent mixed
with others resolves to the measured natural content height; such
content must not rely on `weight`/`fillMaxHeight` for that measurement
(use fraction/fixed detents for scrollable content).

### Non-modal sheets

```kotlin
sheets.push(
    options = SheetOptions.segmented(0.3f, 0.6f, 0.92f, modal = false),
) { /* ... */ }
```

A non-modal top sheet renders **no scrim**: the base content and every
sheet down to the topmost modal sheet stay interactive and in the
accessibility tree, focus is not stolen, and **back press is not
consumed by the sheet** — it belongs to the underlying UI, so keep your
own back handling enabled while a non-modal sheet is open
(`sheets.isTopModal` tells you when a modal sheet owns it). Dismiss a
non-modal sheet via its handle or programmatically. Stack order and
peek/inset are unchanged; a modal sheet under a non-modal one shows no
scrim while covered.

### Nested scrolling (opt-in)

```kotlin
sheets.push(
    options = SheetOptions.segmented(
        0.3f, 0.6f, 0.92f, modal = false, nestedScroll = true,
    ),
) { height ->
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        // scrollable content
    }
}
```

With `nestedScroll = true` on a flexible sheet, scrollable content
cooperates with the height: scrolling up expands the sheet to its
highest detent before the content scrolls; dragging down with the
content at its top collapses/dismisses the sheet; a fling left over by
the content (hit its top or bottom) moves the sheet one detent, and a
sheet left between detents takes the fling and springs to a detent.
This is an explicit opt-in: by default the sheet body never drags the
sheet, and nested scrolling is a no-op for a single wrap-content
detent.

### Morph (container transform)

Capture the tapped element's bounds and pass them as the morph origin;
the sheet's bounds and corner shape spring from that rect to the sheet
rect (content crossfades/scales in), and dismissing — scrim, handle or
back press — reverses back into the element.

```kotlin
var origin by remember { mutableStateOf<SheetMorphOrigin?>(null) }
var entry by remember { mutableStateOf<SheetEntry?>(null) }

Box(
    Modifier.captureSheetMorphOrigin {
        origin = it
        entry?.morphOrigin = it // keep the rect fresh while open
    }.clickable {
        entry = sheets.push(
            options = SheetOptions.segmented(0.45f, 0.92f),
            morphOrigin = origin,
        ) { height -> /* address-bar sheet */ }
    },
) { Text("s.example.com/plum") }
```

Origins are root coordinates; `SheetStackHost` converts them to host
coordinates. The rect is a snapshot — if the element moves while the
sheet is open and you do not refresh `entry.morphOrigin`, dismiss
reverses into the captured rect. Corner radii interpolate from
`SheetConfig.morphOriginCornerRadius` to `morphCornerRadius` (match
your sheet shape's top radius). Morph is opt-in per sheet and combines
with detents; without an origin the plain slide-up entrance is
unchanged. The handle is inert mid-morph; scrim tap still dismisses.

### Theming

Styling comes from `SheetConfig`; defaults are neutral (white surface,
black scrim at 40%, 24 dp top corners, grey handle). A design system
builds one config from its tokens and passes it to the host:

```kotlin
val config = SheetConfig(
    containerColor = tokens.surface,
    containerBrush = Brush.verticalGradient(
        listOf(tokens.surface2, tokens.surface),
    ),
    scrimColor = tokens.scrim,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    handleColor = tokens.muted.copy(alpha = 0.55f),
    borderColor = tokens.line,
    shadowColor = tokens.accentDeep,
    // Optional custom handle visual; null keeps the default pill.
    // dragHandle = { MyChevronHandle() },
)
SheetStackHost(state = sheets, config = config) { /* ... */ }
```

### Single sheet without a stack

`StackBottomSheet(visible, onDismiss, config, options, morphOrigin, ...)`
is the building block the host renders, exposed for callers that drive
visibility themselves. `onDismiss` must flip `visible` to false;
`onDismissed` fires after the close spring settles. A sheet composed
already visible starts open (snapshot-friendly); pass
`animateIn = true` to slide/morph it in on first composition. It has no
back-press handling of its own — that is the host's job.

## Consuming it

As a project module in the same build:

```kotlin
// settings.gradle.kts
include(":stack-bottom-sheet")

// app/build.gradle.kts
dependencies { implementation(project(":stack-bottom-sheet")) }
```

Through a composite build, without copying the module in:

```kotlin
// settings.gradle.kts of the consuming build
includeBuild("../path/to/stack-bottom-sheet") {
    dependencySubstitution {
        substitute(module("com.github.pkok1099.stack-bottom-sheet:stack-bottom-sheet"))
            .using(project(":stack-bottom-sheet"))
        substitute(module("com.github.pkok1099.stack-bottom-sheet:stack-bottom-sheet-material3"))
            .using(project(":stack-bottom-sheet-material3"))
    }
}

// app/build.gradle.kts
dependencies { implementation("com.github.pkok1099.stack-bottom-sheet:stack-bottom-sheet:v0.3.1") }
```

The module carries its own `settings.gradle.kts` (plugin versions,
repositories) so the composite build resolves standalone; that file is
ignored when the module is a plain subproject. The consuming build
still needs the Android and Compose plugins available as usual.

## API

| API | Purpose |
| --- | --- |
| `rememberSheetStackState()` | Remember a `SheetStackState` |
| `SheetStackState.push(animateIn, options, morphOrigin) { height -> ... }` | Push a sheet; returns its `SheetEntry` |
| `SheetStackState.pop(): Boolean` | Dismiss the top sheet |
| `SheetStackState.dismiss(entry): Boolean` | Dismiss a specific entry |
| `SheetStackState.dismissAll(force)` | Dismiss every open sheet |
| `SheetStackState.forceDismiss(entry)` | Dismiss an entry bypassing `confirmDismiss` |
| `SheetStackState.pushIfAbsent(key, ...)` | Push only when no open sheet already has `key` |
| `suspend fun SheetStackState.pushForResult<T>(...)` | Push a sheet and suspend for a typed result (or `null` on dismiss) |
| `SheetStackState.popTo(entry, force)` / `popToRoot(force)` / `popToKey(key, force)` / `popUntil(force) { ... }` | Dismiss sheets above a target, root, key, or predicate match |
| `SheetStackState.replaceTop(...)` | Dismiss current top and push a replacement sheet (if `force = false` and `confirmDismiss` returns `false`, returns the current entry without pushing) |
| `SheetStackState.depth` / `isEmpty` / `isTopModal` / `topEntry` / `entries` | Observe the stack (dismissing entries excluded from depth) |
| `SheetEntry.id` / `isDismissing` / `options` | Stable identity; true while the close spring plays |
| `SheetEntry.heightState` / `currentDetentIndex` | Live height / nearest detent |
| `SheetEntry.animateToDetent(index)` | Spring to a detent programmatically |
| `SheetEntry.morphOrigin` | Writable morph origin (keep the rect fresh) |
| `SheetEntry.updateOptions(options)` | Update detents, modality, IME, or nested-scroll options while open |
| `SheetOptions(detents, initialDetentIndex, modal, nestedScroll)` | Per-sheet behaviour |
| `SheetOptions.segmented(...)` / `fixed(dp)` / `fullScreen()` / `halfAndFull()` | Common detent presets |
| `SheetDetent.Fraction` / `Fixed` / `WrapContent` | Detent kinds |
| `SheetHeightState` + `lerp(...)` | Live height handed to content |
| `SheetMorphOrigin` + `Modifier.captureSheetMorphOrigin { }` | Container-transform origin capture |
| `SheetStackHost(state, modifier, config) { content }` | Render base content plus the stack |
| `StackBottomSheet(visible, onDismiss, ...)` | Single sheet, caller-driven visibility |
| `SheetConfig(...)` | All styling, spring, threshold, `maxWidth`, `dragHandle`, `dragHandleWithState`, and behaviour values |
| `SheetDragHandleState` | Live `isDragging`, `heightProgress`, and `isExpanded` passed to `dragHandleWithState` |

## Conventions

These are deliberate and mostly not configurable:

- Sheet-first: detail, form, confirmation, and quick options open as
  stackable bottom sheets, not full screens or centre dialogs.
- A sheet closes **only** via tap outside (scrim), its handle (drag
  down past the threshold or fling, or tap the handle), back press, or
  programmatically. There is no close button and no
  swipe-anywhere-to-dismiss on the sheet body. Each of scrim/handle/
  back-press can be disabled in `SheetConfig`; body swipe exists only
  as the explicit nested-scroll opt-in on flexible sheets. Handle tap
  dismisses entirely, even when expanded.
- Back press: only a modal top sheet consumes it. Expanded above its
  initial detent, back collapses to that detent first; at or below it,
  back pops. A non-modal top sheet never consumes back press. Scrim
  tap always dismisses entirely.
- Only the top sheet dims the background (single scrim, modal only).
  Lower sheets peek above the sheet covering them: lifted 14 dp and
  inset 10 dp per level by default, whatever their modality. A modal
  top sheet is the only interactive sheet; under a non-modal top
  sheet, everything down to the topmost modal sheet stays interactive.
- The handle drag follows the finger 1:1. On release the finger's
  velocity is inherited by the spring, snapping to a detent or
  dismissing past the thresholds (wrap-content: drag beyond 25% of
  sheet height or 96 dp, or a downward fling beyond 700 dp/s).
- Sheets rise above the keyboard (`imePadding`) and pad for the
  navigation bar.
- Accessibility: scrim and handle carry dismiss labels and button
  roles; covered content and lower sheets leave the semantics tree
  while a modal sheet is open (a non-modal sheet leaves them in);
  focus moves to a modal top sheet on open.

## Motion

Spring physics, not fixed durations; springs ignore the system
animation scale. All springs are critically damped by default
(`dampingRatio = 1.0`, no bounce) and differ only in stiffness:

| Spring | Stiffness | Settles (~1%) | Used for |
| --- | --- | --- | --- |
| Open | 550 | ~280 ms | Opening, detent snap, morph growth |
| Close | 250 | ~420 ms | Closing — softer and slower than opening |
| Peek | 400 | ~330 ms | Stack peek offset/inset, scrim level |

Scrim alpha follows the sheet's own position progress, never an
independent timer.

## Reference: FlexibleBottomSheet

The flexible feature set was designed with
[skydoves/FlexibleBottomSheet](https://github.com/skydoves/FlexibleBottomSheet)
as a reference (its README/API surface only; no code copied). What was
referenced: segmented sizing ratios (slightly / intermediately / fully
expanded), an initial expanded state, wrap-content as a size option,
non-modal sheets with interaction behind them, nested-scroll
cooperation, and continuous progress tracking for dynamic content
(their `visibilityProgress` / `onTargetChanges`).

Deliberately different here:

- Arbitrary detent list (`Fraction` / `Fixed` dp / `WrapContent`, any
  count, initial index) instead of three named expanded states with
  skip flags; no skip-hidden state — close flags live in `SheetConfig`.
- Raw Compose Foundation only, theme-agnostic, always inline in the
  host composition (no separate window, no Material/Material3).
- Stackable sheets with peek/inset; only the top sheet dims.
- Nested scrolling is opt-in and off by default (there it is on by
  default), preserving the no-body-swipe convention.
- Critically damped springs with inherited drag velocity and the
  close-only-via-scrim/handle/back conventions above; back press
  collapses to the initial detent before popping, and a non-modal
  sheet never consumes it.
- Live height is handed to the content lambda as `SheetHeightState`
  (with segment progress and lerp helpers) instead of a state object
  to poll; manual control is `entry.animateToDetent(index)` / `pop()`.
- Morph (container transform from a tapped element) has no counterpart
  there.

## Tests

```bash
./gradlew :stack-bottom-sheet:testDebugUnitTest
./gradlew :stack-bottom-sheet:recordPaparazziDebug   # neutral baselines
./gradlew :stack-bottom-sheet:verifyPaparazziDebug
```

Unit tests cover stack bookkeeping (push/pop/dismiss/dismissAll/depth,
entry identity) and the pure detent arithmetic: resolution
(fraction/fixed/wrap, coercion, pixel scaling), progress/segment
location, release snapping (nearest, fling direction, dismiss
threshold/fling), the back-press rule, and morph rect/alpha
interpolation. Paparazzi baselines cover one sheet, three stacked
sheets, expandable collapsed/expanded, a non-modal flexible sheet, and
a morph frozen mid-way, all in the neutral default theme. Motion
itself is only proven on a device.

## License

Apache License 2.0. See [LICENSE](LICENSE).
