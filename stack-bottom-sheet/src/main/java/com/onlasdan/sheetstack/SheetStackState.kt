package com.onlasdan.sheetstack

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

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
    options: SheetOptions,
    /** Optional caller-supplied key for deduplication ([SheetStackState.pushIfAbsent])
     *  and stack unwinding ([SheetStackState.popToKey]). */
    val key: Any? = null,
    /** Container-transform origin, or null for a plain slide-up sheet.
     *  Writable so the caller can keep the rect fresh while the sheet
     *  is open (see [SheetMorphOrigin]); update it only while the
     *  sheet is settled, not mid-morph. */
    morphOrigin: SheetMorphOrigin? = null,
    /** Optional guard invoked before dismissing via scrim, handle, back
     *  press, or [SheetStackState.dismiss]/[SheetStackState.pop]. Return
     *  `false` to keep the sheet open (e.g. unsaved form changes). */
    val confirmDismiss: (() -> Boolean)? = null,
    /** Optional callback fired when a flexible sheet settles on a new
     *  detent index (useful for haptics or analytics). */
    val onDetentChanged: ((index: Int) -> Unit)? = null,
    /** Optional callback fired when a handle or nested-scroll drag starts. */
    val onDragStart: (() -> Unit)? = null,
    /** Optional callback fired when a handle or nested-scroll drag ends. */
    val onDragEnd: (() -> Unit)? = null,
    /**
     * Sheet body, laid out in a column under the drag handle. The
     * [SheetHeightState] parameter is the live sheet height, updated
     * every frame of a drag or spring, so content can interpolate its
     * layout with the height; ignore it (`push { ... }`) for classic
     * wrap-content sheets.
     */
    val content: @Composable ColumnScope.(SheetHeightState) -> Unit,
) {
    /** Current per-sheet behaviour; update dynamically with [updateOptions]. */
    var options: SheetOptions by mutableStateOf(options)
        internal set

    /** Internal single-shot callback used by [SheetStackState.pushForResult]
     *  to resume with null if the sheet is dismissed without completing. */
    internal var onResultDismissed: (() -> Unit)? = null

    /**
     * Updates this sheet's [SheetOptions] dynamically while open (e.g.
     * expanding from wrap-content to multi-detent after tapping "See all"
     * or focusing a search bar). Out-of-range detent requests are clamped
     * into the new options' range automatically.
     */
    fun updateOptions(newOptions: SheetOptions) {
        if (isDismissing) return
        options = newOptions
        if (detentRequestIndex !in newOptions.detents.indices) {
            detentRequestIndex = newOptions.initialDetentIndex
        }
    }

    var isDismissing: Boolean by mutableStateOf(false)
        internal set

    /** Current morph origin; see the constructor parameter. */
    var morphOrigin: SheetMorphOrigin? by mutableStateOf(morphOrigin)

    /** True once [SheetStackHost] has composed this entry at least once. */
    internal var hasRendered: Boolean = false

    /** Live predictive-back gesture progress (0..1) driven by [SheetStackHost]. */
    internal var predictiveBackProgress: Float by mutableFloatStateOf(0f)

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
        get() =
            (heightState?.nearestDetentIndex ?: options.initialDetentIndex)
                .coerceIn(options.detents.indices)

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
        key: Any? = null,
        morphOrigin: SheetMorphOrigin? = null,
        confirmDismiss: (() -> Boolean)? = null,
        onDetentChanged: ((index: Int) -> Unit)? = null,
        onDragStart: (() -> Unit)? = null,
        onDragEnd: (() -> Unit)? = null,
        content: @Composable ColumnScope.(SheetHeightState) -> Unit,
    ): SheetEntry {
        val entry =
            SheetEntry(
                id = nextId++,
                animateIn = animateIn,
                options = options,
                key = key,
                morphOrigin = morphOrigin,
                confirmDismiss = confirmDismiss,
                onDetentChanged = onDetentChanged,
                onDragStart = onDragStart,
                onDragEnd = onDragEnd,
                content = content,
            )
        mutableEntries.add(entry)
        return entry
    }

    /**
     * Pushes a sheet with [key] only when no logically open sheet already
     * carries that [key] (prevents double-tap duplicate sheets). Returns
     * the existing open entry if present, otherwise the newly pushed one.
     */
    fun pushIfAbsent(
        key: Any,
        animateIn: Boolean = true,
        options: SheetOptions = SheetOptions(),
        morphOrigin: SheetMorphOrigin? = null,
        confirmDismiss: (() -> Boolean)? = null,
        onDetentChanged: ((index: Int) -> Unit)? = null,
        onDragStart: (() -> Unit)? = null,
        onDragEnd: (() -> Unit)? = null,
        content: @Composable ColumnScope.(SheetHeightState) -> Unit,
    ): SheetEntry {
        val existing = mutableEntries.lastOrNull { !it.isDismissing && it.key == key }
        if (existing != null) return existing
        return push(
            animateIn = animateIn,
            options = options,
            key = key,
            morphOrigin = morphOrigin,
            confirmDismiss = confirmDismiss,
            onDetentChanged = onDetentChanged,
            onDragStart = onDragStart,
            onDragEnd = onDragEnd,
            content = content,
        )
    }

    /**
     * Dismisses the current top sheet (bypassing [SheetEntry.confirmDismiss]
     * only if [force] is true) and pushes a replacement sheet on top.
     */
    fun replaceTop(
        animateIn: Boolean = true,
        options: SheetOptions = SheetOptions(),
        morphOrigin: SheetMorphOrigin? = null,
        confirmDismiss: (() -> Boolean)? = null,
        onDetentChanged: ((index: Int) -> Unit)? = null,
        onDragStart: (() -> Unit)? = null,
        onDragEnd: (() -> Unit)? = null,
        force: Boolean = false,
        content: @Composable ColumnScope.(SheetHeightState) -> Unit,
    ): SheetEntry {
        topEntry?.let { current ->
            val dismissed = if (force) forceDismiss(current) else dismiss(current)
            if (!dismissed) return current
        }
        return push(
            animateIn = animateIn,
            options = options,
            morphOrigin = morphOrigin,
            confirmDismiss = confirmDismiss,
            onDetentChanged = onDetentChanged,
            onDragStart = onDragStart,
            onDragEnd = onDragEnd,
            content = content,
        )
    }

    /**
     * Dismisses the top sheet, playing its close spring in the host.
     * Returns false when the stack is already empty or blocked by
     * [SheetEntry.confirmDismiss].
     */
    fun pop(): Boolean = topEntry?.let { dismiss(it) } ?: false

    /**
     * Dismisses all open sheets above [entry], leaving [entry] as the top
     * sheet. Returns the number of sheets dismissed. Returns 0 when
     * [entry] is not an open member of this stack.
     */
    fun popTo(
        entry: SheetEntry,
        force: Boolean = false,
    ): Int {
        val targetIndex = mutableEntries.indexOfFirst { it === entry && !it.isDismissing }
        if (targetIndex < 0) return 0
        var count = 0
        val above = mutableEntries.subList(targetIndex + 1, mutableEntries.size).asReversed().toList()
        var keepPopping = true
        for (candidate in above) {
            if (!keepPopping) break
            if (!candidate.isDismissing && candidate in mutableEntries) {
                val ok = if (force) forceDismiss(candidate) else dismiss(candidate)
                if (ok) count++ else keepPopping = false
            }
        }
        return count
    }

    /**
     * Dismisses all open sheets above the bottommost open sheet.
     * Returns the number of sheets dismissed.
     */
    fun popToRoot(force: Boolean = false): Int {
        val root = mutableEntries.firstOrNull { !it.isDismissing } ?: return 0
        return popTo(root, force = force)
    }

    /**
     * Dismisses open sheets from the top until [predicate] matches an open
     * entry (which stays open). Returns the number of sheets dismissed. If
     * no open entry matches, nothing is dismissed and 0 is returned.
     */
    fun popUntil(
        force: Boolean = false,
        predicate: (SheetEntry) -> Boolean,
    ): Int {
        val target =
            mutableEntries.lastOrNull { !it.isDismissing && predicate(it) }
                ?: return 0
        return popTo(target, force = force)
    }

    /**
     * Dismisses open sheets above the topmost open entry matching [key].
     * Returns the number of sheets dismissed.
     */
    fun popToKey(
        key: Any,
        force: Boolean = false,
    ): Int = popUntil(force = force) { it.key == key }

    /**
     * Pushes a sheet and suspends until the sheet calls `complete(value)`.
     * Returns `null` if the sheet is dismissed (scrim, handle, back press,
     * [pop], [dismiss], [dismissAll]) before completing, or if the caller's
     * coroutine is cancelled (in which case the sheet is also dismissed).
     *
     * Must be called and cancelled on the main thread (matching
     * [SheetStackState]'s main-thread contract).
     */
    suspend fun <T> pushForResult(
        animateIn: Boolean = true,
        options: SheetOptions = SheetOptions(),
        key: Any? = null,
        morphOrigin: SheetMorphOrigin? = null,
        confirmDismiss: (() -> Boolean)? = null,
        onDetentChanged: ((index: Int) -> Unit)? = null,
        onDragStart: (() -> Unit)? = null,
        onDragEnd: (() -> Unit)? = null,
        content: @Composable ColumnScope.(height: SheetHeightState, complete: (T) -> Unit) -> Unit,
    ): T? =
        suspendCancellableCoroutine { cont ->
            val resolved = AtomicBoolean(false)
            lateinit var entry: SheetEntry
            val complete: (T) -> Unit = { result ->
                if (resolved.compareAndSet(false, true)) {
                    forceDismiss(entry)
                    if (cont.isActive) cont.resume(result)
                }
            }
            entry =
                push(
                    animateIn = animateIn,
                    options = options,
                    key = key,
                    morphOrigin = morphOrigin,
                    confirmDismiss = confirmDismiss,
                    onDetentChanged = onDetentChanged,
                    onDragStart = onDragStart,
                    onDragEnd = onDragEnd,
                ) { height ->
                    content(height, complete)
                }
            entry.onResultDismissed = {
                if (resolved.compareAndSet(false, true)) {
                    if (cont.isActive) cont.resume(null)
                }
            }
            cont.invokeOnCancellation {
                if (resolved.compareAndSet(false, true)) {
                    forceDismiss(entry)
                }
            }
        }

    /**
     * Dismisses [entry] wherever it sits in the stack. Sheets above it
     * stay open. Returns false when the entry is not in this stack, is
     * already dismissing, or [SheetEntry.confirmDismiss] returns false.
     */
    fun dismiss(entry: SheetEntry): Boolean {
        val eligible = !entry.isDismissing && entry in mutableEntries
        val allowed = eligible && entry.confirmDismiss?.invoke() != false
        if (!allowed || entry.isDismissing || entry !in mutableEntries) return false
        entry.isDismissing = true
        entry.predictiveBackProgress = 0f
        val callback = entry.onResultDismissed
        entry.onResultDismissed = null
        callback?.invoke()
        return true
    }

    /**
     * Dismisses [entry] unconditionally, bypassing
     * [SheetEntry.confirmDismiss] (e.g. from a "Discard changes" action).
     */
    fun forceDismiss(entry: SheetEntry): Boolean {
        if (entry.isDismissing || entry !in mutableEntries) return false
        entry.isDismissing = true
        entry.predictiveBackProgress = 0f
        val callback = entry.onResultDismissed
        entry.onResultDismissed = null
        callback?.invoke()
        return true
    }

    /** Dismisses every open sheet top-to-bottom; each plays its close spring. */
    fun dismissAll(force: Boolean = false) {
        val snapshot = mutableEntries.asReversed().toList()
        for (entry in snapshot) {
            if (!entry.isDismissing && entry in mutableEntries) {
                if (force) forceDismiss(entry) else dismiss(entry)
            }
        }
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
