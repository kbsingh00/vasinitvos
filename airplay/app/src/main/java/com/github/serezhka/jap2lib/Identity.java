package com.github.serezhka.jap2lib;

import net.i2p.crypto.eddsa.EdDSAPrivateKey;
import net.i2p.crypto.eddsa.EdDSAPublicKey;
import net.i2p.crypto.eddsa.KeyPairGenerator;
import net.i2p.crypto.eddsa.spec.EdDSANamedCurveTable;
import net.i2p.crypto.eddsa.spec.EdDSAParameterSpec;
import net.i2p.crypto.eddsa.spec.EdDSAPrivateKeySpec;
import net.i2p.crypto.eddsa.spec.EdDSAPublicKeySpec;

import java.security.KeyPair;

/** One long-lived receiver identity, so the key advertised over mDNS is the key used in pairing. */
public final class Identity {
    private static KeyPair keyPair;
    public static String deviceId = "01:02:03:04:05:06";
    public static String name = "AirPlay";

    public static synchronized void init(byte[] seed, String id, String displayName) {
        EdDSAParameterSpec spec = EdDSANamedCurveTable.getByName(EdDSANamedCurveTable.ED_25519);
        EdDSAPrivateKey priv = new EdDSAPrivateKey(new EdDSAPrivateKeySpec(seed, spec));
        keyPair = new KeyPair(new EdDSAPublicKey(new EdDSAPublicKeySpec(priv.getA(), spec)), priv);
        deviceId = id;
        name = displayName;
    }

    static synchronized KeyPair keyPair() {
        if (keyPair == null) keyPair = new KeyPairGenerator().generateKeyPair();
        return keyPair;
    }

    public static byte[] publicKey() {
        return ((EdDSAPublicKey) keyPair().getPublic()).getAbyte();
    }
}
