package me.ri3d.openauto.transport;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;

import javax.xml.parsers.DocumentBuilderFactory;

public class UsbDeviceFilterTest {
    private NodeList filters;

    @Before
    public void loadFilters() throws Exception {
        filters = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new File("src/main/res/xml/usb_device_filter.xml")).getElementsByTagName("usb-device");
    }

    @Test
    public void eachFilterSpecifiesAnExactDeviceOrInterface() {
        for (int i = 0; i < filters.getLength(); i++) {
            Element f = (Element) filters.item(i);
            assertTrue("Overly broad USB filter at index " + i,
                    (value(f, "vendor-id") >= 0 && value(f, "product-id") >= 0)
                    || (value(f, "class") >= 0 && value(f, "subclass") >= 0 && value(f, "protocol") >= 0));
        }
    }

    @Test
    public void phonesMatchBeforeAndAfterAccessoryNegotiation() {
        assertTrue("PTP", matches(0x18D1, 0x4EE5, 6, 1, 1));
        assertTrue("MTP", matches(0x04E8, 0x6860, 255, 255, 0));
        assertTrue("ADB", matches(0x18D1, 0x4EE2, 255, 66, 1));
        assertTrue("RNDIS", matches(0x04E8, 0x6863, 224, 1, 3));
        assertTrue("AOA", matches(0x18D1, 0x2D00, 255, 255, 255));
        assertTrue("AOA with ADB", matches(0x18D1, 0x2D01, 255, 255, 255));
    }

    @Test
    public void appleUsbMuxMatchesAcrossProductIdsWithoutClaimingOtherAppleDevices() {
        assertTrue(matches(0x05AC, 0x12A8, 255, 254, 2));
        assertTrue(matches(0x05AC, 0x12AB, 255, 254, 2));
        assertFalse("Apple keyboard", matches(0x05AC, 0x024F, 3, 1, 1));
        assertFalse("Apple Ethernet", matches(0x05AC, 0x12A8, 255, 253, 1));
        assertFalse("Wrong USBMUX protocol", matches(0x05AC, 0x12A8, 255, 254, 1));
        assertFalse("Other vendor", matches(0x16C0, 0x05DC, 255, 254, 2));
    }

    @Test
    public void radioPeripheralsAndFastbootDoNotLaunchTheApp() {
        assertFalse("DAB", matches(0x16C0, 0x05DC, 255, 255, 255));
        assertFalse("Hub", matches(0x1D6B, 0x0002, 9, 0, 0));
        assertFalse("HID", matches(0x046D, 0xC52B, 3, 1, 1));
        assertFalse("Storage", matches(0x0781, 0x5581, 8, 6, 80));
        assertFalse("Audio", matches(0x0D8C, 0x0014, 1, 1, 0));
        assertFalse("Fastboot", matches(0x18D1, 0x4EE0, 255, 66, 3));
    }

    private boolean matches(int vendor, int product, int cls, int sub, int proto) {
        for (int i = 0; i < filters.getLength(); i++) {
            Element f = (Element) filters.item(i);
            if (accepts(f, "vendor-id", vendor) && accepts(f, "product-id", product)
                    && accepts(f, "class", cls) && accepts(f, "subclass", sub) && accepts(f, "protocol", proto)) return true;
        }
        return false;
    }

    private static boolean accepts(Element f, String name, int actual) {
        int expected = value(f, name);
        return expected == -1 || expected == actual;
    }

    private static int value(Element f, String name) {
        return f.hasAttribute(name) ? Integer.decode(f.getAttribute(name)) : -1;
    }
}
