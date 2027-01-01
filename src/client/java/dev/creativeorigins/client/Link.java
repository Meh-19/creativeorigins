package dev.creativeorigins.client;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Finding each other: the host's relay address travels over the server's private messages, so it is encrypted with a
 * key only the two players' games can work out.
 */
final class Link {
	private static final SecureRandom RANDOM = new SecureRandom();

	private Link() {
	}

	static KeyPair keys() {
		try {
			return KeyPairGenerator.getInstance("X25519").generateKeyPair();
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	static String publicKey(KeyPair keys) {
		return Base64.getEncoder().withoutPadding().encodeToString(keys.getPublic().getEncoded());
	}

	private static SecretKeySpec secret(KeyPair mine, String theirs) throws GeneralSecurityException {
		var key = KeyFactory.getInstance("X25519").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(theirs)));
		KeyAgreement agreement = KeyAgreement.getInstance("X25519");
		agreement.init(mine.getPrivate());
		agreement.doPhase(key, true);
		return new SecretKeySpec(MessageDigest.getInstance("SHA-256").digest(agreement.generateSecret()), "AES");
	}

	static String seal(KeyPair mine, String theirs, String text) throws GeneralSecurityException {
		byte[] nonce = new byte[12];
		RANDOM.nextBytes(nonce);
		Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
		cipher.init(Cipher.ENCRYPT_MODE, secret(mine, theirs), new GCMParameterSpec(96, nonce));
		byte[] sealed = cipher.doFinal(text.getBytes(StandardCharsets.UTF_8));
		byte[] out = Arrays.copyOf(nonce, nonce.length + sealed.length);
		System.arraycopy(sealed, 0, out, nonce.length, sealed.length);
		return Base64.getEncoder().withoutPadding().encodeToString(out);
	}

	static String open(KeyPair mine, String theirs, String sealed) throws GeneralSecurityException {
		byte[] in = Base64.getDecoder().decode(sealed);
		Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
		cipher.init(Cipher.DECRYPT_MODE, secret(mine, theirs), new GCMParameterSpec(96, in, 0, 12));
		return new String(cipher.doFinal(in, 12, in.length - 12), StandardCharsets.UTF_8);
	}
}
