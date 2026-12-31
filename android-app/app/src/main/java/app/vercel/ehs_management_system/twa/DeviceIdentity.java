package app.vercel.ehs_management_system.twa;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public final class DeviceIdentity {

    private static final String PREFS = "hse_notification";
    private static final String KEY_INSTALLATION_ID = "installation_id";
    private static final String KEY_DEVICE_SECRET = "device_secret";
    private static final String KEY_ENCRYPTED_SECRET = "device_secret_encrypted";
    private static final String KEY_SECRET_IV = "device_secret_iv";
    private static final String KEYSTORE_ALIAS = "hse_device_identity_key";

    private DeviceIdentity() {}

    public static synchronized Identity getOrCreate(Context context) {
        try {
            SharedPreferences prefs =
                    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);

            String installationId =
                    prefs.getString(KEY_INSTALLATION_ID, null);

            if (installationId == null) {
                installationId = UUID.randomUUID().toString();
            }

            String encrypted = prefs.getString(KEY_ENCRYPTED_SECRET, null);
            String iv = prefs.getString(KEY_SECRET_IV, null);

            String secret;

            if (encrypted != null && iv != null) {
                // Reuse existing encrypted secret without re-encryption.
                secret = decrypt(encrypted, iv);

                if (!prefs.edit()
                        .putString(KEY_INSTALLATION_ID, installationId)
                        .commit()) {
                    throw new IllegalStateException(
                            "Could not save installation ID");
                }

            } else {
                // Create a secret only when no encrypted secret exists.
                secret = prefs.getString(KEY_DEVICE_SECRET, null);

                if (secret == null) {
                    byte[] bytes = new byte[32];
                    new SecureRandom().nextBytes(bytes);

                    secret = Base64.encodeToString(
                            bytes,
                            Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING
                    );
                }

                String[] encryptedData = encrypt(secret);

                boolean saved = prefs.edit()
                        .putString(KEY_INSTALLATION_ID, installationId)
                        .putString(KEY_ENCRYPTED_SECRET, encryptedData[0])
                        .putString(KEY_SECRET_IV, encryptedData[1])
                        .remove(KEY_DEVICE_SECRET)
                        .commit();

                if (!saved) {
                    throw new IllegalStateException(
                            "Could not save device identity");
                }
            }

            return new Identity(installationId, secret);

        } catch (Exception e) {
            throw new IllegalStateException(
                    "Device identity operation failed", e);
        }
    }

    private static SecretKey getOrCreateKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);

        if (keyStore.containsAlias(KEYSTORE_ALIAS)) {
            return (SecretKey) keyStore.getKey(KEYSTORE_ALIAS, null);
        }

        KeyGenerator generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                "AndroidKeyStore"
        );

        generator.init(new KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT |
                        KeyProperties.PURPOSE_DECRYPT
        )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(
                        KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build());

        return generator.generateKey();
    }

    private static String[] encrypt(String value) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());

        byte[] encrypted = cipher.doFinal(
                value.getBytes(StandardCharsets.UTF_8)
        );

        return new String[] {
                Base64.encodeToString(encrypted, Base64.NO_WRAP),
                Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP)
        };
    }

    private static String decrypt(
            String encrypted, String iv) throws Exception {

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");

        cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateKey(),
                new GCMParameterSpec(
                        128,
                        Base64.decode(iv, Base64.NO_WRAP)
                )
        );

        byte[] plain = cipher.doFinal(
                Base64.decode(encrypted, Base64.NO_WRAP)
        );

        return new String(plain, StandardCharsets.UTF_8);
    }

    public static final class Identity {
        public final String installationId;
        public final String deviceSecret;

        private Identity(String installationId, String deviceSecret) {
            this.installationId = installationId;
            this.deviceSecret = deviceSecret;
        }
    }
}