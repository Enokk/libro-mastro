package io.github.enokk.libromastro

import android.app.Application
import android.content.Context
import io.github.enokk.libromastro.category.CategoryRepository
import io.github.enokk.libromastro.data.db.LibroMastroDatabase
import io.github.enokk.libromastro.movement.MovementRepository
import io.github.enokk.libromastro.settings.DataStoreSettings
import io.github.enokk.libromastro.settings.Settings
import io.github.enokk.libromastro.wallet.WalletRepository

/** Dipendenze dell'app, create a mano e una volta sola (CLAUDE.md §5.2: niente Hilt finché non serve). */
class AppContainer(context: Context) {
    private val database: LibroMastroDatabase by lazy { LibroMastroDatabase.open(context) }
    val walletRepository: WalletRepository by lazy { WalletRepository(database) }
    val categoryRepository: CategoryRepository by lazy { CategoryRepository(database) }
    val movementRepository: MovementRepository by lazy { MovementRepository(database) }
    val settings: Settings by lazy { DataStoreSettings(context) }
}

class LibroMastroApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
