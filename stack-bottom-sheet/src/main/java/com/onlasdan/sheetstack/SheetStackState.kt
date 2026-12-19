package com.onlasdan.sheetstack

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.util.Collections

/**
 * One sheet in a [SheetStackState]. [id] is stable for the entry's whole
 * lifetime and unique within its stack, so hosts can key composition (and
 * therefore animation state) by it while entries come and go.
 */
class SheetEntry internal constructor(
    /** Stable, unique-within-the-stack identity of this entry. */
    val id: Long,
    /** Whether the sheet slides in when first composed. Suppressed in
     *  inspection mode (previews/snapshots render the settled sheet). */
    val animateIn: Boolean,
    /** Per-sheet behaviour: detents, modality, nested scrolling. */
    val options: SheetOptions,
    /** Container-transform origin, or null for a plain slide-up sheet.
     *  Writable so the caller can keep the rect fresh while the sheet
     *  is open (see [SheetMorphOrigin]); update it only while the
     *  sheet is settled, not mid-morph. */
    morphOrigin: SheetMorphOrigin? = null,
    /**
     * Sheet body, laid out in a column under the drag handle. The
     * [SheetHeightState] parameter is the live sheet height, updated
     * every frame of a drag or spring, so content can interpolate its
     * layout with the height; ignore it (`push { ... }`) for classic
     * wrap-content sheets.
     */
    val content: @Composable ColumnScope.(SheetHeightState) -> Unit,
) {
    /**
     * True once dismissal has been requested and the close spring is
     * playing. The entry stays in [SheetStackState.entries] until the
     * host reports the animation finished, but it no longer counts
     * towards [SheetStackState.depth] and is not interactive.
     */
    var isDismissing: Boolean by mutableStateOf(false)
        internal set

    /** Current morph origin; see the constructor parameter. */
    var morphOrigin: SheetMorphOrigin? by mutableStateOf(morphOrigin)

    /** True once [SheetStackHost] has composed this entry at least once. */
    internal var hasRendered: Boolean = false

    /**
     * Live height of this sheet, published by the host while it is
     * composed; null before first layout. Snapshot-backed, so reading
     * it in composition recomposes on every drag/spring frame — read it
     * in event handlers, or use the content lambda's parameter for
     * layout.
     */
    var heightState: SheetHeightState? by mutableStateOf(null)
        internal set

    /** Index of the detent nearest the current height (the initial
     *  detent before first layout). */
    val currentDetentIndex: Int
        get() = heightState?.nearestDetentIndex ?: options.initialDetentIndex

    /** Monotonic counter + target detent of the latest
     *  [animateToDetent] request; consumed by the host. */
    internal var detentRequestSeq: Int by mutableIntStateOf(0)
        private set
    internal var detentRequestIndex: Int by mutableIntStateOf(options.initialDetentIndex)
        private set

    /**
     * Springs the sheet to the detent at [index] (see
     * [SheetOptions.detents]). No-op visually for a single wrap-content
     * detent. Back press uses this to collapse an expanded modal sheet
     * to its initial detent before popping it.
     */
    fun animateToDetent(index: Int) {
        require(index in options.detents.indices) {
            "detent index $index out of range for ${options.detents.size} detents"
        }
        detentRequestIndex = index
        detentRequestSeq += 1
    }
}

/**
 * State holder for a stack of bottom sheets, rendered by [SheetStackHost].
 *
 * Sheets are pushed with their content and popped from the top; only the
 * top sheet is interactive when it is modal. When the top sheet is
 * non-modal ([SheetOptions.modal] = false) there is no scrim and the
 * content behind it — base content and lower sheets down to the topmost
 * modal sheet — stays interactive. Popping does not remove an entry
 * immediately: it marks it dismissing so the host can play the close
 * spring, and the host removes it when the spring settles. [depth] and
 * [isEmpty] reflect the logical stack (dismissing entries excluded) as
 * soon as a pop is requested.
 *
 * Content lambdas are stored, not re-created by the caller on every
 * recomposition. Capture snapshot state (or stable holder objects) in
 * them, not plain values: state read inside the content recomposes the
 * sheet when it changes, a captured plain value stays as it was at push
 * time. Composition locals are read fresh inside the content, so theme
 * changes still apply to open sheets.
 *
 * The stack is in-memory only; it is not saveable across process death
 * because entries hold composable lambdas. Call from the main thread.
 */
class SheetStackState {
    private val mutableEntries = mutableStateListOf<SheetEntry>()
    private var nextId = 1L

    /**
     * All entries bottom-to-top, including any still animating out.
     * Snapshot-backed: reading it in composition recomposes on change.
     */
    private val readOnlyEntries: List<SheetEntry> = Collections.unmodifiableList(mutableEntries)

    val entries: List<SheetEntry> get() = readOnlyEntries

    /** Number of sheets logically open (dismissing ones excluded). */
    val depth: Int get() = mutableEntries.count { !it.isDismissing }

    /** True when no sheet is logically open. */
    val isEmpty: Boolean get() = depth == 0

    /** The topmost logically open entry, or null when the stack is empty. */
    val topEntry: SheetEntry? get() = mutableEntries.lastOrNull { !it.isDismissing }

    /** True when the top sheet is modal and therefore blocks/dims the
     *  content behind it and consumes back press. */
    val isTopModal: Boolean get() = topEntry?.options?.modal == true

    /**
     * Pushes a sheet on top of the stack and returns its entry. With
     * [animateIn] (the default) the sheet slides up on the open spring
     * when the host composes it; pass false for a sheet that should
     * already be open (restored state, static snapshots). [options]
     * selects detents/modality/nested scrolling for this sheet;
     * [morphOrigin] makes it grow out of (and shrink back into) the
     * tapped element; the content lambda receives the live
     * [SheetHeightState].
     */
    fun push(
        animateIn: Boolean = true,
        options: SheetOptions = SheetOptions(),
        morphOrigin: SheetMorphOrigin? = null,
        content: @Composable ColumnScope.(SheetHeightState) -> Unit,
    ): SheetEntry {
        val entry = SheetEntry(
            id = nextId++,
            animateIn = animateIn,
            options = options,
            morphOrigin = morphOrigin,
            content = content,
        )
        mutableEntries.add(entry)
        return entry
    }

    /**
     * Dismisses the top sheet, playing its close spring in the host.
     * Returns false when the stack is already empty.
     */
    fun pop(): Boolean = topEntry?.let { dismiss(it) } ?: false

    /**
     * Dismisses [entry] wherever it sits in the stack. Sheets above it
     * stay open. Returns false when the entry is not in this stack or is
     * already dismissing.
     */
    fun dismiss(entry: SheetEntry): Boolean {
        if (entry.isDismissing || entry !in mutableEntries) return false
        entry.isDismissing = true
        return true
    }

    /** Dismisses every open sheet; each plays its close spring. */
    fun dismissAll() {
        mutableEntries.forEach { if (!it.isDismissing) it.isDismissing = true }
    }

    /** Removes a dismissing entry once its close spring has settled.
     *  Called by [SheetStackHost]; not part of the public API. */
    internal fun remove(entry: SheetEntry) {
        mutableEntries.remove(entry)
    }
}

/** Remembers a [SheetStackState] across recompositions. */
@Composable
fun rememberSheetStackState(): SheetStackState = remember { SheetStackState() }
