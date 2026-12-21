// Adapted from DiPlay 143f4674b60b564a16baae5110b3b90fb7277631 (GPL-3.0). See docs/DEPENDENCIES.md#credits.
package com.shilapi.xcertplay.transport

import android.annotation.TargetApi
import android.hardware.usb.*
import android.os.Build
import java.io.IOException

/** No UsbConfiguration reference is exposed to API 16 class loading. */
class UsbConfigurationSnapshot internal constructor(
    val id: Int,
    private val interfaces: List<UsbInterface>,
    private val alternates: Map<UsbInterface, Int>,
    internal val legacy: LegacyUsbDescriptorPolicy.Configuration? = null,
) {
    val interfaceCount: Int get() = interfaces.size
    fun getInterface(index: Int): UsbInterface = interfaces[index]
    fun alternateSetting(iface: UsbInterface): Int = alternates[iface] ?: 0
}

object UsbPlatformCompatibility {
    fun configurations(device: UsbDevice, connection: UsbDeviceConnection? = null): List<UsbConfigurationSnapshot> {
        if (Build.VERSION.SDK_INT >= 21) return Api21.configurations(device)
        if (connection == null) return emptyList()
        val raw = legacyPhone(device, connection)
        val active = activeConfiguration(connection) ?: throw IOException("Cannot verify active USB configuration on API 16-20")
        val framework = (0 until device.interfaceCount).map(device::getInterface)
        return LegacyUsbDescriptorPolicy.bind(raw, framework.map(::describe), active).map { binding ->
            val config = binding.configuration
            val interfaces = binding.frameworkIndices.map(framework::get)
            val alternates = interfaces.indices.associate { index ->
                interfaces[index] to config.interfaces[index].alternateSetting
            }
            UsbConfigurationSnapshot(config.id, interfaces, alternates, config)
        }
    }

    private fun legacyPhone(device: UsbDevice, connection: UsbDeviceConnection): List<LegacyUsbDescriptorPolicy.Configuration> {
        if (device.vendorId != IphoneUsbMatcher.APPLE_VENDOR_ID) throw IOException("Not an Apple device")
        val bytes = connection.rawDescriptors ?: throw IOException("USB device descriptors unavailable")
        return LegacyUsbDescriptorPolicy.phoneConfigurations(bytes, device.productId)
    }

    private fun describe(iface: UsbInterface) = LegacyUsbDescriptorPolicy.Interface(
        iface.id, 0, iface.interfaceClass, iface.interfaceSubclass, iface.interfaceProtocol,
        (0 until iface.endpointCount).map { index ->
            val ep = iface.getEndpoint(index)
            LegacyUsbDescriptorPolicy.Endpoint(ep.address, ep.attributes, ep.maxPacketSize, ep.interval)
        })

    fun selectConfiguration(connection: UsbDeviceConnection, device: UsbDevice, configuration: UsbConfigurationSnapshot): Boolean {
        if (Build.VERSION.SDK_INT >= 21) return Api21.selectConfiguration(connection, device, configuration.id) &&
            activeConfiguration(connection) == configuration.id
        // A driver conflict can force the host to close and reopen the connection. Check
        // that the selected profile still belongs to this fd before switching the device.
        val target = configuration.legacy ?: throw IOException("Unverified legacy USB configuration")
        if (target !in legacyPhone(device, connection) || target.id != configuration.id ||
            target.interfaces.none { it.isMultiplexor() && it.alternateSetting == 0 } ||
            target.interfaces.none { it.interfaceClass == NcmFunctionDiscovery.DATA_CLASS && it.hasBulkPair() } ||
            NcmFunctionDiscovery.find(configuration) == null) {
            throw IOException("No verified USBMUX and NCM endpoint pairs for configuration ${configuration.id}")
        }
        return LegacyUsbDescriptorPolicy.selectVerified(configuration.id, { activeConfiguration(connection) }) {
            LegacyUsbIo.configure(connection.fileDescriptor, configuration.id)
        }
    }

    fun alternateSetting(iface: UsbInterface): Int = if (Build.VERSION.SDK_INT >= 21) Api21.alternateSetting(iface) else 0

    fun selectInterface(connection: UsbDeviceConnection, configurationId: Int, iface: UsbInterface, alternate: Int): Boolean {
        if (Build.VERSION.SDK_INT >= 21) return Api21.selectInterface(connection, iface)
        if (activeConfiguration(connection) != configurationId) return false
        val raw = LegacyUsbDescriptorPolicy.phoneConfigurations(connection.rawDescriptors ?: return false)
            .singleOrNull { it.id == configurationId } ?: return false
        val data = describe(iface)
        if (data.interfaceClass != NcmFunctionDiscovery.DATA_CLASS || !data.hasBulkPair() ||
            raw.interfaces.none { it.interfaceClass == NcmFunctionDiscovery.CONTROL_CLASS && it.subclass == NcmFunctionDiscovery.CONTROL_SUBCLASS } ||
            raw.interfaces.none {
                it.alternateSetting == alternate && LegacyUsbDescriptorPolicy.matches(it, data.id,
                    data.interfaceClass, data.subclass, data.protocol, data.endpoints)
            }) return false
        val selected = ByteArray(1)
        fun current(): Int? = if (connection.controlTransfer(0x81, 10, 0, iface.id, selected, 1, 1000) == 1)
            selected[0].toInt() and 255 else null
        val verified = LegacyUsbDescriptorPolicy.selectVerified(alternate, ::current) {
            LegacyUsbIo.select(connection.fileDescriptor, iface.id, alternate)
        }
        return verified && activeConfiguration(connection) == configurationId
    }

    fun activeConfiguration(connection: UsbDeviceConnection): Int? {
        val value = ByteArray(1)
        return if (connection.controlTransfer(0x80, 8, 0, 0, value, 1, 1000) == 1) value[0].toInt() and 255 else null
    }

    @TargetApi(21)
    private object Api21 {
        fun configurations(device: UsbDevice): List<UsbConfigurationSnapshot> =
            (0 until device.configurationCount).map { index ->
                val config = device.getConfiguration(index)
                val interfaces = (0 until config.interfaceCount).map(config::getInterface)
                UsbConfigurationSnapshot(config.id, interfaces, interfaces.associateWith { it.alternateSetting })
            }
        fun selectConfiguration(connection: UsbDeviceConnection, device: UsbDevice, id: Int): Boolean =
            (0 until device.configurationCount).map(device::getConfiguration).firstOrNull { it.id == id }
                ?.let(connection::setConfiguration) ?: false
        fun alternateSetting(iface: UsbInterface): Int = iface.alternateSetting
        fun selectInterface(connection: UsbDeviceConnection, iface: UsbInterface): Boolean = connection.setInterface(iface)
    }
}

/** Loaded only on API 16–20 and only when a switch is required. */
private object LegacyUsbIo {
    private external fun setConfiguration(fd: Int, id: Int): Int
    private external fun setInterface(fd: Int, number: Int, alternate: Int): Int

    fun configure(fd: Int, id: Int) = runSwitch("configuration $id") { setConfiguration(fd, id) }
    fun select(fd: Int, number: Int, alternate: Int) =
        runSwitch("interface $number/$alternate") { setInterface(fd, number, alternate) }

    private fun runSwitch(name: String, operation: () -> Int): Boolean {
        val error = try {
            System.loadLibrary("carplayusb")
            operation()
        } catch (e: LinkageError) {
            throw IOException("Legacy USB support is unavailable for this CPU", e)
        }
        return when (error) {
            0 -> true
            16 -> false // Linux EBUSY, retry via the host's driver-conflict handling.
            else -> throw IOException("USB $name switch failed (errno $error)")
        }
    }
}
