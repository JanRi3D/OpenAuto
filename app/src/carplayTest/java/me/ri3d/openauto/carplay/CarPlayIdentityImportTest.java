package me.ri3d.openauto.carplay;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowActivity.IntentForResult;
import org.robolectric.shadows.ShadowAlertDialog;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import me.ri3d.openauto.R;

import static me.ri3d.openauto.carplay.auth.LocalMfiAuthenticatorTest.certificate;
import static me.ri3d.openauto.carplay.auth.LocalMfiAuthenticatorTest.pkcs7;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Drive the real setup screen with a simulated local picker and freshly generated credentials. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "land")
public class CarPlayIdentityImportTest {
    private static final Uri CERT = Uri.parse("content://local.test/document/1");
    private static final Uri KEY = Uri.parse("content://local.test/document/2");
    private ActivityController<CarPlayActivity> controller;
    private CarPlayActivity activity;

    @Before public void open() {
        controller = Robolectric.buildActivity(CarPlayActivity.class).setup();
        activity = controller.get();
    }

    @After public void close() {
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
        if (controller != null) controller.close();
    }

    @Test public void cancellingEitherPickerLeavesNoPartialIdentityAndAllowsRetry() {
        result(beginImport(), null);
        assertNull(shadowOf(activity).peekNextStartedActivityForResult());
        result(beginImport(), CERT);
        result(confirmPicker(R.string.cp_key_hint), null);
        assertFalse(new File(activity.getFilesDir(), "carplay-identity").exists());
        assertNotNull(control(R.string.cp_import_identity));
        assertNull(control(R.string.cp_usb));
        assertNull(control(R.string.wireless));
    }

    @Test public void rejectsFilePathsReturnedInsteadOfContentGrants() {
        result(beginImport(), Uri.parse("file:///data/private/identity.pk8"));
        assertEquals(activity.getString(R.string.cp_import_read_error), shadowOf(dialog()).getMessage().toString());
        assertNull(shadowOf(activity).peekNextStartedActivityForResult());
        assertFalse(new CarPlayIdentityStore(activity).provisioned());
    }

    @Test public void pickingTheSameDocumentTwiceRequestsACorrection() {
        result(beginImport(), CERT);
        result(confirmPicker(R.string.cp_key_hint), CERT);
        assertEquals(activity.getString(R.string.cp_import_invalid), shadowOf(dialog()).getMessage().toString());
        assertFalse(new CarPlayIdentityStore(activity).provisioned());
        assertTrue(control(R.string.cp_import_identity).isEnabled());
    }

    @Test public void importSurvivesRecreationDuringKeyPickerAndEnablesBothTransports() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair pair = generator.generateKeyPair();
        byte[] envelope = pkcs7(certificate(pair.getPublic().getEncoded()));
        CompletableFuture<Thread> reader = new CompletableFuture<>();
        shadowOf(activity.getContentResolver()).registerInputStreamSupplier(CERT,
                () -> new ByteArrayInputStream(envelope));
        shadowOf(activity.getContentResolver()).registerInputStreamSupplier(KEY, () -> {
            reader.complete(Thread.currentThread());
            return new ByteArrayInputStream(pair.getPrivate().getEncoded());
        });

        int certRequest = beginImport();
        result(certRequest, CERT);
        int keyRequest = confirmPicker(R.string.cp_key_hint);
        assertNotEquals(certRequest, keyRequest);
        activity = controller.recreate().get();
        result(keyRequest, KEY);
        Thread worker = reader.get(5, TimeUnit.SECONDS);
        assertNotSame(Looper.getMainLooper().getThread(), worker);
        worker.join(5000);
        assertFalse("Import worker did not finish", worker.isAlive());
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals(activity.getString(R.string.cp_import_success), shadowOf(dialog()).getMessage().toString());
        assertArrayEquals(envelope, new CarPlayIdentityStore(activity).accessory().readCertificate(4096));
        assertNull(control(R.string.cp_import_identity));
        assertNotNull(control(R.string.cp_usb));
        assertNotNull(control(R.string.wireless));
    }

    private View control(int id) {
        String text = activity.getString(id);
        ArrayList<View> matches = new ArrayList<>();
        activity.getWindow().getDecorView().findViewsWithText(matches, text, View.FIND_VIEWS_WITH_TEXT);
        for (View v : matches) {
            if (v.isShown() && v instanceof TextView && text.contentEquals(((TextView) v).getText())) return v;
        }
        return null;
    }

    private int beginImport() {
        View button = control(R.string.cp_import_identity);
        assertNotNull(button);
        assertTrue(button.performClick());
        return confirmPicker(R.string.cp_certificate_hint);
    }

    private AlertDialog dialog() {
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        return dialog;
    }

    private int confirmPicker(int hint) {
        AlertDialog prompt = dialog();
        assertEquals(activity.getString(hint), shadowOf(prompt).getMessage().toString());
        assertTrue(prompt.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
        shadowOf(Looper.getMainLooper()).idle();
        IntentForResult request = shadowOf(activity).getNextStartedActivityForResult();
        assertNotNull(request);
        assertEquals(Intent.ACTION_GET_CONTENT, request.intent.getAction());
        assertTrue(request.intent.hasCategory(Intent.CATEGORY_OPENABLE));
        assertEquals("*/*", request.intent.getType());
        assertTrue(request.intent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false));
        return request.requestCode;
    }

    private void result(int request, Uri uri) {
        shadowOf(activity).callOnActivityResult(request, uri == null ? Activity.RESULT_CANCELED : Activity.RESULT_OK,
                uri == null ? null : new Intent().setData(uri));
        shadowOf(Looper.getMainLooper()).idle();
    }
}
