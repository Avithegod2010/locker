package app.locker.vault.autofill

import android.app.PendingIntent
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.autofill.FillRequest
import android.service.autofill.InlinePresentation
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.RequiresApi
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.v1.InlineSuggestionUi
import app.locker.vault.R

/**
 * Builds the keyboard suggestion strip introduced in Android 11. The IME owns the presentation
 * specs, so the service only fills the requested slots and falls back to the normal autofill
 * menu when the IME has no inline request (Bitwarden/Proton Pass use the same platform contract).
 */
internal object AutofillInlinePresentation {
    const val MAX_SUGGESTIONS = 5

    /** No platform class in the signature: safe to call from API 26 code paths. */
    fun specsFor(request: FillRequest): List<*> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList<Any>()
        return inlineSpecs(request).take(MAX_SUGGESTIONS)
    }

    fun noOpPendingIntent(context: Context): PendingIntent {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getService(context, 0, android.content.Intent(), flags)
    }

    /** Returns null on unsupported versions/styles; callers keep the popup presentation. */
    fun presentation(
        context: Context,
        spec: Any?,
        title: String,
        subtitle: String,
        clickIntent: PendingIntent = noOpPendingIntent(context)
    ): Any? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || spec !is InlinePresentationSpec) {
            return null
        }
        return buildPresentation(context, spec, title, subtitle, clickIntent)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun inlineSpecs(request: FillRequest): List<InlinePresentationSpec> {
        val inlineRequest = request.inlineSuggestionsRequest ?: return emptyList()
        return inlineRequest.inlinePresentationSpecs.take(
            minOf(inlineRequest.maxSuggestionCount, MAX_SUGGESTIONS)
        )
    }

    @RequiresApi(Build.VERSION_CODES.R)
    @Suppress("DEPRECATION")
    private fun buildPresentation(
        context: Context,
        spec: InlinePresentationSpec,
        title: String,
        subtitle: String,
        clickIntent: PendingIntent
    ): InlinePresentation? {
        if (UiVersions.INLINE_UI_VERSION_1 !in UiVersions.getVersions(spec.style)) return null
        val content = InlineSuggestionUi.newContentBuilder(clickIntent)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setContentDescription("$title, $subtitle")
            .setStartIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
            .build()
        return InlinePresentation(content.slice, spec, false)
    }
}
