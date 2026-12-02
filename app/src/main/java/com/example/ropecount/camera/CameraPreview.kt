package com.example.ropecount.camera

import android.content.Context
import androidx.camera.core.CameraSelector
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * 全屏相机预览 + 帧分析绑定。
 * @param lensFacing 镜头方向，取 CameraSelector.LENS_FACING_FRONT / LENS_FACING_BACK。
 *                   计数只依赖 y 坐标，翻转不影响结果，但骨架叠加的镜像需同步。
 */
@Composable
fun CameraPreview(
    analyzer: PoseAnalyzer,
    lensFacing: Int = CameraSelector.LENS_FACING_FRONT,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // controller 只创建一次；切换镜头走下面的 setCameraSelector，避免重建 controller 带来的绑定时序问题
    val controller = remember(analyzer, context) {
        LifecycleCameraController(context).apply {
            setCameraSelector(CameraSelector.Builder().requireLensFacing(lensFacing).build())
            setImageAnalysisAnalyzer(ContextCompat.getMainExecutor(context), analyzer)
        }
    }

    AndroidView(
        factory = { ctx: Context ->
            PreviewView(ctx).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
                this.controller = controller
            }
        },
        modifier = modifier
    )

    DisposableEffect(lifecycleOwner) {
        controller.bindToLifecycle(lifecycleOwner)
        onDispose { controller.unbind() }
    }

    // 镜头方向变化：CameraController.setCameraSelector 内部会用新镜头重新绑定所有 use case
    DisposableEffect(lensFacing) {
        // 前置预览镜像、后置不镜像，与 PoseFrame.mirrored / 骨架叠加保持一致
        analyzer.mirrored = lensFacing == CameraSelector.LENS_FACING_FRONT
        controller.setCameraSelector(
            CameraSelector.Builder().requireLensFacing(lensFacing).build()
        )
        onDispose { }
    }
}
