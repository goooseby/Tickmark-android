package io.github.goooseby.tickmark.app

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import io.github.goooseby.tickmark.data.*
import io.github.goooseby.tickmark.data.report.Records
import io.github.goooseby.tickmark.ui.Tickmark
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class TickViewModel(val repo: TickRepository) : ViewModel() {
    val records = repo.records.map<Records, Records?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    private val _manualRefresh = MutableStateFlow(false)
    val manualRefresh = _manualRefresh.asStateFlow()

    fun sync(automatic: Boolean = false) {
        if (!automatic && !_manualRefresh.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                records.filterNotNull().first()
                repo.sync(automatic)
            } finally {
                if (!automatic) _manualRefresh.value = false
            }
        }
    }
}
class MainActivity : ComponentActivity() {
    private val reportEntry = MutableStateFlow<ReportEntry?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = (application as TickmarkApp).repository
        // Restored navigation already contains the user's route after leaving the widget entry.
        if(savedInstanceState==null) reportEntry.value=intent.reportEntry()
        setContent {
            val entry by reportEntry.collectAsStateWithLifecycle()
            Tickmark(repo,entry) { reportEntry.value=null }
        }
    }
    override fun onNewIntent(intent:Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        reportEntry.value=intent.reportEntry()
    }
}
