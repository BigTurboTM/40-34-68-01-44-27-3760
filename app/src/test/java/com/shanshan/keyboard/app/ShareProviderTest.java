package com.shanshan.keyboard.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.ContentProvider;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.Signature;
import android.os.Bundle;
import android.os.SharedMemory;

import androidx.test.core.app.ApplicationProvider;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ShareProviderTest {
    private final Context context = ApplicationProvider.getApplicationContext();
    private ShareProvider provider;

    @Before
    public void create() {
        provider = Robolectric.setupContentProvider(ShareProvider.class);
    }

    @SuppressWarnings("deprecation")
    private void comesFromAnAppWith(String key) {
        Shadows.shadowOf(context.getPackageManager()).getInternalMutablePackageInfo(context.getPackageName()).signatures
                = new Signature[] {new Signature("aa")};
        PackageInfo app = new PackageInfo();
        app.packageName = "com.example";
        app.signatures = new Signature[] {new Signature(key)};
        Shadows.shadowOf(context.getPackageManager()).installPackage(app);
        Shadows.shadowOf((ContentProvider) provider).setCallingPackage(app.packageName);
    }

    private static Bundle words(String message) throws Exception {
        Bundle question = new Bundle();
        question.putParcelable("message", ShareProvider.write(message));
        return question;
    }

    private JSONObject ask(String message) throws Exception {
        return new JSONObject(ShareProvider.read(provider.call("words", null, words(message)).getParcelable("answer", SharedMemory.class)));
    }

    @Test
    public void onlyAnswersAppsWithTheSameKey() throws Exception {
        comesFromAnAppWith("bb");
        assertThrows(SecurityException.class, () -> provider.call("words", null, words("{\"epoch\":0,\"revisions\":{}}")));
        comesFromAnAppWith("aa");
        // Other tests can have forgotten the words before
        int epoch = ask("{\"epoch\":0,\"revisions\":{}}").getInt("epoch");
        JSONObject json = ask("{\"epoch\":" + epoch + ",\"revisions\":{\"abc\":1}}");
        assertEquals("[\"abc\"]", json.getJSONArray("wanted").toString());
        assertEquals(1, json.getJSONArray("parts").length());
        assertNull(provider.call("something new", null, new Bundle()));
    }

    @Test
    public void answersSpeechAtOnce() {
        comesFromAnAppWith("aa");
        Bundle piece = new Bundle();
        piece.putString("speaker", "me");
        piece.putByteArray("sound", new byte[6400]);
        assertTrue(provider.call("speech", null, piece).getString("answer").contains("over"));
    }
}
