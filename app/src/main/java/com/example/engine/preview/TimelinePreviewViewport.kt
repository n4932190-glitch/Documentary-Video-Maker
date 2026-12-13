package com.example.engine.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.PreviewQuality
import com.example.data.model.TextAlignmentOption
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
                val effect = frameState.transitionEffect

                if (outgoingBmp != null && outgoingImg != null && effect != null) {
                    RenderPreviewTransition(
                        effect = effect,
                        pRaw = frameState.transitionProgress,
                        boxW = boxW,
                        boxH = boxH,
                        defaultFitMode = project.defaultFitMode,
                        primaryBmp = primaryBmp,
                        primaryImg = primaryImg,
                        primaryZoom = frameState.primaryZoom,
                        outgoingBmp = outgoingBmp,
                        outgoingImg = outgoingImg,
                        outgoingZoom = frameState.outgoingZoom ?: EvaluatedZoom(1f, 0.5f, 0.5f)
                    )
                } else {
                    PreviewImageLayer(
                        bitmap = primaryBmp,
                        item = primaryImg,
                        defaultFitMode = project.defaultFitMode,
                        zoom = frameState.primaryZoom
                    )
                }
            }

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
                                        shadow = Shadow(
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
