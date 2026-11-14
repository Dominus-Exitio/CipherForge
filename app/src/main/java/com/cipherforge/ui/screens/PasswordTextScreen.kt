package com.cipherforge.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Password
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cipherforge.ui.components.ActionPair
import com.cipherforge.ui.components.Banner
import com.cipherforge.ui.components.BannerKind
import com.cipherforge.ui.components.ChoiceChips
import com.cipherforge.ui.components.ErrorBanner
import com.cipherforge.ui.components.InfoCard
import com.cipherforge.ui.components.ResultCard
import com.cipherforge.ui.components.ScreenColumn
import com.cipherforge.ui.components.SecretField
import com.cipherforge.ui.components.SectionCard
import com.cipherforge.ui.components.TextInput
import com.cipherforge.viewmodel.PasswordTextViewModel

@Composable
fun PasswordTextScreen(vm: PasswordTextViewModel = viewModel()) {
    ScreenColumn {
        InfoCard(
            "Из пароля с помощью PBKDF2-HMAC-SHA256 (сотни тысяч итераций и случайная соль) " +
                "получается 256-битный ключ, которым текст шифруется AES-256-GCM или ChaCha20-Poly1305. " +
                "Соль, число итераций и алгоритм записаны в сам шифротекст, поэтому собеседнику нужен только пароль. " +
                "Один и тот же текст каждый раз даёт разный шифротекст — это нормально: соль и nonce случайные. " +
                "Пароль передавайте другим каналом, не в том же чате, что и шифротекст."
        )

        SectionCard("Текст", Icons.Filled.Password) {
            TextInput(vm.inputText, { vm.inputText = it }, "Текст или шифротекст", minLines = 4, maxLines = 12)
            vm.detected?.let {
                Banner("Это шифротекст CipherForge (${it.algorithm.label}, PBKDF2 × ${"%,d".format(it.iterations).replace(',', ' ')}). Введи пароль и нажми «Расшифровать».", BannerKind.INFO)
            }
            SecretField(vm.password, { vm.password = it }, "Пароль", showStrength = vm.detected == null)
            val algs = vm.supportedAlgorithms()
            if (algs.size > 1 && vm.detected == null) {
                Text("Алгоритм шифрования")
                ChoiceChips(algs, vm.algorithm, { it.label }, { vm.algorithm = it })
            }
            ErrorBanner(vm.error) { vm.clearError() }
            ActionPair(
                "Зашифровать", { vm.encrypt() }, Icons.Filled.Lock,
                "Расшифровать", { vm.decrypt() }, Icons.Filled.LockOpen,
                busy = vm.busy
            )
            if (vm.inputText.isNotEmpty() || vm.outputText.isNotEmpty()) {
                TextButton(onClick = { vm.clearAll() }) { Text("Очистить всё") }
            }
        }

        ResultCard(
            title = "Результат",
            text = vm.outputText,
            subtitle = vm.lastAction,
            sensitive = vm.lastAction == "Расшифровано",
            onUseAsInput = { vm.useOutputAsInput() }
        )
    }
}
