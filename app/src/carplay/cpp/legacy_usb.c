/* Android 4.x lacks the framework's setConfiguration/setInterface methods.
 * Borrow Android's permission-checked UsbDeviceConnection fd during setup only.
 * The USB core must switch endpoints too, so use usbfs, not a raw control request.
 */
#include <errno.h>
#include <jni.h>
#include <sys/ioctl.h>
#include <linux/usbdevice_fs.h>

JNIEXPORT jint JNICALL
Java_com_shilapi_xcertplay_transport_LegacyUsbIo_setConfiguration(
        JNIEnv *env, jobject self, jint fd, jint configuration) {
    (void)env;
    (void)self;
    if (fd < 0 || configuration < 1 || configuration > 255) return EINVAL;
    unsigned int value = (unsigned int)configuration;
    return ioctl(fd, USBDEVFS_SETCONFIGURATION, &value) == 0 ? 0 : errno;
}

JNIEXPORT jint JNICALL
Java_com_shilapi_xcertplay_transport_LegacyUsbIo_setInterface(
        JNIEnv *env, jobject self, jint fd, jint number, jint alternate) {
    (void)env;
    (void)self;
    if (fd < 0 || number < 0 || number > 255 || alternate < 0 || alternate > 255) return EINVAL;
    struct usbdevfs_setinterface value = {
        .interface = (unsigned int)number,
        .altsetting = (unsigned int)alternate,
    };
    return ioctl(fd, USBDEVFS_SETINTERFACE, &value) == 0 ? 0 : errno;
}
