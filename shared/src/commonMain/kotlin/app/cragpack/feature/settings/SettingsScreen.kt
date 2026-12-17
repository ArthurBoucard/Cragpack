package app.cragpack.feature.settings

import app.cragpack.feature.rememberShareFile
import app.cragpack.feature.text
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalUriHandler
import app.cragpack.domain.invite.SITE
import app.cragpack.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.pluralStringResource
import app.cragpack.domain.settings.Language
import app.cragpack.designsystem.component.StatusTag
import app.cragpack.designsystem.component.ErrorRow
import kotlinx.coroutines.CancellationException
import app.cragpack.designsystem.component.CtButtonStyle
import app.cragpack.designsystem.component.CtButtonSize
import app.cragpack.designsystem.component.CtButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.cragpack.designsystem.component.CtConfirmDialog
import app.cragpack.feature.account.AccountPromptSheet
import app.cragpack.feature.explainFailure
import app.cragpack.feature.account.AccountReason
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.cragpack.data.AppGraph
import app.cragpack.designsystem.component.Avatar
import app.cragpack.designsystem.component.AvatarSize
import app.cragpack.designsystem.component.CtIcon
import app.cragpack.designsystem.component.CtIconButton
import app.cragpack.designsystem.component.CtScreen
import app.cragpack.designsystem.component.CtSegmented
import app.cragpack.designsystem.component.CtSwitchRow
import app.cragpack.designsystem.component.CtText
import app.cragpack.designsystem.component.ListRow
import app.cragpack.designsystem.component.SectionHeader
import app.cragpack.designsystem.component.TopBar
import app.cragpack.designsystem.icon.LucideIcon
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.tokens.SizeTokens
import app.cragpack.domain.grade.GradeDisplay
import app.cragpack.domain.grade.GradeScale
import app.cragpack.domain.settings.Theme
import app.cragpack.domain.settings.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val graph: AppGraph) : ViewModel() {
    val settings = graph.settings.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), graph.settings.current())
    val storageBytes = graph.settings.observeStorageBytes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)
    val account = graph.account.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val accountsAvailable = graph.account.available
    val unsynced = graph.sync.observe().map { it.pending }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun setGradeDisplay(value: GradeDisplay) = write { graph.settings.setGradeDisplay(value) }
    fun setTheme(value: Theme) = write { graph.settings.setTheme(value) }
    fun setLanguage(value: Language) = write { graph.settings.setLanguage(value) }
    fun setWifiOnly(value: Boolean) = write { graph.settings.setWifiOnly(value) }
    fun signOut() = viewModelScope.launch { graph.account.signOut() }

    var deleteError by mutableStateOf<String?>(null)

    fun deleteAccount() = viewModelScope.launch {
        deleteError = try {
            graph.account.deleteAccount()
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            explainFailure(e, Res.string.error_action_delete_account)
        }
    }

    var exportError by mutableStateOf<String?>(null)

    /** Builds the export off the main thread and hands it to the share menu ([share]: rememberShareFile). */
    fun exportData(share: suspend (String, String, ByteArray) -> Unit) = viewModelScope.launch {
        exportError = try {
            val (name, bytes) = withContext(Dispatchers.IO) { graph.exportFile() }
            share(name, "application/json", bytes)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            text(Res.string.share_failed)
        }
    }

    private fun write(block: () -> Unit) = viewModelScope.launch(Dispatchers.IO) { block() }
}

/** Each discipline's display choices (D7): null shows grades as entered. */
private val boulderScales = listOf(null, GradeScale.Font, GradeScale.V)
private val routeScales = listOf(null, GradeScale.French, GradeScale.YDS)
@Composable
private fun labels(scales: List<GradeScale?>) = scales.map {
    when (it) {
        null -> stringResource(Res.string.as_entered)
        GradeScale.French -> stringResource(Res.string.scale_french)
        else -> it.name
    }
}

/**
 * Settings (27). Without an account the account row reads "Create account" and opens the account prompt (design gap, decided).
 * Storage opens the per-trip list of files on this phone.
 */
@Composable
fun SettingsScreen(vm: SettingsViewModel, onBack: () -> Unit, onCreateAccount: () -> Unit, onStorage: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val storage by vm.storageBytes.collectAsStateWithLifecycle()
    val account by vm.account.collectAsStateWithLifecycle()
    val unsynced by vm.unsynced.collectAsStateWithLifecycle()
    var prompt by rememberSaveable { mutableStateOf(false) }
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    CtScreen(
        overlay = {
            AccountPromptSheet(AccountReason.Sync.takeIf { prompt }, onDismiss = { prompt = false }, onEmail = { prompt = false; onCreateAccount() })
            CtConfirmDialog(
                visible = confirmSignOut,
                title = stringResource(Res.string.sign_out_q),
                text = (if (unsynced == 0) "" else pluralStringResource(Res.plurals.unsynced_lost, unsynced, unsynced) + " ") +
                    stringResource(Res.string.sign_out_text),
                confirmLabel = stringResource(Res.string.sign_out),
                onConfirm = { confirmSignOut = false; vm.signOut() },
                onDismiss = { confirmSignOut = false },
            )
            CtConfirmDialog(
                visible = confirmDelete,
                title = stringResource(Res.string.delete_account_q),
                text = stringResource(Res.string.delete_account_text),
                confirmLabel = stringResource(Res.string.delete),
                onConfirm = { confirmDelete = false; vm.deleteAccount() },
                onDismiss = { confirmDelete = false },
            )
        },
    ) { bottom ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = SizeTokens.edge).padding(bottom),
            verticalArrangement = Arrangement.spacedBy(SizeTokens.gap),
        ) {
            TopBar(
                leading = { CtIconButton(LucideIcon.ChevronLeft, stringResource(Res.string.back), onBack) },
                center = { CtText(stringResource(Res.string.settings), style = CragpackTheme.type.title) },
            )
            val signedIn = account
            if (signedIn != null) {
                ListRow(
                    signedIn.name.ifBlank { signedIn.email },
                    Modifier.padding(top = 8.dp),
                    meta = signedIn.email,
                    leading = { Avatar(signedIn.name, 1, size = AvatarSize.Xl) },
                    trailing = { StatusTag(if (signedIn.provider == "email") stringResource(Res.string.field_email) else signedIn.provider.replaceFirstChar { it.uppercase() }) },
                )
            } else {
                ListRow(
                    stringResource(Res.string.create_account),
                    Modifier.padding(top = 8.dp),
                    meta = stringResource(Res.string.trips_stay_here),
                    onClick = { prompt = true }.takeIf { vm.accountsAvailable },
                    leading = { Avatar("", 1, size = AvatarSize.Xl) },
                    trailing = if (vm.accountsAvailable) {
                        { CtIcon(LucideIcon.ChevronRight, null, Modifier.padding(end = 10.dp), tint = CragpackTheme.colors.ink2) }
                    } else null,
                )
            }
            Section(stringResource(Res.string.boulder_grades))
            val grades = settings.gradeDisplay
            CtSegmented(labels(boulderScales), boulderScales.indexOf(grades.boulders), { vm.setGradeDisplay(grades.copy(boulders = boulderScales[it])) })
            Section(stringResource(Res.string.route_grades))
            CtSegmented(labels(routeScales), routeScales.indexOf(grades.routes), { vm.setGradeDisplay(grades.copy(routes = routeScales[it])) })
            Section(stringResource(Res.string.theme))
            CtSegmented(
                listOf(Res.string.theme_auto, Res.string.theme_dark, Res.string.theme_sunlight).map { stringResource(it) },
                settings.theme.ordinal,
                { vm.setTheme(Theme.entries[it]) },
            )
            Section(stringResource(Res.string.language))
            // Each language in its own words, so it can be found from any of them.
            CtSegmented(listOf(stringResource(Res.string.language_auto), "English", "Français"), settings.language.ordinal, { vm.setLanguage(Language.entries[it]) })
            Section(stringResource(Res.string.offline))
            CtSwitchRow(stringResource(Res.string.wifi_only), settings.wifiOnly, vm::setWifiOnly)
            ListRow(
                stringResource(Res.string.storage),
                onClick = onStorage,
                leading = {
                    Box(Modifier.size(SizeTokens.tapSm), contentAlignment = Alignment.Center) { CtIcon(LucideIcon.HardDrive, null) }
                },
                trailing = { CtText(formatBytes(storage), Modifier.padding(end = 10.dp), color = CragpackTheme.colors.ink2) },
            )
            Section(stringResource(Res.string.your_data))
            val browser = LocalUriHandler.current
            val privacyPage = "$SITE/${stringResource(Res.string.privacy_page)}"
            ListRow(
                stringResource(Res.string.privacy_terms),
                onClick = { browser.openUri(privacyPage) },
                leading = {
                    Box(Modifier.size(SizeTokens.tapSm), contentAlignment = Alignment.Center) { CtIcon(LucideIcon.ShieldCheck, null) }
                },
                trailing = { CtIcon(LucideIcon.ChevronRight, null, Modifier.padding(end = 10.dp), tint = CragpackTheme.colors.ink2) },
            )
            val share = rememberShareFile()
            ListRow(
                stringResource(Res.string.export_data),
                meta = stringResource(Res.string.export_data_meta),
                onClick = { vm.exportData(share) },
                leading = {
                    Box(Modifier.size(SizeTokens.tapSm), contentAlignment = Alignment.Center) { CtIcon(LucideIcon.FileText, null) }
                },
                trailing = { CtIcon(LucideIcon.Share, null, Modifier.padding(end = 10.dp), tint = CragpackTheme.colors.ink2) },
            )
            vm.exportError?.let { ErrorRow(it) }
            if (account != null) {
                CtButton(
                    stringResource(Res.string.sign_out), { confirmSignOut = true }, Modifier.padding(top = 12.dp),
                    style = CtButtonStyle.Ghost, size = CtButtonSize.Wide, icon = LucideIcon.LogOut,
                )
                CtButton(stringResource(Res.string.delete_account), { confirmDelete = true }, style = CtButtonStyle.Danger, size = CtButtonSize.Wide, icon = LucideIcon.Trash2)
                vm.deleteError?.let { ErrorRow(it) }
            }
        }
    }
}

@Composable
private fun Section(text: String) = SectionHeader(text, Modifier.padding(top = 12.dp))
