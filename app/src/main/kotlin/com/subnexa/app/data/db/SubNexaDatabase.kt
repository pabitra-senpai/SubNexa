package com.subnexa.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration

/** Room stores enums as their ordinal integer. */
class SubNexaConverters {
    @TypeConverter
    fun sourceTypeToInt(value: SourceType): Int = value.ordinal

    @TypeConverter
    fun intToSourceType(value: Int): SourceType =
        SourceType.entries.getOrElse(value) { SourceType.MANUAL }
}

/** Schema version 1. Migrations are appended here as the schema evolves. */
@Database(
    entities = [ProjectEntity::class, CueEntity::class],
    version = 1,
    exportSchema = true
)
@TypeConverters(SubNexaConverters::class)
abstract class SubNexaDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun cueDao(): CueDao

    companion object {
        const val DATABASE_NAME = "subnexa.db"

        /** Applied in order when opening an older database. */
        val ALL_MIGRATIONS: Array<Migration> = emptyArray()
    }
}
