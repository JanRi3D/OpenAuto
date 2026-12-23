package me.ri3d.openauto.carplay;

import android.app.Activity;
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

import java.io.ByteArrayInputStream;
import java.io.File;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import me.ri3d.openauto.R;
import me.ri3d.openauto.SettingsActivity;

import static me.ri3d.openauto.carplay.auth.LocalMfiAuthenticatorTest.certificate;
import static me.ri3d.openauto.carplay.auth.LocalMfiAuthenticatorTest.pkcs7;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Drive the real settings page with a simulated local picker and freshly generated credentials. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "land")
public class CarPlayIdentityImportTest {
    private static final Uri CERT = Uri.parse("content://local.test/document/1");
    private static final Uri KEY = Uri.parse("content://local.test/document/2");
    private ActivityController<SettingsActivity> controller;
    private SettingsActivity activity;

    @Before public void open() {
        controller = Robolectric.buildActivity(SettingsActivity.class, new Intent()
                .putExtra(SettingsActivity.EXTRA_CATEGORY, SettingsActivity.CARPLAY)).setup();
        activity = controller.get();
    }

    @After public void close() {
        if (controller != null) controller.close();
    }

    @Test public void cancellingEitherPickerLeavesNoPartialIdentityAndAllowsRetry() {
        result(pick(R.string.cp_pick_certificate), null);
        result(pick(R.string.cp_pick_certificate), CERT);
        result(pick(R.string.cp_pick_key), null);
        assertFalse(new File(activity.getFilesDir(), "carplay-identity").exists());
        assertNotNull(control(R.string.cp_pick_key));
        assertNull(control(R.string.cp_connect));
    }

    @Test public void rejectsFilePathsReturnedInsteadOfContentGrants() {
        result(pick(R.string.cp_pick_certificate), Uri.parse("file:///data/private/identity.pk8"));
        assertNotNull(control(R.string.cp_import_read_error));
        assertNotNull(control(R.string.cp_pick_certificate));
        assertFalse(new CarPlayIdentityStore(activity).provisioned());
    }

    @Test public void pickingTheSameDocumentTwiceRequestsACorrection() {
        result(pick(R.string.cp_pick_certificate), CERT);
        result(pick(R.string.cp_pick_key), CERT);
        assertNotNull(control(R.string.cp_import_invalid));
        assertNotNull(control(R.string.cp_pick_key));
        assertFalse(new CarPlayIdentityStore(activity).provisioned());
    }

    @Test public void importSurvivesRecreationDuringKeyPickerAndOffersToConnect() throws Exception {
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

        int certRequest = pick(R.string.cp_pick_certificate);
        result(certRequest, CERT);
        int keyRequest = pick(R.string.cp_pick_key);
        assertNotEquals(certRequest, keyRequest);
        activity = controller.recreate().get();
        result(keyRequest, KEY);
        Thread worker = reader.get(5, TimeUnit.SECONDS);
        assertNotSame(Looper.getMainLooper().getThread(), worker);
        worker.join(5000);
        assertFalse("Import worker did not finish", worker.isAlive());
        shadowOf(Looper.getMainLooper()).idle();

        assertNotNull(control(R.string.cp_saved));
        assertArrayEquals(envelope, new CarPlayIdentityStore(activity).accessory().readCertificate(4096));
        assertNull(control(R.string.cp_pick_certificate));
        assertNotNull(control(R.string.cp_connect));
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

    private int pick(int label) {
        View button = control(label);
        assertNotNull(button);
        assertTrue(button.performClick());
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
