package me.ri3d.openauto.carplay.network

import java.net.InetAddress

/** Reassembles the control service when the iPhone answers PTR, SRV and A in separate packets.
 * The mDNS worker is the sole caller. Times are monotonic milliseconds. */
internal class CarPlayResolver(
    private val query: (String, Int) -> Unit,
    private val connect: (InetAddress, Int) -> Unit,
) {
    companion object {
        const val SERVICE = "_carplay-ctrl._tcp.local."
        private const val RETRY_MS = 3_000L
        private const val LIMIT = 128
    }

    private data class Cached(val record: DnsWire.Record, val expires: Long)
    private val cache = LinkedHashMap<String, Cached>()
    private val lastAction = LinkedHashMap<String, Long>()

    fun receive(records: List<DnsWire.Record>, now: Long) {
        for (record in records) {
            val name = record.name.lowercase()
            val target = record.target?.lowercase()
            val key = when (record.type) {
                12 -> {
                    if (name != SERVICE || target == null || !target.endsWith(".$SERVICE")) continue
                    // A shared PTR name can point to more than one phone.
                    if (record.ttl == 0L) cache.remove("33:$target")
                    "12:$target"
                }
                33 -> {
                    if (!name.endsWith(".$SERVICE") || target == null || !target.endsWith(".local.")) continue
                    "33:$name"
                }
                1 -> {
                    if (record.data.size != 4 || !name.endsWith(".local.")) continue
                    "1:$name"
                }
                else -> continue
            }
            cache.remove(key)
            if (record.ttl == 0L) continue
            if (cache.size >= LIMIT) cache.remove(cache.keys.first())
            cache[key] = Cached(record, now + record.ttl * 1000)
        }
        resolve(now)
    }

    fun resolve(now: Long) {
        val entries = cache.entries.iterator()
        while (entries.hasNext()) {
            val entry = entries.next()
            if (entry.value.expires > now) continue
            entries.remove()
        }
        for ((record, _) in cache.values) {
            val target = record.target ?: continue
            if (record.type == 12) {
                requestMissing(target, 33, now)
            } else if (record.type == 33 && record.port in 1..65535) {
                val address = cache["1:${target.lowercase()}"]?.record
                if (address == null) {
                    requestMissing(target, 1, now)
                } else {
                    val peer = InetAddress.getByAddress(address.data)
                    if (due("${peer.hostAddress}:${record.port}", now)) connect(peer, record.port)
                }
            }
        }
    }

    private fun requestMissing(name: String, type: Int, now: Long) {
        val key = "$type:${name.lowercase()}"
        if (!cache.containsKey(key) && due(key, now)) query(name, type)
    }

    private fun due(key: String, now: Long): Boolean {
        val previous = lastAction[key]
        if (previous != null && now - previous < RETRY_MS) return false
        lastAction.remove(key)
        if (lastAction.size >= LIMIT) lastAction.remove(lastAction.keys.first())
        lastAction[key] = now
        return true
    }
}
