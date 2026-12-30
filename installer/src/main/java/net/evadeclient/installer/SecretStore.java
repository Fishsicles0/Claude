package net.evadeclient.installer;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Keeps the Microsoft sign-in between runs, in account.json in the launcher's data folder. On Windows the token is
 * encrypted by Windows for this user (DPAPI, through PowerShell's SecureString; the token goes in and out through
 * pipes, never on a command line). Elsewhere the file is readable by its owner only.
 */
final class SecretStore {
    private final Path file;

    SecretStore(Path file) { this.file = file; }

    boolean exists() { return InstallerCore.str(info(), "token") != null; }

    /** The file's fields: name, uuid, and the token as it's kept (encrypted on Windows). Empty when there's none. */
    JsonObject info() { return InstallerCore.readJsonObject(file); }

    String read() throws IOException {
        JsonObject o = info();
        String t = InstallerCore.str(o, "token");
        if (t == null) return null;
        if (!"dpapi".equals(InstallerCore.str(o, "kept"))) return t;
        String plain = powershell("$s=ConvertTo-SecureString ([Console]::In.ReadLine()); "
                + "[Console]::Out.Write((New-Object System.Net.NetworkCredential('',$s)).Password)", t);
        return plain.isBlank() ? null : plain; // another Windows user's file, or a reinstalled Windows: sign in again
    }

    void write(String token, JsonObject info) throws IOException {
        JsonObject o = info.deepCopy();
        String kept = InstallerCore.WINDOWS ? powershell("[Console]::Out.Write((ConvertFrom-SecureString "
                + "(ConvertTo-SecureString ([Console]::In.ReadLine()) -AsPlainText -Force)))", token) : token;
        if (kept.isBlank()) throw new IOException("Windows couldn't store your sign-in.");
        o.addProperty("token", kept);
        o.addProperty("kept", InstallerCore.WINDOWS ? "dpapi" : "file");
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".new");
        Files.deleteIfExists(tmp);
        Files.createFile(tmp);
        ownerOnly(tmp); // before anything secret is in it
        Files.writeString(tmp, o.toString());
        InstallerCore.move(tmp, file);
    }

    void clear() {
        try { Files.deleteIfExists(file); } catch (IOException e) { System.err.println("account.json couldn't be deleted: " + e.getMessage()); }
    }

    private static void ownerOnly(Path p) {
        try {
            Files.setPosixFilePermissions(p, Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        } catch (UnsupportedOperationException | IOException ignored) { /* Windows: encrypted, in the user's own folder */ }
    }

    private static String powershell(String script, String in) throws IOException {
        Process p = new ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-Command", script).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            try (var o = p.getOutputStream()) { o.write((in + "\n").getBytes(StandardCharsets.US_ASCII)); }
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.US_ASCII).strip();
            if (!p.waitFor(20, TimeUnit.SECONDS)) throw new IOException("Windows took too long to open your saved sign-in.");
            return out;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        } finally {
            p.destroy();
        }
    }
}
