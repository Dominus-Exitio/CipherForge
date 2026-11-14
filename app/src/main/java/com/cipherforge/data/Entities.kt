package com.cipherforge.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Заметка хранится в базе уже зашифрованной — plain-текст в SQLite не попадает.
 * С версии 2 шифруется и заголовок (раньше он лежал открытым текстом и выдавал, о чём заметка).
 * Флаг [titleEncrypted] нужен, чтобы при первой разблокировке зашифровать заголовки старых заметок.
 */
@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val encryptedContent: String,
    @ColumnInfo(defaultValue = "0") val titleEncrypted: Boolean = false,
    @ColumnInfo(defaultValue = "0") val createdAt: Long = 0,
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0
)

/**
 * Единственная строка с параметрами хранилища.
 *  - соль PBKDF2 (не секрет: защищает от заранее посчитанных таблиц);
 *  - [iterations] — число итераций, с которым создано хранилище;
 *  - [verifier] — зашифрованная ключом хранилища известная строка. По ней проверяется пароль.
 *    В первой версии проверки не было: при пустом хранилище подходил ЛЮБОЙ пароль,
 *    и новые заметки шифровались «не тем» ключом.
 */
@Entity(tableName = "vault_meta")
data class VaultMetaEntity(
    @PrimaryKey val id: Int = 0,
    val saltBase64: String,
    val verifier: String? = null,
    @ColumnInfo(defaultValue = "210000") val iterations: Int = 210_000
)

/**
 * Собственная пара ключей пользователя (RSA или EC). Публичная часть — открыто,
 * приватная — зашифрована ключом из Android Keystore (аппаратное хранилище телефона):
 * даже скопировав файл базы, достать приватный ключ без этого телефона нельзя.
 */
@Entity(tableName = "key_pairs")
data class KeyPairEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val algorithm: String,
    val publicKey: String,
    val wrappedPrivateKey: String,
    val createdAt: Long
)

/** Публичный ключ собеседника («контакт»). */
@Entity(tableName = "contacts")
data class ContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val algorithm: String,
    val publicKey: String,
    val fingerprint: String,
    val createdAt: Long
)
