package com.charnagea.romaniavpn

import java.util.Locale

/** What the VPN is doing right now. */
sealed interface Status {
    data object Off : Status
    data object Connecting : Status
    /** The tunnel works. [seen] is null while the address check hasn't answered. */
    data class On(val seen: PublicIp?) : Status
    /** The tunnel is up but the server hasn't replied, so nothing gets in or out. */
    data object NoAnswer : Status
    data class Failed(val why: String) : Status
}

/** Status that means the phone's traffic is being sent to the VPN. */
val Status.isUp get() = this is Status.On || this is Status.NoAnswer || this is Status.Connecting

/** The address and country that websites see. */
data class PublicIp(val ip: String, val country: String?)

/** Cloudflare answers with key=value lines, including ip= and loc= (a two-letter country). */
fun parseTrace(body: String): PublicIp? {
    val fields = body.lines().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=').trim() }
    val ip = fields["ip"]?.takeIf { it.isNotEmpty() } ?: return null
    // XX means "unknown" and T1 means Tor.
    val country = fields["loc"]?.uppercase()?.takeIf { it.matches(Regex("[A-Z]{2}")) && it != "XX" }
    return PublicIp(ip, country)
}

/** Headline and detail for each state. */
fun describe(status: Status): Pair<String, String> = when (status) {
    Status.Off -> "Not connected" to "Websites see your normal IP."
    Status.Connecting -> "Connecting…" to "Waiting for the server to answer."
    Status.NoAnswer -> "The server isn't answering" to
        "Nothing gets through while this is on. Turn it off, or change to a newly downloaded server file."
    is Status.Failed -> "Couldn't connect" to status.why
    is Status.On -> when (val country = status.seen?.country) {
        "RO" -> "Your IP is Romanian" to status.seen.ip
        null -> if (status.seen == null) "Connected" to "Your traffic goes through the server, but the IP check didn't answer."
        else "Connected" to "Websites see ${status.seen.ip}. Its country isn't known."
        else -> "Connected, but not in Romania" to
            "Websites see ${status.seen.ip}, which shows as ${countryName(country)}. Change to a different RO server."
    }
}

fun countryName(code: String): String = Locale("", code).getDisplayCountry(Locale.ENGLISH).ifEmpty { code }
