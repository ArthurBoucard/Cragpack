package app.cragpack.feature.account

import androidx.compose.foundation.layout.fillMaxWidth
import app.cragpack.designsystem.component.CtLinkText
import app.cragpack.domain.invite.SITE
import androidx.compose.ui.text.style.TextAlign
import app.cragpack.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.StringResource
import app.cragpack.feature.text
import app.cragpack.feature.inAppLanguage
import app.cragpack.designsystem.component.ErrorRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import app.cragpack.data.AccountRepository
import app.cragpack.data.AppGraph
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import app.cragpack.feature.explainFailure
import app.cragpack.data.SupabaseException
import app.cragpack.designsystem.component.CtBackHandler
import app.cragpack.designsystem.component.CtBottomSheet
import app.cragpack.designsystem.component.CtButton
import app.cragpack.designsystem.component.CtButtonSize
import app.cragpack.designsystem.component.CtButtonStyle
import app.cragpack.designsystem.component.CtIconButton
import app.cragpack.designsystem.component.CtScreen
import app.cragpack.designsystem.component.CtText
import app.cragpack.designsystem.component.CtTextField
import app.cragpack.designsystem.component.CtaDock
import app.cragpack.designsystem.component.TopBar
import app.cragpack.designsystem.icon.LucideIcon
import app.cragpack.designsystem.theme.CragpackTheme
import app.cragpack.designsystem.tokens.SizeTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Why the account prompt opened: the action it continues once signed in (tech spec §2). */
enum class AccountReason(val title: StringResource) {
    Invite(Res.string.reason_invite),
    Join(Res.string.reason_join),
    Share(Res.string.reason_share),
    Sync(Res.string.reason_sync),
}

/** The account, for the Google button inside sheets and screens (provided by App()). */
val LocalAccount = staticCompositionLocalOf<AccountRepository> { error("App() provides LocalAccount") }

/**
 * Account prompt (13): only before an action that needs others or the cloud (D4). ✕ = Not now.
 * Google signs in right here, then [onSignedIn] (by default the sheet just closes; Join keeps its pending join);
 * email opens Create account.
 * ponytail: Sign in with Apple needs a paid Apple developer account.
 */
@Composable
fun BoxScope.AccountPromptSheet(reason: AccountReason?, onDismiss: () -> Unit, onEmail: () -> Unit, onSignedIn: () -> Unit = onDismiss) {
    CtBottomSheet(reason != null, reason?.title?.let { stringResource(it) }.orEmpty(), onDismiss) {
        CtText(stringResource(Res.string.trips_come_with_you), color = CragpackTheme.colors.ink2)
        val google = rememberGoogleSignIn()
        if (google != null) GoogleButton(google, onSignedIn)
        CtButton(
            stringResource(Res.string.continue_email), onEmail,
            style = if (google != null) CtButtonStyle.Ghost else CtButtonStyle.Solid, size = CtButtonSize.Wide, icon = LucideIcon.Mail,
        )
        val terms = stringResource(Res.string.terms_link)
        val privacy = stringResource(Res.string.privacy_link)
        CtLinkText(
            stringResource(Res.string.accept_terms, terms, privacy),
            listOf(terms to "$SITE/${stringResource(Res.string.terms_page)}", privacy to "$SITE/${stringResource(Res.string.privacy_page)}"),
            Modifier.fillMaxWidth().padding(top = 4.dp),
            textAlign = TextAlign.Center,
        )
    }
}

/** "Continue with Google", where this phone has Google's sign-in (README: Google sign-in). Shows its own errors. */
@Composable
private fun GoogleButton(google: GoogleSignIn, onSignedIn: () -> Unit) {
    val account = LocalAccount.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // ponytail: plain button as in mock 13; Google's brand rules want their "G" logo, check before release.
    CtButton(stringResource(Res.string.continue_google), {
        scope.launch {
            busy = true
            error = null
            error = try {
                google.idToken()?.let { account.signInWithGoogle(it.token, it.nonce); onSignedIn() }
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: GoogleSignInUnavailable) {
                if (e.noAccount) text(Res.string.google_no_account) else text(Res.string.google_broken, e.detail)
            } catch (e: Exception) {
                explainFailure(e, Res.string.error_action_google)
            } finally {
                busy = false
            }
        }
    }, size = CtButtonSize.Wide, enabled = !busy)
    error?.let { ErrorRow(it) }
}

enum class AccountMode(val title: StringResource, val action: StringResource) {
    Create(Res.string.create_account, Res.string.create_account),
    SignIn(Res.string.sign_in, Res.string.sign_in),
    CheckEmail(Res.string.check_your_email, Res.string.sign_in),
}

data class AccountForm(
    val mode: AccountMode = AccountMode.Create,
    val name: String = "",
    val email: String = "",
    val password: String = "",
    val busy: Boolean = false,
    /** What to do next, or what went wrong. */
    val message: String? = null,
    val isError: Boolean = false,
) {
    val canSubmit get() = !busy && email.isNotBlank() && password.isNotEmpty() && (mode != AccountMode.Create || name.isNotBlank())
}

class AccountViewModel(private val graph: AppGraph) : ViewModel() {
    var form by mutableStateOf(AccountForm())

    fun switchMode(mode: AccountMode) {
        form = form.copy(mode = mode, message = null)
    }

    /** True once signed in. */
    suspend fun submit(): Boolean {
        val f = form
        form = f.copy(busy = true, message = null)
        return try {
            val signedIn = when (f.mode) {
                AccountMode.Create -> graph.account.signUp(f.name, f.email, f.password)
                else -> true.also { graph.account.signIn(f.email, f.password) }
            }
            if (!signedIn) form = form.copy(mode = AccountMode.CheckEmail)
            signedIn
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            form = form.copy(message = explain(e), isError = true)
            false
        } finally {
            form = form.copy(busy = false)
        }
    }

    suspend fun resend() {
        form = runCatching { graph.account.resendConfirmation(form.email) }.fold(
            { form.copy(message = text(Res.string.sent_again), isError = false) },
            { form.copy(message = explain(it), isError = true) },
        )
    }

    private suspend fun explain(e: Throwable) = when {
        e is SupabaseException && e.code == "email_not_confirmed" -> text(Res.string.email_not_confirmed, form.email.trim())
        e is SupabaseException -> inAppLanguage(e.message.orEmpty())
        else -> text(Res.string.cant_reach)
    }
}

/**
 * Create account (14), with its two design gaps: "I have an account" (sign in) and, while Supabase waits
 * for the email to be confirmed, a Check your email step that signs in with what was just typed.
 * ponytail: the form lives in memory; if the phone kills the app while you're in your mail app,
 * you come back to an empty form and sign in from "I have an account".
 */
@Composable
fun AccountScreen(vm: AccountViewModel, onBack: () -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val form = vm.form
    val back = { if (form.mode == AccountMode.CheckEmail) vm.switchMode(AccountMode.Create) else onBack() }
    CtBackHandler(onBack = back)
    CtScreen(
        dock = {
            CtaDock(
                stringResource(form.mode.action),
                LucideIcon.ArrowRight,
                enabled = form.canSubmit,
                onClick = { scope.launch { if (vm.submit()) onDone() } },
            )
        },
    ) { bottom ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = SizeTokens.edge),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TopBar(
                leading = { CtIconButton(LucideIcon.ChevronLeft, stringResource(Res.string.back), back) },
                center = { CtText(stringResource(form.mode.title), style = CragpackTheme.type.title) },
            )
            if (form.mode == AccountMode.CheckEmail) {
                CtText(stringResource(Res.string.we_sent_link, form.email.trim()))
                CtButton(stringResource(Res.string.resend_email), { scope.launch { vm.resend() } }, style = CtButtonStyle.Ghost, size = CtButtonSize.Sm)
            } else {
                Fields(vm, form)
                val google = rememberGoogleSignIn()
                if (form.mode == AccountMode.SignIn && google != null) GoogleButton(google, onSignedIn = onDone) // design gap: "plus Apple and Google"
                val other = if (form.mode == AccountMode.Create) AccountMode.SignIn else AccountMode.Create
                CtButton(
                    stringResource(if (other == AccountMode.SignIn) Res.string.i_have_account else Res.string.create_an_account),
                    { vm.switchMode(other) },
                    style = CtButtonStyle.Ghost,
                    size = CtButtonSize.Sm,
                )
            }
            form.message?.let {
                if (form.isError) ErrorRow(it) else CtText(it, Modifier.padding(horizontal = 8.dp), color = CragpackTheme.colors.ink2)
            }
            Spacer(Modifier.height(bottom.calculateBottomPadding()))
        }
    }
}

@Composable
private fun Fields(vm: AccountViewModel, form: AccountForm) {
    if (form.mode == AccountMode.Create) {
        CtTextField(
            form.name, { vm.form = form.copy(name = it) }, stringResource(Res.string.field_name),
            placeholder = stringResource(Res.string.name_hint),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
        )
    }
    CtTextField(
        form.email, { vm.form = form.copy(email = it) }, stringResource(Res.string.field_email),
        placeholder = stringResource(Res.string.email_hint),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
    )
    CtTextField(
        form.password, { vm.form = form.copy(password = it) }, stringResource(Res.string.field_password),
        placeholder = if (form.mode == AccountMode.Create) stringResource(Res.string.password_hint) else "",
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        visualTransformation = PasswordVisualTransformation(),
    )
}
