package app.locker.vault.autofill

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Parcelable
import android.service.autofill.FillRequest
import android.service.autofill.InlinePresentation
import android.view.autofill.AutofillManager
import android.view.inputmethod.InlineSuggestionsRequest
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.RequiresApi
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.v1.InlineSuggestionUi
import app.locker.vault.R

/**
 * Builds the keyboard suggestion strip introduced in Android 11. The IME owns the presentation
 * specs, so the service only fills the requested slots and falls back to the normal autofill
 * menu when the IME has no inline request (the same platform contract Bitwarden and Proton Pass
 * use). All API-30 types are confined to [Api30] so the object can safely be loaded on API 26.
 */
internal object AutofillInlinePresentation {
    const val MAX_SUGGESTIONS = 5

    /** No API-30 type in this signature: safe to call from API 26 code paths. */
    fun specsFor(request: FillRequest): List<*> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList<Any>()
        return Api30.specsFromFillRequest(request)
    }

    /** Returns the IME's inline request so the service can pass it to the auth activity. */
    fun inlineRequestFor(request: FillRequest): Parcelable? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return Api30.inlineRequest(request)
    }

    /**
     * Prefers the extra we put in the auth PendingIntent; the framework's injected extra is a
     * fallback for OEMs that supply it. No API-30 type appears in this signature.
     */
    fun specsFromAuthIntent(
        intent: Intent,
        key: String = AutofillManager.EXTRA_INLINE_SUGGESTIONS_REQUEST
    ): List<*> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList<Any>()
        @Suppress("DEPRECATION")
        val extra = intent.getParcelableExtra<Parcelable>(key)
        return Api30.specsFromExtra(extra)
    }

    fun noOpPendingIntent(context: Context): PendingIntent {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getService(context, 0, Intent(), flags)
    }

    /**
     * Returns null on unsupported versions/styles; callers keep the popup presentation. The
     * unlock chip is pinned so it survives the IME's prefix filter once the field contains text.
     */
    fun presentation(
        context: Context,
        spec: Any?,
        title: String,
        subtitle: String,
        clickIntent: PendingIntent = noOpPendingIntent(context),
        pinned: Boolean = false
    ): Any? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return Api30.presentation(context, spec, title, subtitle, clickIntent, pinned)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private object Api30 {
        fun inlineRequest(request: FillRequest): Parcelable? = request.inlineSuggestionsRequest

        fun specsFromFillRequest(request: FillRequest): List<InlinePresentationSpec> =
            specsFrom(request.inlineSuggestionsRequest)

        fun specsFromExtra(extra: Parcelable?): List<InlinePresentationSpec> =
            specsFrom(extra as? InlineSuggestionsRequest)

        private fun specsFrom(request: InlineSuggestionsRequest?): List<InlinePresentationSpec> {
            if (request == null) return emptyList()
            // SUGGESTION_COUNT_UNLIMITED is negative; take(-1) would throw.
            val requested = request.maxSuggestionCount
            val limit = if (requested > 0) minOf(requested, MAX_SUGGESTIONS) else MAX_SUGGESTIONS
            return request.inlinePresentationSpecs.take(limit)
        }

        @Suppress("DEPRECATION")
        fun presentation(
            context: Context,
            spec: Any?,
            title: String,
            subtitle: String,
            clickIntent: PendingIntent,
            pinned: Boolean
        ): InlinePresentation? {
            if (spec !is InlinePresentationSpec) return null
            if (UiVersions.INLINE_UI_VERSION_1 !in UiVersions.getVersions(spec.style)) return null
            val content = InlineSuggestionUi.newContentBuilder(clickIntent)
                .setTitle(title)
                .setSubtitle(subtitle)
                .setContentDescription("$title, $subtitle")
                .setStartIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
                .build()
            return InlinePresentation(content.slice, spec, pinned)
        }
    }
}
