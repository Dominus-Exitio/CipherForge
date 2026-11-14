package com.cipherforge.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cipherforge.crypto.PasswordCrypto
import com.cipherforge.crypto.RsaCipher
import com.cipherforge.crypto.SignatureArmor
import com.cipherforge.ui.components.LocalSnackbar
import com.cipherforge.ui.screens.BenchmarkScreen
import com.cipherforge.ui.screens.ClassicScreen
import com.cipherforge.ui.screens.EcdhScreen
import com.cipherforge.ui.screens.FileScreen
import com.cipherforge.ui.screens.HashScreen
import com.cipherforge.ui.screens.HomeScreen
import com.cipherforge.ui.screens.KeysScreen
import com.cipherforge.ui.screens.PasswordGenScreen
import com.cipherforge.ui.screens.PasswordTextScreen
import com.cipherforge.ui.screens.RsaScreen
import com.cipherforge.ui.screens.SettingsScreen
import com.cipherforge.ui.screens.SignatureScreen
import com.cipherforge.ui.screens.VaultScreen
import com.cipherforge.ui.theme.Extra
import com.cipherforge.util.IncomingShare
import com.cipherforge.util.IncomingShareHolder
import com.cipherforge.viewmodel.DataSource
import com.cipherforge.viewmodel.FileCryptoViewModel
import com.cipherforge.viewmodel.PasswordTextViewModel
import com.cipherforge.viewmodel.RsaViewModel
import com.cipherforge.viewmodel.SignMode
import com.cipherforge.viewmodel.SignatureViewModel

/**
 * Корень интерфейса: верхняя панель, нижняя навигация, стек экранов.
 * Навигация сделана без дополнительной библиотеки: стек — это список экранов,
 * который переживает поворот экрана (rememberSaveable).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppRoot() {
    var stack by rememberSaveable { mutableStateOf(listOf(Dest.HOME)) }
    val current = stack.last()
    val snackbar = remember { SnackbarHostState() }

    fun navigate(d: Dest) {
        stack = if (d.topLevel) listOf(d) else stack + d
    }

    fun back() {
        stack = if (stack.size > 1) stack.dropLast(1) else listOf(Dest.HOME)
    }

    BackHandler(enabled = stack.size > 1 || current != Dest.HOME) { back() }

    // «Поделиться → CipherForge» из другого приложения: определяем, что прислали, и открываем нужный экран
    val textVm: PasswordTextViewModel = viewModel()
    val rsaVm: RsaViewModel = viewModel()
    val signVm: SignatureViewModel = viewModel()
    val fileVm: FileCryptoViewModel = viewModel()
    val incoming = IncomingShareHolder.pending
    LaunchedEffect(incoming) {
        when (incoming) {
            is IncomingShare.Text -> {
                val t = incoming.text
                when {
                    SignatureArmor.isSignedMessage(t) -> {
                        signVm.mode = SignMode.VERIFY; signVm.source = DataSource.TEXT; signVm.text = t
                        stack = listOf(Dest.HOME, Dest.SIGNATURES)
                    }
                    RsaCipher.looksLikeHybrid(t) -> {
                        rsaVm.inputText = t
                        stack = listOf(Dest.HOME, Dest.RSA)
                    }
                    else -> {
                        textVm.inputText = t
                        stack = listOf(Dest.HOME, Dest.TEXT_PASSWORD)
                        if (PasswordCrypto.inspect(t) != null) snackbar.showSnackbar("Получен шифротекст — введи пароль и нажми «Расшифровать»")
                    }
                }
                IncomingShareHolder.pending = null
            }
            is IncomingShare.Stream -> {
                fileVm.selectFile(incoming.uri)
                stack = listOf(Dest.HOME, Dest.FILES)
                IncomingShareHolder.pending = null
            }
            null -> Unit
        }
    }

    CompositionLocalProvider(LocalSnackbar provides snackbar) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            current.title,
                            style = MaterialTheme.typography.titleLarge,
                            color = if (current == Dest.HOME) Extra.colors.gold else MaterialTheme.colorScheme.onSurface
                        )
                    },
                    navigationIcon = {
                        if (stack.size > 1) {
                            IconButton(onClick = { back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                )
            },
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    val top = stack.first()
                    Dest.bottomBar.forEach { d ->
                        NavigationBarItem(
                            selected = top == d,
                            onClick = { navigate(d) },
                            icon = { Icon(d.icon, null) },
                            label = { Text(d.title) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedTextColor = Extra.colors.gold
                            )
                        )
                    }
                }
            },
            containerColor = MaterialTheme.colorScheme.background
        ) { padding ->
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
            ) {
                AnimatedContent(
                    targetState = current,
                    transitionSpec = {
                        val forward = targetState.ordinal >= initialState.ordinal
                        (slideInHorizontally { w -> if (forward) w / 8 else -w / 8 } + fadeIn()) togetherWith fadeOut()
                    },
                    label = "screens"
                ) { dest ->
                    when (dest) {
                        Dest.HOME -> HomeScreen(onOpen = { navigate(it) })
                        Dest.VAULT -> VaultScreen()
                        Dest.KEYS -> KeysScreen()
                        Dest.SETTINGS -> SettingsScreen(onOpen = { navigate(it) })
                        Dest.TEXT_PASSWORD -> PasswordTextScreen()
                        Dest.FILES -> FileScreen()
                        Dest.RSA -> RsaScreen()
                        Dest.ECDH -> EcdhScreen()
                        Dest.SIGNATURES -> SignatureScreen()
                        Dest.HASHES -> HashScreen()
                        Dest.PASSWORD_GEN -> PasswordGenScreen(onOpenVault = { navigate(Dest.VAULT) })
                        Dest.BENCHMARK -> BenchmarkScreen()
                        Dest.CLASSIC -> ClassicScreen()
                    }
                }
            }
        }
    }
}
