package com.example.ropecount.ui

import android.Manifest
import androidx.camera.core.CameraSelector
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ropecount.camera.CameraPreview
import com.example.ropecount.camera.PoseAnalyzer
import com.example.ropecount.domain.JumpCounter.Phase
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RopeCountApp() {
    val context = LocalContext.current
    val vm: MainViewModel = viewModel(factory = RopeViewModelFactory(context))
    val ui by vm.ui.collectAsState()

    when (ui.screen) {
        UiState.Screen.TRAINING -> TrainingScreen(vm, ui)
        UiState.Screen.HISTORY -> HistoryScreen(
            ui = ui,
            onBack = { vm.setScreen(UiState.Screen.TRAINING) },
            onClear = { vm.clearHistory() }
        )
    }
}

@Composable
private fun TrainingScreen(vm: MainViewModel, ui: UiState) {
    var cameraGranted by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> cameraGranted = granted }

    LaunchedEffect(Unit) { permissionLauncher.launch(Manifest.permission.CAMERA) }

    val analyzer = remember { PoseAnalyzer { frame -> vm.onPose(frame) } }
    DisposableEffect(analyzer) { onDispose { analyzer.close() } }

    if (!cameraGranted) {
        PermissionScreen(onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) })
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        CameraPreview(
            analyzer,
            lensFacing = if (ui.frontCamera) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK,
            modifier = Modifier.fillMaxSize()
        )
        if (ui.showSkeleton) {
            PoseOverlay(ui.lastPose, Modifier.fillMaxSize())
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 40.dp)
                .background(Color(0x99000000), androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(ui.count.toString(), color = Color.White, fontSize = 68.sp, fontWeight = FontWeight.Bold)
            Text(
                "绳圈 ${ui.ropeTurns}   ·   ${formatTime(ui.elapsedMs)}   ·   ${ui.speedPerMin} 次/分",
                color = Color.White, fontSize = 15.sp
            )
            Text("消耗 ${String.format(Locale.getDefault(), "%.1f", ui.calories)} kcal", color = Color.White, fontSize = 14.sp)
            Text(
                "目标 ${ui.target}   ·   ${phaseName(ui.phase)}   ·   动作 ${ui.formScore} 分",
                color = Color(0xFF9FE1CB), fontSize = 13.sp
            )
            if (ui.syncNote.isNotEmpty()) {
                Text(ui.syncNote, color = Color(0xFFFFD166), fontSize = 12.sp, maxLines = 1)
            }
        }

        FlowRow(
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Button(onClick = { if (ui.running) vm.pause() else vm.startOrResume() }) {
                Text(if (ui.running) "暂停" else if (ui.count > 0) "继续" else "开始")
            }
            Button(onClick = { vm.finish() }, enabled = ui.count > 0) { Text("结束") }
            Button(onClick = { vm.reset() }) { Text("重置") }
            Button(onClick = { vm.toggleSkeleton() }) {
                Text(if (ui.showSkeleton) "隐藏骨架" else "显示骨架")
            }
            Button(onClick = { vm.toggleCamera() }) {
                Text(if (ui.frontCamera) "翻转·前" else "翻转·后")
            }
            Button(onClick = { vm.setScreen(UiState.Screen.HISTORY) }) { Text("历史") }
            Button(onClick = { vm.setWeight(ui.weightKg - 5) }) { Text("体重 -") }
            Button(onClick = {}) { Text("${ui.weightKg.toInt()} kg") }
            Button(onClick = { vm.setWeight(ui.weightKg + 5) }) { Text("+") }
        }

        if (ui.finished) {
            AlertDialog(
                onDismissRequest = { vm.reset() },
                title = { Text("训练完成") },
                text = {
                    Text(
                        "次数 ${ui.count} · 绳圈 ${ui.ropeTurns}\n" +
                            "时长 ${formatTime(ui.elapsedMs)} · 平均 ${ui.speedPerMin} 次/分\n" +
                            "消耗 ${String.format(Locale.getDefault(), "%.1f", ui.calories)} kcal\n" +
                            "动作 ${ui.formScore} 分：${ui.formAdvice.ifEmpty { "暂无建议" }}\n" +
                            ui.syncNote
                    )
                },
                confirmButton = { TextButton(onClick = { vm.reset() }) { Text("再来一组") } },
                dismissButton = {
                    TextButton(onClick = {
                        vm.reset()
                        vm.setScreen(UiState.Screen.HISTORY)
                    }) { Text("查看历史") }
                }
            )
        }
    }
}

@Composable
private fun HistoryScreen(ui: UiState, onBack: () -> Unit, onClear: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("历史记录", style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.weight(1f))
            TextButton(onClick = onBack) { Text("返回训练") }
        }
        TextButton(onClick = onClear) { Text("清空记录") }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ui.history, key = { it.id }) { record ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(record.timestampMs)),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("${record.count} 次 · 绳圈 ${record.ropeTurns} · ${formatTime(record.durationMs)}")
                        Text("${record.avgSpeed} 次/分 · ${String.format(Locale.getDefault(), "%.1f", record.calories)} kcal · 动作 ${record.formScore} 分")
                        Text(record.formAdvice, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionScreen(onRequest: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("需要摄像头权限才能自动计数", style = MaterialTheme.typography.titleLarge)
        Text(
            "请允许访问摄像头，并将手机固定好、让自己全身入镜。",
            style = MaterialTheme.typography.bodyMedium
        )
        Button(onClick = onRequest) { Text("授予权限") }
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = ms / 1000
    return "%02d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

private fun phaseName(phase: Phase): String = when (phase) {
    Phase.IDLE -> "待机"
    Phase.CALIBRATING -> "校准中（请站好）"
    Phase.GROUND -> "着地"
    Phase.AIR -> "腾空"
}
