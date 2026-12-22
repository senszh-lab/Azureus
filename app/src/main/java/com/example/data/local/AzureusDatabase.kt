package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        ScannedFolderEntity::class,
        EqPresetEntity::class,
        RepositoryEntity::class,
        RegistryExtensionEntity::class,
        InstalledExtensionEntity::class,
        ExtensionPermissionEntity::class,
        ExtensionStorageEntity::class,
        ExtensionDownloadEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
abstract class AzureusDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun scannedFolderDao(): ScannedFolderDao
    abstract fun eqPresetDao(): EqPresetDao
    abstract fun repositoryDao(): RepositoryDao
    abstract fun installedExtensionDao(): InstalledExtensionDao
    abstract fun extensionDownloadDao(): ExtensionDownloadDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN channelCount INTEGER")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN replayGainTrackDb REAL")
                db.execSQL("ALTER TABLE tracks ADD COLUMN replayGainAlbumDb REAL")
                db.execSQL("ALTER TABLE tracks ADD COLUMN replayGainTrackPeak REAL")
                db.execSQL("ALTER TABLE tracks ADD COLUMN replayGainAlbumPeak REAL")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS eq_presets (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        category TEXT NOT NULL,
                        mode TEXT NOT NULL,
                        preampDb REAL NOT NULL,
                        graphicBandsJson TEXT NOT NULL,
                        parametricFiltersJson TEXT NOT NULL,
                        sourceFormat TEXT,
                        sourceApp TEXT,
                        originalBandCount INTEGER NOT NULL,
                        originalConfigRaw TEXT,
                        warningsJson TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_eq_presets_category ON eq_presets (category)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_eq_presets_name ON eq_presets (name)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS repositories (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        registryUrl TEXT NOT NULL,
                        sourceUrl TEXT,
                        isOfficial INTEGER NOT NULL,
                        enabled INTEGER NOT NULL,
                        schemaVersion INTEGER,
                        lastSyncedAtMs INTEGER,
                        lastUpdatedLabel TEXT,
                        lastError TEXT,
                        cachedJson TEXT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS registry_extensions (
                        repositoryId TEXT NOT NULL,
                        extensionId TEXT NOT NULL,
                        name TEXT NOT NULL,
                        displayName TEXT NOT NULL,
                        version TEXT NOT NULL,
                        description TEXT NOT NULL,
                        author TEXT,
                        downloadUrl TEXT NOT NULL,
                        sha256 TEXT NOT NULL,
                        category TEXT NOT NULL,
                        tagsJson TEXT NOT NULL,
                        iconUrl TEXT,
                        minAppVersion TEXT,
                        updatedAt TEXT,
                        runtime TEXT NOT NULL,
                        downloads INTEGER NOT NULL,
                        PRIMARY KEY(repositoryId, extensionId)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_registry_extensions_repositoryId ON registry_extensions (repositoryId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_registry_extensions_category ON registry_extensions (category)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS installed_extensions (
                        id TEXT NOT NULL PRIMARY KEY,
                        repositoryId TEXT NOT NULL,
                        name TEXT NOT NULL,
                        displayName TEXT NOT NULL,
                        version TEXT NOT NULL,
                        description TEXT NOT NULL,
                        author TEXT,
                        category TEXT NOT NULL,
                        tagsJson TEXT NOT NULL,
                        sha256 TEXT NOT NULL,
                        minAppVersion TEXT,
                        installDir TEXT NOT NULL,
                        iconPath TEXT,
                        manifestJson TEXT NOT NULL,
                        typesJson TEXT NOT NULL,
                        isEnabled INTEGER NOT NULL,
                        includeInSearch INTEGER NOT NULL,
                        priority INTEGER NOT NULL,
                        compatibilityStatus TEXT NOT NULL,
                        compatibilitySummary TEXT NOT NULL,
                        installedAtMs INTEGER NOT NULL,
                        updatedAtMs INTEGER NOT NULL,
                        previousVersion TEXT,
                        previousInstallDir TEXT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_installed_extensions_priority ON installed_extensions (priority)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_installed_extensions_isEnabled ON installed_extensions (isEnabled)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS extension_permissions (
                        extensionId TEXT NOT NULL PRIMARY KEY,
                        allowNetwork INTEGER NOT NULL,
                        allowStorage INTEGER NOT NULL,
                        allowDownloads INTEGER NOT NULL,
                        allowedDomainsJson TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS extension_storage (
                        extensionId TEXT NOT NULL,
                        storageKey TEXT NOT NULL,
                        storageValue TEXT NOT NULL,
                        updatedAtMs INTEGER NOT NULL,
                        PRIMARY KEY(extensionId, storageKey)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_extension_storage_extensionId ON extension_storage (extensionId)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS extension_downloads (
                        id TEXT NOT NULL PRIMARY KEY,
                        providerId TEXT NOT NULL,
                        providerName TEXT NOT NULL,
                        sourceTrackId TEXT NOT NULL,
                        title TEXT NOT NULL,
                        artist TEXT,
                        album TEXT,
                        artworkUrl TEXT,
                        downloadUrl TEXT NOT NULL,
                        expectedSha256 TEXT,
                        expectedCodec TEXT,
                        verifiedCodec TEXT,
                        verifiedLossless INTEGER,
                        status TEXT NOT NULL,
                        bytesDownloaded INTEGER NOT NULL,
                        totalBytes INTEGER NOT NULL,
                        localFilePath TEXT,
                        importedTrackId TEXT,
                        errorMessage TEXT,
                        createdAtMs INTEGER NOT NULL,
                        updatedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_extension_downloads_status ON extension_downloads (status)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_extension_downloads_providerId_sourceTrackId ON extension_downloads (providerId, sourceTrackId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_extension_downloads_createdAtMs ON extension_downloads (createdAtMs)")
            }
        }

        @Volatile
        private var instance: AzureusDatabase? = null

        fun getInstance(context: Context): AzureusDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AzureusDatabase::class.java,
                    "azureus_library.db",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
