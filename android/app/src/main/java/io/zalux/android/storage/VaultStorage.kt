package io.zalux.android.storage

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import io.zalux.android.bridge.ZaloBridge
import io.zalux.android.model.VaultStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Manages encrypted external Vault persistence outside Android/data
 * (`/storage/emulated/0/Documents/Zalux/zalux_vault.enc`) so user data
 * and login session survive app uninstall and reinstall.
 */
object VaultStorage {
    private val MAGIC = byteArrayOf('Z'.code.toByte(), 'L'.code.toByte(), 'X'.code.toByte(), 'V'.code.toByte())
    private const val VERSION: Byte = 1
    const val MODE_NONE = 0
    const val MODE_DEVICE_KEY: Byte = 1
    const val MODE_USER_PASSWORD: Byte = 2
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val PBKDF2_ITERS = 120_000
    private const val HEADER_LEN = 4 + 1 + 1 + SALT_LEN + IV_LEN

    fun vaultDir(): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "Zalux")

    fun vaultFile(): File = File(vaultDir(), "zalux_vault.enc")

    private fun backupVaultFile(): File = File(vaultDir(), "zalux_vault.enc.bak")

    fun hasStoragePermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun openManageStorageIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val pkgUri = Uri.parse("package:${context.packageName}")
        val specific = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkgUri)
        if (specific.resolveActivity(context.packageManager) != null) return specific
        return Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
    }

    fun hasLocalData(context: Context): Boolean {
        val dir = context.filesDir
        if (File(dir, ".vault_master_key").exists() || File(dir, "session.json").exists()) {
            return true
        }
        val accountsDir = File(dir, "accounts")
        return accountsDir.isDirectory && (accountsDir.listFiles()?.isNotEmpty() == true)
    }

    fun hasExternalVault(): Boolean {
        val f = vaultFile()
        val bak = backupVaultFile()
        return (f.exists() && f.length() > HEADER_LEN + 16) ||
            (bak.exists() && bak.length() > HEADER_LEN + 16)
    }

    fun peekVaultMode(): Int {
        val f = if (vaultFile().exists()) vaultFile() else backupVaultFile()
        if (!f.exists() || f.length() <= HEADER_LEN) return MODE_NONE
        return runCatching {
            FileInputStream(f).use { fis ->
                val hdr = ByteArray(6)
                if (fis.read(hdr) != 6) return@runCatching MODE_NONE
                if (hdr[0] != MAGIC[0] || hdr[1] != MAGIC[1] || hdr[2] != MAGIC[2] || hdr[3] != MAGIC[3]) {
                    return@runCatching MODE_NONE
                }
                hdr[5].toInt() and 0xFF
            }
        }.getOrDefault(MODE_NONE)
    }

    fun getStatus(context: Context): VaultStatus {
        val hasPerm = hasStoragePermission(context)
        val hasVault = if (hasPerm) hasExternalVault() else false
        val vf = vaultFile()
        val sizeBytes = if (hasVault && vf.exists()) vf.length() else 0L
        val lastUpdatedMs = if (hasVault && vf.exists()) vf.lastModified() else 0L
        val mode = if (hasVault) peekVaultMode() else MODE_NONE
        return VaultStatus(
            hasPermission = hasPerm,
            vaultExists = hasVault,
            vaultPath = vf.absolutePath,
            vaultSizeBytes = sizeBytes,
            lastUpdatedMs = lastUpdatedMs,
            passwordProtected = mode == MODE_USER_PASSWORD.toInt(),
            hasUnmigratedLocalData = hasLocalData(context) && !hasVault,
        )
    }

    fun needsAutoMigration(context: Context): Boolean {
        if (!hasStoragePermission(context) || !hasLocalData(context)) return false
        val vf = vaultFile()
        if (!vf.exists() || vf.length() <= HEADER_LEN + 16) return true
        val localMod = latestLocalModifiedMs(context)
        return localMod > vf.lastModified() + 5_000L
    }

    private fun latestLocalModifiedMs(context: Context): Long {
        val root = context.filesDir
        var maxTs = 0L
        listOf(".vault_master_key", "session.json").forEach { name ->
            val f = File(root, name)
            if (f.exists()) maxTs = maxOf(maxTs, f.lastModified())
        }
        val accounts = File(root, "accounts")
        if (accounts.isDirectory) {
            accounts.walkTopDown().forEach { f ->
                if (f.isFile && !f.name.endsWith("-shm")) {
                    maxTs = maxOf(maxTs, f.lastModified())
                }
            }
        }
        return maxTs
    }

    suspend fun exportVault(
        context: Context,
        customPassword: String? = null,
        checkpointFirst: Boolean = true,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!hasStoragePermission(context)) {
                error("Chưa có quyền truy cập bộ nhớ để lưu Vault")
            }
            if (!hasLocalData(context)) {
                error("Chưa có dữ liệu Zalux để sao lưu")
            }
            if (checkpointFirst) {
                runCatching { ZaloBridge.nativeCheckpointDb() }
            }

            val dir = vaultDir()
            if (!dir.exists()) {
                check(dir.mkdirs()) { "Không thể tạo thư mục ${dir.absolutePath}" }
            }
            val nomedia = File(dir, ".nomedia")
            if (!nomedia.exists()) {
                runCatching { nomedia.createNewFile() }
            }

            val zipBytes = zipAppData(context.filesDir)
            check(zipBytes.isNotEmpty()) { "Dữ liệu trống" }

            val pass = customPassword?.takeIf { it.isNotEmpty() }
            val mode = if (pass != null) MODE_USER_PASSWORD else MODE_DEVICE_KEY
            val secretInput = pass ?: devicePassphrase(context)

            val rng = SecureRandom()
            val salt = ByteArray(SALT_LEN).also { rng.nextBytes(it) }
            val iv = ByteArray(IV_LEN).also { rng.nextBytes(it) }
            val key = deriveAesKey(secretInput, salt)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD(byteArrayOf(VERSION, mode))
            val encrypted = cipher.doFinal(zipBytes)

            val target = vaultFile()
            val tmp = File(dir, "zalux_vault.enc.tmp")
            FileOutputStream(tmp).use { out ->
                out.write(MAGIC)
                out.write(byteArrayOf(VERSION, mode))
                out.write(salt)
                out.write(iv)
                out.write(encrypted)
                out.fd.sync()
            }

            // Verify tmp integrity before swapping
            decryptFileBytes(tmp.readBytes(), context, customPassword).getOrThrow()

            val bak = backupVaultFile()
            if (target.exists() && target.length() > HEADER_LEN) {
                target.copyTo(bak, overwrite = true)
            }
            if (target.exists()) target.delete()
            check(tmp.renameTo(target)) { "Không thể ghi tệp zalux_vault.enc" }
            target.absolutePath
        }
    }

    suspend fun importVault(
        context: Context,
        customPassword: String? = null,
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (!hasStoragePermission(context)) {
                error("Chưa có quyền bộ nhớ")
            }
            val candidate = when {
                vaultFile().exists() && vaultFile().length() > HEADER_LEN -> vaultFile()
                backupVaultFile().exists() && backupVaultFile().length() > HEADER_LEN -> backupVaultFile()
                else -> error("Không tìm thấy tệp Vault")
            }
            val raw = candidate.readBytes()
            val zipBytes = decryptFileBytes(raw, context, customPassword).getOrElse { err ->
                // Try backup file if primary failed
                val bak = backupVaultFile()
                if (candidate != bak && bak.exists() && bak.length() > HEADER_LEN) {
                    decryptFileBytes(bak.readBytes(), context, customPassword).getOrThrow()
                } else {
                    throw err
                }
            }

            val root = context.filesDir
            val canonicalRoot = root.canonicalFile
            var extracted = 0
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val name = entry.name
                    if (entry.isDirectory || name.isBlank()) {
                        zis.closeEntry()
                        continue
                    }
                    val dest = File(root, name).canonicalFile
                    if (!dest.path.startsWith(canonicalRoot.path + File.separator)) {
                        error("Đường dẫn Vault không hợp lệ: $name")
                    }
                    if (name.endsWith(".db")) {
                        listOf("-wal", "-shm", "-journal").forEach { suffix ->
                            runCatching { File(dest.path + suffix).delete() }
                        }
                    }
                    dest.parentFile?.mkdirs()
                    FileOutputStream(dest).use { fos ->
                        zis.copyTo(fos)
                    }
                    extracted++
                    zis.closeEntry()
                }
            }
            check(extracted > 0) { "Vault không chứa tệp hợp lệ" }
            extracted
        }
    }

    private fun decryptFileBytes(
        raw: ByteArray,
        context: Context,
        customPassword: String?,
    ): Result<ByteArray> = runCatching {
        check(raw.size > HEADER_LEN + 16) { "Tệp Vault bị hỏng hoặc quá ngắn" }
        for (i in 0..3) {
            check(raw[i] == MAGIC[i]) { "Không phải định dạng Zalux Vault" }
        }
        val ver = raw[4]
        check(ver == VERSION) { "Phiên bản Vault không hỗ trợ: $ver" }
        val mode = raw[5]
        val salt = raw.copyOfRange(6, 6 + SALT_LEN)
        val iv = raw.copyOfRange(6 + SALT_LEN, 6 + SALT_LEN + IV_LEN)
        val ciphertext = raw.copyOfRange(HEADER_LEN, raw.size)

        val secretInput = when (mode) {
            MODE_USER_PASSWORD -> customPassword?.takeIf { it.isNotEmpty() }
                ?: error("Cần mật khẩu Vault để giải mã")
            MODE_DEVICE_KEY -> customPassword?.takeIf { it.isNotEmpty() } ?: devicePassphrase(context)
            else -> error("Chế độ mã hoá Vault không hợp lệ")
        }
        val key = deriveAesKey(secretInput, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        cipher.updateAAD(byteArrayOf(ver, mode))
        cipher.doFinal(ciphertext)
    }

    private fun zipAppData(filesDir: File): ByteArray {
        val baos = ByteArrayOutputStream(64 * 1024)
        ZipOutputStream(baos).use { zos ->
            listOf(".vault_master_key", "session.json").forEach { fname ->
                val f = File(filesDir, fname)
                if (f.isFile && f.length() > 0L) {
                    addZipFile(zos, f, fname)
                }
            }
            val accounts = File(filesDir, "accounts")
            if (accounts.isDirectory) {
                accounts.walkTopDown().forEach { f ->
                    if (!f.isFile) return@forEach
                    if (f.name.endsWith("-wal") || f.name.endsWith("-shm") || f.name.endsWith("-journal") || f.name.endsWith(".tmp") || f.name.endsWith(".bak")) return@forEach
                    val rel = f.relativeTo(filesDir).path.replace(File.separatorChar, '/')
                    addZipFile(zos, f, rel)
                }
            }
        }
        return baos.toByteArray()
    }

    private fun addZipFile(zos: ZipOutputStream, file: File, entryName: String) {
        zos.putNextEntry(ZipEntry(entryName))
        FileInputStream(file).use { fis ->
            fis.copyTo(zos, 16 * 1024)
        }
        zos.closeEntry()
    }

    private fun deriveAesKey(secret: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(secret.toCharArray(), salt, PBKDF2_ITERS, 256)
        val bytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    @SuppressLint("HardwareIds")
    private fun devicePassphrase(context: Context): String {
        val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            ?.takeIf { it.isNotBlank() } ?: "zalux-fallback-device"
        return "zalux-vault-v1::$androidId"
    }
}
