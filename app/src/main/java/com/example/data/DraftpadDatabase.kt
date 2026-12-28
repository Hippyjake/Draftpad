package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        NoteEntity::class,
        WikiLinkEntity::class,
        NoteTagEntity::class,
        NoteFtsEntity::class,
        CustomTemplateEntity::class,
        NoteTaskEntity::class,
        SyncStateEntity::class,
        SyncTombstoneEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
abstract class DraftpadDatabase : RoomDatabase() {
    abstract fun dao(): DraftpadDao

    companion object {
        @Volatile
        private var INSTANCE: DraftpadDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE VIRTUAL TABLE IF NOT EXISTS `notes_fts` USING FTS4(" +
                        "`noteId` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`body` TEXT NOT NULL, " +
                        "`collection` TEXT NOT NULL, " +
                        "`tags` TEXT NOT NULL" +
                        ")"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `note_templates` (" +
                        "`id` TEXT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`description` TEXT NOT NULL, " +
                        "`defaultTitle` TEXT NOT NULL, " +
                        "`collection` TEXT NOT NULL, " +
                        "`content` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`)" +
                        ")"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_note_templates_updatedAt` ON `note_templates` (`updatedAt`)"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `taskTotal` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `taskDone` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `note_tasks` (" +
                        "`id` TEXT NOT NULL, " +
                        "`noteId` TEXT NOT NULL, " +
                        "`lineIndex` INTEGER NOT NULL, " +
                        "`text` TEXT NOT NULL, " +
                        "`isDone` INTEGER NOT NULL, " +
                        "`indentLevel` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`noteId`) REFERENCES `notes`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE" +
                        ")"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_note_tasks_noteId` ON `note_tasks` (`noteId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_note_tasks_isDone` ON `note_tasks` (`isDone`)"
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `syncId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `isConflictCopy` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `notes` SET `syncId` = `id` WHERE `syncId` = ''")

                db.execSQL("ALTER TABLE `note_templates` ADD COLUMN `syncId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `note_templates` ADD COLUMN `isConflictCopy` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `note_templates` SET `syncId` = `id` WHERE `syncId` = ''")

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sync_state` (" +
                        "`target` TEXT NOT NULL, " +
                        "`entityType` TEXT NOT NULL, " +
                        "`syncId` TEXT NOT NULL, " +
                        "`lastSyncedHash` TEXT NOT NULL, " +
                        "`lastSyncedAt` INTEGER NOT NULL, " +
                        "`remotePath` TEXT NOT NULL, " +
                        "PRIMARY KEY(`target`, `entityType`, `syncId`)" +
                        ")"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sync_tombstones` (" +
                        "`entityType` TEXT NOT NULL, " +
                        "`syncId` TEXT NOT NULL, " +
                        "`deletedAt` INTEGER NOT NULL, " +
                        "`extraKey` TEXT NOT NULL, " +
                        "PRIMARY KEY(`entityType`, `syncId`)" +
                        ")"
                )
            }
        }

        fun getInstance(context: Context): DraftpadDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DraftpadDatabase::class.java,
                    "draftpad.db",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

