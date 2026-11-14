package com.cipherforge.viewmodel

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cipherforge.crypto.KeyAlgorithm
import com.cipherforge.crypto.KeyCodec
import com.cipherforge.crypto.SignatureArmor
import com.cipherforge.crypto.Signatures
import com.cipherforge.util.FileHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.PublicKey

enum class SignMode(val label: String) { SIGN("Подписать"), VERIFY("Проверить") }
enum class DataSource(val label: String) { TEXT("Текст"), FILE("Файл") }

data class VerifyVerdict(
    val valid: Boolean,
    val signer: String?,
    val fingerprint: String?,
    val algorithm: String?,
    val message: String?,
    val note: String?
)

/**
 * Цифровые подписи: ECDSA P-256 (EC-ключи) или RSA-PSS (RSA-ключи).
 * Подписать текст → «бронированный» блок для мессенджера; подписать файл → файл .sig.
 * При проверке подписант определяется автоматически по отпечатку ключа среди контактов.
 */
class SignatureViewModel(application: Application) : BaseViewModel(application) {

    var mode by mutableStateOf(SignMode.SIGN)
    var source by mutableStateOf(DataSource.TEXT)
    var myKeyId by mutableStateOf<Long?>(null)
    var text by mutableStateOf("")
    var file by mutableStateOf<FileHelper.PickedFile?>(null)
        private set
    var signatureText by mutableStateOf("")

    /** Ключ для проверки вручную (если подписанта нет в контактах). */
    val verifier = PeerKeyState(null)

    var signedOutput by mutableStateOf("")
        private set
    var signatureFile by mutableStateOf<File?>(null)
        private set
    var verdict by mutableStateOf<VerifyVerdict?>(null)
        private set

    fun selectFile(uri: Uri) = launchTask {
        file = withContext(Dispatchers.IO) { FileHelper.describe(app, uri) }
        verdict = null; signedOutput = ""; signatureFile = null
    }

    fun loadSignatureFile(uri: Uri) = launchTask {
        signatureText = withContext(Dispatchers.IO) { FileHelper.readText(app, uri) }
    }

    fun createKey(alg: KeyAlgorithm) = launchTask {
        myKeyId = keys.generate("", alg)
    }

    fun sign() {
        val myKey = keys.findMyKeyById(myKeyId)
        if (myKey == null) { error = "Выбери ключ для подписи или создай новый"; return }
        verdict = null
        when (source) {
            DataSource.TEXT -> {
                if (text.isBlank()) { error = "Введи текст для подписи"; return }
                launchTask {
                    val pk = keys.privateKey(myKey.id)
                    signedOutput = withContext(Dispatchers.Default) { SignatureArmor.signMessage(text, pk, myKey.publicKey) }
                }
            }
            DataSource.FILE -> {
                val f = file ?: run { error = "Выбери файл"; return }
                launchTask {
                    val pk = keys.privateKey(myKey.id)
                    val armored = withContext(Dispatchers.IO) {
                        val input = app.contentResolver.openInputStream(f.uri) ?: throw IllegalStateException("Не удалось открыть файл")
                        val sig = input.buffered().use { Signatures.sign(it, pk) }
                        SignatureArmor.armorSignature(sig, myKey.publicKey, f.name)
                    }
                    signedOutput = armored
                    val out = FileHelper.uniqueFile(app, "${f.name}.sig")
                    withContext(Dispatchers.IO) { out.writeText(armored + "\n") }
                    signatureFile = out
                }
            }
        }
    }

    fun verify() {
        verdict = null
        launchTask {
            when (source) {
                DataSource.TEXT -> {
                    require(text.isNotBlank()) { "Вставь подписанное сообщение" }
                    val parsed = SignatureArmor.parseSignedMessage(text)
                    val (key, signer) = resolveKey(parsed.signature.keyFingerprint)
                    val ok = withContext(Dispatchers.Default) {
                        Signatures.verify(SignatureArmor.canonicalBytes(parsed.message), parsed.signature.signature, key)
                    }
                    verdict = buildVerdict(ok, key, signer, parsed.signature, parsed.message)
                }
                DataSource.FILE -> {
                    val f = file ?: throw IllegalArgumentException("Выбери файл, подпись которого проверяем")
                    require(signatureText.isNotBlank()) { "Вставь подпись или загрузи файл .sig" }
                    val sig = SignatureArmor.parseSignature(signatureText)
                    val (key, signer) = resolveKey(sig.keyFingerprint)
                    val ok = withContext(Dispatchers.IO) {
                        val input = app.contentResolver.openInputStream(f.uri) ?: throw IllegalStateException("Не удалось открыть файл")
                        input.buffered().use { Signatures.verify(it, sig.signature, key) }
                    }
                    val note = if (sig.fileName != null && sig.fileName != f.name) "Подпись сделана для файла «${sig.fileName}»" else null
                    verdict = buildVerdict(ok, key, signer, sig, null, note)
                }
            }
        }
    }

    /** Ключ проверки: вручную указанный, иначе — найденный по отпечатку из подписи. */
    private suspend fun resolveKey(fingerprint: String?): Pair<PublicKey, String?> {
        verifier.publicKey?.let { return it to verifier.displayName }
        val known = keys.findByFingerprint(fingerprint)
            ?: throw IllegalArgumentException(
                "Ключ подписанта ${fingerprint ?: ""} не найден среди контактов. Добавь его в контакты или вставь вручную."
            )
        return known.publicKey to known.title
    }

    private fun buildVerdict(
        ok: Boolean, key: PublicKey, signer: String?, sig: SignatureArmor.ParsedSignature, message: String?, extra: String? = null
    ): VerifyVerdict {
        val fp = KeyCodec.fingerprint(key)
        val mismatch = sig.keyFingerprint != null && sig.keyFingerprint.replace(" ", "") != fp.replace(" ", "")
        val note = listOfNotNull(
            extra,
            if (mismatch) "В подписи указан другой ключ (${sig.keyFingerprint})" else null
        ).joinToString("\n").ifBlank { null }
        return VerifyVerdict(ok, signer, fp, sig.algorithm?.label, message, note)
    }

    fun reset() {
        signedOutput = ""; signatureFile = null; verdict = null; error = null
    }
}
