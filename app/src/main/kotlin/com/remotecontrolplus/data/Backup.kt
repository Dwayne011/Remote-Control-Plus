package com.remotecontrolplus.data

import com.remotecontrolplus.core.Diagnostics
import com.remotecontrolplus.core.TvDevice
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * A backup of everything needed to carry the app to a new install or phone: the saved TVs
 * (names, addresses), which is selected, the pad mode, and every pairing.
 *
 * Pairings are stored encrypted with a key that belongs to this install, so a copy of the
 * app's files is useless elsewhere. A backup instead encrypts them with a password the user
 * chooses: PBKDF2-HMAC-SHA256 (210,000 rounds) derives an AES-256-GCM key. File layout:
 * "RCPBACKUP1" magic, 16-byte salt, 12-byte IV, then the encrypted JSON.
 */
class Backup(private val repository: DeviceRepository, private val credentials: CredentialStore) {

    @Serializable
    private data class Contents(
        val version: Int = 1,
        val devices: List<TvDevice>,
        val selected: String? = null,
        val padMode: String = "swipe",
        val pairings: Map<String, String>,
    )

    class WrongPassword : Exception("That password does not open this backup")
    class NotABackup : Exception("This file is not a Remote Control Plus backup")

    /** What a backup held or restored, for the message and the log. */
    data class Summary(val tvs: Int, val pairings: Int)

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun write(password: CharArray): Pair<ByteArray, Summary> {
        val (devices, selected, padMode) = repository.snapshot()
        val pairings = credentials.keys().mapNotNull { key -> credentials.get(key)?.let { key to it } }.toMap()
        val plain = json.encodeToString(Contents.serializer(), Contents(devices = devices, selected = selected, padMode = padMode, pairings = pairings))
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv))
        val out = ByteArrayOutputStream()
        out.write(MAGIC); out.write(salt); out.write(iv); out.write(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
        val summary = Summary(devices.size, pairings.size)
        Diagnostics.log("backup", "backup made: ${summary.tvs} TV(s), ${summary.pairings} pairing(s)")
        return out.toByteArray() to summary
    }

    suspend fun restore(bytes: ByteArray, password: CharArray): Summary {
        if (bytes.size < MAGIC.size + 28 || !bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) throw NotABackup()
        val salt = bytes.copyOfRange(MAGIC.size, MAGIC.size + 16)
        val iv = bytes.copyOfRange(MAGIC.size + 16, MAGIC.size + 28)
        val plain = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv))
            cipher.doFinal(bytes, MAGIC.size + 28, bytes.size - MAGIC.size - 28)
        } catch (e: javax.crypto.AEADBadTagException) {
            throw WrongPassword()
        }
        val contents = json.decodeFromString(Contents.serializer(), String(plain, Charsets.UTF_8))
        contents.pairings.forEach { (key, value) -> credentials.put(key, value) }
        repository.restore(contents.devices, contents.selected, contents.padMode)
        val summary = Summary(contents.devices.size, contents.pairings.size)
        Diagnostics.log("backup", "backup restored: ${summary.tvs} TV(s), ${summary.pairings} pairing(s)")
        return summary
    }

    private fun key(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, ROUNDS, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(bytes, "AES")
    }

    private companion object {
        val MAGIC = "RCPBACKUP1".toByteArray(Charsets.US_ASCII)
        const val ROUNDS = 210_000
    }
}
