package com.shilapi.xcertplay.transport

import org.junit.Assert.*
import org.junit.Test

class LegacyUsbDescriptorPolicyTest {
    private fun descriptors(endpoint: Int = 0x85): ByteArray = byteArrayOf(
        9, 2, 32, 0, 1, 6, 0, 0x80.toByte(), 50,
        9, 4, 1, 0, 2, 0xff.toByte(), 0xfe.toByte(), 2, 0,
        7, 5, 4, 2, 0, 2, 0,
        7, 5, endpoint.toByte(), 2, 0, 2, 0,
    )

    // Both configurations expose the same USBMUX pipe. Only configuration 6 has CDC-NCM.
    private fun phone(): ByteArray {
        val device = byteArrayOf(18, 1, 0, 2, 0, 0, 0, 64, 0xac.toByte(), 5, 0xa8.toByte(), 0x12, 0, 0, 0, 0, 0, 2)
        val ncm = byteArrayOf(
            9, 4, 2, 0, 0, 2, 13, 0, 0,
            9, 4, 3, 0, 0, 10, 0, 1, 0,
            9, 4, 3, 1, 2, 10, 0, 1, 0,
            7, 5, 6, 2, 0, 2, 0,
            7, 5, 0x87.toByte(), 2, 0, 2, 0,
        )
        return device + descriptors().also { it[5] = 1 } +
            descriptors().also { it[2] = (it.size + ncm.size).toByte(); it[4] = 3 } + ncm
    }

    @Test fun mapsAllJellyBeanInterfacesIncludingDuplicatesAndAlternates() {
        val configs = LegacyUsbDescriptorPolicy.phoneConfigurations(phone(), 0x12a8)
        val framework = configs.flatMap { it.interfaces }.map { it.copy(alternateSetting = 0) }
        val result = LegacyUsbDescriptorPolicy.bind(configs, framework, 1)
        assertEquals(listOf(1, 6), result.map { it.configuration.id })
        assertEquals(listOf(0), result[0].frameworkIndices)
        assertEquals(listOf(1, 2, 3, 4), result[1].frameworkIndices)
        assertEquals(1, result[1].configuration.interfaces.last().alternateSetting)
    }

    @Test fun supportsVendorsExposingOnlyTheActiveConfigurationWithoutInventingEndpoints() {
        val configs = LegacyUsbDescriptorPolicy.phoneConfigurations(phone(), 0x12a8)
        val framework = configs.last().interfaces.reversed().map { it.copy(alternateSetting = 0) }
        val result = LegacyUsbDescriptorPolicy.bind(configs, framework, 6).single()
        assertEquals(6, result.configuration.id)
        assertEquals(listOf(3, 2, 1, 0), result.frameworkIndices)
        assertThrows(java.io.IOException::class.java) { LegacyUsbDescriptorPolicy.bind(configs, framework, 1) }
        assertThrows(java.io.IOException::class.java) { LegacyUsbDescriptorPolicy.bind(configs, framework.drop(1), 6) }
        val changed = framework.first().copy(endpoints = emptyList())
        assertThrows(java.io.IOException::class.java) {
            LegacyUsbDescriptorPolicy.bind(configs, listOf(changed) + framework.drop(1), 6)
        }
    }

    @Test fun rejectsWrongDeviceIncompleteConfigurationAndNonPhoneAppleDevices() {
        for (invalid in listOf(
            phone().also { it[8] = 0 },
            phone().also { it[10] = 0 },
            phone().also { it[17] = 3 },
            phone().also { it[18 + 5] = 0 },
            phone().also { it[18 + 14] = 3; it[18 + 32 + 14] = 3 },
        )) assertThrows(java.io.IOException::class.java) {
            LegacyUsbDescriptorPolicy.phoneConfigurations(invalid, 0x12a8)
        }
    }

    @Test fun switchesOnlyWhenNeededAndRequiresDeviceConfirmation() {
        var current = 1
        assertTrue(LegacyUsbDescriptorPolicy.selectVerified(1, { current }) { error("Unnecessary reconfiguration") })
        assertFalse(LegacyUsbDescriptorPolicy.selectVerified(6, { current }) { false })
        assertThrows(java.io.IOException::class.java) {
            LegacyUsbDescriptorPolicy.selectVerified(6, { null }) { error("Unverified current setting") }
        }
        assertThrows(java.io.IOException::class.java) {
            LegacyUsbDescriptorPolicy.selectVerified(6, { current }) { true }
        }
        assertTrue(LegacyUsbDescriptorPolicy.selectVerified(6, { current }) { current = 6; true })
        assertEquals(6, current)
    }

    @Test fun verifiesExactFrameworkEndpointDescriptors() {
        val parsed = LegacyUsbDescriptorPolicy.parse(descriptors())
        assertEquals(6, parsed.single().id)
        assertEquals(1, parsed.single().interfaces.single().id)
        val iface = parsed.single().interfaces.single()
        assertTrue(LegacyUsbDescriptorPolicy.matches(iface, 1, 0xff, 0xfe, 2,
            listOf(LegacyUsbDescriptorPolicy.Endpoint(4, 2, 512), LegacyUsbDescriptorPolicy.Endpoint(0x85, 2, 512))))
        assertFalse(LegacyUsbDescriptorPolicy.matches(iface, 1, 0xff, 0xfe, 2,
            listOf(LegacyUsbDescriptorPolicy.Endpoint(4, 2, 512), LegacyUsbDescriptorPolicy.Endpoint(0x86, 2, 512))))
    }

    @Test fun malformedDescriptorCannotProduceUsableConfiguration() {
        for (bytes in listOf(descriptors().copyOf(29), descriptors().also { it[18] = 0 },
            descriptors().also { it[2] = 31 })) {
            assertThrows(java.io.IOException::class.java) { LegacyUsbDescriptorPolicy.parse(bytes) }
        }
    }

    @Test fun nonzeroAlternateMustBeExplicitlySelectedAndVerified() {
        val iface = LegacyUsbDescriptorPolicy.parse(descriptors().also { it[12] = 1 })
            .single().interfaces.single()
        assertEquals(1, iface.alternateSetting)
        assertFalse(LegacyUsbDescriptorPolicy.matches(iface, 1, 0xff, 0xfe, 2,
            listOf(LegacyUsbDescriptorPolicy.Endpoint(4, 2, 64), LegacyUsbDescriptorPolicy.Endpoint(0x85, 2, 512))))
    }
}
