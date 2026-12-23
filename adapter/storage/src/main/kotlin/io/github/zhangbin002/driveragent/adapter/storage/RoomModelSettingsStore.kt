package io.github.zhangbin002.driveragent.adapter.storage

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import io.github.zhangbin002.driveragent.domain.chat.ModelProfile
import io.github.zhangbin002.driveragent.ports.storage.ModelSettingsStore
import io.github.zhangbin002.driveragent.ports.storage.SavedModelSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class RoomModelSettingsStore(private val dao: ModelSettingsDao) : ModelSettingsStore {
    override suspend fun load(): SavedModelSettings? = withContext(Dispatchers.IO) {
        dao.load()?.let { row ->
            val profile = ModelProfile(row.profile.baseUrl, row.profile.model, row.profile.contextWindow)
            SavedModelSettings(profile, ModelCredentials.decrypt(row.credential))
        }
    }

    override suspend fun save(settings: SavedModelSettings) = withContext(Dispatchers.IO) {
        val profile = settings.profile
        val columns = ModelProfileColumns(profile.baseUrl, profile.model, profile.contextWindow)
        dao.save(ModelSettingsRow(columns, ModelCredentials.encrypt(settings.apiKey)))
    }
}

@Dao
internal interface ModelSettingsDao {
    @Query("SELECT * FROM model_settings WHERE id = 1")
    fun load(): ModelSettingsRow?

    @Upsert
    fun save(row: ModelSettingsRow)
}

@Entity(tableName = "model_settings")
internal data class ModelSettingsRow(
    @Embedded val profile: ModelProfileColumns,
    @Embedded(prefix = "credential_") val credential: EncryptedModelCredential,
    @PrimaryKey val id: Int = 1,
)

internal data class ModelProfileColumns(
    @ColumnInfo(name = "base_url") val baseUrl: String,
    val model: String,
    @ColumnInfo(name = "context_window") val contextWindow: Int,
)

internal class EncryptedModelCredential(val iv: ByteArray, val ciphertext: ByteArray)

private object ModelCredentials {
    private const val PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "driver-agent-model-credentials-v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val KEY_SIZE_BITS = 256
    private const val TAG_SIZE_BITS = 128

    fun encrypt(value: String): EncryptedModelCredential {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        return EncryptedModelCredential(cipher.iv, cipher.doFinal(value.toByteArray(Charsets.UTF_8)))
    }

    fun decrypt(credential: EncryptedModelCredential): String {
        val key = checkNotNull(storedKey()) { "Model credential key is unavailable" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_SIZE_BITS, credential.iv))
        return cipher.doFinal(credential.ciphertext).toString(Charsets.UTF_8)
    }

    @Synchronized
    private fun getOrCreateKey(): SecretKey = storedKey()
        ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
            .apply { init(keySpec()) }
            .generateKey()

    private fun storedKey(): SecretKey? = KeyStore.getInstance(PROVIDER).run {
        load(null)
        getKey(KEY_ALIAS, null) as SecretKey?
    }

    private fun keySpec(): KeyGenParameterSpec = KeyGenParameterSpec.Builder(
        KEY_ALIAS,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
    ).setKeySize(KEY_SIZE_BITS)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .build()
}
