package com.example.engine.preview

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.data.model.ImageAdjustments
import com.example.data.model.ImageFitMode
import com.example.data.model.ProjectImageItem
import com.example.engine.render.EvaluatedZoom
import com.example.engine.render.TransitionEffect
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
internal fun RenderPreviewTransition(
    effect: TransitionEffect,
    pRaw: Float,
    boxW: Float,
    boxH: Float,
    defaultFitMode: ImageFitMode,
    primaryBmp: ImageBitmap?,
    primaryImg: ProjectImageItem,
    primaryZoom: EvaluatedZoom,
    outgoingBmp: ImageBitmap?,
    outgoingImg: ProjectImageItem,
    outgoingZoom: EvaluatedZoom
) {
    val p = pRaw.coerceIn(0f, 1f)
    val midPeak = sin(p * PI.toFloat())
    val density = LocalDensity.current.density

    when (effect) {
        TransitionEffect.CROSS_DISSOLVE -> {
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, extraAlpha = 1f - p)
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom, extraAlpha = p)
        }

        TransitionEffect.FADE_TO_BLACK -> {
            if (p < 0.5f) {
                PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = (p * 2f).coerceIn(0f, 1f))))
            } else {
                PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = ((1f - p) * 2f).coerceIn(0f, 1f))))
            }
        }

        TransitionEffect.FADE_TO_WHITE -> {
            if (p < 0.5f) {
                PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom)
                Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = (p * 2f).coerceIn(0f, 1f))))
            } else {
                PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom)
                Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = ((1f - p) * 2f).coerceIn(0f, 1f))))
            }
        }

        TransitionEffect.FLASH -> {
            val blend = ((p - 0.25f) / 0.5f).coerceIn(0f, 1f)
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, extraAlpha = 1f - blend)
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom, extraAlpha = blend)
            val flashAlpha = (midPeak * exp(-((p - 0.48f) * 5.2f).pow(2f))).coerceIn(0f, 1f)
            if (flashAlpha > 0.01f) {
                Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = flashAlpha)))
            }
        }

        TransitionEffect.SLIDE_LEFT -> {
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, extraAlpha = 1f - 0.15f * p)
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom, offsetX = (1f - p) * boxW)
        }

        TransitionEffect.SLIDE_RIGHT -> {
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, extraAlpha = 1f - 0.15f * p)
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom, offsetX = -(1f - p) * boxW)
        }

        TransitionEffect.SLIDE_UP -> {
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, extraAlpha = 1f - 0.15f * p)
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom, offsetY = (1f - p) * boxH)
        }

        TransitionEffect.SLIDE_DOWN -> {
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, extraAlpha = 1f - 0.15f * p)
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom, offsetY = -(1f - p) * boxH)
        }

        TransitionEffect.LINEAR_WIPE -> {
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom)
            ClippedLayer(
                shape = GenericShape { size, _ ->
                    addRect(Rect(0f, 0f, size.width * p, size.height))
                }
            ) {
                PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom)
            }
        }

        TransitionEffect.CIRCLE_WIPE -> {
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom)
            ClippedLayer(
                shape = GenericShape { size, _ ->
                    val maxR = hypot(size.width / 2f, size.height / 2f) * p
                    addOval(
                        Rect(
                            size.width / 2f - maxR,
                            size.height / 2f - maxR,
                            size.width / 2f + maxR,
                            size.height / 2f + maxR
                        )
                    )
                }
            ) {
                PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom)
            }
        }

        TransitionEffect.DIAGONAL_WIPE -> {
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom)
            ClippedLayer(
                shape = GenericShape { size, _ ->
                    moveTo(0f, 0f)
                    lineTo(size.width * 2f * p, 0f)
                    lineTo(0f, size.height * 2f * p)
                    close()
                }
            ) {
                PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom)
            }
        }

        TransitionEffect.CLOCK_WIPE -> {
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom)
            ClippedLayer(
                shape = GenericShape { size, _ ->
                    val r = hypot(size.width, size.height)
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    moveTo(cx, cy)
                    arcTo(
                        rect = Rect(cx - r, cy - r, cx + r, cy + r),
                        startAngleDegrees = -90f,
                        sweepAngleDegrees = p * 360f,
                        forceMoveTo = false
                    )
                    close()
                }
            ) {
                PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom)
            }
        }

        TransitionEffect.ZOOM_IN_TRANSITION -> {
            PreviewImageLayer(
                outgoingBmp, outgoingImg, defaultFitMode,
                outgoingZoom.copy(scale = outgoingZoom.scale + p * 0.45f),
                extraAlpha = 1f - p
            )
            PreviewImageLayer(
                primaryBmp, primaryImg, defaultFitMode,
                primaryZoom.copy(scale = primaryZoom.scale + (1f - p) * 0.15f),
                extraAlpha = p
            )
        }

        TransitionEffect.ZOOM_OUT_TRANSITION -> {
            PreviewImageLayer(
                outgoingBmp, outgoingImg, defaultFitMode,
                outgoingZoom.copy(scale = outgoingZoom.scale + p * 0.15f),
                extraAlpha = 1f - p
            )
            PreviewImageLayer(
                primaryBmp, primaryImg, defaultFitMode,
                primaryZoom.copy(scale = primaryZoom.scale + (1f - p) * 0.45f),
                extraAlpha = p
            )
        }

        TransitionEffect.ZOOM_BLUR -> {
            val extra = midPeak * 0.25f
            PreviewImageLayer(
                outgoingBmp, outgoingImg, defaultFitMode,
                outgoingZoom.copy(scale = outgoingZoom.scale + extra * 0.8f),
                extraAlpha = (1f - p) * 0.7f, extraBlurDp = midPeak * 12f
            )
            PreviewImageLayer(
                outgoingBmp, outgoingImg, defaultFitMode,
                outgoingZoom,
                extraAlpha = (1f - p) * 0.45f, extraBlurDp = midPeak * 6f
            )
            PreviewImageLayer(
                primaryBmp, primaryImg, defaultFitMode,
                primaryZoom.copy(scale = primaryZoom.scale + extra),
                extraAlpha = p, extraBlurDp = midPeak * 12f
            )
        }

        TransitionEffect.ZOOM_THROUGH -> {
            val blend = ((p - 0.15f) / 0.70f).coerceIn(0f, 1f)
            PreviewImageLayer(
                outgoingBmp, outgoingImg, defaultFitMode,
                outgoingZoom.copy(scale = outgoingZoom.scale + p * 0.90f),
                extraAlpha = 1f - blend
            )
            PreviewImageLayer(
                primaryBmp, primaryImg, defaultFitMode,
                primaryZoom.copy(scale = primaryZoom.scale + (1f - p) * 0.40f),
                extraAlpha = blend
            )
        }

        TransitionEffect.WHIP_PAN -> {
            val smear = midPeak * 0.045f * boxW
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, offsetX = -p * boxW - smear * 0.5f, extraAlpha = 0.45f)
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, offsetX = -p * boxW)
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom, offsetX = (1f - p) * boxW + smear * 0.5f, extraAlpha = 0.45f)
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom, offsetX = (1f - p) * boxW)
        }

        TransitionEffect.SPIN -> {
            val boost = 1f + 0.55f * midPeak
            PreviewImageLayer(
                outgoingBmp, outgoingImg, defaultFitMode,
                outgoingZoom,
                extraAlpha = 1f - p,
                extraRotationDeg = p * 90f,
                extraScale = boost
            )
            PreviewImageLayer(
                primaryBmp, primaryImg, defaultFitMode,
                primaryZoom,
                extraAlpha = p,
                extraRotationDeg = -(1f - p) * 90f,
                extraScale = boost
            )
        }

        TransitionEffect.CUBE -> {
            if (p < 0.999f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(1f, 0.5f)
                            rotationY = -90f * p
                            translationX = -p * boxW
                            cameraDistance = 12f * density
                        }
                ) {
                    PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom)
                }
            }
            if (p > 0.001f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            rotationY = 90f * (1f - p)
                            translationX = (1f - p) * boxW
                            cameraDistance = 12f * density
                        }
                ) {
                    PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom)
                }
            }
        }

        TransitionEffect.PUSH -> {
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, offsetX = -p * boxW)
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom, offsetX = (1f - p) * boxW)
        }

        TransitionEffect.MOTION_BLUR -> {
            val shift = midPeak * boxW * 0.03f
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, offsetX = -shift, extraAlpha = (1f - p) * 0.45f, extraBlurDp = midPeak * 10f)
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, offsetX = shift, extraAlpha = (1f - p) * 0.65f, extraBlurDp = midPeak * 10f)
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom, offsetX = -shift, extraAlpha = p * 0.45f, extraBlurDp = midPeak * 10f)
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom, offsetX = shift, extraAlpha = p * 0.65f, extraBlurDp = midPeak * 10f)
        }

        TransitionEffect.GAUSSIAN_BLUR -> {
            val blurDp = midPeak * 16f
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, extraAlpha = 1f - p, extraBlurDp = blurDp)
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom, extraAlpha = p, extraBlurDp = blurDp)
        }

        TransitionEffect.FOCUS_BLUR -> {
            val blurDp = midPeak.pow(0.7f) * 18f
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, extraAlpha = 1f - p, extraBlurDp = blurDp)
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom, extraAlpha = p, extraBlurDp = blurDp)
            if (midPeak > 0.02f) {
                Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = midPeak * 0.12f)))
            }
        }

        TransitionEffect.GLITCH -> {
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, extraAlpha = 1f - p)
            val jitter = ((sin(p * 42f)) * 0.04f * boxW) * midPeak
            PreviewImageLayer(
                primaryBmp, primaryImg, defaultFitMode, primaryZoom,
                offsetX = jitter,
                extraAlpha = p * 0.75f
            )
            // Horizontal glitch slices
            val sliceCount = 6
            for (s in 0 until sliceCount) {
                val sliceOff = sin(p * 37f + s * 2.1f) * boxW * 0.07f * midPeak
                val y0 = s.toFloat() / sliceCount
                val y1 = (s + 1f) / sliceCount
                ClippedLayer(
                    shape = GenericShape { size, _ ->
                        addRect(Rect(0f, size.height * y0, size.width, size.height * y1))
                    }
                ) {
                    PreviewImageLayer(
                        primaryBmp, primaryImg, defaultFitMode, primaryZoom,
                        offsetX = sliceOff,
                        extraAlpha = (p * 1.15f).coerceIn(0f, 1f)
                    )
                }
            }
        }

        TransitionEffect.PIXELATE -> {
            val factor = (1f - 0.85f * midPeak).coerceIn(0.12f, 1f)
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, extraAlpha = 1f - p, pixelScaleFactor = factor)
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom, extraAlpha = p, pixelScaleFactor = factor)
        }

        TransitionEffect.SPLIT -> {
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom)
            val halfGap = p * 0.5f
            if (halfGap < 0.499f) {
                ClippedLayer(
                    shape = GenericShape { size, _ ->
                        addRect(Rect(0f, 0f, size.width * (0.5f - halfGap), size.height))
                    }
                ) {
                    PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, offsetX = -halfGap * boxW)
                }
                ClippedLayer(
                    shape = GenericShape { size, _ ->
                        addRect(Rect(size.width * (0.5f + halfGap), 0f, size.width, size.height))
                    }
                ) {
                    PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, offsetX = halfGap * boxW)
                }
            }
        }

        TransitionEffect.MASK_REVEAL -> {
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom)
            ClippedLayer(
                shape = GenericShape { size, _ ->
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val rx = size.width * p
                    val ry = size.height * p
                    moveTo(cx, cy - ry)
                    lineTo(cx + rx, cy)
                    lineTo(cx, cy + ry)
                    lineTo(cx - rx, cy)
                    close()
                }
            ) {
                PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom)
            }
        }

        TransitionEffect.SHATTER -> {
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom)
            val cols = 4
            val rows = 3
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val rnd = ((r * 7 + c * 13) % 11) / 11f
                    val localP = ((p * 1.25f - rnd * 0.5f) / 0.65f).coerceIn(0f, 1f)
                    if (localP < 0.99f) {
                        val dx = ((c - 1.5f) * 0.14f * localP) * boxW
                        val dy = ((r - 1.0f) * 0.14f * localP) * boxH
                        ClippedLayer(
                            shape = GenericShape { size, _ ->
                                val cw = size.width / cols
                                val ch = size.height / rows
                                addRect(Rect(c * cw, r * ch, (c + 1) * cw, (r + 1) * ch))
                            }
                        ) {
                            PreviewImageLayer(
                                outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom,
                                offsetX = dx,
                                offsetY = dy,
                                extraAlpha = 1f - localP
                            )
                        }
                    }
                }
            }
        }

        TransitionEffect.MOSAIC -> {
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom)
            val cols = 6
            val rows = 4
            ClippedLayer(
                shape = GenericShape { size, _ ->
                    val cw = size.width / cols
                    val ch = size.height / rows
                    for (r in 0 until rows) {
                        for (c in 0 until cols) {
                            val h = (((r * 17 + c * 31) % 23) / 23f) * 0.55f + ((c.toFloat() / cols + r.toFloat() / rows) * 0.5f) * 0.45f
                            if (p * 1.12f >= h) {
                                addRect(Rect(c * cw, r * ch, (c + 1) * cw + 1f, (r + 1) * ch + 1f))
                            }
                        }
                    }
                }
            ) {
                PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom)
            }
        }

        TransitionEffect.FILM_DISSOLVE -> {
            val filmP = p * p * (3f - 2f * p)
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, extraAlpha = (1f - filmP).pow(0.85f))
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom, extraAlpha = filmP.pow(0.95f))
        }

        TransitionEffect.FILM_BURN -> {
            val mixP = ((p - 0.15f) / 0.7f).coerceIn(0f, 1f)
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, extraAlpha = 1f - mixP)
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom, extraAlpha = mixP)
            if (midPeak > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFFF8A2B).copy(alpha = (midPeak * 0.85f).coerceIn(0f, 1f)),
                                    Color(0xFFD9381E).copy(alpha = (midPeak * 0.45f).coerceIn(0f, 1f)),
                                    Color.Transparent
                                ),
                                center = Offset(boxW * p, boxH * 0.4f),
                                radius = (boxW * 0.85f).coerceAtLeast(10f)
                            )
                        )
                )
            }
        }

        TransitionEffect.LIGHT_LEAK -> {
            PreviewImageLayer(outgoingBmp, outgoingImg, defaultFitMode, outgoingZoom, extraAlpha = 1f - p)
            PreviewImageLayer(primaryBmp, primaryImg, defaultFitMode, primaryZoom, extraAlpha = p)
            if (midPeak > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFFFFC14D).copy(alpha = (midPeak * 0.65f).coerceIn(0f, 1f)),
                                    Color(0xFFE052A0).copy(alpha = (midPeak * 0.45f).coerceIn(0f, 1f)),
                                    Color.Transparent
                                ),
                                start = Offset(0f, 0f),
                                end = Offset(boxW * (0.5f + p * 0.5f), boxH)
                            )
                        )
                )
            }
        }
    }
}

@Composable
private fun ClippedLayer(
    shape: Shape,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
    ) {
        content()
    }
}

@Composable
internal fun PreviewImageLayer(
    bitmap: ImageBitmap?,
    item: ProjectImageItem,
    defaultFitMode: ImageFitMode,
    zoom: EvaluatedZoom,
    offsetX: Float = 0f,
    offsetY: Float = 0f,
    extraAlpha: Float = 1f,
    extraBlurDp: Float = 0f,
    extraRotationDeg: Float = 0f,
    extraScale: Float = 1f,
    pixelScaleFactor: Float = 1f
) {
    if (bitmap == null) return
    val adj = item.adjustments
    val isFill = (item.fitModeOverride ?: defaultFitMode) == ImageFitMode.FILL
    val colorMatrix = remember(adj.brightness, adj.contrast, adj.saturation, adj.temperature) {
        buildAdjustmentColorMatrix(adj)
    }
    val totalBlur = (adj.blurRadius + extraBlurDp).coerceAtLeast(0f)

    val effectiveBitmap = remember(bitmap, pixelScaleFactor) {
        if (pixelScaleFactor >= 0.95f) {
            bitmap
        } else {
            val tw = (bitmap.width * pixelScaleFactor * 0.14f).toInt().coerceIn(10, 64)
            val th = (bitmap.height * pixelScaleFactor * 0.14f).toInt().coerceIn(10, 64)
            Bitmap.createScaledBitmap(bitmap.asAndroidBitmap(), tw, th, false).asImageBitmap()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .graphicsLayer {
                translationX = offsetX
                translationY = offsetY
                alpha = (adj.opacity * extraAlpha).coerceIn(0f, 1f)
                rotationZ = extraRotationDeg
                scaleX = extraScale
                scaleY = extraScale
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            }
            .let { mod ->
                if (totalBlur > 0.3f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    mod.blur(totalBlur.dp)
                } else mod
            }
    ) {
        // Outer zoom transform matches EglFrameRenderer mapUV screen-space zoom around (focusX, focusY)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoom.scale
                    scaleY = zoom.scale
                    transformOrigin = TransformOrigin(zoom.focusX, zoom.focusY)
                }
                .graphicsLayer {
                    rotationZ = adj.rotationDegrees.toFloat()
                    scaleX = if (adj.flipHorizontal) -1f else 1f
                    scaleY = if (adj.flipVertical) -1f else 1f
                }
        ) {
            drawCroppedImage(
                bitmap = effectiveBitmap,
                adj = adj,
                isFill = isFill,
                filterQuality = if (pixelScaleFactor < 0.95f) FilterQuality.None else FilterQuality.Low,
                colorFilter = ColorFilter.colorMatrix(ColorMatrix(colorMatrix.array))
            )
        }

        if (adj.borderWidthDp > 0.2f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = (adj.borderWidthDp * 0.5f).dp,
                        color = Color(adj.borderColorArgb.toInt())
                    )
            )
        }
    }
}

private fun DrawScope.drawCroppedImage(
    bitmap: ImageBitmap,
    adj: ImageAdjustments,
    isFill: Boolean,
    filterQuality: FilterQuality,
    colorFilter: ColorFilter
) {
    val srcL = (adj.cropLeft.coerceIn(0f, 0.9f) * bitmap.width).roundToInt()
    val srcT = (adj.cropTop.coerceIn(0f, 0.9f) * bitmap.height).roundToInt()
    val srcR = (adj.cropRight.coerceIn(0.1f, 1f) * bitmap.width).roundToInt().coerceAtLeast(srcL + 2)
    val srcB = (adj.cropBottom.coerceIn(0.1f, 1f) * bitmap.height).roundToInt().coerceAtLeast(srcT + 2)
    val srcW = (srcR - srcL).coerceAtMost(bitmap.width - srcL)
    val srcH = (srcB - srcT).coerceAtMost(bitmap.height - srcT)

    val imgAsp = srcW.toFloat() / srcH.toFloat().coerceAtLeast(1f)
    val dstAsp = size.width / size.height.coerceAtLeast(1f)

    val drawW: Float
    val drawH: Float
    if (isFill) {
        if (imgAsp > dstAsp) {
            drawH = size.height
            drawW = size.height * imgAsp
        } else {
            drawW = size.width
            drawH = size.width / imgAsp
        }
    } else {
        if (imgAsp > dstAsp) {
            drawW = size.width
            drawH = size.width / imgAsp
        } else {
            drawH = size.height
            drawW = size.height * imgAsp
        }
    }

    val dstLeft = ((size.width - drawW) / 2f).roundToInt()
    val dstTop = ((size.height - drawH) / 2f).roundToInt()

    drawImage(
        image = bitmap,
        srcOffset = IntOffset(srcL, srcT),
        srcSize = IntSize(srcW, srcH),
        dstOffset = IntOffset(dstLeft, dstTop),
        dstSize = IntSize(drawW.roundToInt(), drawH.roundToInt()),
        colorFilter = colorFilter,
        filterQuality = filterQuality
    )
}

private fun buildAdjustmentColorMatrix(adj: ImageAdjustments): android.graphics.ColorMatrix {
    val cm = android.graphics.ColorMatrix()
    val satMatrix = android.graphics.ColorMatrix().apply { setSaturation(adj.saturation) }
    cm.postConcat(satMatrix)

    val c = adj.contrast
    val b = adj.brightness * 255f
    val t = adj.temperature * 38f
    val translate = (-0.5f * c + 0.5f) * 255f + b
    val contrastTemp = android.graphics.ColorMatrix(
        floatArrayOf(
            c, 0f, 0f, 0f, translate + t,
            0f, c, 0f, 0f, translate,
            0f, 0f, c, 0f, translate - t,
            0f, 0f, 0f, 1f, 0f
        )
    )
    cm.postConcat(contrastTemp)
    return cm
}
