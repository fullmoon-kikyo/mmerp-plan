package com.factory.mes.system.domain;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class PasswordHash {
    private static final int ITERATIONS=210_000;
    private PasswordHash() {}
    public static String encode(String password) {
        byte[] salt=new byte[16];new SecureRandom().nextBytes(salt);
        return "pbkdf2-sha256$"+ITERATIONS+"$"+Base64.getEncoder().encodeToString(salt)+"$"+
                Base64.getEncoder().encodeToString(derive(password,salt,ITERATIONS));
    }
    public static boolean matches(String password,String encoded) {
        try {
            String[] parts=encoded.split("\\$");
            if(parts.length!=4 || !parts[0].equals("pbkdf2-sha256")) return false;
            int rounds=Integer.parseInt(parts[1]);if(rounds<1 || rounds>1_000_000) return false;
            return MessageDigest.isEqual(Base64.getDecoder().decode(parts[3]),derive(password,Base64.getDecoder().decode(parts[2]),rounds));
        } catch(IllegalArgumentException invalid) { return false; }
    }
    private static byte[] derive(String password,byte[] salt,int rounds) {
        var spec=new PBEKeySpec(password.toCharArray(),salt,rounds,256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        catch(java.security.GeneralSecurityException failure) { throw new IllegalStateException("Password hashing unavailable",failure); }
        finally { spec.clearPassword(); }
    }
}
