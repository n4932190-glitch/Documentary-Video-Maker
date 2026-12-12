package com.example.engine.preview

import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidColorFilter
import androidx.compose.ui.graphics.asComposeColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.ImageAdjustments
import com.example.data.model.ImageFitMode
import com.example.data.model.PreviewQuality
import com.example.data.model.ProjectImageItem
import com.example.data.model.TextAlignmentOption
import com.example.data.model.TransitionType
import com.example.engine.media.MediaAssetManager
import com.example.engine.render.EvaluatedZoom
import com.example.engine.render.RenderMath
import com.example.ui.theme.OverlayFontOption
import kotlin.math.roundToInt

@Composable
fun TimelinePreviewViewport(
    project: DocumentaryProjectData,
    playheadUs: Long,
    previewQuality: PreviewQuality,
    mediaAssetManager: MediaAssetManager,
    modifier: Modifier = Modifier
) {
    val frameState = remember(project, playheadUs) {
        RenderMath.evaluateFrame(project, playheadUs)
    }

    val decodedMap = remember { mutableStateMapOf<String, ImageBitmap>() }
    val imagesById = remember(project.images) { project.images.associateBy { it.id } }

    val primaryImg = frameState.primaryClip?.let { imagesById[it.imageId] }
    val outgoingImg = frameState.outgoingClip?.let { imagesById[it.imageId] }

    // Preload current + next few images smoothly at selected preview quality
    LaunchedEffect(primaryImg?.id, outgoingImg?.id, previewQuality, project.images.size) {
        val activeIdx = project.clips.indexOfFirst { it.id == frameState.primaryClip?.id }
        val preloadIds = buildList {
            primaryImg?.let { add(it) }
            outgoingImg?.let { add(it) }
            if (activeIdx >= 0 && activeIdx + 1 < project.clips.size) {
                imagesById[project.clips[activeIdx + 1].imageId]?.let { add(it) }
            }
        }.distinctBy { it.id }

        for (item in preloadIds) {
            val cacheKey = "${item.id}_${previewQuality.maxDimPx}"
            if (!decodedMap.containsKey(cacheKey)) {
                val bmp = mediaAssetManager.loadSampledBitmap(item.uriString, previewQuality.maxDimPx)
                if (bmp != null) {
                    if (decodedMap.size > 10) {
                        val first = decodedMap.keys.firstOrNull()
                        if (first != null) decodedMap.remove(first)
                    }
                    decodedMap[cacheKey] = bmp.asImageBitmap()
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .aspectRatio(project.aspectRatio.aspectFloat)
                .fillMaxSize()
                .clipToBounds()
                .background(Color.Black)
        ) {
            val boxW = constraints.maxWidth.toFloat()
            val boxH = constraints.maxHeight.toFloat()

            if (project.clips.isEmpty() || primaryImg == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.MovieCreation,
                        contentDescription = "Empty preview",
                        tint = Color.White.copy(alpha = 0.25f),
                        modifier = Modifier.size(48.dp)
                    )
                }
            } else if (project.trackState.imagesVisible) {
                val primaryBmp = decodedMap["${primaryImg.id}_${previewQuality.maxDimPx}"]
                val outgoingBmp = outgoingImg?.let { decodedMap["${it.id}_${previewQuality.maxDimPx}"] }
                val trans = frameState.transition
                val p = frameState.transitionProgress

                if (outgoingBmp != null && outgoingImg != null && trans != null && trans.type != TransitionType.DIRECT_CUT) {
                    val outZoom = frameState.outgoingZoom ?: EvaluatedZoom(1f, 0.5f, 0.5f)
                    when (trans.type) {
                        TransitionType.CROSS_DISSOLVE, TransitionType.FADE_IN, TransitionType.FADE_OUT -> {
                            PreviewImageLayer(outgoingBmp, outgoingImg, project.defaultFitMode, outZoom, extraAlpha = 1f - p)
                            PreviewImageLayer(primaryBmp, primaryImg, project.defaultFitMode, frameState.primaryZoom, extraAlpha = p)
                        }
                        TransitionType.SLIDE_LEFT -> {
                            PreviewImageLayer(outgoingBmp, outgoingImg, project.defaultFitMode, outZoom, offsetX = -p * boxW)
                            PreviewImageLayer(primaryBmp, primaryImg, project.defaultFitMode, frameState.primaryZoom, offsetX = (1f - p) * boxW)
                        }
                        TransitionType.SLIDE_RIGHT -> {
                            PreviewImageLayer(outgoingBmp, outgoingImg, project.defaultFitMode, outZoom, offsetX = p * boxW)
                            PreviewImageLayer(primaryBmp, primaryImg, project.defaultFitMode, frameState.primaryZoom, offsetX = -(1f - p) * boxW)
                        }
                        TransitionType.SLIDE_UP -> {
                            PreviewImageLayer(outgoingBmp, outgoingImg, project.defaultFitMode, outZoom, offsetY = -p * boxH)
                            PreviewImageLayer(primaryBmp, primaryImg, project.defaultFitMode, frameState.primaryZoom, offsetY = (1f - p) * boxH)
                        }
                        TransitionType.SLIDE_DOWN -> {
                            PreviewImageLayer(outgoingBmp, outgoingImg, project.defaultFitMode, outZoom, offsetY = p * boxH)
                            PreviewImageLayer(primaryBmp, primaryImg, project.defaultFitMode, frameState.primaryZoom, offsetY = -(1f - p) * boxH)
                        }
                        TransitionType.ZOOM_TRANSITION -> {
                            PreviewImageLayer(
                                outgoingBmp, outgoingImg, project.defaultFitMode,
                                outZoom.copy(scale = outZoom.scale + p * 0.4f * trans.intensity),
                                extraAlpha = 1f - p
                            )
                            PreviewImageLayer(primaryBmp, primaryImg, project.defaultFitMode, frameState.primaryZoom, extraAlpha = p)
                        }
                        TransitionType.BLUR_TRANSITION -> {
                            PreviewImageLayer(
                                outgoingBmp, outgoingImg, project.defaultFitMode, outZoom,
                                extraAlpha = 1f - p, extraBlurDp = p * 14f * trans.intensity
                            )
                            PreviewImageLayer(
                                primaryBmp, primaryImg, project.defaultFitMode, frameState.primaryZoom,
                                extraAlpha = p, extraBlurDp = (1f - p) * 14f * trans.intensity
                            )
                        }
                        TransitionType.DIRECT_CUT -> {
                            PreviewImageLayer(primaryBmp, primaryImg, project.defaultFitMode, frameState.primaryZoom)
                        }
                    }
                } else {
                    PreviewImageLayer(primaryBmp, primaryImg, project.defaultFitMode, frameState.primaryZoom)
                }
            }

            // Fade In / Fade Out black overlay
            if (frameState.fadeBlackOverlayAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = frameState.fadeBlackOverlayAlpha.coerceIn(0f, 1f)))
                )
            }

            // Text / Subtitle / Title Overlays (with Hindi Devanagari Unicode font support)
            if (project.trackState.textVisible) {
                val density = LocalDensity.current
                val scaleToViewport = boxH / 720f
                for (ev in frameState.activeTextOverlays) {
                    val item = ev.item
                    val fontOpt = OverlayFontOption.fromKey(item.fontKey)
                    val fontSp = (item.fontSizeSp * scaleToViewport * ev.scale).coerceAtLeast(10f)
                    val align = when (item.alignment) {
                        TextAlignmentOption.LEFT -> TextAlign.Start
                        TextAlignmentOption.CENTER -> TextAlign.Center
                        TextAlignmentOption.RIGHT -> TextAlign.End
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        val targetX = ((item.posX - 0.5f) * boxW * 0.72f).roundToInt()
                        val targetY = (((item.posY + ev.offsetYFraction) - 0.5f) * boxH * 0.78f).roundToInt()

                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .offset { IntOffset(targetX, targetY) }
                                .alpha(ev.alpha)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(item.backgroundColorArgb.toInt()))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = item.text,
                                color = Color(item.textColorArgb.toInt()),
                                fontFamily = fontOpt.composeFamily,
                                fontSize = with(density) { fontSp.sp },
                                fontWeight = FontWeight.SemiBold,
                                textAlign = align,
                                style = if (item.shadowEnabled) {
                                    TextStyle(
                                        shadow = androidx.compose.ui.graphics.Shadow(
                                            color = Color.Black.copy(alpha = 0.85f),
                                            offset = Offset(0f, 3f),
                                            blurRadius = 6f
                                        )
                                    )
                                } else TextStyle.Default
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewImageLayer(
    bitmap: ImageBitmap?,
    item: ProjectImageItem,
    defaultFitMode: ImageFitMode,
    zoom: EvaluatedZoom,
    offsetX: Float = 0f,
    offsetY: Float = 0f,
    extraAlpha: Float = 1f,
    extraBlurDp: Float = 0f
) {
    if (bitmap == null) return
    val adj = item.adjustments
    val isFill = (item.fitModeOverride ?: defaultFitMode) == ImageFitMode.FILL
    val colorMatrix = remember(adj.brightness, adj.contrast, adj.saturation, adj.temperature) {
        buildAdjustmentColorMatrix(adj)
    }
    val totalBlur = (adj.blurRadius + extraBlurDp).coerceAtLeast(0f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationX = offsetX
                translationY = offsetY
                alpha = (adj.opacity * extraAlpha).coerceIn(0f, 1f)
            }
            .let { mod ->
                if (totalBlur > 0.3f) mod.blur(totalBlur.dp) else mod
            }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = adj.rotationDegrees.toFloat()
                    scaleX = (if (adj.flipHorizontal) -1f else 1f) * zoom.scale
                    scaleY = (if (adj.flipVertical) -1f else 1f) * zoom.scale
                    transformOrigin = TransformOrigin(zoom.focusX, zoom.focusY)
                }
        ) {
            drawCroppedImage(
                bitmap = bitmap,
                adj = adj,
                isFill = isFill,
                colorFilter = ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(colorMatrix.array))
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
        colorFilter = colorFilter
    )
}

private fun buildAdjustmentColorMatrix(adj: ImageAdjustments): ColorMatrix {
    val cm = ColorMatrix()
    // Saturation
    val satMatrix = ColorMatrix().apply { setSaturation(adj.saturation) }
    cm.postConcat(satMatrix)

    // Contrast + Brightness + Temperature
    val c = adj.contrast
    val b = adj.brightness * 255f
    val t = adj.temperature * 38f
    val translate = (-0.5f * c + 0.5f) * 255f + b
    val contrastTemp = ColorMatrix(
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
