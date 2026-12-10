package com.pendock.storage

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.MultiProcessDataStoreFactory
import androidx.datastore.core.Serializer
import com.pendock.core.profile.ProfileFile
import com.pendock.core.profile.ProfileJson
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.CharacterCodingException
import kotlinx.coroutines.flow.Flow

class ProfilesStore private constructor(context: Context) {
    private val appVersion = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
    private val store = MultiProcessDataStoreFactory.create(
        serializer = object : Serializer<ProfileFile> {
            override val defaultValue = ProfileJson.empty(appVersion)

            override suspend fun readFrom(input: InputStream): ProfileFile = try {
                ProfileJson.read(input)
            } catch (failure: IllegalArgumentException) {
                throw CorruptionException("Invalid profile data", failure)
            } catch (failure: CharacterCodingException) {
                throw CorruptionException("Invalid profile encoding", failure)
            }

            override suspend fun writeTo(t: ProfileFile, output: OutputStream) {
                output.write(ProfileJson.encode(t))
            }
        },
        produceFile = { context.filesDir.resolve("profiles.json") },
    )

    val data: Flow<ProfileFile> get() = store.data

    suspend fun update(transform: (ProfileFile) -> ProfileFile): ProfileFile =
        store.updateData { current -> transform(current).copy(appVersion = appVersion) }

    companion object {
        @Volatile private var instance: ProfilesStore? = null

        fun get(context: Context): ProfilesStore =
            instance ?: synchronized(this) {
                instance ?: ProfilesStore(context.applicationContext).also { instance = it }
            }
    }
}
