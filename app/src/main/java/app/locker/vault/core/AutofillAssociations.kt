package app.locker.vault.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * An association the user explicitly approved after checking which app and site they mean.
 * The signing certificate fingerprint is captured at approval time and checked again on every
 * fill request: a package name alone can be reused or spoofed, and a package-name suffix is
 * never proof that the app owns a web domain.
 */
data class ApprovedAutofillAssociation(
    val packageName: String,
    val website: String,
    val signingSha256: String
)

object AutofillAssociations {
    fun parse(json: String?): List<ApprovedAutofillAssociation> = runCatching {
        val array = JSONArray(json?.takeIf { it.isNotBlank() } ?: "[]")
        buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val pkg = item.optString("packageName").trim()
                val site = item.optString("website").trim()
                val cert = item.optString("signingSha256").trim()
                if (pkg.isEmpty() || site.isEmpty() || cert.isEmpty()) continue
                if (AutofillMatching.normalizeHost(site) == null) continue
                add(ApprovedAutofillAssociation(pkg, site, cert))
            }
        }
    }.getOrDefault(emptyList())

    fun encode(items: List<ApprovedAutofillAssociation>): String {
        val array = JSONArray()
        items.take(50).forEach { item ->
            array.put(
                JSONObject()
                    .put("packageName", item.packageName)
                    .put("website", item.website)
                    .put("signingSha256", item.signingSha256)
            )
        }
        return array.toString()
    }

    fun upsert(
        json: String?,
        packageName: String,
        website: String,
        signingSha256: String
    ): String {
        val current = parse(json).toMutableList()
        current.removeAll { it.packageName.equals(packageName, ignoreCase = true) }
        current.add(
            ApprovedAutofillAssociation(
                packageName.trim(),
                website.trim(),
                signingSha256.trim()
            )
        )
        return encode(current)
    }
}