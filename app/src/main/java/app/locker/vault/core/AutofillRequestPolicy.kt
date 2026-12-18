package app.locker.vault.core

import java.util.Locale

/**
 * Logical context of one credential field, resolved only from that field's ancestor path.
 * UNKNOWN is deliberately not interchangeable with NATIVE.
 */
@ConsistentCopyVisibility
data class AutofillOrigin private constructor(
    val kind: Kind,
    val host: String = "",
    val scheme: String = ""
) {
    enum class Kind { NATIVE, WEB, UNKNOWN, BLOCKED }

    /**
     * A nested web container must establish its own origin. A domain declared by a
     * sibling cannot authorize this field, and an invalid declaration is never repaired.
     */
    fun descend(rawDomain: String?, rawScheme: String?, webBoundary: Boolean, webEvidence: Boolean): AutofillOrigin {
        val parent = if (webBoundary) UNKNOWN else this
        if (parent.kind == Kind.BLOCKED) return BLOCKED
        val scheme = rawScheme?.lowercase(Locale.US)
        if (scheme != null && scheme != "https") return BLOCKED
        if (rawDomain != null) {
            val host = rawDomain.lowercase(Locale.US)
            val normalized = AutofillMatching.normalizeHost(host) ?: return UNKNOWN
            // normalizeHost also accepts stored URLs; a framework webDomain must be a bare host.
            if (host != normalized && host != "www.$normalized") return UNKNOWN
            if (AutofillMatching.isPrivateOrLocal(host)) return UNKNOWN
            return AutofillOrigin(Kind.WEB, host, scheme ?: parent.scheme)
        }
        if (parent.kind == Kind.WEB) return parent.copy(scheme = scheme ?: parent.scheme)
        if (webEvidence || rawScheme != null) return UNKNOWN
        return parent
    }

    companion object {
        val NATIVE = AutofillOrigin(Kind.NATIVE)
        val UNKNOWN = AutofillOrigin(Kind.UNKNOWN)
        val BLOCKED = AutofillOrigin(Kind.BLOCKED)

        fun fromBoundRequest(host: String, scheme: String): AutofillOrigin =
            if (host.isEmpty() && scheme.isEmpty()) NATIVE
            else NATIVE.descend(host, scheme.ifEmpty { null }, webBoundary = true, webEvidence = true)
    }
}

/** A usable form has one unambiguous form target, in one window, at one origin. */
data class AutofillFieldTarget<T>(
    val node: T,
    val role: AutofillFieldRole,
    val origin: AutofillOrigin,
    val window: Int,
    val focused: Boolean
)

data class AutofillForm<T>(
    val username: T?,
    val password: T?,
    val origin: AutofillOrigin
)

object AutofillRequestPolicy {
    fun canAccessMain(mainIsActive: Boolean, sampleOnly: Boolean, state: SessionState, requireUnlocked: Boolean): Boolean =
        mainIsActive && !sampleOnly &&
            (state == SessionState.UNLOCKED || (!requireUnlocked && state == SessionState.LOCKED))

    /**
     * Prefer the focused credential field, otherwise use a unique password or username.
     * An ambiguous form does not fall back to a different frame, window, or app.
     */
    fun <T> select(fields: List<AutofillFieldTarget<T>>): AutofillForm<T>? {
        val focused = fields.filter { it.focused }
        if (focused.size > 1) return null
        val anchor = focused.singleOrNull()
            ?: fields.filter { it.role == AutofillFieldRole.PASSWORD }.let { passwords ->
                if (passwords.isNotEmpty()) passwords.singleOrNull()
                else fields.filter { it.role == AutofillFieldRole.USERNAME }.singleOrNull()
            } ?: return null
        if (anchor.origin.kind != AutofillOrigin.Kind.NATIVE && anchor.origin.kind != AutofillOrigin.Kind.WEB) return null
        val sameForm = fields.filter { it.window == anchor.window && it.origin == anchor.origin }
        val username = if (anchor.role == AutofillFieldRole.USERNAME) anchor.node
            else sameForm.filter { it.role == AutofillFieldRole.USERNAME }.singleOrNull()?.node
        val password = if (anchor.role == AutofillFieldRole.PASSWORD) anchor.node
            else sameForm.filter { it.role == AutofillFieldRole.PASSWORD }.singleOrNull()?.node
        return AutofillForm(username, password, anchor.origin)
    }
}
