package com.cipherforge.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cipherforge.crypto.KeyAlgorithm
import com.cipherforge.ui.components.ActionPair
import com.cipherforge.ui.components.Banner
import com.cipherforge.ui.components.BannerKind
import com.cipherforge.ui.components.BusyButton
import com.cipherforge.ui.components.ChoiceChips
import com.cipherforge.ui.components.ErrorBanner
import com.cipherforge.ui.components.InfoCard
import com.cipherforge.ui.components.MyKeyPicker
import com.cipherforge.ui.components.PeerKeyField
import com.cipherforge.ui.components.ResultCard
import com.cipherforge.ui.components.ScreenColumn
import com.cipherforge.ui.components.SectionCard
import com.cipherforge.ui.components.StepTitle
import com.cipherforge.ui.components.TextInput
import com.cipherforge.ui.theme.CodeStyle
import com.cipherforge.ui.theme.Extra
import com.cipherforge.crypto.AeadAlgorithm
import com.cipherforge.viewmodel.EcdhViewModel
import com.cipherforge.viewmodel.RsaViewModel

/** RSA: гибридное шифрование для получателя. */
@Composable
fun RsaScreen(vm: RsaViewModel = viewModel()) {
    ScreenColumn {
        InfoCard(
            "RSA — асимметричный алгоритм: публичный ключ шифрует, только парный приватный — расшифровывает. " +
                "Поэтому свой публичный ключ можно спокойно показывать всем (QR, сообщение), а приватный не покидает телефон. " +
                "RSA умеет шифровать лишь ~190 байт, поэтому сообщение шифруется AES-256-GCM одноразовым ключом, " +
                "а этот ключ — RSA-OAEP (SHA-256) ключом получателя. Это и есть гибридное шифрование."
        )

        SectionCard {
            StepTitle(1, "Мой ключ — чтобы мне могли писать")
            MyKeyPicker(KeyAlgorithm.RSA, vm.myKeyId, { vm.myKeyId = it }, onCreate = { vm.createKey() }, creating = vm.busy)
        }

        SectionCard {
            StepTitle(2, "Ключ получателя — кому пишу я", done = vm.peer.publicKey != null)
            PeerKeyField(vm.peer, "Получатель")
        }

        SectionCard {
            StepTitle(3, "Сообщение")
            TextInput(vm.inputText, { vm.inputText = it }, "Текст или полученный шифротекст", minLines = 3, maxLines = 10)
            ErrorBanner(vm.error) { vm.clearError() }
            vm.status?.let { Banner(it, BannerKind.SUCCESS) }
            ActionPair(
                "Для получателя", { vm.encrypt() }, Icons.Filled.Lock,
                "Расшифровать мне", { vm.decrypt() }, Icons.Filled.LockOpen,
                busy = vm.busy
            )
        }

        ResultCard(
            "Результат", vm.outputText,
            sensitive = vm.status?.startsWith("Расшифровано") == true,
            onUseAsInput = { vm.useOutputAsInput() }
        )
    }
}

/** ECDH: согласование общего ключа и переписка им. */
@Composable
fun EcdhScreen(vm: EcdhViewModel = viewModel()) {
    ScreenColumn {
        InfoCard(
            "Протокол Диффи — Хеллмана на эллиптической кривой P-256. Вы обмениваетесь только публичными ключами, " +
                "а общий секрет каждый вычисляет у себя: мой приватный × твой публичный = твой приватный × мой публичный. " +
                "Перехватчик, видящий оба публичных ключа, секрет не получит. Из секрета через HKDF-SHA256 выводится ключ шифрования. " +
                "Опасность одна — подмена ключа посредником (MITM). От неё защищает «код безопасности»: " +
                "сверьте его голосом — если цифры совпали, посредника нет."
        )

        SectionCard {
            StepTitle(1, "Мой EC-ключ")
            MyKeyPicker(KeyAlgorithm.EC, vm.myKeyId, { vm.myKeyId = it }, onCreate = { vm.createKey() }, creating = vm.busy)
        }

        SectionCard {
            StepTitle(2, "Ключ собеседника и общий ключ", done = vm.isAgreed)
            PeerKeyField(vm.peer)
            BusyButton("Согласовать общий ключ", { vm.agree() }, icon = Icons.Filled.SwapHoriz, busy = vm.busy, enabled = vm.peer.publicKey != null)
            if (vm.isAgreed) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Код безопасности с «${vm.agreedWith}»", style = MaterialTheme.typography.labelLarge)
                    Text(
                        vm.safetyCode ?: "",
                        style = CodeStyle.copy(fontSize = 26.sp, letterSpacing = 2.sp),
                        fontWeight = FontWeight.Bold,
                        color = Extra.colors.gold
                    )
                    Text(
                        "У собеседника на экране должны быть ровно эти же цифры.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        SectionCard {
            StepTitle(3, "Переписка")
            TextInput(vm.inputText, { vm.inputText = it }, "Сообщение или шифротекст", minLines = 3, maxLines = 10)
            val algs = AeadAlgorithm.supported()
            if (algs.size > 1) ChoiceChips(algs, vm.algorithm, { it.label }, { vm.algorithm = it })
            ErrorBanner(vm.error) { vm.clearError() }
            ActionPair(
                "Зашифровать", { vm.encrypt() }, Icons.Filled.Lock,
                "Расшифровать", { vm.decrypt() }, Icons.Filled.LockOpen,
                busy = vm.busy
            )
        }

        ResultCard("Результат", vm.outputText, onUseAsInput = { vm.useOutputAsInput() })
    }
}
