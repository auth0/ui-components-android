package com.auth0.universalcomponents.presentation.ui.components.toast

import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration

/** The edge of the screen a toast appears at. It comes in from there, and a swipe toward it dismisses the toast. */
public enum class Auth0ToastEdge { Top, Bottom }

/**
 * A message for [Auth0ToastHost] to show.
 *
 * Each value has its own identity, so showing the same words again is a new toast that replaces the current one and
 * restarts its time, which setting a plain `String` to the value it already has would not. Create one when something
 * happens (a click, a result), never while composing: each is a new toast, so one made on every recomposition would
 * restart the toast on every recomposition.
 *
 * ```kotlin
 * var toast by remember { mutableStateOf<Auth0ToastMessage?>(null) }
 *
 * Button(onClick = { toast = Auth0ToastMessage("Phone number verified") }) { Text("Verify") }
 *
 * // Another icon, or none, and a time of your own:
 * toast = Auth0ToastMessage("Saved", icon = Auth0ToastIcon.Vector(Icons.Filled.Info), duration = 2.seconds)
 * toast = Auth0ToastMessage("Copied", icon = null)
 *
 * // A different look, and the bottom of the screen:
 * toast = Auth0ToastMessage("Copied", style = Auth0ToastStyle.Notice, edge = Auth0ToastEdge.Bottom)
 * ```
 *
 * @property text The words to show: sentence case, no full stop, the object and the result ("Phone number verified").
 * @property style How it looks. The default is the design's success toast.
 * @property edge The edge of the screen it appears at, if this message sets one. Null uses the edge given to
 * [Auth0ToastHost].
 * @property duration Time the toast rests, after it has faded in and before it fades out, whatever the length of the
 * message. Null rests 4 s, and 1 s more for a second line. Never shorter than 6 s while a screen reader is running, so
 * the announcement can be heard. Below zero counts as zero, and more than 60 s ([Duration.INFINITE] too) is 60 s.
 */
public class Auth0ToastMessage(
    public val text: String,
    public val style: Auth0ToastStyle = Auth0ToastStyle.Success,
    public val edge: Auth0ToastEdge? = null,
    public val duration: Duration? = null,
) {

    /** What tells this toast from another with the same words. */
    internal val id: Long = nextId.incrementAndGet()

    /**
     * The success toast with another icon, or with none (null).
     *
     * @param icon Shown before the words, or null for no icon.
     */
    public constructor(
        text: String,
        icon: Auth0ToastIcon?,
        edge: Auth0ToastEdge? = null,
        duration: Duration? = null,
    ) : this(text, Auth0ToastStyle.Success.copy(icon = icon), edge, duration)

    /** Where this toast appears: its own edge, or [fallback], the one given to the host. */
    internal fun resolvedEdge(fallback: Auth0ToastEdge): Auth0ToastEdge = edge ?: fallback

    /** The same toast, not the same words: see the note above. */
    override fun equals(other: Any?): Boolean = other is Auth0ToastMessage && other.id == id

    override fun hashCode(): Int = id.hashCode()

    override fun toString(): String = "Auth0ToastMessage(text=$text, edge=$edge, duration=$duration)"

    private companion object {
        val nextId = AtomicLong()
    }
}
