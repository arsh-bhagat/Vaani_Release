import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.jar.JarFile;
import java.util.zip.ZipFile;
import jdk.security.jarsigner.JarSigner;

/** Run from a reviewed checkout with JDK 21. No secrets are passed to Gradle. */
class SignUpload {
    static String required(String name) {
        var value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Missing " + name);
        return value;
    }

    static char[] password(String name) {
        var value = System.getenv(name);
        if (value != null && !value.isEmpty()) return value.toCharArray();
        var console = System.console();
        if (console == null) throw new IllegalArgumentException("Missing " + name);
        var input = console.readPassword("%s: ", name);
        if (input == null || input.length == 0) throw new IllegalArgumentException("Missing password");
        return input;
    }

    public static void main(String[] args) throws Exception {
        var root = Path.of(".").toRealPath();
        var store = Path.of(required("VAANI_UPLOAD_STORE")).toRealPath();
        var alias = required("VAANI_UPLOAD_ALIAS");
        var pin = required("VAANI_UPLOAD_SHA256").replace(":", "").trim();
        if (store.startsWith(root) || alias.equalsIgnoreCase("androiddebugkey"))
            throw new SecurityException("Use a dedicated upload key outside this checkout");
        var source = root.resolve("app/build/outputs/bundle/release/app-release.aab");
        var target = source.resolveSibling("vaani-upload.aab");
        if (Files.exists(target)) throw new IOException("Move the previous upload bundle first");
        var pass = password("VAANI_STORE_PASSWORD");
        KeyStore.PrivateKeyEntry key;
        try {
            var ks = KeyStore.getInstance(store.toFile(), pass);
            var separate = System.getenv("VAANI_KEY_PASSWORD");
            var protection = new KeyStore.PasswordProtection(separate == null ? pass : separate.toCharArray());
            try {
                key = (KeyStore.PrivateKeyEntry) ks.getEntry(alias, protection);
            } finally { protection.destroy(); }
        } finally { Arrays.fill(pass, '\0'); }
        if (key == null) throw new KeyStoreException("Unknown upload alias");
        var cert = (X509Certificate) key.getCertificate();
        cert.checkValidity();
        var actual = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded()));
        if (!actual.equalsIgnoreCase(pin) || cert.getSubjectX500Principal().getName().contains("CN=Android Debug"))
            throw new SecurityException("Upload certificate rejected");

        var temp = Files.createTempFile(source.getParent(), "sign-", ".tmp");
        try {
            try (var bundle = new ZipFile(source.toFile()); var output = Files.newOutputStream(temp)) {
                if (bundle.getEntry("base/manifest/AndroidManifest.xml") == null ||
                    bundle.stream().anyMatch(e -> e.getName().matches("(?i)META-INF/[^/]+[.]SF")))
                    throw new SecurityException("Expected an unsigned Android App Bundle");
                new JarSigner.Builder(key).digestAlgorithm("SHA-256").build().sign(bundle, output);
            }
            try (var signed = new JarFile(temp.toFile(), true)) {
                var entries = signed.entries();
                while (entries.hasMoreElements()) {
                    var entry = entries.nextElement();
                    if (entry.isDirectory() || entry.getName().matches("(?i)META-INF/(MANIFEST.MF|[^/]+[.](SF|RSA|DSA|EC))")) continue;
                    try (var in = signed.getInputStream(entry)) { in.transferTo(OutputStream.nullOutputStream()); }
                    var signers = entry.getCodeSigners();
                    if (signers == null || signers.length != 1 ||
                        !cert.equals(signers[0].getSignerCertPath().getCertificates().get(0)))
                        throw new SecurityException("Signature mismatch for " + entry.getName());
                }
            }
            Files.move(temp, target);
            System.out.println("Verified signed upload bundle " + target);
        } finally { Files.deleteIfExists(temp); }
    }
}
