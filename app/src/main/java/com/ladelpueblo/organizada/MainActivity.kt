package com.ladelpueblo.organizada

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.activity.viewModels
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ladelpueblo.organizada.data.google.PendingIntentScreen
import com.ladelpueblo.organizada.ui.WelcomeScreen
import com.ladelpueblo.organizada.ui.entry.EntryScreen
import com.ladelpueblo.organizada.ui.entry.EntryViewModel
import com.ladelpueblo.organizada.ui.entry.Split
import com.ladelpueblo.organizada.ui.entry.SplitScreen
import com.ladelpueblo.organizada.ui.entry.toSplitForm
import com.ladelpueblo.organizada.ui.home.CategoryScreen
import com.ladelpueblo.organizada.ui.home.HomeLists
import com.ladelpueblo.organizada.ui.home.HomeScreen
import com.ladelpueblo.organizada.ui.home.HomeViewModel
import com.ladelpueblo.organizada.ui.signin.SignInState
import com.ladelpueblo.organizada.ui.signin.SignInViewModel
import com.ladelpueblo.organizada.ui.statement.ImportState
import com.ladelpueblo.organizada.ui.statement.StatementScreen
import com.ladelpueblo.organizada.ui.statement.StatementViewModel
import com.ladelpueblo.organizada.ui.theme.OrganizadaTheme
import java.time.LocalDate
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val signIn: SignInViewModel by viewModels { SignInViewModel.Factory }
    private val entry: EntryViewModel by viewModels { EntryViewModel.Factory }
    private val statement: StatementViewModel by viewModels { StatementViewModel.Factory }
    private val home: HomeViewModel by viewModels { HomeViewModel.Factory }

    // The app may stay open in the background overnight.
    private var today by mutableStateOf(LocalDate.now())

    private val consent = registerForActivityResult(StartIntentSenderForResult()) {
        signIn.onConsentResult(it.data)
    }

    private val statementPicker = registerForActivityResult(OpenDocument()) { uri ->
        uri?.let(statement::open)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        openConsentScreens()
        setContent {
            val state by signIn.state.collectAsState()
            val sync by signIn.sync.collectAsState()
            val importing by statement.state.collectAsState()
            val pickStatement = { statementPicker.launch(arrayOf("application/pdf")) }
            OrganizadaTheme {
                val catalog by entry.catalog.collectAsState()
                val list by home.list.collectAsState()
                val selection by home.selection.collectAsState()
                val month by home.month.collectAsState()
                val toReview by home.toReview.collectAsState()
                val lists = HomeLists(
                    rememberLazyListState(), rememberLazyListState(), rememberLazyListState(), rememberLazyListState(),
                )
                val account = state
                val loaded = catalog
                val openCategory = selection.openCategory
                when {
                    account !is SignInState.SignedIn -> WelcomeScreen(account, onSignIn = signIn::signIn)
                    entry.isOpen && loaded != null -> {
                        val current = entry.entry(loaded)
                        val split = entry.split?.let { Split(it, current) }
                        if (split != null) {
                            SplitScreen(
                                split = split,
                                result = entry.result,
                                onChange = entry::changeSplit,
                                onSave = { entry.save(split) },
                                onResultHandled = entry::resultHandled,
                                onClose = { entry.changeSplit(null) },
                            )
                        } else {
                            EntryScreen(
                                entry = current,
                                result = entry.result,
                                onChange = entry::change,
                                onSave = { addAnother -> entry.save(current, addAnother) },
                                onSplit = { entry.changeSplit(current.toSplitForm()) },
                                onDelete = entry::delete,
                                onResultHandled = entry::resultHandled,
                                onClose = entry::close,
                            )
                        }
                    }
                    importing != ImportState.Closed -> StatementScreen(
                        state = importing,
                        saveFailed = statement.saveFailed,
                        onChooseCard = statement::chooseCard,
                        onAnswer = statement::answer,
                        onSave = statement::save,
                        onPickAnother = pickStatement,
                        onClose = statement::close,
                    )
                    openCategory != null -> CategoryScreen(
                        name = openCategory,
                        month = month,
                        today = today,
                        listState = lists.category,
                        failed = home.budgetFailed,
                        onChangeBudget = home::changeBudget,
                        onAdd = { entry.open() },
                        onEdit = { entry.open(it) },
                        onClose = { home.select { it.copy(openCategory = null) } },
                    )
                    else -> HomeScreen(
                        account = account,
                        sync = sync,
                        list = list,
                        selection = selection,
                        month = month,
                        toReview = toReview,
                        today = today,
                        lists = lists,
                        onSelect = home::select,
                        onAdd = { entry.open() },
                        onEdit = { entry.open(it) },
                        onImport = pickStatement,
                        onSignIn = signIn::signIn,
                        onSignOut = {
                            home.reset()
                            signIn.signOut()
                        },
                        onSync = signIn::syncNow,
                        onStartOver = signIn::startOver,
                    )
                }
            }
        }
    }

    // Also when coming back from the spreadsheet (Y7).
    override fun onStart() {
        super.onStart()
        today = LocalDate.now()
        home.dayChanged(today)
        signIn.syncNow()
    }

    // Only while visible: Android may block a screen opened from the background.
    private fun openConsentScreens() = lifecycleScope.launch {
        repeatOnLifecycle(Lifecycle.State.STARTED) {
            signIn.consentScreens.collect { screen ->
                if (screen is PendingIntentScreen) {
                    consent.launch(IntentSenderRequest.Builder(screen.pendingIntent.intentSender).build())
                }
            }
        }
    }
}
