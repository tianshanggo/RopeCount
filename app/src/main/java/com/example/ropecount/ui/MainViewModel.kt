package com.example.ropecount.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ropecount.camera.PoseFrame
import com.example.ropecount.domain.CalorieCalculator
import com.example.ropecount.domain.FormAnalyzer
import com.example.ropecount.domain.HistoryRepository
import com.example.ropecount.domain.JumpCounter
import com.example.ropecount.domain.JumpCounter.Phase
import com.example.ropecount.domain.RopeTurnDetector
import com.example.ropecount.domain.SessionRecord
import com.google.mlkit.vision.pose.PoseLandmark
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

data class UiState(
    val running: Boolean = false,
    val count: Int = 0,
    val ropeTurns: Int = 0,
    val target: Int = 100,
    val elapsedMs: Long = 0L,
    val phase: Phase = Phase.IDLE,
    val baseline: Float = 0f,
    val showSkeleton: Boolean = true,
    val frontCamera: Boolean = true,
    val lastPose: PoseFrame? = null,
    val finished: Boolean = false,
    val calories: Double = 0.0,
    val weightKg: Double = 60.0,
    val formScore: Int = 100,
    val formIssue: FormAnalyzer.Issue = FormAnalyzer.Issue.GOOD,
    val formAdvice: String = "",
    val history: List<SessionRecord> = emptyList(),
    val screen: Screen = Screen.TRAINING
) {
    enum class Screen { TRAINING, HISTORY }

    val speedPerMin: Int
        get() = if (elapsedMs <= 0L) 0 else (count * 60_000f / elapsedMs).toInt()

    val syncNote: String
        get() = if (count == 0) "" else if (abs(ropeTurns - count) <= maxOf(2, count / 10)) {
            "绳圈与跳跃同步良好"
        } else {
            "绳圈与跳跃不同步，检查手腕动作"
        }
}

class MainViewModel(private val repository: HistoryRepository) : ViewModel() {

    private val counter = JumpCounter()
    private val ropeDetector = RopeTurnDetector()
    private val formAnalyzer = FormAnalyzer()

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private var timer: Job? = null
    private var startedAt = 0L
    private var accumulatedMs = 0L
    private var lastCalorieAtMs = 0L
    private var calories = 0.0

    init {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(history = repository.list())
        }
    }

    fun onPose(frame: PoseFrame) {
        _ui.update { it.copy(lastPose = frame) }
        if (!_ui.value.running) return

        val now = System.currentTimeMillis()
        val (y, valid) = frame.hipCenterY()
        val previousCount = _ui.value.count
        val jump = counter.onFrame(
            nowMs = now,
            bodyY = if (valid) y else null,
            visible = valid
        )
        val turn = ropeDetector.onFrame(
            nowMs = now,
            leftWrist = frame.wristAndElbow(PoseLandmark.LEFT_WRIST)?.first,
            leftElbow = frame.wristAndElbow(PoseLandmark.LEFT_WRIST)?.second,
            rightWrist = frame.wristAndElbow(PoseLandmark.RIGHT_WRIST)?.first,
            rightElbow = frame.wristAndElbow(PoseLandmark.RIGHT_WRIST)?.second,
            aspect = frame.imageWidth.toFloat() / frame.imageHeight.coerceAtLeast(1)
        )

        if (jump.count > previousCount) {
            val bodyHeight = frame.bodyHeight() ?: 0.7f
            val jumpRatio = jump.amplitude / bodyHeight
            val kneeAngle = frame.minKneeAngle() ?: 150f
            formAnalyzer.record(jumpRatio, kneeAngle)
        }
        val form = formAnalyzer.summary()

        _ui.update {
            it.copy(
                count = jump.count,
                phase = jump.phase,
                baseline = jump.baseline,
                ropeTurns = turn.turns,
                formScore = form.score,
                formIssue = form.issue,
                formAdvice = form.advice
            )
        }
    }

    fun startOrResume() {
        if (_ui.value.running) return
        if (_ui.value.count == 0 && _ui.value.elapsedMs == 0L) {
            counter.reset()
            ropeDetector.reset()
            formAnalyzer.reset()
            accumulatedMs = 0L
            calories = 0.0
        }
        startedAt = System.currentTimeMillis()
        lastCalorieAtMs = startedAt
        _ui.update { it.copy(running = true, finished = false, calories = calories) }

        timer?.cancel()
        timer = viewModelScope.launch {
            while (isActive) {
                delay(100L)
                val now = System.currentTimeMillis()
                val elapsed = accumulatedMs + (now - startedAt)
                val state = _ui.value
                val delta = now - lastCalorieAtMs
                if (delta > 0L) {
                    calories += CalorieCalculator.increment(state.weightKg, state.speedPerMin, delta)
                    lastCalorieAtMs = now
                }
                _ui.update { it.copy(elapsedMs = elapsed, calories = calories) }
            }
        }
    }

    fun pause() {
        if (!_ui.value.running) return
        accumulatedMs += System.currentTimeMillis() - startedAt
        timer?.cancel()
        _ui.update { it.copy(running = false, elapsedMs = accumulatedMs) }
    }

    fun finish() {
        pause()
        val state = _ui.value
        val record = SessionRecord(
            id = System.currentTimeMillis(),
            timestampMs = System.currentTimeMillis(),
            count = state.count,
            ropeTurns = state.ropeTurns,
            durationMs = state.elapsedMs,
            avgSpeed = state.speedPerMin,
            calories = state.calories,
            formScore = state.formScore,
            formAdvice = state.formAdvice.ifEmpty { state.formIssue.name }
        )
        viewModelScope.launch {
            repository.save(record)
            _ui.value = _ui.value.copy(
                finished = true,
                running = false,
                history = repository.list()
            )
        }
    }

    fun reset() {
        timer?.cancel()
        counter.reset()
        ropeDetector.reset()
        formAnalyzer.reset()
        accumulatedMs = 0L
        calories = 0.0
        _ui.value = UiState(
            target = _ui.value.target,
            showSkeleton = _ui.value.showSkeleton,
            frontCamera = _ui.value.frontCamera,
            weightKg = _ui.value.weightKg,
            history = _ui.value.history,
            screen = _ui.value.screen
        )
    }

    fun setTarget(value: Int) {
        _ui.update { it.copy(target = value.coerceIn(10, 1000)) }
    }

    fun setWeight(value: Double) {
        _ui.update { it.copy(weightKg = value.coerceIn(25.0, 200.0)) }
    }

    fun toggleSkeleton() {
        _ui.update { it.copy(showSkeleton = !it.showSkeleton) }
    }

    fun toggleCamera() {
        // 取景突变后重新校准基线，但不清空成绩
        counter.recalibrate()
        _ui.update { it.copy(frontCamera = !it.frontCamera) }
    }

    fun setScreen(screen: UiState.Screen) {
        _ui.update { it.copy(screen = screen) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clear()
            _ui.value = _ui.value.copy(history = repository.list())
        }
    }

    override fun onCleared() {
        timer?.cancel()
        super.onCleared()
    }
}
