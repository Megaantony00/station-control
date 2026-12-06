package it.remake.station.data

import android.util.Base64
import org.json.JSONObject
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Decifra i payload SJCL della UI web (AES-CCM + PBKDF2-SHA256).
 *
 * Protocollo verificato il 18/11/2026 con un prototipo Node sullo stesso payload:
 *   dk  = PBKDF2(password, salt_hex, 1000, 16 byte) -> esadecimale
 *   key = PBKDF2(dk_hex, salt_del_payload, iter, ks/8)
 *   testo = AES-CCM(key, iv, ct||tag)
 */
object Sjcl {

    fun decrypt(envelopeJson: String, passwordSaltHex: String, password: String): String {
        val env = JSONObject(envelopeJson.trim())
        val salt = Base64.decode(env.getString("salt"), Base64.NO_WRAP)
        val iv = Base64.decode(env.getString("iv"), Base64.NO_WRAP)
        val ctTag = Base64.decode(env.getString("ct"), Base64.NO_WRAP)
        val iter = env.optInt("iter", 1000)
        val ks = env.optInt("ks", 128)
        val ts = env.optInt("ts", 64)

        val dk = pbkdf2(password.toByteArray(Charsets.UTF_8), hexToBytes(passwordSaltHex), 1000, 16)
        val dkHex = dk.joinToString("") { "%02x".format(it) }
        val key = pbkdf2(dkHex.toByteArray(Charsets.UTF_8), salt, iter, ks / 8)

        val tagLen = ts / 8
        require(ctTag.size > tagLen) { AppLocale.t("payload troppo corto", "payload too short") }
        val ct = ctTag.copyOfRange(0, ctTag.size - tagLen)
        val tag = ctTag.copyOfRange(ctTag.size - tagLen, ctTag.size)
        return String(ccmDecrypt(key, iv, ct, tag, tagLen), Charsets.UTF_8)
    }

    // ---------------------------------------------------------------- PBKDF2

    private fun pbkdf2(password: ByteArray, salt: ByteArray, iterations: Int, length: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(password, "HmacSHA256"))
        val out = ByteArray(length)
        var offset = 0
        var block = 1
        while (offset < length) {
            mac.reset()
            mac.update(salt)
            mac.update(
                byteArrayOf(
                    (block ushr 24).toByte(),
                    (block ushr 16).toByte(),
                    (block ushr 8).toByte(),
                    block.toByte(),
                ),
            )
            var u = mac.doFinal()
            val t = u.copyOf()
            for (i in 1 until iterations) {
                mac.reset()
                u = mac.doFinal(u)
                for (j in t.indices) t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
            }
            val n = minOf(length - offset, t.size)
            System.arraycopy(t, 0, out, offset, n)
            offset += n
            block++
        }
        return out
    }

    // ---------------------------------------------------------------- AES-CCM

    /** Cifra un testo e restituisce l'envelope SJCL pronto da POSTare. */
    fun encrypt(plainText: String, passwordSaltHex: String, password: String): String {
        val dk = pbkdf2(password.toByteArray(Charsets.UTF_8), hexToBytes(passwordSaltHex), 1000, 16)
        val dkHex = dk.joinToString("") { "%02x".format(it) }
        val random = java.security.SecureRandom()
        val salt = ByteArray(8).also { random.nextBytes(it) }
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val key = pbkdf2(dkHex.toByteArray(Charsets.UTF_8), salt, 1000, 16)
        val plain = plainText.toByteArray(Charsets.UTF_8)
        val tagLen = 8
        val ctTag = ccmEncrypt(key, iv, plain, tagLen)
        // JSON costruito a mano: org.json su Android trasforma "/" in "\/" e il firmware
        // della Station, con "\/" dentro la busta, risponde 200 con corpo vuoto e scarta tutto.
        return buildString {
            append("{")
            append("\"iv\":\"").append(Base64.encodeToString(iv, Base64.NO_WRAP)).append("\",")
            append("\"v\":1,")
            append("\"iter\":1000,")
            append("\"ks\":128,")
            append("\"ts\":").append(tagLen * 8).append(',')
            append("\"mode\":\"ccm\",")
            append("\"adata\":\"\",")
            append("\"cipher\":\"aes\",")
            append("\"salt\":\"").append(Base64.encodeToString(salt, Base64.NO_WRAP)).append("\",")
            append("\"ct\":\"").append(Base64.encodeToString(ctTag, Base64.NO_WRAP)).append("\"")
            append("}")
        }
    }

    private fun ccmEncrypt(key: ByteArray, nonce: ByteArray, plain: ByteArray, tagLen: Int): ByteArray {
        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        val l = 15 - nonce.size

        val b0 = ByteArray(16)
        b0[0] = (8 * ((tagLen - 2) / 2) + (l - 1)).toByte()
        System.arraycopy(nonce, 0, b0, 1, nonce.size)
        var len = plain.size.toLong()
        for (i in 0 until l) {
            b0[15 - i] = (len and 0xFF).toByte()
            len = len shr 8
        }
        var x = cipher.doFinal(b0)

        var offset = 0
        while (offset < plain.size) {
            val block = ByteArray(16)
            val n = minOf(16, plain.size - offset)
            System.arraycopy(plain, offset, block, 0, n)
            for (i in 0 until 16) block[i] = (block[i].toInt() xor x[i].toInt()).toByte()
            x = cipher.doFinal(block)
            offset += n
        }

        val s0 = counterBlock(cipher, nonce, 0L, l)
        val tag = ByteArray(tagLen) { i -> (x[i].toInt() xor s0[i].toInt()).toByte() }

        val out = ByteArray(plain.size + tagLen)
        var pos = 0
        var counter = 1L
        while (pos < plain.size) {
            val s = counterBlock(cipher, nonce, counter, l)
            val n = minOf(16, plain.size - pos)
            for (i in 0 until n) {
                out[pos + i] = (plain[pos + i].toInt() xor s[i].toInt()).toByte()
            }
            pos += n
            counter++
        }
        System.arraycopy(tag, 0, out, plain.size, tagLen)
        return out
    }

    private fun ccmDecrypt(key: ByteArray, nonce: ByteArray, cipherText: ByteArray, tag: ByteArray, tagLen: Int): ByteArray {
        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        val l = 15 - nonce.size

        // B0: flags (nessun AAD) || nonce || lunghezza
        val b0 = ByteArray(16)
        b0[0] = (8 * ((tagLen - 2) / 2) + (l - 1)).toByte()
        System.arraycopy(nonce, 0, b0, 1, nonce.size)
        var len = cipherText.size.toLong()
        for (i in 0 until l) {
            b0[15 - i] = (len and 0xFF).toByte()
            len = len shr 8
        }
        var x = cipher.doFinal(b0)

        val s0 = counterBlock(cipher, nonce, 0L, l)

        // Decifratura in modalità CTR
        val plain = ByteArray(cipherText.size)
        var pos = 0
        var counter = 1L
        while (pos < cipherText.size) {
            val s = counterBlock(cipher, nonce, counter, l)
            val n = minOf(16, cipherText.size - pos)
            for (i in 0 until n) {
                plain[pos + i] = (cipherText[pos + i].toInt() xor s[i].toInt()).toByte()
            }
            pos += n
            counter++
        }

        // CBC-MAC sul testo in chiaro
        var offset = 0
        while (offset < plain.size) {
            val block = ByteArray(16)
            val n = minOf(16, plain.size - offset)
            System.arraycopy(plain, offset, block, 0, n)
            for (i in 0 until 16) block[i] = (block[i].toInt() xor x[i].toInt()).toByte()
            x = cipher.doFinal(block)
            offset += n
        }

        val computed = ByteArray(tagLen)
        for (i in 0 until tagLen) computed[i] = (x[i].toInt() xor s0[i].toInt()).toByte()
        require(computed.contentEquals(tag)) { AppLocale.t("tag CCM non valido", "invalid CCM tag") }
        return plain
    }

    private fun counterBlock(cipher: Cipher, nonce: ByteArray, counter: Long, l: Int): ByteArray {
        val a = ByteArray(16)
        a[0] = (l - 1).toByte()
        System.arraycopy(nonce, 0, a, 1, nonce.size)
        var c = counter
        for (i in 0 until l) {
            a[15 - i] = (c and 0xFF).toByte()
            c = c shr 8
        }
        return cipher.doFinal(a)
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        require(clean.length % 2 == 0) { AppLocale.t("hex non valido", "invalid hex") }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}

