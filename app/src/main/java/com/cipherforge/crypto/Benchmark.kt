package com.cipherforge.crypto

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Бенчмарк алгоритмов прямо на устройстве.
 *
 * Метод: сначала «прогрев» (JIT успевает скомпилировать горячий код), затем алгоритм
 * гоняется по буферу 1 МиБ, пока не истечёт бюджет времени; берётся лучший из нескольких
 * замеров — так меньше влияют фоновые процессы телефона.
 */
object Benchmark {

    enum class Category(val title: String, val unit: String) {
        CIPHER("Шифрование (AEAD)", "МБ/с"),
        HASH("Хеширование", "МБ/с"),
        KDF("Вывод ключа из пароля", "мс"),
        ASYMMETRIC("Асимметричные операции", "оп/с")
    }

    data class Result(
        val name: String,
        val category: Category,
        val value: Double,          // МБ/с, мс или оп/с — см. category.unit
        val higherIsBetter: Boolean,
        val note: String? = null
    )

    data class Task(val name: String, val category: Category, val run: () -> Result)

    private const val BUFFER_SIZE = 1024 * 1024
    private val random = SecureRandom()

    fun tasks(budgetMs: Long = 400, pbkdf2Iterations: Int = KeyDerivation.DEFAULT_ITERATIONS): List<Task> {
        val buffer = ByteArray(BUFFER_SIZE).also { random.nextBytes(it) }
        val key = ByteArray(32).also { random.nextBytes(it) }
        val list = mutableListOf<Task>()

        for (alg in AeadAlgorithm.entries) {
            list += Task("${alg.label} — шифрование", Category.CIPHER) {
                if (!alg.isSupported) Result("${alg.label} — шифрование", Category.CIPHER, 0.0, true, "не поддерживается (нужен Android 9+)")
                else Result("${alg.label} — шифрование", Category.CIPHER, throughput(buffer.size, budgetMs) {
                    val nonce = ByteArray(AeadAlgorithm.NONCE_SIZE).also { random.nextBytes(it) }
                    alg.seal(key, nonce, buffer)
                }, true)
            }
            list += Task("${alg.label} — расшифровка", Category.CIPHER) {
                if (!alg.isSupported) Result("${alg.label} — расшифровка", Category.CIPHER, 0.0, true, "не поддерживается")
                else {
                    val nonce = ByteArray(AeadAlgorithm.NONCE_SIZE).also { random.nextBytes(it) }
                    val sealed = alg.seal(key, nonce, buffer)
                    Result("${alg.label} — расшифровка", Category.CIPHER, throughput(buffer.size, budgetMs) {
                        alg.open(key, nonce, sealed)
                    }, true)
                }
            }
        }

        for (h in listOf(HashAlgorithm.SHA256, HashAlgorithm.SHA512, HashAlgorithm.SHA3_256, HashAlgorithm.MD5)) {
            list += Task(h.label, Category.HASH) {
                if (!h.isSupported) Result(h.label, Category.HASH, 0.0, true, "не поддерживается")
                else Result(h.label, Category.HASH, throughput(buffer.size, budgetMs) {
                    MessageDigest.getInstance(h.jcaName).digest(buffer)
                }, true, if (h.legacy) "небезопасен, только для сравнения" else null)
            }
        }
        list += Task("HMAC-SHA256", Category.HASH) {
            val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }
            Result("HMAC-SHA256", Category.HASH, throughput(buffer.size, budgetMs) { mac.doFinal(buffer) }, true)
        }

        list += Task("PBKDF2-SHA256", Category.KDF) {
            // Меряем 20 000 итераций и экстраполируем — полное время растёт линейно.
            val probe = 20_000
            val salt = KeyDerivation.generateSalt()
            KeyDerivation.deriveKeyBytes("warmup".toCharArray(), salt, probe)
            var best = Long.MAX_VALUE
            repeat(3) {
                val t0 = System.nanoTime()
                KeyDerivation.deriveKeyBytes("benchmark".toCharArray(), salt, probe)
                best = minOf(best, System.nanoTime() - t0)
            }
            val msPerIteration = best / 1e6 / probe
            val ms = msPerIteration * pbkdf2Iterations
            val per500 = (500 / msPerIteration).toLong()
            Result(
                "PBKDF2-SHA256, ${"%,d".format(pbkdf2Iterations).replace(',', ' ')} итераций", Category.KDF, ms, false,
                "за 0,5 с устройство успевает ≈ ${"%,d".format(per500).replace(',', ' ')} итераций"
            )
        }

        val msg = ByteArray(256).also { random.nextBytes(it) }
        list += Task("ECDSA P-256: подпись", Category.ASYMMETRIC) {
            val kp = EcdhKeyExchange.generateKeyPair()
            Result("ECDSA P-256: подпись", Category.ASYMMETRIC, opsPerSecond(budgetMs) { Signatures.sign(msg, kp.private) }, true)
        }
        list += Task("ECDSA P-256: проверка", Category.ASYMMETRIC) {
            val kp = EcdhKeyExchange.generateKeyPair()
            val sig = Signatures.sign(msg, kp.private)
            Result("ECDSA P-256: проверка", Category.ASYMMETRIC, opsPerSecond(budgetMs) { Signatures.verify(msg, sig, kp.public) }, true)
        }
        list += Task("ECDH P-256: согласование", Category.ASYMMETRIC) {
            val a = EcdhKeyExchange.generateKeyPair()
            val b = EcdhKeyExchange.generateKeyPair()
            Result("ECDH P-256: согласование", Category.ASYMMETRIC, opsPerSecond(budgetMs) {
                EcdhKeyExchange.deriveSharedKey(a.private, a.public, b.public)
            }, true)
        }
        list += Task("RSA-2048: подпись PSS", Category.ASYMMETRIC) {
            val kp = RsaCipher.generateKeyPair(2048)
            Result("RSA-2048: подпись PSS", Category.ASYMMETRIC, opsPerSecond(budgetMs) { Signatures.sign(msg, kp.private) }, true)
        }
        list += Task("RSA-2048: проверка PSS", Category.ASYMMETRIC) {
            val kp = RsaCipher.generateKeyPair(2048)
            val sig = Signatures.sign(msg, kp.private)
            Result("RSA-2048: проверка PSS", Category.ASYMMETRIC, opsPerSecond(budgetMs) { Signatures.verify(msg, sig, kp.public) }, true)
        }
        return list
    }

    /** Возвращает МБ/с. */
    private inline fun throughput(bytesPerOp: Int, budgetMs: Long, op: () -> Unit): Double {
        val ops = opsPerSecond(budgetMs, op)
        return ops * bytesPerOp / (1024.0 * 1024.0)
    }

    private inline fun opsPerSecond(budgetMs: Long, op: () -> Unit): Double {
        // прогрев
        val warmEnd = System.nanoTime() + budgetMs * 1_000_000 / 4
        do op() while (System.nanoTime() < warmEnd)
        var best = 0.0
        repeat(3) {
            var count = 0
            val start = System.nanoTime()
            val end = start + budgetMs * 1_000_000 / 3
            var now: Long
            do {
                op(); count++
                now = System.nanoTime()
            } while (now < end)
            best = maxOf(best, count / ((now - start) / 1e9))
        }
        return best
    }
}
