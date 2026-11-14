package com.cipherforge.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cipherforge.crypto.Benchmark
import com.cipherforge.ui.components.BarRow
import com.cipherforge.ui.components.Banner
import com.cipherforge.ui.components.BannerKind
import com.cipherforge.ui.components.BusyButton
import com.cipherforge.ui.components.ErrorBanner
import com.cipherforge.ui.components.InfoCard
import com.cipherforge.ui.components.LabeledSwitch
import com.cipherforge.ui.components.ProgressPanel
import com.cipherforge.ui.components.ScreenColumn
import com.cipherforge.ui.components.SectionCard
import com.cipherforge.util.Format
import com.cipherforge.viewmodel.BenchmarkViewModel

@Composable
fun BenchmarkScreen(vm: BenchmarkViewModel = viewModel()) {
    ScreenColumn {
        InfoCard(
            "Каждый алгоритм гоняется по буферу 1 МиБ: сначала «прогрев» (JIT компилирует горячий код), " +
                "затем три замера, берётся лучший. Большинство современных ARM-процессоров имеют аппаратные инструкции AES — " +
                "тогда AES-GCM заметно быстрее. ChaCha20 создан для устройств без такого ускорения: он быстр в обычном коде. " +
                "PBKDF2 измеряется в миллисекундах — это время, которое ждёт пользователь (и платит атакующий) на одну попытку пароля."
        )

        SectionCard("Устройство", Icons.Filled.PhoneAndroid) {
            Text(vm.deviceInfo, style = MaterialTheme.typography.bodyMedium)
            LabeledSwitch("Быстрый режим", vm.quick, { vm.quick = it }, "Меньше точность, зато ~5 секунд вместо ~15")
        }

        ErrorBanner(vm.error) { vm.clearError() }
        if (vm.busy) {
            ProgressPanel(
                progress = if (vm.total == 0) -1f else vm.done.toFloat() / vm.total,
                label = "${vm.done}/${vm.total} · ${vm.currentTask ?: ""}",
                onCancel = { vm.cancel() }
            )
        }
        BusyButton(
            if (vm.results.isEmpty()) "Запустить бенчмарк" else "Запустить ещё раз",
            { vm.run() }, Modifier.fillMaxWidth(), Icons.Filled.PlayArrow, busy = vm.busy
        )

        vm.verdict?.let { Banner(it, BannerKind.SUCCESS) }

        Benchmark.Category.entries.forEach { cat ->
            val rows = vm.results.filter { it.category == cat }
            if (rows.isNotEmpty()) {
                SectionCard(cat.title, Icons.Filled.Speed, subtitle = if (cat.higherIsBetterHint) "больше — лучше" else "время одной операции") {
                    val max = rows.maxOf { it.value }.coerceAtLeast(1e-9)
                    val best = if (rows.first().higherIsBetter) rows.maxByOrNull { it.value } else rows.minByOrNull { it.value }
                    rows.forEach { r ->
                        BarRow(
                            label = r.name,
                            valueText = if (r.value <= 0) "—" else "${Format.decimal(r.value, if (r.value < 10) 2 else 0)} ${cat.unit}",
                            fraction = (r.value / max).toFloat(),
                            highlight = r == best && rows.size > 1 && r.value > 0,
                            note = r.note
                        )
                    }
                }
            }
        }
    }
}

private val Benchmark.Category.higherIsBetterHint: Boolean
    get() = this != Benchmark.Category.KDF
