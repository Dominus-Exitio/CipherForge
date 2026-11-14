package com.cipherforge.crypto

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.io.SequenceInputStream
import java.nio.ByteBuffer
import java.security.PublicKey
import java.security.SecureRandom
import javax.crypto.AEADBadTagException

/**
 * Потоковое шифрование файлов любого размера (фото, PDF, архивы, видео).
 *
 * Файл режется на фрагменты по 64 КиБ, каждый шифруется отдельно AEAD-алгоритмом,
 * поэтому в памяти одновременно находятся лишь пара фрагментов — гигабайтный файл
 * обрабатывается так же, как килобайтный.
 *
 * Конструкция — STREAM (Hoang, Reyhanitabar, Rogaway, Vizár, 2015; так же устроены Tink и age):
 * nonce фрагмента = случайный префикс (7 байт) || номер фрагмента (4 байта) || флаг «последний» (1 байт).
 *  - номер в nonce не даёт переставить или продублировать фрагменты;
 *  - флаг «последний» не даёт незаметно обрезать файл;
 *  - заголовок файла целиком передаётся как AAD в каждый фрагмент — его нельзя подменить.
 *
 * Формат файла .cfenc:
 *   "CFRG" | версия=1 | id алгоритма | режим | размер фрагмента (4) | префикс nonce (7)
 *   режим 1 (пароль):  итерации PBKDF2 (4) | соль (16)
 *   режим 2 (RSA):     id ключа получателя (8) | длина обёрнутого ключа (2) | RSA-OAEP(ключ файла)
 *   затем фрагменты: шифротекст + тег (16 байт)
 *
 * Имя исходного файла и его размер лежат ВНУТРИ шифротекста (в начале первого фрагмента),
 * поэтому по зашифрованному файлу не видно, что в нём было.
 */
object StreamCipher {
    const val EXTENSION = "cfenc"
    const val DEFAULT_CHUNK_SIZE = 64 * 1024
    private const val MAX_CHUNK_SIZE = 4 * 1024 * 1024
    private const val MAX_WRAPPED_KEY = 1024
    private const val NONCE_PREFIX_SIZE = 7
    private const val MAX_NAME_BYTES = 255
    private val MAGIC = "CFRG".toByteArray(Charsets.US_ASCII)
    private const val VERSION: Byte = 1
    private const val MODE_PASSWORD: Byte = 1
    private const val MODE_RSA: Byte = 2
    private val random = SecureRandom()

    /** Чем защищаем файл при шифровании. */
    sealed interface Protection {
        class Password(val password: CharArray, val iterations: Int = KeyDerivation.DEFAULT_ITERATIONS) : Protection
        class Recipient(val publicKey: PublicKey) : Protection
    }

    /** Чем открываем файл при расшифровке. */
    sealed interface Unlock {
        class Password(val password: CharArray) : Unlock
        class PrivateKey(val key: java.security.PrivateKey) : Unlock
    }

    /** Что можно узнать о зашифрованном файле, не зная пароля. */
    sealed interface HeaderInfo {
        val algorithm: AeadAlgorithm
        val chunkSize: Int

        data class PasswordProtected(override val algorithm: AeadAlgorithm, override val chunkSize: Int, val iterations: Int) : HeaderInfo
        data class RecipientProtected(override val algorithm: AeadAlgorithm, override val chunkSize: Int, val recipientKeyId: ByteArray) : HeaderInfo {
            override fun equals(other: Any?) = other is RecipientProtected && recipientKeyId.contentEquals(other.recipientKeyId)
            override fun hashCode() = recipientKeyId.contentHashCode()
        }
    }

    data class Metadata(val fileName: String, val originalSize: Long)

    private class Header(val bytes: ByteArray, val info: HeaderInfo, val noncePrefix: ByteArray, val salt: ByteArray?, val wrappedKey: ByteArray?)

    // ------------------------------------------------------------------ шифрование

    fun encrypt(
        input: InputStream,
        output: OutputStream,
        fileName: String,
        fileSize: Long,
        protection: Protection,
        algorithm: AeadAlgorithm = AeadAlgorithm.AES_256_GCM,
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
        onProgress: (processedBytes: Long) -> Unit = {}
    ) {
        require(chunkSize in 1024..MAX_CHUNK_SIZE)
        val noncePrefix = ByteArray(NONCE_PREFIX_SIZE).also { random.nextBytes(it) }
        val head = ByteArrayOutputStream()
        head.write(MAGIC); head.write(VERSION.toInt()); head.write(algorithm.id.toInt())

        val fileKey: ByteArray
        when (protection) {
            is Protection.Password -> {
                head.write(MODE_PASSWORD.toInt())
                head.write(Encoding.intToBytes(chunkSize)); head.write(noncePrefix)
                val salt = KeyDerivation.generateSalt()
                head.write(Encoding.intToBytes(protection.iterations)); head.write(salt)
                fileKey = KeyDerivation.deriveKeyBytes(protection.password, salt, protection.iterations)
            }
            is Protection.Recipient -> {
                head.write(MODE_RSA.toInt())
                head.write(Encoding.intToBytes(chunkSize)); head.write(noncePrefix)
                fileKey = RawKeyCipher.generateKey()
                val wrapped = RsaCipher.wrapKey(fileKey, protection.publicKey)
                head.write(KeyCodec.keyId(protection.publicKey))
                head.write(Encoding.shortToBytes(wrapped.size)); head.write(wrapped)
            }
        }
        val header = head.toByteArray()
        output.write(header)

        val meta = encodeMetadata(fileName, fileSize)
        val plain = SequenceInputStream(ByteArrayInputStream(meta), input)
        try {
            var counter = 0L
            var processed = 0L
            var current = readFully(plain, chunkSize)
            while (true) {
                val next = readFully(plain, chunkSize)
                val last = next.isEmpty()
                val nonce = nonce(noncePrefix, counter, last)
                output.write(algorithm.seal(fileKey, nonce, current, header))
                processed += current.size
                onProgress((processed - meta.size).coerceAtLeast(0))
                if (last) break
                current = next
                counter++
                check(counter < 0xFFFF_FFFFL) { "Файл слишком большой" }
            }
            output.flush()
        } finally {
            fileKey.fill(0)
        }
    }

    // ------------------------------------------------------------------ расшифровка

    /** Читает только заголовок. Возвращает null, если это не файл CipherForge. */
    fun inspect(input: InputStream): HeaderInfo? = runCatching { readHeader(input).info }.getOrNull()

    fun decrypt(
        input: InputStream,
        output: OutputStream,
        unlock: Unlock,
        onProgress: (processedBytes: Long) -> Unit = {}
    ): Metadata {
        val header = readHeader(input)
        val info = header.info
        val fileKey: ByteArray = when (info) {
            is HeaderInfo.PasswordProtected -> {
                val pwd = (unlock as? Unlock.Password)?.password
                    ?: throw IllegalArgumentException("Этот файл зашифрован паролем — введите пароль")
                KeyDerivation.deriveKeyBytes(pwd, header.salt!!, info.iterations)
            }
            is HeaderInfo.RecipientProtected -> {
                val pk = (unlock as? Unlock.PrivateKey)?.key
                    ?: throw IllegalArgumentException("Этот файл зашифрован для RSA-ключа — выберите свой ключ")
                try {
                    RsaCipher.unwrapKey(header.wrappedKey!!, pk)
                } catch (e: Exception) {
                    throw IllegalArgumentException("Файл зашифрован не для этого ключа")
                }
            }
        }

        val pb = PushbackInputStream(input, 1)
        val segmentSize = info.chunkSize + AeadAlgorithm.TAG_SIZE
        var counter = 0L
        var processed = 0L
        var metadata: Metadata? = null
        try {
            while (true) {
                val segment = readFully(pb, segmentSize)
                if (segment.size < AeadAlgorithm.TAG_SIZE) throw CorruptedDataException("Файл обрезан или повреждён")
                val last = segment.size < segmentSize || isEof(pb)
                val plain = try {
                    info.algorithm.open(fileKey, nonce(header.noncePrefix, counter, last), segment, header.bytes)
                } catch (e: AEADBadTagException) {
                    if (counter == 0L && info is HeaderInfo.PasswordProtected) throw WrongPasswordException()
                    throw CorruptedDataException(
                        if (counter == 0L) "Файл повреждён или зашифрован другим ключом"
                        else "Файл повреждён или изменён (фрагмент №${counter + 1})"
                    )
                }
                if (metadata == null) {
                    val (meta, offset) = decodeMetadata(plain)
                    metadata = meta
                    output.write(plain, offset, plain.size - offset)
                    processed += plain.size - offset
                } else {
                    output.write(plain)
                    processed += plain.size
                }
                onProgress(processed)
                if (last) break
                counter++
            }
            output.flush()
        } finally {
            fileKey.fill(0)
        }
        return metadata ?: throw CorruptedDataException("Файл пуст")
    }

    // ------------------------------------------------------------------ служебное

    private fun readHeader(input: InputStream): Header {
        val fixed = readFully(input, 4 + 1 + 1 + 1 + 4 + NONCE_PREFIX_SIZE)
        if (fixed.size < 18 || !fixed.copyOfRange(0, 4).contentEquals(MAGIC)) throw NotCipherForgeFileException()
        if (fixed[4] != VERSION) throw IllegalArgumentException("Неподдерживаемая версия формата: ${fixed[4]}")
        val alg = AeadAlgorithm.byId(fixed[5])
        val mode = fixed[6]
        val chunkSize = ByteBuffer.wrap(fixed, 7, 4).int
        if (chunkSize !in 1024..MAX_CHUNK_SIZE) throw CorruptedDataException("Некорректный размер фрагмента")
        val noncePrefix = fixed.copyOfRange(11, 18)

        return when (mode) {
            MODE_PASSWORD -> {
                val rest = readFully(input, 4 + KeyDerivation.SALT_SIZE)
                if (rest.size < 4 + KeyDerivation.SALT_SIZE) throw CorruptedDataException("Заголовок обрезан")
                val iterations = ByteBuffer.wrap(rest, 0, 4).int
                if (iterations !in KeyDerivation.MIN_ITERATIONS..KeyDerivation.MAX_ITERATIONS) throw CorruptedDataException("Некорректное число итераций")
                Header(fixed + rest, HeaderInfo.PasswordProtected(alg, chunkSize, iterations), noncePrefix, rest.copyOfRange(4, rest.size), null)
            }
            MODE_RSA -> {
                val rest = readFully(input, 8 + 2)
                if (rest.size < 10) throw CorruptedDataException("Заголовок обрезан")
                val len = ((rest[8].toInt() and 0xFF) shl 8) or (rest[9].toInt() and 0xFF)
                if (len !in 1..MAX_WRAPPED_KEY) throw CorruptedDataException("Некорректная длина ключа")
                val wrapped = readFully(input, len)
                if (wrapped.size < len) throw CorruptedDataException("Заголовок обрезан")
                Header(fixed + rest + wrapped, HeaderInfo.RecipientProtected(alg, chunkSize, rest.copyOfRange(0, 8)), noncePrefix, null, wrapped)
            }
            else -> throw IllegalArgumentException("Неизвестный режим защиты: $mode")
        }
    }

    private fun nonce(prefix: ByteArray, counter: Long, last: Boolean): ByteArray =
        ByteBuffer.allocate(AeadAlgorithm.NONCE_SIZE)
            .put(prefix).putInt(counter.toInt()).put((if (last) 1 else 0).toByte())
            .array()

    private fun encodeMetadata(fileName: String, size: Long): ByteArray {
        var name = fileName.ifBlank { "file" }
        while (name.toByteArray(Charsets.UTF_8).size > MAX_NAME_BYTES) name = name.dropLast(1)
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(1 + 2 + nameBytes.size + 8)
            .put(1.toByte()).putShort(nameBytes.size.toShort()).put(nameBytes).putLong(size)
            .array()
    }

    private fun decodeMetadata(plain: ByteArray): Pair<Metadata, Int> {
        if (plain.size < 11 || plain[0].toInt() != 1) throw CorruptedDataException("Повреждены метаданные файла")
        val len = ((plain[1].toInt() and 0xFF) shl 8) or (plain[2].toInt() and 0xFF)
        if (len > MAX_NAME_BYTES || plain.size < 3 + len + 8) throw CorruptedDataException("Повреждены метаданные файла")
        val rawName = String(plain, 3, len, Charsets.UTF_8)
        val size = ByteBuffer.wrap(plain, 3 + len, 8).long
        return Metadata(sanitizeFileName(rawName), size) to (3 + len + 8)
    }

    /** Имя файла пришло из чужого файла — убираем пути и опасные символы. */
    fun sanitizeFileName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
        val clean = base.filter { it >= ' ' && it !in "<>:\"|?*" }.trim().trimStart('.')
        return clean.ifBlank { "decrypted" }
    }

    /** Аналог InputStream.readNBytes (он есть на Android только с API 33). */
    fun readFully(input: InputStream, n: Int): ByteArray {
        val buf = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = input.read(buf, off, n - off)
            if (r < 0) break
            off += r
        }
        return if (off == n) buf else buf.copyOf(off)
    }

    private fun isEof(pb: PushbackInputStream): Boolean {
        val b = pb.read()
        if (b < 0) return true
        pb.unread(b)
        return false
    }

    fun suggestEncryptedName(original: String): String = "$original.$EXTENSION"
}

class CorruptedDataException(message: String) : IOException(message)
class NotCipherForgeFileException : IOException("Это не зашифрованный файл CipherForge")
