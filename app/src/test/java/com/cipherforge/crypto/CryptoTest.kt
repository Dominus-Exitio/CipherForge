package com.cipherforge.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Random

class ClassicCiphersTest {
    @Test
    fun caesarRoundTripLatinAndCyrillic() {
        val text = "Hello, Мир! Ёжик ест яблоко 123"
        for (shift in listOf(1, 3, 25, 27, 33, -5, 100)) {
            assertEquals(text, ClassicCiphers.caesarDecrypt(ClassicCiphers.caesarEncrypt(text, shift), shift))
        }
    }

    @Test
    fun caesarCyrillicUsesItsOwnAlphabet() {
        // Ошибка первой версии: для кириллицы сдвиг брался по модулю 26.
        assertEquals("б", ClassicCiphers.caesarEncrypt("а", 1))
        assertEquals("а", ClassicCiphers.caesarEncrypt("я", 1))
        assertEquals("ж", ClassicCiphers.caesarEncrypt("ё", 1))
        assertEquals("б", ClassicCiphers.caesarEncrypt("а", 34)) // 34 mod 33 = 1
        assertEquals("Khoor", ClassicCiphers.caesarEncrypt("Hello", 3))
    }

    @Test
    fun vigenereClassicExample() {
        assertEquals("LXFOPVEFRNHR", ClassicCiphers.vigenereEncrypt("ATTACKATDAWN", "LEMON"))
        assertEquals("ATTACKATDAWN", ClassicCiphers.vigenereDecrypt("LXFOPVEFRNHR", "LEMON"))
    }

    @Test
    fun vigenereRussianTextAndKey() {
        val text = "Шифр Виженера, 1553 год — Hello"
        val enc = ClassicCiphers.vigenereEncrypt(text, "ключ")
        assertNotEquals(text, enc)
        assertEquals(text, ClassicCiphers.vigenereDecrypt(enc, "ключ"))
    }

    @Test
    fun atbashIsInvolution() {
        assertEquals("zyx", ClassicCiphers.atbash("abc"))
        assertEquals("яюэ", ClassicCiphers.atbash("абв"))
        val t = "Атбаш Test"
        assertEquals(t, ClassicCiphers.atbash(ClassicCiphers.atbash(t)))
    }

    @Test
    fun crackCaesarFindsShift() {
        val plain = "Криптография это наука о методах обеспечения конфиденциальности и аутентичности информации"
        val best = ClassicCiphers.crackCaesar(ClassicCiphers.caesarEncrypt(plain, 7)).first()
        assertEquals(7, best.shift)
        assertEquals(plain, best.plainText)

        val en = "the quick brown fox jumps over the lazy dog and keeps running through the forest"
        assertEquals(11, ClassicCiphers.crackCaesar(ClassicCiphers.caesarEncrypt(en, 11)).first().shift)
    }
}

class AeadTest {
    @Test
    fun rawKeyRoundTripAllSupported() {
        for (alg in AeadAlgorithm.supported()) {
            val key = RawKeyCipher.generateKey()
            val enc = RawKeyCipher.encrypt(alg, "Секрет 🔐", key)
            assertEquals("Секрет 🔐", RawKeyCipher.decrypt(alg, enc, key))
        }
    }

    @Test
    fun chachaAvailableOnJvm() {
        assertTrue(AeadAlgorithm.CHACHA20_POLY1305.isSupported)
    }

    @Test
    fun legacyAesFormatStillReadable() {
        val key = AesCipher.generateKey()
        val enc = AesCipher.encrypt("note", key)
        assertEquals("note", AesCipher.decrypt(enc, key))
        assertEquals("note", RawKeyCipher.decrypt(AeadAlgorithm.AES_256_GCM, enc, key.encoded))
    }

    @Test
    fun tamperingDetected() {
        val key = RawKeyCipher.generateKey()
        val bytes = Encoding.decodeBase64(RawKeyCipher.encrypt(AeadAlgorithm.AES_256_GCM, "hello", key))
        bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 1).toByte()
        try {
            RawKeyCipher.decrypt(AeadAlgorithm.AES_256_GCM, Encoding.encodeBase64(bytes), key)
            fail("Подмена не обнаружена")
        } catch (e: Exception) { /* ok */ }
    }

    @Test
    fun rejectsWrongKeyLength() {
        try {
            RawKeyCipher.keyFromString(Encoding.encodeBase64(ByteArray(16)))
            fail()
        } catch (e: IllegalArgumentException) { /* ok */ }
    }
}

class PasswordCryptoTest {
    private val fast = KeyDerivation.MIN_ITERATIONS

    @Test
    fun roundTrip() {
        for (alg in AeadAlgorithm.supported()) {
            val enc = PasswordCrypto.encrypt("Встреча в 18:00", "correct horse".toCharArray(), alg, fast)
            assertEquals("Встреча в 18:00", PasswordCrypto.decrypt(enc, "correct horse".toCharArray()))
            val info = PasswordCrypto.inspect(enc)
            assertNotNull(info)
            assertEquals(alg, info!!.algorithm)
            assertEquals(fast, info.iterations)
        }
    }

    @Test(expected = WrongPasswordException::class)
    fun wrongPassword() {
        val enc = PasswordCrypto.encrypt("x", "a".toCharArray(), iterations = fast)
        PasswordCrypto.decrypt(enc, "b".toCharArray())
    }

    @Test
    fun sameInputDifferentOutput() {
        val a = PasswordCrypto.encrypt("x", "p".toCharArray(), iterations = fast)
        val b = PasswordCrypto.encrypt("x", "p".toCharArray(), iterations = fast)
        assertNotEquals(a, b) // случайные соль и nonce
    }

    @Test
    fun inspectRejectsGarbage() {
        assertNull(PasswordCrypto.inspect("hello world"))
    }

    @Test
    fun survivesMessengerLineBreaks() {
        val enc = PasswordCrypto.encrypt("abc", "p".toCharArray(), iterations = fast)
        assertEquals("abc", PasswordCrypto.decrypt(enc.chunked(20).joinToString("\n"), "p".toCharArray()))
    }
}

class KdfTest {
    @Test
    fun hkdfRfc5869Case1() {
        val ikm = Encoding.fromHex("0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b")
        val salt = Encoding.fromHex("000102030405060708090a0b0c")
        val info = Encoding.fromHex("f0f1f2f3f4f5f6f7f8f9")
        val okm = KeyDerivation.hkdfSha256(ikm, salt, info, 42)
        assertEquals(
            "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
            Encoding.toHex(okm)
        )
    }

    @Test
    fun pbkdf2Deterministic() {
        val salt = ByteArray(16) { it.toByte() }
        assertArrayEquals(
            KeyDerivation.deriveKeyBytes("pw".toCharArray(), salt, 10_000),
            KeyDerivation.deriveKeyBytes("pw".toCharArray(), salt, 10_000)
        )
    }
}

class StreamCipherTest {
    private fun randomBytes(n: Int) = ByteArray(n).also { Random(n.toLong()).nextBytes(it) }

    private fun encrypt(data: ByteArray, protection: StreamCipher.Protection, alg: AeadAlgorithm = AeadAlgorithm.AES_256_GCM, chunk: Int = 4096): ByteArray {
        val out = ByteArrayOutputStream()
        StreamCipher.encrypt(ByteArrayInputStream(data), out, "фото отпуска.jpg", data.size.toLong(), protection, alg, chunk)
        return out.toByteArray()
    }

    private fun decrypt(enc: ByteArray, unlock: StreamCipher.Unlock): Pair<StreamCipher.Metadata, ByteArray> {
        val out = ByteArrayOutputStream()
        val meta = StreamCipher.decrypt(ByteArrayInputStream(enc), out, unlock)
        return meta to out.toByteArray()
    }

    @Test
    fun passwordRoundTripVariousSizes() {
        // 0, меньше фрагмента, ровно на границе, несколько фрагментов
        for (size in listOf(0, 1, 100, 4096 - 11, 4096, 4096 * 3, 4096 * 3 + 7, 50_000)) {
            for (alg in AeadAlgorithm.supported()) {
                val data = randomBytes(size)
                val enc = encrypt(data, StreamCipher.Protection.Password("pw".toCharArray(), 10_000), alg)
                val (meta, plain) = decrypt(enc, StreamCipher.Unlock.Password("pw".toCharArray()))
                assertArrayEquals("size=$size alg=$alg", data, plain)
                assertEquals("фото отпуска.jpg", meta.fileName)
                assertEquals(size.toLong(), meta.originalSize)
            }
        }
    }

    @Test
    fun rsaRecipientRoundTrip() {
        val kp = RsaCipher.generateKeyPair()
        val data = randomBytes(20_000)
        val enc = encrypt(data, StreamCipher.Protection.Recipient(kp.public))
        val info = StreamCipher.inspect(ByteArrayInputStream(enc))
        assertTrue(info is StreamCipher.HeaderInfo.RecipientProtected)
        assertArrayEquals(KeyCodec.keyId(kp.public), (info as StreamCipher.HeaderInfo.RecipientProtected).recipientKeyId)
        assertArrayEquals(data, decrypt(enc, StreamCipher.Unlock.PrivateKey(kp.private)).second)
    }

    @Test(expected = WrongPasswordException::class)
    fun wrongPassword() {
        val enc = encrypt(randomBytes(10), StreamCipher.Protection.Password("a".toCharArray(), 10_000))
        decrypt(enc, StreamCipher.Unlock.Password("b".toCharArray()))
    }

    @Test
    fun truncationDetected() {
        val enc = encrypt(randomBytes(4096 * 4), StreamCipher.Protection.Password("a".toCharArray(), 10_000))
        val segment = 4096 + 16
        // Отрезаем последний фрагмент целиком — по границе фрагмента
        val truncated = enc.copyOf(enc.size - segment)
        try {
            decrypt(truncated, StreamCipher.Unlock.Password("a".toCharArray()))
            fail("Обрезка не обнаружена")
        } catch (e: CorruptedDataException) { /* ok */ }
    }

    @Test
    fun bitFlipDetected() {
        val enc = encrypt(randomBytes(10_000), StreamCipher.Protection.Password("a".toCharArray(), 10_000))
        enc[enc.size / 2] = (enc[enc.size / 2].toInt() xor 0x40).toByte()
        try {
            decrypt(enc, StreamCipher.Unlock.Password("a".toCharArray()))
            fail()
        } catch (e: CorruptedDataException) { /* ok */ }
    }

    @Test
    fun headerTamperDetected() {
        val enc = encrypt(randomBytes(100), StreamCipher.Protection.Password("a".toCharArray(), 10_000))
        enc[12] = (enc[12].toInt() xor 1).toByte() // префикс nonce в заголовке
        try {
            decrypt(enc, StreamCipher.Unlock.Password("a".toCharArray()))
            fail()
        } catch (e: Exception) { /* ok */ }
    }

    @Test
    fun notOurFile() {
        assertNull(StreamCipher.inspect(ByteArrayInputStream("hello world, not encrypted".toByteArray())))
    }

    @Test
    fun sanitizeName() {
        assertEquals("passwd", StreamCipher.sanitizeFileName("../../etc/passwd"))
        assertEquals("decrypted", StreamCipher.sanitizeFileName(".."))
    }
}

class KeysAndSignaturesTest {
    @Test
    fun ecdhBothSidesAgreeAndSafetyCodeMatches() {
        val a = EcdhKeyExchange.generateKeyPair()
        val b = EcdhKeyExchange.generateKeyPair()
        val ka = EcdhKeyExchange.deriveSharedKey(a.private, a.public, b.public)
        val kb = EcdhKeyExchange.deriveSharedKey(b.private, b.public, a.public)
        assertArrayEquals(ka, kb)
        assertEquals(EcdhKeyExchange.safetyCode(a.public, b.public), EcdhKeyExchange.safetyCode(b.public, a.public))
        assertEquals(14, EcdhKeyExchange.safetyCode(a.public, b.public).length)
    }

    @Test
    fun shareStringRoundTrip() {
        val rsa = RsaCipher.generateKeyPair().public
        val ec = EcdhKeyExchange.generateKeyPair().public
        assertEquals(KeyAlgorithm.RSA, KeyCodec.parsePublicKey(KeyCodec.toShareString(rsa)).algorithm)
        assertEquals(KeyAlgorithm.EC, KeyCodec.parsePublicKey(KeyCodec.toShareString(ec)).algorithm)
        // старый формат — голый base64
        assertEquals(KeyAlgorithm.EC, KeyCodec.parsePublicKey(KeyCodec.encodePublicKey(ec)).algorithm)
        assertEquals(24, KeyCodec.fingerprint(ec).length)
    }

    @Test
    fun rsaHybrid() {
        val kp = RsaCipher.generateKeyPair()
        val enc = RsaCipher.encryptHybrid("Привет, RSA", kp.public)
        assertTrue(RsaCipher.looksLikeHybrid(enc))
        assertEquals("Привет, RSA", RsaCipher.decryptHybrid(enc, kp.private))
    }

    @Test
    fun signAndVerifyBothAlgorithms() {
        for (kp in listOf(EcdhKeyExchange.generateKeyPair(), RsaCipher.generateKeyPair())) {
            val data = "договор №42".toByteArray()
            val sig = Signatures.sign(data, kp.private)
            assertTrue(Signatures.verify(data, sig, kp.public))
            assertFalse(Signatures.verify("договор №43".toByteArray(), sig, kp.public))
            assertTrue(Signatures.verify(ByteArrayInputStream(data), sig, kp.public))
        }
    }

    @Test
    fun armoredSignedMessageSurvivesWhitespaceChanges() {
        val kp = EcdhKeyExchange.generateKeyPair()
        val armored = SignatureArmor.signMessage("Строка 1   \nСтрока 2\n\n", kp.private, kp.public)
        assertTrue(SignatureArmor.isSignedMessage(armored))
        val mangled = armored.replace("\n", "\r\n") + "\n\n"
        val parsed = SignatureArmor.parseSignedMessage(mangled)
        assertEquals("Строка 1\nСтрока 2", parsed.message)
        assertEquals(SignatureAlgorithm.ECDSA_P256_SHA256, parsed.signature.algorithm)
        assertEquals(KeyCodec.fingerprint(kp.public), parsed.signature.keyFingerprint)
        assertTrue(Signatures.verify(SignatureArmor.canonicalBytes(parsed.message), parsed.signature.signature, kp.public))

        val forged = SignatureArmor.parseSignedMessage(mangled.replace("Строка 2", "Строка 3"))
        assertFalse(Signatures.verify(SignatureArmor.canonicalBytes(forged.message), forged.signature.signature, kp.public))
    }

    @Test
    fun detachedSignatureArmor() {
        val kp = RsaCipher.generateKeyPair()
        val sig = Signatures.sign("file".toByteArray(), kp.private)
        val armored = SignatureArmor.armorSignature(sig, kp.public, "report.pdf")
        val parsed = SignatureArmor.parseSignature(armored)
        assertEquals("report.pdf", parsed.fileName)
        assertEquals(SignatureAlgorithm.RSA_PSS_SHA256, parsed.algorithm)
        assertArrayEquals(sig, parsed.signature)
    }
}

class HashTest {
    @Test
    fun knownVectors() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Encoding.toHex(HashService.digest("abc".toByteArray(), HashAlgorithm.SHA256)))
        assertEquals("900150983cd24fb0d6963f7d28e17f72",
            Encoding.toHex(HashService.digest("abc".toByteArray(), HashAlgorithm.MD5)))
        // RFC 4231, test case 2
        assertEquals("5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843",
            Encoding.toHex(HashService.hmac("Jefe".toByteArray(), "what do ya want for nothing?".toByteArray(), HashAlgorithm.SHA256)))
    }

    @Test
    fun digestManyMatchesSingle() {
        val data = ByteArray(300_000) { (it * 31).toByte() }
        val many = HashService.digestMany(ByteArrayInputStream(data), listOf(HashAlgorithm.SHA256, HashAlgorithm.SHA512))
        assertArrayEquals(HashService.digest(data, HashAlgorithm.SHA256), many[HashAlgorithm.SHA256])
        assertArrayEquals(HashService.digest(data, HashAlgorithm.SHA512), many[HashAlgorithm.SHA512])
    }

    @Test
    fun parseExpectedFormats() {
        val hex = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        val bytes = Encoding.fromHex(hex)
        assertArrayEquals(bytes, HashService.parseExpected(hex.uppercase()))
        assertArrayEquals(bytes, HashService.parseExpected("$hex  ubuntu.iso"))
        assertArrayEquals(bytes, HashService.parseExpected(Encoding.encodeBase64(bytes)))
        assertEquals(listOf(HashAlgorithm.SHA256, HashAlgorithm.SHA3_256), HashAlgorithm.guessByHexLength(64))
    }
}

class PasswordToolsTest {
    @Test
    fun generatorRespectsOptions() {
        repeat(200) {
            val g = PasswordGenerator.generate(PasswordGenerator.Options(length = 12))
            assertEquals(12, g.password.length)
            assertTrue(g.password.any { it.isLowerCase() })
            assertTrue(g.password.any { it.isUpperCase() })
            assertTrue(g.password.any { it.isDigit() })
            assertTrue(g.password.any { it in PasswordGenerator.SYMBOLS })
        }
        val digitsOnly = PasswordGenerator.generate(PasswordGenerator.Options(length = 30, lower = false, upper = false, symbols = false))
        assertTrue(digitsOnly.password.all { it.isDigit() })
        val noAmb = PasswordGenerator.generate(PasswordGenerator.Options(length = 200, excludeAmbiguous = true))
        assertTrue(noAmb.password.none { it in "Il1O0o" })
    }

    @Test
    fun passphrase() {
        val words = (1..7776).map { "w$it" }
        val g = PasswordGenerator.passphrase(words, PasswordGenerator.PassphraseOptions(words = 6, separator = "-"))
        assertEquals(6, g.password.split("-").size)
        assertTrue(g.entropyBits > 77)
    }

    @Test
    fun strengthOrdering() {
        val weak = PasswordStrength.estimate("password")
        val pattern = PasswordStrength.estimate("P@ssw0rd2024")
        val keyboard = PasswordStrength.estimate("qwertyuiop")
        val strong = PasswordStrength.estimate("vT9#qL2!mZ8\$wR4&")
        assertEquals(0, weak.score)
        assertTrue("pattern=${pattern.bits}", pattern.score <= 1)
        assertTrue(keyboard.score <= 1)
        assertEquals(4, strong.score)
        assertTrue(pattern.warnings.isNotEmpty())
        assertEquals(0, PasswordStrength.estimate("aaaaaaaaaaaa").score)
        assertTrue(PasswordStrength.estimate("123456789012").score <= 1)
    }

    @Test
    fun durations() {
        assertEquals("мгновенно", com.cipherforge.util.Format.duration(0.5))
        assertEquals("5 минут", com.cipherforge.util.Format.duration(300.0))
        assertEquals("1 год", com.cipherforge.util.Format.duration(86400 * 366.0))
        assertEquals("21 день", com.cipherforge.util.Format.duration(86400 * 21.0))
    }
}

class BenchmarkTest {
    @Test
    fun runsQuickly() {
        val results = Benchmark.tasks(budgetMs = 30, pbkdf2Iterations = 10_000).map { it.run() }
        assertTrue(results.isNotEmpty())
        assertTrue(results.filter { it.category == Benchmark.Category.CIPHER }.all { it.value > 0 })
    }
}
