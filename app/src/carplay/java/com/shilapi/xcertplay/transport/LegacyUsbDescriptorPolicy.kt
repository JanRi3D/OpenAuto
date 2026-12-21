// Adapted from DiPlay 143f4674b60b564a16baae5110b3b90fb7277631 (GPL-3.0). See docs/DEPENDENCIES.md#credits.
package com.shilapi.xcertplay.transport

import java.io.IOException

/** Bounded descriptor parser used before trusting legacy framework endpoint objects. */
internal object LegacyUsbDescriptorPolicy {
    data class Endpoint(val address: Int, val attributes: Int, val maximumPacketSize: Int, val interval: Int = 0)
    data class Interface(val id: Int, val alternateSetting: Int, val interfaceClass: Int,
        val subclass: Int, val protocol: Int, val endpoints: List<Endpoint>) {
        fun hasBulkPair(): Boolean = endpoints.count { it.isBulk(0x80) } == 1 &&
            endpoints.count { it.isBulk(0) } == 1

        fun isMultiplexor() = interfaceClass == 0xff && subclass == 0xfe && protocol == 2 && hasBulkPair()

        private fun Endpoint.isBulk(direction: Int) = attributes and 3 == 2 && maximumPacketSize > 0 &&
            address and 0xf0 == direction && address and 0x0f != 0

        // Android before API 21 omits bAlternateSetting on its UsbInterface objects.
        fun frameworkKey() = copy(alternateSetting = 0, endpoints = endpoints.sortedBy { it.address })
    }
    data class Configuration(val id: Int, val interfaces: List<Interface>)
    data class Binding(val configuration: Configuration, val frameworkIndices: List<Int>)

    fun phoneConfigurations(bytes: ByteArray, productId: Int? = null): List<Configuration> {
        if (bytes.size < 18 || u8(bytes, 0) != 18 || u8(bytes, 1) != 1 ||
            u8(bytes, 8) != 0xac || u8(bytes, 9) != 5 ||
            (productId != null && productId != (u8(bytes, 10) or (u8(bytes, 11) shl 8)))) {
            throw IOException("USB device descriptor does not match the selected Apple device")
        }
        val configs = parse(bytes)
        if (configs.size != u8(bytes, 17) || configs.any { it.id == 0 }) {
            throw IOException("Invalid or incomplete USB configurations")
        }
        if (configs.none { config -> config.interfaces.any { it.isMultiplexor() } }) {
            throw IOException("No Apple USB multiplexor found. Unlock the iPhone and reconnect")
        }
        return configs
    }

    /** A successful ioctl alone does not establish which profile is active on the phone. */
    fun selectVerified(target: Int, read: () -> Int?, switch: () -> Boolean): Boolean {
        val before = read() ?: throw IOException("Cannot verify current USB setting")
        if (before == target) return true
        if (!switch()) return false
        if (read() != target) throw IOException("USB switch to $target failed verification")
        return true
    }

    /**
     * AOSP 4.2 reports one flat array covering every configuration and alternate. Some
     * firmwares expose just the active configuration. Accept only a complete match for
     * one of these layouts. Identical endpoint tuples consume separate framework slots.
     */
    fun bind(configs: List<Configuration>, framework: List<Interface>, active: Int): List<Binding> {
        val current = configs.singleOrNull { it.id == active }
            ?: throw IOException("Active USB configuration is absent from raw descriptors")
        val exposed = when (framework.size) {
            0 -> throw IOException("Android did not expose any USB interfaces")
            configs.sumOf { it.interfaces.size } -> configs
            current.interfaces.size -> listOf(current)
            else -> throw IOException("Incomplete USB interface list on API 16-20")
        }
        val indices = mutableMapOf<Interface, ArrayDeque<Int>>()
        framework.forEachIndexed { index, iface ->
            indices.getOrPut(iface.frameworkKey()) { ArrayDeque() }.addLast(index)
        }
        return exposed.map { config ->
            Binding(config, config.interfaces.map { iface ->
                indices[iface.frameworkKey()]?.removeFirstOrNull()
                    ?: throw IOException("USB interface ${iface.id} does not match configuration ${config.id}")
            })
        }
    }

    fun parse(bytes: ByteArray): List<Configuration> {
        if (bytes.size > 256 * 1024) throw IOException("USB descriptors exceed defensive limit")
        val result = mutableListOf<Configuration>()
        var offset = 0
        while (offset < bytes.size) {
            val length = u8(bytes, offset)
            if (length < 2 || length > bytes.size - offset) throw IOException("Invalid USB descriptor length")
            if (u8(bytes, offset + 1) != 2) { offset += length; continue }
            if (length < 9) throw IOException("Truncated USB configuration descriptor")
            val total = u8(bytes, offset + 2) or (u8(bytes, offset + 3) shl 8)
            if (total < length || total > bytes.size - offset) throw IOException("Invalid USB configuration length")
            val end = offset + total
            val id = u8(bytes, offset + 5)
            val interfaces = mutableListOf<Interface>()
            var current: Interface? = null
            var declaredEndpoints = 0
            var cursor = offset + length
            fun finish() {
                val iface = current ?: return
                if (iface.endpoints.size != declaredEndpoints) throw IOException("Incomplete USB interface endpoints")
                if (interfaces.any { it.id == iface.id && it.alternateSetting == iface.alternateSetting })
                    throw IOException("Duplicate USB interface setting")
                interfaces.add(iface)
            }
            while (cursor < end) {
                val size = u8(bytes, cursor)
                if (size < 2 || size > end - cursor) throw IOException("Invalid USB child descriptor")
                when (u8(bytes, cursor + 1)) {
                    2 -> throw IOException("Nested USB configuration")
                    4 -> {
                        if (size < 9) throw IOException("Truncated USB interface")
                        finish()
                        declaredEndpoints = u8(bytes, cursor + 4)
                        current = Interface(u8(bytes, cursor + 2), u8(bytes, cursor + 3),
                            u8(bytes, cursor + 5), u8(bytes, cursor + 6), u8(bytes, cursor + 7), emptyList())
                    }
                    5 -> {
                        if (size < 7) throw IOException("Truncated USB endpoint")
                        val iface = current ?: throw IOException("Endpoint without USB interface")
                        val endpoint = Endpoint(u8(bytes, cursor + 2), u8(bytes, cursor + 3),
                            u8(bytes, cursor + 4) or (u8(bytes, cursor + 5) shl 8), u8(bytes, cursor + 6))
                        if (iface.endpoints.any { it.address == endpoint.address }) throw IOException("Duplicate USB endpoint")
                        current = iface.copy(endpoints = iface.endpoints + endpoint)
                    }
                }
                cursor += size
            }
            finish()
            if (interfaces.map { it.id }.distinct().size != u8(bytes, offset + 4))
                throw IOException("USB interface count does not match descriptors")
            if (result.any { it.id == id }) throw IOException("Duplicate USB configuration")
            result.add(Configuration(id, interfaces))
            offset = end
        }
        return result
    }

    fun matches(iface: Interface, id: Int, interfaceClass: Int, subclass: Int, protocol: Int,
        endpoints: List<Endpoint>): Boolean = iface.id == id && iface.interfaceClass == interfaceClass &&
        iface.subclass == subclass && iface.protocol == protocol &&
        iface.endpoints.sortedBy { it.address } == endpoints.sortedBy { it.address }

    private fun u8(bytes: ByteArray, offset: Int): Int =
        if (offset in bytes.indices) bytes[offset].toInt() and 255 else throw IOException("Truncated USB descriptors")
}
