package com.fantamomo.sow.server.utils

import com.fantamomo.sow.server.data.config.ConfigType
import java.net.Inet4Address
import java.net.InetAddress
import java.net.UnknownHostException

/** A network written as CIDR (`10.0.0.0/8`, `fd00::/8`) or a single address (`127.0.0.1`, `::1`). */
class IpRange private constructor(private val network: ByteArray, val prefix: Int) {

    operator fun contains(address: InetAddress): Boolean {
        val bytes = address.address
        if (bytes.size != network.size) return false
        val fullBytes = prefix / 8
        for (i in 0 until fullBytes) if (bytes[i] != network[i]) return false
        val rest = prefix % 8
        if (rest == 0) return true
        val mask = (0xFF shl (8 - rest)) and 0xFF
        return (bytes[fullBytes].toInt() and mask) == (network[fullBytes].toInt() and mask)
    }

    /** False for anything that is not an IP literal, so a host name never matches. */
    operator fun contains(address: String): Boolean = parseIpLiteral(address)?.let { it in this } ?: false

    override fun toString(): String {
        val host = InetAddress.getByAddress(network).hostAddress
        return if (prefix == network.size * 8) host else "$host/$prefix"
    }

    companion object {
        fun parse(text: String): IpRange {
            val trimmed = text.trim()
            val addressPart = trimmed.substringBefore('/')
            val address = parseIpLiteral(addressPart, allowPort = false)
                ?: throw IllegalArgumentException("\"$addressPart\" is not an IP address")
            val bits = address.address.size * 8
            val prefix = if ('/' in trimmed) {
                trimmed.substringAfter('/').toIntOrNull()?.takeIf { it in 0..bits }
                    ?: throw IllegalArgumentException("prefix of \"$trimmed\" must be a number from 0 to $bits")
            } else bits
            return IpRange(address.address, prefix)
        }
    }
}

object IpRangeType : ConfigType<IpRange>("IP address or CIDR range") {
    override fun parse(raw: Any): IpRange = IpRange.parse(raw as? String ?: mismatch(raw))
    override fun format(value: IpRange): String = value.toString()
}

private val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")

/**
 * Parses an IP literal as proxies write it: `1.2.3.4`, `1.2.3.4:80`, `::1`, `[::1]`, `[::1]:80`,
 * `fe80::1%eth0`. Returns null for anything else, and never looks a name up in DNS.
 * IPv4-mapped IPv6 addresses come back as IPv4.
 */
fun parseIpLiteral(text: String, allowPort: Boolean = true): InetAddress? {
    var host = text.trim()
    if (host.startsWith('[')) {
        val end = host.indexOf(']')
        if (end < 0) return null
        val after = host.substring(end + 1)
        if (after.isNotEmpty() && !(allowPort && after.startsWith(':') && after.drop(1).all { it.isDigit() })) return null
        host = host.substring(1, end)
    } else if (allowPort && host.count { it == ':' } == 1) {
        host = host.substringBefore(':')
    }
    host = host.substringBefore('%')
    if (host.isEmpty()) return null
    return try {
        when {
            // brackets make Java treat it as an IPv6 literal, without a lookup
            ':' in host -> if (host.all { it.isLetterOrDigit() || it == ':' || it == '.' }) InetAddress.getByName("[$host]") else null
            IPV4.matches(host) -> {
                val parts = host.split('.').map { it.toInt() }
                if (parts.any { it > 255 }) null
                else InetAddress.getByAddress(ByteArray(4) { parts[it].toByte() })
            }
            else -> null
        }
    } catch (_: UnknownHostException) {
        null
    }?.let { if (it !is Inet4Address && it.isIpv4Mapped()) InetAddress.getByAddress(it.address.copyOfRange(12, 16)) else it }
}

private fun InetAddress.isIpv4Mapped(): Boolean {
    val bytes = address
    return bytes.size == 16 && (0 until 10).all { bytes[it] == 0.toByte() } &&
        bytes[10] == 0xFF.toByte() && bytes[11] == 0xFF.toByte()
}
