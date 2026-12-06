package io.github.enokk.libromastro.ui.manage

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.enokk.libromastro.R

/**
 * SCH-NAV-01 — Gestione. La voce "Giorno d'inizio del mese" arriva con le intestazioni dei mesi (tappa B7).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageScreen(
    versionName: String,
    onOpenWallets: () -> Unit,
    onOpenCategories: () -> Unit,
    bottomBar: @Composable () -> Unit = {},
) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.gestione_titolo)) }) },
        bottomBar = bottomBar,
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.portafogli_titolo)) },
                modifier = Modifier.clickable(onClick = onOpenWallets),
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.categorie_titolo)) },
                modifier = Modifier.clickable(onClick = onOpenCategories),
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.gestione_versione)) },
                supportingContent = { Text(versionName) },
            )
        }
    }
}
