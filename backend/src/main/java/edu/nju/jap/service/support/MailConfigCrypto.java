package edu.nju.jap.service.support;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** AES-256-GCM credentials backed by a persistent, service-account-only key file. */
public final class MailConfigCrypto {
    private static final Object KEY_FILE_LOCK = new Object();
    private static final int KEY_BYTES = 32;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final String PREFIX = "v1:";
    private static final byte[] AAD = "mail-config:v1".getBytes(StandardCharsets.US_ASCII);
    private final Path keyFile;
    private final SecureRandom random = new SecureRandom();

    public enum Failure {
        KEY_MISSING, KEY_INVALID, KEY_UNSAFE, KEY_UNAVAILABLE, CIPHERTEXT_INVALID, ENCRYPTION_FAILED
    }

    /** No original exception/cause: global error handlers must not expose paths or credentials. */
    public static final class CryptoException extends RuntimeException {
        private final Failure failure;
        private CryptoException(Failure failure) {
            super(switch (failure) {
                case KEY_MISSING -> "Mail encryption key is missing";
                case KEY_INVALID -> "Mail encryption key is invalid";
                case KEY_UNSAFE -> "Mail encryption key is not safely protected";
                case KEY_UNAVAILABLE -> "Mail encryption key is unavailable";
                case CIPHERTEXT_INVALID -> "Saved mail credential cannot be decrypted";
                case ENCRYPTION_FAILED -> "Mail credential encryption failed";
            });
            this.failure = failure;
        }
        public Failure getFailure() { return failure; }
    }

    /** Construction and application startup never read or create key material. */
    public MailConfigCrypto(Path keyFile) {
        this.keyFile = keyFile.toAbsolutePath().normalize();
    }

    /** Call only when saving an explicitly supplied (or deliberately retained) credential. */
    public String encrypt(String plaintext) {
        if (plaintext == null) throw new CryptoException(Failure.ENCRYPTION_FAILED);
        byte[] key = loadKey(true);
        byte[] clear = plaintext.getBytes(StandardCharsets.UTF_8);
        try {
            byte[] nonce = new byte[NONCE_BYTES];
            random.nextBytes(nonce);
            Cipher cipher = cipher(Cipher.ENCRYPT_MODE, key, nonce);
            byte[] encrypted = cipher.doFinal(clear);
            byte[] envelope = ByteBuffer.allocate(nonce.length + encrypted.length).put(nonce).put(encrypted).array();
            return PREFIX + Base64.getEncoder().encodeToString(envelope);
        } catch (GeneralSecurityException ex) {
            throw new CryptoException(Failure.ENCRYPTION_FAILED);
        } finally {
            Arrays.fill(key, (byte) 0);
            Arrays.fill(clear, (byte) 0);
        }
    }

    /** Read operations never create a replacement key, including after a previous successful read. */
    public String decrypt(String ciphertext) {
        if (ciphertext == null || !ciphertext.startsWith(PREFIX)) {
            throw new CryptoException(Failure.CIPHERTEXT_INVALID);
        }
        byte[] envelope;
        try {
            envelope = Base64.getDecoder().decode(ciphertext.substring(PREFIX.length()));
        } catch (IllegalArgumentException ex) {
            throw new CryptoException(Failure.CIPHERTEXT_INVALID);
        }
        if (envelope.length < NONCE_BYTES + TAG_BITS / 8) throw new CryptoException(Failure.CIPHERTEXT_INVALID);
        byte[] key = loadKey(false);
        byte[] clear = null;
        try {
            Cipher cipher = cipher(Cipher.DECRYPT_MODE, key, Arrays.copyOf(envelope, NONCE_BYTES));
            clear = cipher.doFinal(envelope, NONCE_BYTES, envelope.length - NONCE_BYTES);
            return new String(clear, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException ex) {
            throw new CryptoException(Failure.CIPHERTEXT_INVALID);
        } finally {
            Arrays.fill(key, (byte) 0);
            if (clear != null) Arrays.fill(clear, (byte) 0);
        }
    }

    private Cipher cipher(int mode, byte[] key, byte[] nonce) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
        cipher.updateAAD(AAD);
        return cipher;
    }

    private byte[] loadKey(boolean createIfMissing) {
        // Single backend JVM: no caller (even on another bean instance) can read a partially written key.
        synchronized (KEY_FILE_LOCK) {
            try {
                rejectSymbolicParents();
                try {
                    return readKey();
                } catch (NoSuchFileException ex) {
                    if (!createIfMissing) throw new CryptoException(Failure.KEY_MISSING);
                }
                createKey();
                return readKey();
            } catch (IOException | SecurityException | UnsupportedOperationException ex) {
                throw new CryptoException(Failure.KEY_UNAVAILABLE);
            }
        }
    }

    private void rejectSymbolicParents() {
        for (Path parent = keyFile.getParent(); parent != null; parent = parent.getParent()) {
            if (Files.isSymbolicLink(parent)) throw new CryptoException(Failure.KEY_UNSAFE);
        }
    }

    private void createKey() throws IOException {
        Files.createDirectories(keyFile.getParent(), protectionAttribute(true));
        byte[] key = new byte[KEY_BYTES];
        random.nextBytes(key);
        // CREATE_NEW never overwrites an existing file or link. Protection is applied at creation time.
        try (FileChannel channel = FileChannel.open(keyFile,
                Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS),
                protectionAttribute(false))) {
            ByteBuffer bytes = ByteBuffer.wrap(key);
            while (bytes.hasRemaining()) channel.write(bytes);
            channel.force(true);
        } catch (FileAlreadyExistsException ex) {
            // A competing process may have created it; readKey must validate it, never replace it.
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    private byte[] readKey() throws IOException {
        BasicFileAttributes attributes = Files.readAttributes(keyFile, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attributes.isRegularFile() || attributes.isSymbolicLink()) throw new CryptoException(Failure.KEY_UNSAFE);
        if (attributes.size() != KEY_BYTES) throw new CryptoException(Failure.KEY_INVALID);
        checkProtection();
        // Bounded read rejects truncated/replaced/oversized files without allocating their size.
        ByteBuffer bytes = ByteBuffer.allocate(KEY_BYTES + 1);
        try (FileChannel channel = FileChannel.open(keyFile, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            while (bytes.hasRemaining() && channel.read(bytes) != -1) { }
        }
        if (bytes.position() != KEY_BYTES) {
            Arrays.fill(bytes.array(), (byte) 0);
            throw new CryptoException(Failure.KEY_INVALID);
        }
        byte[] key = Arrays.copyOf(bytes.array(), KEY_BYTES);
        Arrays.fill(bytes.array(), (byte) 0);
        return key;
    }

    private FileAttribute<?> protectionAttribute(boolean directory) throws IOException {
        if (keyFile.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            return PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(directory ? "rwx------" : "rw-------"));
        }
        if (keyFile.getFileSystem().supportedFileAttributeViews().contains("acl")) {
            List<AclEntry> entries = List.of(AclEntry.newBuilder().setType(AclEntryType.ALLOW)
                    .setPrincipal(serviceAccount()).setPermissions(EnumSet.allOf(AclEntryPermission.class)).build());
            return new FileAttribute<List<AclEntry>>() {
                public String name() { return "acl:acl"; }
                public List<AclEntry> value() { return entries; }
            };
        }
        throw new CryptoException(Failure.KEY_UNSAFE);
    }

    private void checkProtection() throws IOException {
        PosixFileAttributeView posix = Files.getFileAttributeView(keyFile, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (posix != null) {
            var attributes = posix.readAttributes();
            Set<PosixFilePermission> permissions = attributes.permissions();
            if (!attributes.owner().equals(serviceAccount()) || !permissions.equals(PosixFilePermissions.fromString("rw-------"))) {
                throw new CryptoException(Failure.KEY_UNSAFE);
            }
            return;
        }
        AclFileAttributeView acl = Files.getFileAttributeView(keyFile, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (acl == null) throw new CryptoException(Failure.KEY_UNSAFE);
        UserPrincipal serviceAccount = serviceAccount();
        boolean canRead = false;
        for (AclEntry entry : acl.getAcl()) {
            if (entry.type() == AclEntryType.ALLOW) {
                if (!entry.principal().equals(serviceAccount)) throw new CryptoException(Failure.KEY_UNSAFE);
                if (entry.permissions().contains(AclEntryPermission.READ_DATA)) canRead = true;
            }
        }
        if (!canRead) throw new CryptoException(Failure.KEY_UNSAFE);
    }

    private UserPrincipal serviceAccount() throws IOException {
        return keyFile.getFileSystem().getUserPrincipalLookupService().lookupPrincipalByName(System.getProperty("user.name"));
    }
}
