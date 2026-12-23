package me.ri3d.openauto.wireless;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;
import java.util.Set;
import java.util.TreeSet;

import javax.xml.parsers.DocumentBuilderFactory;

public class IgnitionTest {
    /** Old Android reads the manifest and new Android the list in Startup. */
    @Test public void manifestAndCodeKnowTheSameSignals() throws Exception {
        NodeList receivers = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new File("src/main/AndroidManifest.xml")).getElementsByTagName("receiver");
        Set<String> declared = new TreeSet<>();
        for (int i = 0; i < receivers.getLength(); i++) {
            Element receiver = (Element) receivers.item(i);
            if (!".StartupReceiver".equals(receiver.getAttribute("android:name"))) continue;
            NodeList actions = receiver.getElementsByTagName("action");
            for (int j = 0; j < actions.getLength(); j++) declared.add(((Element) actions.item(j)).getAttribute("android:name"));
        }
        declared.remove("android.intent.action.BOOT_COMPLETED");
        declared.remove("android.bluetooth.device.action.ACL_CONNECTED");
        declared.remove("android.net.wifi.STATE_CHANGE");
        assertEquals(new TreeSet<>(Startup.ignitionActions()), declared);
    }
}
