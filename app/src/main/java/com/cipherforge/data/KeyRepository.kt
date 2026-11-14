package com.cipherforge.data

import android.content.Context
import com.cipherforge.crypto.EcdhKeyExchange
import com.cipherforge.crypto.KeyAlgorithm
import com.cipherforge.crypto.KeyCodec
import com.cipherforge.crypto.RsaCipher
import com.cipherforge.security.KeystoreWrapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.security.PrivateKey
import java.security.PublicKey

/** Собственный ключ пользователя (приватная часть остаётся в базе зашифрованной). */
data class MyKey(
    val id: Long,
    val label: String,
    val algorithm: KeyAlgorithm,
    val publicKey: PublicKey,
    val fingerprint: String,
    val sizeDescription: String,
    val createdAt: Long
) {
    val shareString: String get() = KeyCodec.toShareString(publicKey)
}

data class Contact(
    val id: Long,
    val name: String,
    val algorithm: KeyAlgorithm,
    val publicKey: PublicKey,
    val fingerprint: String,
    val createdAt: Long
)

/** Публичный ключ, который можно выбрать как получателя/проверяющего: контакт или свой. */
data class PublicKeyOption(
    val title: String,
    val publicKey: PublicKey,
    val algorithm: KeyAlgorithm,
    val fingerprint: String,
    val isMine: Boolean
)

/**
 * Единое место работы с ключами: «мои ключи» и «контакты».
 * Все экраны (RSA, ECDH, подписи, файлы) берут ключи отсюда — сгенерировал один раз,
 * используешь везде, и ключи переживают перезапуск приложения.
 */
class KeyRepository private constructor(context: Context) {
    private val db = AppDatabase.getInstance(context)
    private val keyDao = db.keyPairDao()
    private val contactDao = db.contactDao()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val myKeys: StateFlow<List<MyKey>> = keyDao.observeAll()
        .map { list -> list.mapNotNull { it.toDomain() } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val contacts: StateFlow<List<Contact>> = contactDao.observeAll()
        .map { list -> list.mapNotNull { it.toDomain() } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private fun KeyPairEntity.toDomain(): MyKey? = runCatching {
        val alg = KeyAlgorithm.of(algorithm)
        val pub = KeyCodec.decodePublicKey(publicKey, alg.jcaName)
        MyKey(id, label, alg, pub, KeyCodec.fingerprint(pub), KeyCodec.keySizeDescription(pub), createdAt)
    }.getOrNull()

    private fun ContactEntity.toDomain(): Contact? = runCatching {
        val alg = KeyAlgorithm.of(algorithm)
        Contact(id, name, alg, KeyCodec.decodePublicKey(publicKey, alg.jcaName), fingerprint, createdAt)
    }.getOrNull()

    suspend fun generate(label: String, algorithm: KeyAlgorithm, rsaBits: Int = RsaCipher.DEFAULT_KEY_SIZE): Long =
        withContext(Dispatchers.Default) {
            val kp = when (algorithm) {
                KeyAlgorithm.RSA -> RsaCipher.generateKeyPair(rsaBits)
                KeyAlgorithm.EC -> EcdhKeyExchange.generateKeyPair()
            }
            val wrapped = KeystoreWrapper.wrap(kp.private.encoded)
            keyDao.insert(
                KeyPairEntity(
                    label = label.ifBlank { defaultLabel(algorithm) },
                    algorithm = algorithm.name,
                    publicKey = KeyCodec.encodePublicKey(kp.public),
                    wrappedPrivateKey = wrapped,
                    createdAt = System.currentTimeMillis()
                )
            )
        }

    fun defaultLabel(algorithm: KeyAlgorithm): String =
        if (algorithm == KeyAlgorithm.RSA) "Мой RSA-ключ" else "Мой EC-ключ"

    suspend fun privateKey(id: Long): PrivateKey = withContext(Dispatchers.Default) {
        val entity = keyDao.get(id) ?: throw IllegalStateException("Ключ не найден")
        val bytes = KeystoreWrapper.unwrap(entity.wrappedPrivateKey)
        try {
            KeyCodec.decodePrivateKey(bytes, KeyAlgorithm.of(entity.algorithm).jcaName)
        } finally {
            bytes.fill(0)
        }
    }

    fun findMyKeyById(id: Long?): MyKey? = myKeys.value.firstOrNull { it.id == id }

    /**
     * Свежие списки прямо из базы. StateFlow-кэш при холодном старте (например, когда приложение
     * открыли через «Поделиться») ещё пуст, поэтому для решений «чей это ключ» читаем базу.
     */
    suspend fun loadMyKeys(): List<MyKey> = withContext(Dispatchers.Default) { keyDao.getAll().mapNotNull { it.toDomain() } }

    suspend fun loadContacts(): List<Contact> = withContext(Dispatchers.Default) { contactDao.getAll().mapNotNull { it.toDomain() } }

    /** Ищет свой ключ по 8-байтовому идентификатору из заголовка зашифрованного файла. */
    suspend fun findMyKeyByKeyId(keyId: ByteArray): MyKey? =
        loadMyKeys().firstOrNull { KeyCodec.keyId(it.publicKey).contentEquals(keyId) }

    /** Кому принадлежит ключ с таким отпечатком — для проверки подписей. */
    suspend fun findByFingerprint(fingerprint: String?): PublicKeyOption? {
        if (fingerprint.isNullOrBlank()) return null
        val norm = fingerprint.replace(" ", "").uppercase()
        return buildOptions(loadContacts(), loadMyKeys(), null).firstOrNull { it.fingerprint.replace(" ", "") == norm }
    }

    /** Варианты для выпадающего списка (из кэша — экран и так перерисуется, когда он загрузится). */
    fun publicKeyOptions(algorithm: KeyAlgorithm?): List<PublicKeyOption> = buildOptions(contacts.value, myKeys.value, algorithm)

    private fun buildOptions(contacts: List<Contact>, mine: List<MyKey>, algorithm: KeyAlgorithm?): List<PublicKeyOption> =
        contacts.filter { algorithm == null || it.algorithm == algorithm }
            .map { PublicKeyOption(it.name, it.publicKey, it.algorithm, it.fingerprint, false) } +
            mine.filter { algorithm == null || it.algorithm == algorithm }
                .map { PublicKeyOption("${it.label} (мой)", it.publicKey, it.algorithm, it.fingerprint, true) }

    suspend fun rename(id: Long, label: String) = keyDao.rename(id, label.trim())

    suspend fun delete(id: Long) = keyDao.delete(id)

    /** Добавляет контакт из строки ключа (QR / вставка). Возвращает имя существующего контакта, если такой уже есть. */
    suspend fun addContact(name: String, keyText: String): Contact = withContext(Dispatchers.Default) {
        val parsed = KeyCodec.parsePublicKey(keyText)
        val fp = KeyCodec.fingerprint(parsed.key)
        contactDao.findByFingerprint(fp)?.let {
            throw IllegalArgumentException("Этот ключ уже сохранён как «${it.name}»")
        }
        val entity = ContactEntity(
            name = name.trim().ifBlank { "Контакт ${fp.take(4)}" },
            algorithm = parsed.algorithm.name,
            publicKey = KeyCodec.encodePublicKey(parsed.key),
            fingerprint = fp,
            createdAt = System.currentTimeMillis()
        )
        val id = contactDao.insert(entity)
        Contact(id, entity.name, parsed.algorithm, parsed.key, fp, entity.createdAt)
    }

    suspend fun deleteContact(id: Long) = contactDao.delete(id)

    companion object {
        @Volatile
        private var INSTANCE: KeyRepository? = null

        fun get(context: Context): KeyRepository =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: KeyRepository(context.applicationContext).also { INSTANCE = it }
            }
    }
}
