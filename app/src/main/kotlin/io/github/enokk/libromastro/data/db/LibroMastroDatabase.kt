package io.github.enokk.libromastro.data.db

import android.content.Context
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver

/*
 * Versione 1 dello schema. Ogni cambio successivo richiede una migrazione scritta a mano
 * e provata (RQ-06: un aggiornamento dell'app non deve mai far perdere i dati); lo schema
 * di ogni versione è salvato in app/schemas.
 */
@Database(
    entities = [WalletEntity::class, CategoryEntity::class, MovementEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class LibroMastroDatabase : RoomDatabase() {
    abstract fun walletDao(): WalletDao
    abstract fun categoryDao(): CategoryDao
    abstract fun movementDao(): MovementDao

    companion object {
        private const val FILE_NAME = "libro-mastro.db"

        fun open(context: Context): LibroMastroDatabase =
            Room.databaseBuilder<LibroMastroDatabase>(context.applicationContext, FILE_NAME)
                .setDriver(AndroidSQLiteDriver())
                // Ogni salvataggio va su disco subito (vedi CLAUDE.md, registro decisioni).
                .setJournalMode(JournalMode.TRUNCATE)
                .build()

        /** Base dati in memoria, per i test. */
        fun inMemory(context: Context): LibroMastroDatabase =
            Room.inMemoryDatabaseBuilder<LibroMastroDatabase>(context.applicationContext)
                .setDriver(AndroidSQLiteDriver())
                .build()
    }
}
