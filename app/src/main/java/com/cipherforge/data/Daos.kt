package com.cipherforge.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {
    @Insert
    suspend fun insert(note: NoteEntity): Long

    @Update
    suspend fun update(note: NoteEntity)

    @Update
    suspend fun updateAll(notes: List<NoteEntity>)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM notes ORDER BY id DESC")
    fun observeAll(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes ORDER BY id DESC")
    suspend fun getAll(): List<NoteEntity>

    @Query("SELECT COUNT(*) FROM notes")
    suspend fun count(): Int
}

@Dao
interface VaultMetaDao {
    @Query("SELECT * FROM vault_meta WHERE id = 0 LIMIT 1")
    suspend fun get(): VaultMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(meta: VaultMetaEntity)
}

@Dao
interface KeyPairDao {
    @Insert
    suspend fun insert(entity: KeyPairEntity): Long

    @Query("SELECT * FROM key_pairs ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<KeyPairEntity>>

    @Query("SELECT * FROM key_pairs WHERE id = :id")
    suspend fun get(id: Long): KeyPairEntity?

    @Query("SELECT * FROM key_pairs")
    suspend fun getAll(): List<KeyPairEntity>

    @Query("UPDATE key_pairs SET label = :label WHERE id = :id")
    suspend fun rename(id: Long, label: String)

    @Query("DELETE FROM key_pairs WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ContactDao {
    @Insert
    suspend fun insert(entity: ContactEntity): Long

    @Query("SELECT * FROM contacts ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts")
    suspend fun getAll(): List<ContactEntity>

    @Query("SELECT * FROM contacts WHERE fingerprint = :fingerprint LIMIT 1")
    suspend fun findByFingerprint(fingerprint: String): ContactEntity?

    @Query("DELETE FROM contacts WHERE id = :id")
    suspend fun delete(id: Long)
}
