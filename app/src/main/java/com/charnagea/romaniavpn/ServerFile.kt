package com.charnagea.romaniavpn

/** Checks a WireGuard file before the app accepts it. Plain Kotlin, so it can be unit tested. */
object ServerFile {

    sealed interface Result {
        /** [text] is safe to hand to the WireGuard parser. [label] is Proton's server name, such as RO-FREE#7. */
        data class Ok(val text: String, val label: String?) : Result
        data class Rejected(val why: String) : Result
    }

    // Proton writes the server's name as a comment: "# RO-FREE#7", "# CH-RO#1", "# RO#12-TOR".
    private val serverName = Regex("""^#\s*([A-Za-z]{2}(?:-[A-Za-z]+)*#\d+(?:-[A-Za-z]+)?)\s*$""")

    // Lines only the desktop wg-quick tool understands. The Android parser refuses a file that has them.
    private val desktopOnly = setOf("preup", "postup", "predown", "postdown", "table", "saveconfig", "fwmark")

    fun check(raw: String): Result {
        val lines = raw.removePrefix("\uFEFF").lines().map { it.trim() }

        if (lines.none { it.equals("[Interface]", ignoreCase = true) }) {
            return Result.Rejected(
                if (lines.any { it.startsWith("remote ") || it == "client" })
                    "That's an OpenVPN file. Download the WireGuard one instead."
                else
                    "That isn't a WireGuard file. It should end in .conf."
            )
        }

        val label = lines.firstNotNullOfOrNull { serverName.find(it)?.groupValues?.get(1)?.uppercase() }
        if (label != null && !isRomanian(label)) {
            return Result.Rejected("$label isn't in Romania. Pick a server whose name starts with RO.")
        }

        val peers = lines.count { it.equals("[Peer]", ignoreCase = true) }
        if (peers == 0) return Result.Rejected("This file has no server in it. Download it again.")
        // With a single server that takes all traffic, the WireGuard library blocks everything else.
        if (peers > 1) return Result.Rejected("This file lists $peers servers. Use one with a single server.")

        if (values(lines, "endpoint").isEmpty()) {
            return Result.Rejected("This file has no server address in it. Download it again.")
        }
        val routes = values(lines, "allowedips")
        if ("0.0.0.0/0" !in routes) {
            return Result.Rejected("This file only sends part of your traffic through the server, so your IP wouldn't change.")
        }

        val clean = lines.filterNot { line ->
            '=' in line && line.substringBefore('=').trim().lowercase() in desktopOnly
        }
        return Result.Ok(clean.joinToString("\n"), label)
    }

    /** The exit is what matters, so CH-RO#1 (in through Switzerland, out in Romania) counts. */
    private fun isRomanian(label: String) = "RO" in label.substringBefore('#').split('-')

    private fun values(lines: List<String>, key: String): List<String> = lines
        .map { it.substringBefore('#') }
        .filter { '=' in it && it.substringBefore('=').trim().equals(key, ignoreCase = true) }
        .flatMap { it.substringAfter('=').split(',') }
        .map { it.trim() }
        .filter { it.isNotEmpty() }
}
