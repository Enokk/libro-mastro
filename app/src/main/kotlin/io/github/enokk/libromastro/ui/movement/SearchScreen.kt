package io.github.enokk.libromastro.ui.movement

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.enokk.libromastro.R
import io.github.enokk.libromastro.movement.MovementItem
import io.github.enokk.libromastro.movement.MovementRepository
import io.github.enokk.libromastro.movement.matches
import io.github.enokk.libromastro.movement.searchWords
import io.github.enokk.libromastro.settings.Settings
import io.github.enokk.libromastro.ui.common.clearTextButton
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/** Ciò che mostra SCH-RIC-01 sotto il campo: [found] è null finché il testo scritto ha meno di due caratteri. */
data class SearchState(val found: List<MovementItem>?)

/**
 * SCH-RIC-01 — Ricerca. Il testo scritto vive con la schermata: resta mentre si apre un movimento
 * e si torna, e sparisce quando la ricerca viene chiusa (RB-RIC-07).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModel(
    movementRepository: MovementRepository,
    settings: Settings,
    today: StateFlow<LocalDate>,
) : ViewModel() {
    private val text = MutableStateFlow("")
    val query: StateFlow<String> = text

    fun onQueryChange(value: String) {
        text.value = value
    }

    // Tutti i movimenti si leggono una volta sola e poi si filtrano a ogni carattere, senza tornare
    // alla base dati (RQ-05); l'elenco si rilegge da solo quando un movimento cambia.
    private val entries = combine(today, settings.monthStartDay) { day, startDay -> day to startDay }
        .flatMapLatest { (day, startDay) -> movementRepository.searchEntries(day, startDay) }

    /** null finché i movimenti non sono stati letti. */
    val state: StateFlow<SearchState?> = combine(entries, text) { entries, text ->
        val words = searchWords(text)
        SearchState(found = words?.let { wanted -> entries.filter { it.matches(wanted) }.map { it.item } })
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** SCH-RIC-01 — Ricerca tra i movimenti di tutti i portafogli. */
@Composable
fun SearchScreen(
    query: String,
    state: SearchState?,
    onQueryChange: (String) -> Unit,
    onOpenMovement: (Long) -> Unit,
    onBack: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    // La tastiera si apre entrando; tornando da un movimento resta chiusa, per lasciare spazio all'elenco.
    var focused by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!focused) {
            focus.requestFocus()
            focused = true
        }
    }
    val listState = rememberLazyListState()
    // Cambiando il testo l'elenco riparte dall'inizio.
    var listedQuery by rememberSaveable { mutableStateOf(query) }
    LaunchedEffect(query) {
        if (query != listedQuery) {
            listedQuery = query
            listState.scrollToItem(0)
        }
    }

    Scaffold(
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(
                    modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.indietro))
                    }
                    TextField(
                        value = query,
                        onValueChange = onQueryChange,
                        placeholder = { Text(stringResource(R.string.ricerca_campo)) },
                        // RB-GEN-04: svuotare riporta la ricerca allo stato iniziale, con la tastiera aperta.
                        trailingIcon = clearTextButton(R.string.ricerca_campo_nome, query.isNotEmpty()) {
                            onQueryChange("")
                            focus.requestFocus()
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier.weight(1f).focusRequester(focus),
                    )
                }
            }
        },
    ) { padding ->
        val found = state?.found
        when {
            state == null -> Unit
            found == null -> Message(stringResource(R.string.ricerca_scrivi), Modifier.padding(padding))
            found.isEmpty() -> Message(stringResource(R.string.ricerca_nessuno), Modifier.padding(padding))
            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(padding).imePadding(),
            ) {
                item(key = "conteggio", contentType = "conteggio") {
                    Text(
                        pluralStringResource(R.plurals.ricerca_trovati, found.size, found.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
                items(found, key = { it.id }, contentType = { "movimento" }) { movement ->
                    // RB-RIC-06: la riga della vista Totale, con la data completa di anno.
                    MovementRowItem(movement, RowStyle.TOTAL_BADGE, onClick = { onOpenMovement(movement.id) }, withYear = true)
                    HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
private fun Message(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp),
    )
}
