# ProGuard / R8 rules for Encrypted Files

# Preserve enum values()/valueOf() used when serializing/deserializing index.enc and vault_header.json.
-keepclassmembers enum com.localvault.encryptedfiles.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Preserve annotations required by Media3 / AndroidX reflection.
-keepattributes *Annotation*
