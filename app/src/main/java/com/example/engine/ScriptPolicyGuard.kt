package com.example.engine

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI

data class PolicyViolation(
    val rule: String,
    val detail: String,
    val lineNumber: Int = 0
)

object ScriptPolicyGuard {

    val whitelistedApis: List<String> = listOf(
        "Touch.tap(x, y [, jitterPx])",
        "Touch.longPress(x, y, ms) / Touch.down(x, y)",
        "Touch.swipe(x1, y1, x2, y2, ms)",
        "Touch.multiTap({ {x,y}, ... })",
        "Color.pixel(x, y) / Color.match(x, y, hex [, tol])",
        "Image.exists(tpl, mScore) / existsAll / waitFor",
        "OCR.readText() / find / findAll / findAny / waitFor",
        "Vision.barPercent(x1, y1, x2, y2, hex [, tol])",
        "Vision.screenChanged([threshold])",
        "Device.screenSize() / timeHM() / inTimeWindow(s, e)",
        "Device.notify(title, text) / vibrate(ms)",
        "KV.get(key) / KV.set(key, val)",
        "Macro.run(macroId, bundle)",
        "Request.get(url)  [SSRF Korumalı]",
        "Log.info(msg) / Log.warn(msg) / wait(ms)"
    )

    private val blockedPatterns: List<Pair<Regex, String>> = listOf(
        Regex("""\bSystem\s*\.\s*reboot\b""", RegexOption.IGNORE_CASE) to "System.reboot çağrısı engellendi",
        Regex("""\bos\s*\.\s*(execute|exit|remove|rename|tmpname|getenv)\b""") to "İşletim sistemi (os.*) erişimi engellendi",
        Regex("""\bio\s*\.\s*(open|popen|lines|input|output|read|write)\b""") to "Dosya sistemi (io.*) erişimi engellendi",
        Regex("""\bluajava\b""") to "Doğrudan Java/Android köprüsü (luajava) engellendi",
        Regex("""\bdebug\s*\.""") to "Debug kütüphanesi erişimi engellendi",
        Regex("""\b(loadfile|dofile|require)\s*\(""") to "Harici kod yükleme (loadfile/dofile/require) engellendi",
        Regex("""\bRuntime\.getRuntime\b""") to "Sistem kabuk erişimi engellendi"
    )

    fun scanScript(luaCode: String): List<PolicyViolation> {
        val violations = mutableListOf<PolicyViolation>()
        val lines = luaCode.lines()
        lines.forEachIndexed { index, rawLine ->
            val line = rawLine.substringBefore("--")
            if (line.isBlank()) return@forEachIndexed
            blockedPatterns.forEach { (regex, message) ->
                if (regex.containsMatchIn(line)) {
                    violations.add(
                        PolicyViolation(
                            rule = "SANDBOX_WHITELIST",
                            detail = message,
                            lineNumber = index + 1
                        )
                    )
                }
            }
        }
        return violations
    }

    fun validateOutboundUrl(rawUrl: String): Result<URI> {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrElse {
            return Result.failure(SecurityException("Geçersiz URL formatı"))
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return Result.failure(SecurityException("Yalnızca http/https protokollerine izin verilir"))
        }
        val host = uri.host?.lowercase()?.trim()
            ?: return Result.failure(SecurityException("URL ana bilgisayar adı boş"))

        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) {
            return Result.failure(SecurityException("SSRF Koruması: Yerel ağ alan adı engellendi ($host)"))
        }

        val resolvedAddresses = runCatching { InetAddress.getAllByName(host) }.getOrElse {
            return Result.failure(SecurityException("DNS çözümlemesi başarısız: $host"))
        }

        for (addr in resolvedAddresses) {
            if (isBlockedAddress(addr)) {
                return Result.failure(
                    SecurityException("SSRF Koruması: Yerel/özel IP engellendi (${addr.hostAddress})")
                )
            }
        }
        return Result.success(uri)
    }

    private fun isBlockedAddress(addr: InetAddress): Boolean {
        if (addr.isAnyLocalAddress ||
            addr.isLoopbackAddress ||
            addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress ||
            addr.isMulticastAddress
        ) {
            return true
        }
        val bytes = addr.address
        return when (addr) {
            is Inet4Address -> {
                val b0 = bytes[0].toInt() and 0xFF
                val b1 = bytes[1].toInt() and 0xFF
                b0 == 0 ||
                    b0 == 10 ||
                    (b0 == 100 && b1 in 64..127) ||
                    b0 == 127 ||
                    (b0 == 169 && b1 == 254) ||
                    (b0 == 172 && b1 in 16..31) ||
                    (b0 == 192 && b1 == 168)
            }
            is Inet6Address -> {
                val b0 = bytes[0].toInt() and 0xFF
                (b0 and 0xFE) == 0xFC
            }
            else -> true
        }
    }
}
