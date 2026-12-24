package io.github.sirfreezingzero.simplehttp;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import io.github.sirfreezingzero.simplehttp.core.Tls;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Arrays;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Encrypts what the app must keep (the certificate's private key and the password) with AES-256-GCM.
 * The AES key lives in Android's key store, in secure hardware where the phone has it, and can't be exported.
 */
final class Vault implements Tls.Vault {
    static final Vault INSTANCE = new Vault();
    private static final String STORE = "AndroidKeyStore", NAME = "vault";
    private static final int IV = 12;

    private Vault() {}

    private synchronized SecretKey key() throws GeneralSecurityException {
        KeyStore ks = KeyStore.getInstance(STORE);
        try {
            ks.load(null);
        } catch (IOException e) {
            throw new GeneralSecurityException(e);
        }
        SecretKey k = (SecretKey) ks.getKey(NAME, null);
        if (k != null) return k;
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
        g.init(new KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        return g.generateKey();
    }

    @Override public byte[] seal(byte[] plain) throws GeneralSecurityException {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key()); // the key store picks a fresh IV each time
        byte[] iv = c.getIV(), body = c.doFinal(plain), out = Arrays.copyOf(iv, IV + body.length);
        System.arraycopy(body, 0, out, IV, body.length);
        return out;
    }

    @Override public byte[] open(byte[] sealed) throws GeneralSecurityException {
        if (sealed.length <= IV) throw new AEADBadTagException();
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, sealed, 0, IV));
        return c.doFinal(sealed, IV, sealed.length - IV);
    }
}
