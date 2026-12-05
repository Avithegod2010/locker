package app.locker.vault.core

import java.util.Locale

/**
 * Strict website-to-app association checks used before an autofill dataset may be offered.
 *
 * Locker is fully offline: there is no network permission and no asset-links style verification
 * step, so the device cannot prove that an arbitrary app owns a web domain. A saved website is
 * therefore trusted only when it is *exactly* the requesting package name, or when its reversed
 * DNS labels are exactly the package name. [matches] deliberately has no automatic parent-domain
 * or subdomain trust: an app named `sub.example.com` is not the owner of a login saved for
 * `example.com`, and a login saved for `example.com` must not be handed to a different app just
 * because its package ends in a similar-sounding label. There is no suffix/tail matching, no
 * wildcard subdomain trust, and no "last label is long enough" shortcut — all of those have been
 * used to trick autofill into releasing credentials to an unrelated app.
 *
 * An association that cannot be proven positively is treated as no association at all: the
 * caller offers no dataset. Local and private destinations are rejected outright because they
 * describe no verifiable public identity and are a common destination for credential harvesting.
 *
 * Everything here is pure and dependency-light so the rules can be unit tested on the JVM.
 */
object AutofillMatching {
    private const val MAX_LABEL_LENGTH = 63
    private const val MAX_HOST_LENGTH = 253
    private const val MIN_TLD_LENGTH = 2
    private const val MAX_TLD_LENGTH = 24
    private const val MAX_PACKAGE_LENGTH = 255

    /**
     * Parses a stored website or browser domain into a canonical host, or null when the value
     * cannot be trusted as a host at all.
     *
     * Accepts `https://host:port/path`, `http://host/path`, and bare `host/path` (optionally with
     * a query or fragment). Scheme, port, path, query and fragment are discarded; the result is
     * lowercased, one leading `www.` label is removed, and the host is returned. Userinfo,
     * whitespace, unknown schemes, empty labels, leading/trailing dots, malformed characters and
     * numeric-only TLD-like garbage are rejected rather than repaired.
     */
    fun normalizeHost(raw: String): String? {
        if (raw.isEmpty() || raw.length > 2_048) return null
        // Whitespace and userinfo are ambiguity signals: never guess which part is the host.
        if (raw.any { it.isWhitespace() }) return null
        val lower = raw.lowercase(Locale.US)
        if ('@' in lower) return null

        val withoutScheme = when {
            lower.startsWith("https://") -> lower.removePrefix("https://")
            lower.startsWith("http://") -> lower.removePrefix("http://")
            lower.contains("://") -> return null
            else -> lower
        }
        if (withoutScheme.isEmpty()) return null

        val authority = withoutScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val host = when {
            authority.isEmpty() -> return null
            ':' in authority -> {
                // Only a single numeric port is tolerated. Colons here also rule out IPv6
                // literals and bracket tricks, which have no verifiable public identity.
                val colon = authority.indexOf(':')
                val port = authority.substring(colon + 1)
                if (port.isEmpty() || port.any { it !in '0'..'9' }) return null
                authority.substring(0, colon)
            }
            else -> authority
        }
        if (host.length !in 1..MAX_HOST_LENGTH) return null

        val labels = host.split('.')
        if (labels.size < 2) return null
        if (labels.any { !isValidHostLabel(it) }) return null
        if (!isValidTld(labels.last())) return null

        // Strip exactly one leading "www." and only when a registrable domain remains. Stripping
        // repeatedly would let "www.www.evil.test" masquerade as "evil.test".
        val effective = if (labels.size > 2 && labels[0] == "www") labels.drop(1) else labels
        return effective.joinToString(".")
    }

    /**
     * Reverses the labels of a strict host: `mail.example.com` becomes `com.example.mail`.
     * Returns null unless the input is a valid host with at least two labels and a plausible
     * alphabetic TLD, so malformed hosts never produce a package-like string.
     */
    fun reverseDnsPackage(host: String): String? {
        val normalized = normalizeHost(host) ?: return null
        val labels = normalized.split('.')
        if (labels.size < 2) return null
        if (!isValidTld(labels.last())) return null
        return labels.asReversed().joinToString(".")
    }

    /**
     * True only when [website] is provably associated with [packageName]: the canonical host
     * equals the package exactly, or the reversed host labels equal the package exactly.
     *
     * No parent, subdomain, suffix or partial-label matching is performed. Invalid websites,
     * invalid packages, and local/private destinations always return false so the caller offers
     * no dataset.
     */
    fun matches(website: String?, packageName: String): Boolean {
        if (website.isNullOrBlank() || packageName.isBlank()) return false
        val host = normalizeHost(website) ?: return false
        if (isPrivateOrLocal(host)) return false
        val app = packageName.trim().lowercase(Locale.US)
        if (!isValidPackage(app)) return false
        if (host == app) return true
        return reverseDnsPackage(host) == app
    }

    /**
     * True for destinations with no verifiable public identity: empty input, single-label hosts,
     * `localhost` and its subdomains, loopback/private/link-local IPv4 ranges, and IPv6 loopback.
     */
    fun isPrivateOrLocal(host: String): Boolean {
        val value = host.trim().lowercase(Locale.US)
        if (value.isEmpty()) return true
        if (value == "::1" || value == "[::1]") return true
        // IPv4-mapped IPv6 loopback/private addresses describe the same local destination.
        if (value.startsWith("::ffff:")) return isPrivateOrLocal(value.removePrefix("::ffff:"))

        val name = value.removePrefix("[").substringBefore(']').substringBefore(':').removeSuffix(".")
        if (name.isEmpty()) return true
        if (name == "localhost" || name.endsWith(".localhost")) return true
        // A single label cannot identify a public site (and also covers bare IPv6 forms).
        if ('.' !in name) return true

        val labels = name.split('.')
        if (labels.size != 4) return false
        if (labels.any { label ->
                label.isEmpty() || label.length > 3 || label.any { it !in '0'..'9' }
            }) return false
        val octets = labels.map { it.toInt() }
        if (octets.any { it !in 0..255 }) return false
        val first = octets[0]
        val second = octets[1]
        return first == 0 || first == 10 || first == 127 ||
            (first == 192 && second == 168) ||
            (first == 169 && second == 254) ||
            (first == 172 && second in 16..31)
    }

    private fun isValidHostLabel(label: String): Boolean {
        if (label.isEmpty() || label.length > MAX_LABEL_LENGTH) return false
        if (label.first() == '-' || label.last() == '-') return false
        return label.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }
    }

    private fun isValidTld(tld: String): Boolean =
        tld.length in MIN_TLD_LENGTH..MAX_TLD_LENGTH && tld.all { it in 'a'..'z' }

    private fun isValidPackage(packageName: String): Boolean {
        if (packageName.isEmpty() || packageName.length > MAX_PACKAGE_LENGTH) return false
        if (packageName.any { it.isWhitespace() }) return false
        return packageName.split('.').all { label ->
            label.length in 1..MAX_LABEL_LENGTH &&
                label[0] in 'a'..'z' &&
                label.all { it in 'a'..'z' || it in '0'..'9' || it == '_' }
        }
    }
}
