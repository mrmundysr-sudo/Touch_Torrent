package com.mundymorning.touchtorrent

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Developer diagnostic (not a user feature): tells apart "the network drops our DHT replies" from "the engine's
 * own DHT socket is the problem". It uses a plain Java UDP socket, independent of libtorrent, to send a DHT ping
 * to the public bootstrap routers, and also checks DNS, a TCP connection, and the phone's network interfaces.
 * Needs no extra permission (only INTERNET).
 */
object NetworkProbe {
    private val targets = listOf(
        "router.bittorrent.com" to 6881,
        "router.utorrent.com" to 6881,
        "dht.transmissionbt.com" to 6881,
        "dht.libtorrent.org" to 25401,
    )

    /** Bencoded DHT query: {"a":{"id":<20 bytes>},"q":"ping","t":"aa","y":"q"}. */
    private fun pingPacket(): ByteArray {
        val id = ByteArray(20).also { java.util.Random().nextBytes(it) }
        return "d1:ad2:id20:".toByteArray(Charsets.ISO_8859_1) + id +
            "e1:q4:ping1:t2:aa1:y1:qe".toByteArray(Charsets.ISO_8859_1)
    }

    suspend fun run(): List<String> = withContext(Dispatchers.IO) {
        val out = ArrayList<String>()

        // 1. Interfaces
        try {
            val nets = NetworkInterface.getNetworkInterfaces()
            if (nets == null) {
                out.add("interfaces: none reported")
            } else {
                for (n in nets) {
                    if (!n.isUp || n.isLoopback) continue
                    val addrs = n.inetAddresses.toList()
                        .map { it.hostAddress ?: "?" }
                        .filterNot { it.startsWith("fe80") }
                        .joinToString(" ")
                    out.add("interface ${n.name} up addrs: ${addrs.ifEmpty { "(none)" }}")
                }
            }
        } catch (t: Throwable) {
            out.add("interfaces: failed ${t.javaClass.simpleName} ${t.message}")
        }

        // 2. DNS
        val resolved = ArrayList<Triple<String, InetAddress, Int>>()
        for ((host, port) in targets) {
            try {
                val t0 = System.currentTimeMillis()
                val addrs = InetAddress.getAllByName(host)
                out.add("dns $host -> ${addrs.joinToString(" ") { it.hostAddress ?: "?" }} (${System.currentTimeMillis() - t0} ms)")
                addrs.forEach { resolved.add(Triple(host, it, port)) }
            } catch (t: Throwable) {
                out.add("dns $host FAILED ${t.javaClass.simpleName} ${t.message}")
            }
        }

        // 3. TCP
        try {
            val t0 = System.currentTimeMillis()
            Socket().use { it.connect(InetSocketAddress("github.com", 443), 5000) }
            out.add("tcp github.com:443 connected (${System.currentTimeMillis() - t0} ms)")
        } catch (t: Throwable) {
            out.add("tcp github.com:443 FAILED ${t.javaClass.simpleName} ${t.message}")
        }

        // 4. UDP DHT ping from a fresh local port (independent of libtorrent)
        if (resolved.isEmpty()) {
            out.add("udp: skipped (no addresses resolved)")
        } else {
            try {
                DatagramSocket().use { sock ->
                    sock.soTimeout = 500
                    val packet = pingPacket()
                    val sentAt = System.currentTimeMillis()
                    var sent = 0
                    for ((host, addr, port) in resolved) {
                        try {
                            sock.send(DatagramPacket(packet, packet.size, addr, port))
                            sent++
                        } catch (t: Throwable) {
                            out.add("udp send to $host ${addr.hostAddress} FAILED ${t.javaClass.simpleName} ${t.message}")
                        }
                    }
                    out.add("udp local port ${sock.localPort}, sent $sent pings")
                    val replied = LinkedHashSet<String>()
                    val buf = ByteArray(1500)
                    while (System.currentTimeMillis() - sentAt < 5000) {
                        try {
                            val p = DatagramPacket(buf, buf.size)
                            sock.receive(p)
                            val text = String(p.data, 0, p.length, Charsets.ISO_8859_1)
                            val ok = text.contains("1:y1:r")
                            val who = resolved.firstOrNull { it.second == p.address }?.first ?: p.address.hostAddress
                            if (replied.add("$who ${p.address.hostAddress}")) {
                                out.add("udp reply from $who ${p.address.hostAddress} after ${System.currentTimeMillis() - sentAt} ms${if (ok) "" else " (not a DHT reply)"}")
                            }
                        } catch (_: java.net.SocketTimeoutException) {
                        }
                    }
                    if (replied.isEmpty()) out.add("udp: NO replies in 5 s")
                }
            } catch (t: Throwable) {
                out.add("udp probe FAILED ${t.javaClass.simpleName} ${t.message}")
            }
        }
        out
    }
}
