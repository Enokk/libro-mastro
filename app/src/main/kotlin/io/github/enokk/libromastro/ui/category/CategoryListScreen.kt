package io.github.enokk.libromastro.ui.category

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.enokk.libromastro.R
import io.github.enokk.libromastro.category.Category
import io.github.enokk.libromastro.category.CategoryNode
import io.github.enokk.libromastro.data.db.CategoryType
import io.github.enokk.libromastro.ui.common.Avatar

/** SCH-CAT-01 — Gestione categorie: schede Uscite (aperta per prima) ed Entrate. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryListScreen(
    state: CategoryListState?,
    onBack: () -> Unit,
    onNewCategory: (CategoryType) -> Unit,
    onOpenCategory: (Long) -> Unit,
    initialType: CategoryType = CategoryType.EXPENSE,
) {
    var type by rememberSaveable { mutableStateOf(initialType) }
    val nodes = when {
        state == null -> null
        type == CategoryType.EXPENSE -> state.expenses
        else -> state.incomes
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(stringResource(R.string.categorie_titolo)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.indietro))
                        }
                    },
                )
                PrimaryTabRow(selectedTabIndex = if (type == CategoryType.EXPENSE) 0 else 1) {
                    Tab(
                        selected = type == CategoryType.EXPENSE,
                        onClick = { type = CategoryType.EXPENSE },
                        text = { Text(stringResource(R.string.categorie_uscite)) },
                    )
                    Tab(
                        selected = type == CategoryType.INCOME,
                        onClick = { type = CategoryType.INCOME },
                        text = { Text(stringResource(R.string.categorie_entrate)) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (!nodes.isNullOrEmpty()) {
                FloatingActionButton(onClick = { onNewCategory(type) }) {
                    Icon(painterResource(R.drawable.ic_add), stringResource(R.string.categoria_nuova))
                }
            }
        },
    ) { padding ->
        when {
            nodes == null -> Unit // lettura in corso: dura un istante, niente da mostrare
            nodes.isEmpty() -> EmptyCategories(type, { onNewCategory(type) }, Modifier.padding(padding))
            else -> CategoryTree(nodes, onOpenCategory, padding)
        }
    }
}

@Composable
private fun EmptyCategories(type: CategoryType, onNew: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(
                if (type == CategoryType.EXPENSE) R.string.categorie_vuoto_uscita else R.string.categorie_vuoto_entrata,
            ),
            style = MaterialTheme.typography.titleMedium,
        )
        Button(onClick = onNew) { Text(stringResource(R.string.categorie_crea_prima)) }
    }
}

@Composable
private fun CategoryTree(nodes: List<CategoryNode>, onOpenCategory: (Long) -> Unit, padding: PaddingValues) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        // In fondo resta lo spazio per il pulsante "+".
        contentPadding = PaddingValues(
            top = padding.calculateTopPadding() + 8.dp,
            bottom = padding.calculateBottomPadding() + 88.dp,
        ),
    ) {
        nodes.forEach { node ->
            item(key = node.main.id) {
                CategoryRow(node.main, onClick = { onOpenCategory(node.main.id) }, modifier = Modifier.animateItem())
            }
            node.children.forEach { child ->
                item(key = child.id) {
                    CategoryRow(child, onClick = { onOpenCategory(child.id) }, modifier = Modifier.animateItem())
                }
            }
        }
    }
}

/** Una riga dell'elenco; le sottocategorie sono rientrate e un po' più piccole. */
@Composable
private fun CategoryRow(category: Category, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val sub = !category.isMain
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = if (sub) 52.dp else 64.dp)
            .padding(start = if (sub) 56.dp else 16.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(category.name, category.icon, category.colorId, size = if (sub) 32.dp else 40.dp)
        Text(
            text = category.name,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}
