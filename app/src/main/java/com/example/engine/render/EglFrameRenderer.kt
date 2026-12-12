package com.example.engine.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import android.view.Surface
import com.example.data.model.DocumentaryProjectData
import com.example.data.model.ImageAdjustments
import com.example.data.model.ImageFitMode
import com.example.data.model.ProjectImageItem
import com.example.data.model.TextAlignmentOption
import com.example.data.model.TransitionType
import com.example.ui.theme.OverlayFontOption
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min

class EglFrameRenderer(
    private val context: Context,
    inputSurface: Surface,
    private val outputWidth: Int,
    private val outputHeight: Int
) {
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var programId = 0
    private var vertexBuffer: FloatBuffer
    private var texCoordBuffer: FloatBuffer

    private var maxTextureSize = 2048

    private data class GpuTexEntry(val texId: Int, val width: Int, val height: Int)

    private val gpuTextureCache = object : LruCache<String, GpuTexEntry>(6) {
        override fun entryRemoved(evicted: Boolean, key: String, oldValue: GpuTexEntry, newValue: GpuTexEntry?) {
            if (oldValue.texId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(oldValue.texId), 0)
            }
        }
    }

    private var blackDummyTexId = 0
    private var overlayTexId = 0
    private val overlayBitmap: Bitmap = Bitmap.createBitmap(outputWidth, outputHeight, Bitmap.Config.ARGB_8888)
    private val overlayCanvas: Canvas = Canvas(overlayBitmap)

    init {
        val quadVertices = floatArrayOf(
            -1f, -1f,
             1f, -1f,
            -1f,  1f,
             1f,  1f
        )
        val quadTexCoords = floatArrayOf(
            0f, 1f,
            1f, 1f,
            0f, 0f,
            1f, 0f
        )
        vertexBuffer = ByteBuffer.allocateDirect(quadVertices.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(quadVertices)
                position(0)
            }
        texCoordBuffer = ByteBuffer.allocateDirect(quadTexCoords.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(quadTexCoords)
                position(0)
            }

        initEgl(inputSurface)
        initGlProgram()
    }

    private fun initEgl(surface: Surface) {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        require(eglDisplay != EGL14.EGL_NO_DISPLAY) { "Unable to get EGL14 display" }

        val version = IntArray(2)
        require(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) { "Unable to initialize EGL14" }

        val attribList = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            0x3142, 1, // EGL_RECORDABLE_ANDROID
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        require(EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0)) {
            "Unable to find RGB888+recordable ES2 EGL config"
        }

        val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
        require(eglContext != EGL14.EGL_NO_CONTEXT) { "Failed to create EGL context" }

        val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], surface, surfaceAttribs, 0)
        require(eglSurface != EGL14.EGL_NO_SURFACE) { "Failed to create EGL window surface" }

        require(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) { "eglMakeCurrent failed" }

        val maxTexArr = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTexArr, 0)
        maxTextureSize = maxTexArr[0].coerceAtLeast(1024)
    }

    private fun initGlProgram() {
        val vertexShader = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fragmentShader = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        programId = GLES20.glCreateProgram()
        GLES20.glAttachShader(programId, vertexShader)
        GLES20.glAttachShader(programId, fragmentShader)
        GLES20.glLinkProgram(programId)

        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(programId, GLES20.GL_LINK_STATUS, linkStatus, 0)
        require(linkStatus[0] == GLES20.GL_TRUE) {
            "GL link error: ${GLES20.glGetProgramInfoLog(programId)}"
        }
        GLES20.glDeleteShader(vertexShader)
        GLES20.glDeleteShader(fragmentShader)

        // Create 1x1 black fallback texture & dynamic overlay texture
        val blackBmp = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
        blackDummyTexId = uploadBitmapTexture(blackBmp)
        blackBmp.recycle()

        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        overlayTexId = texIds[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, overlayTexId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    fun renderFrame(
        project: DocumentaryProjectData,
        frameState: EvaluatedFrameState,
        presentationTimeNs: Long,
        bitmapProvider: (ProjectImageItem) -> Bitmap?
    ) {
        GLES20.glViewport(0, 0, outputWidth, outputHeight)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        val imagesById = project.images.associateBy { it.id }
        val primaryImg = frameState.primaryClip?.let { imagesById[it.imageId] }
        val outgoingImg = frameState.outgoingClip?.let { imagesById[it.imageId] }

        val texA = if (project.trackState.imagesVisible && primaryImg != null) {
            getOrUploadImageTexture(primaryImg, bitmapProvider)
        } else {
            GpuTexEntry(blackDummyTexId, outputWidth, outputHeight)
        }

        val texB = if (project.trackState.imagesVisible && outgoingImg != null) {
            getOrUploadImageTexture(outgoingImg, bitmapProvider)
        } else {
            GpuTexEntry(blackDummyTexId, outputWidth, outputHeight)
        }

        // Draw crisp Hindi/English text overlays to transparent overlayBitmap and upload
        drawTextOverlaysToBitmap(frameState.activeTextOverlays)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, overlayTexId)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, overlayBitmap, 0)

        GLES20.glUseProgram(programId)

        val aPos = GLES20.glGetAttribLocation(programId, "aPosition")
        val aTex = GLES20.glGetAttribLocation(programId, "aTexCoord")
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)
        GLES20.glEnableVertexAttribArray(aTex)
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 0, texCoordBuffer)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texA.texId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programId, "uTexA"), 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texB.texId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programId, "uTexB"), 1)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, overlayTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programId, "uOverlayTex"), 2)

        val canvasAspect = outputWidth.toFloat() / outputHeight.toFloat()
        val aspectA = texA.width.toFloat() / texA.height.toFloat().coerceAtLeast(1f)
        val aspectB = texB.width.toFloat() / texB.height.toFloat().coerceAtLeast(1f)

        val fitA = (primaryImg?.fitModeOverride ?: project.defaultFitMode) == ImageFitMode.FILL
        val fitB = (outgoingImg?.fitModeOverride ?: project.defaultFitMode) == ImageFitMode.FILL

        GLES20.glUniform4f(
            GLES20.glGetUniformLocation(programId, "uZoomA"),
            frameState.primaryZoom.scale,
            frameState.primaryZoom.focusX,
            frameState.primaryZoom.focusY,
            if (fitA) 1f else 0f
        )
        val oz = frameState.outgoingZoom ?: EvaluatedZoom(1f, 0.5f, 0.5f)
        GLES20.glUniform4f(
            GLES20.glGetUniformLocation(programId, "uZoomB"),
            oz.scale, oz.focusX, oz.focusY,
            if (fitB) 1f else 0f
        )
        GLES20.glUniform3f(
            GLES20.glGetUniformLocation(programId, "uAspects"),
            canvasAspect, aspectA, aspectB
        )

        val adjA = primaryImg?.adjustments ?: ImageAdjustments()
        val adjB = outgoingImg?.adjustments ?: ImageAdjustments()

        GLES20.glUniform4f(
            GLES20.glGetUniformLocation(programId, "uColorAdjA"),
            adjA.brightness, adjA.contrast, adjA.saturation, adjA.temperature
        )
        GLES20.glUniform4f(
            GLES20.glGetUniformLocation(programId, "uColorAdjB"),
            adjB.brightness, adjB.contrast, adjB.saturation, adjB.temperature
        )
        GLES20.glUniform3f(
            GLES20.glGetUniformLocation(programId, "uFilterA"),
            adjA.blurRadius / 20f, adjA.sharpness, adjA.opacity
        )
        GLES20.glUniform2f(
            GLES20.glGetUniformLocation(programId, "uTexelSize"),
            1f / outputWidth.toFloat(), 1f / outputHeight.toFloat()
        )

        val transCode = when (frameState.transition?.type) {
            null, TransitionType.DIRECT_CUT -> 0
            TransitionType.CROSS_DISSOLVE -> 1
            TransitionType.FADE_IN, TransitionType.FADE_OUT -> 1
            TransitionType.SLIDE_LEFT -> 2
            TransitionType.SLIDE_RIGHT -> 3
            TransitionType.SLIDE_UP -> 4
            TransitionType.SLIDE_DOWN -> 5
            TransitionType.ZOOM_TRANSITION -> 6
            TransitionType.BLUR_TRANSITION -> 7
        }
        val hasOutgoing = if (frameState.outgoingClip != null) 1 else 0
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programId, "uTransType"), if (hasOutgoing == 1) transCode else 0)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uTransProgress"), frameState.transitionProgress)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uTransIntensity"), frameState.transition?.intensity ?: 0.75f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uBlackFadeAlpha"), frameState.fadeBlackOverlayAlpha)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aTex)

        EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, presentationTimeNs)
        EGL14.eglSwapBuffers(eglDisplay, eglSurface)
    }

    private fun getOrUploadImageTexture(
        item: ProjectImageItem,
        bitmapProvider: (ProjectImageItem) -> Bitmap?
    ): GpuTexEntry {
        val adj = item.adjustments
        val key = "${item.id}_${adj.rotationDegrees}_${adj.flipHorizontal}_${adj.flipVertical}_" +
            "${adj.cropLeft}_${adj.cropTop}_${adj.cropRight}_${adj.cropBottom}_${adj.borderWidthDp}_${adj.borderColorArgb}_${adj.shadowEnabled}"
        gpuTextureCache.get(key)?.let { return it }

        val sourceBmp = bitmapProvider(item) ?: return GpuTexEntry(blackDummyTexId, outputWidth, outputHeight)
        val processed = applyCpuGeometryAndBorder(sourceBmp, adj)
        val maxSide = min(maxTextureSize, max(outputWidth, outputHeight) * 2).coerceAtLeast(512)
        val finalBmp = if (max(processed.width, processed.height) > maxSide) {
            val scale = maxSide.toFloat() / max(processed.width, processed.height).toFloat()
            val scaled = Bitmap.createScaledBitmap(
                processed,
                (processed.width * scale).toInt().coerceAtLeast(16),
                (processed.height * scale).toInt().coerceAtLeast(16),
                true
            )
            if (scaled !== processed && processed !== sourceBmp) processed.recycle()
            scaled
        } else {
            processed
        }

        val texId = uploadBitmapTexture(finalBmp)
        val entry = GpuTexEntry(texId, finalBmp.width, finalBmp.height)
        if (finalBmp !== sourceBmp) finalBmp.recycle()
        gpuTextureCache.put(key, entry)
        return entry
    }

    private fun applyCpuGeometryAndBorder(src: Bitmap, adj: ImageAdjustments): Bitmap {
        val cropL = (adj.cropLeft.coerceIn(0f, 0.9f) * src.width).toInt()
        val cropT = (adj.cropTop.coerceIn(0f, 0.9f) * src.height).toInt()
        val cropR = (adj.cropRight.coerceIn(0.1f, 1f) * src.width).toInt().coerceAtLeast(cropL + 4)
        val cropB = (adj.cropBottom.coerceIn(0.1f, 1f) * src.height).toInt().coerceAtLeast(cropT + 4)

        val matrix = Matrix().apply {
            postScale(if (adj.flipHorizontal) -1f else 1f, if (adj.flipVertical) -1f else 1f)
            if (adj.rotationDegrees != 0) postRotate(adj.rotationDegrees.toFloat())
        }

        val transformed = Bitmap.createBitmap(
            src,
            cropL,
            cropT,
            (cropR - cropL).coerceAtMost(src.width - cropL),
            (cropB - cropT).coerceAtMost(src.height - cropT),
            matrix,
            true
        )

        if (adj.borderWidthDp <= 0.1f && !adj.shadowEnabled) {
            return transformed
        }

        val out = Bitmap.createBitmap(transformed.width, transformed.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val pad = if (adj.shadowEnabled) (min(out.width, out.height) * 0.03f) else 0f

        if (adj.shadowEnabled) {
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(140, 0, 0, 0)
                setShadowLayer(pad * 0.8f, 0f, pad * 0.4f, Color.argb(190, 0, 0, 0))
            }
            canvas.drawRect(pad, pad, out.width - pad, out.height - pad, shadowPaint)
        }

        val destRect = RectF(pad, pad, out.width - pad, out.height - pad)
        canvas.drawBitmap(transformed, null, destRect, Paint(Paint.FILTER_BITMAP_FLAG))

        if (adj.borderWidthDp > 0.1f) {
            val borderPx = (adj.borderWidthDp / 360f) * min(out.width, out.height)
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = borderPx
                color = adj.borderColorArgb.toInt()
            }
            canvas.drawRect(destRect, borderPaint)
        }
        if (transformed !== src) transformed.recycle()
        return out
    }

    private fun drawTextOverlaysToBitmap(overlays: List<EvaluatedTextOverlay>) {
        overlayCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        if (overlays.isEmpty()) return

        for (eval in overlays) {
            val item = eval.item
            if (item.text.isBlank() || eval.alpha <= 0.01f) continue

            val fontOption = OverlayFontOption.fromKey(item.fontKey)
            val typeface = fontOption.loadAndroidTypeface(context)
            val scaledTextPx = (item.fontSizeSp * (outputHeight / 720f)) * eval.scale

            val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.typeface = typeface
                textSize = scaledTextPx
                color = applyAlpha(item.textColorArgb.toInt(), eval.alpha)
                if (item.shadowEnabled) {
                    setShadowLayer(
                        scaledTextPx * 0.14f,
                        0f,
                        scaledTextPx * 0.07f,
                        applyAlpha(Color.BLACK, eval.alpha * 0.85f)
                    )
                }
            }

            val maxBoxWidth = (outputWidth * 0.86f).toInt().coerceAtLeast(100)
            val layoutAlign = when (item.alignment) {
                TextAlignmentOption.LEFT -> Layout.Alignment.ALIGN_NORMAL
                TextAlignmentOption.CENTER -> Layout.Alignment.ALIGN_CENTER
                TextAlignmentOption.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
            }

            val layout = StaticLayout.Builder
                .obtain(item.text, 0, item.text.length, textPaint, maxBoxWidth)
                .setAlignment(layoutAlign)
                .setIncludePad(false)
                .build()

            var maxLineW = 0f
            for (line in 0 until layout.lineCount) {
                maxLineW = max(maxLineW, layout.getLineWidth(line))
            }

            val padX = scaledTextPx * 0.55f
            val padY = scaledTextPx * 0.35f
            val boxW = maxLineW + padX * 2f
            val boxH = layout.height + padY * 2f

            val centerX = item.posX * outputWidth
            val centerY = (item.posY + eval.offsetYFraction) * outputHeight

            val left = (centerX - boxW / 2f).coerceIn(16f, (outputWidth - boxW - 16f).coerceAtLeast(16f))
            val top = (centerY - boxH / 2f).coerceIn(16f, (outputHeight - boxH - 16f).coerceAtLeast(16f))

            val bgAlpha = Color.alpha(item.backgroundColorArgb.toInt())
            if (bgAlpha > 0) {
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = applyAlpha(item.backgroundColorArgb.toInt(), eval.alpha)
                }
                val bgRect = RectF(left, top, left + boxW, top + boxH)
                val radius = if (item.isSubtitleStyle) scaledTextPx * 0.25f else scaledTextPx * 0.35f
                overlayCanvas.drawRoundRect(bgRect, radius, radius, bgPaint)
            }

            overlayCanvas.save()
            val textOffsetX = when (item.alignment) {
                TextAlignmentOption.CENTER -> left + boxW / 2f - maxBoxWidth / 2f
                TextAlignmentOption.LEFT -> left + padX
                TextAlignmentOption.RIGHT -> left + boxW - padX - maxBoxWidth
            }
            overlayCanvas.translate(textOffsetX, top + padY)

            if (item.outlineWidth > 0.2f) {
                val strokePaint = TextPaint(textPaint).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = item.outlineWidth * (outputHeight / 720f)
                    color = applyAlpha(item.outlineColorArgb.toInt(), eval.alpha)
                    clearShadowLayer()
                }
                val strokeLayout = StaticLayout.Builder
                    .obtain(item.text, 0, item.text.length, strokePaint, maxBoxWidth)
                    .setAlignment(layoutAlign)
                    .setIncludePad(false)
                    .build()
                strokeLayout.draw(overlayCanvas)
            }

            layout.draw(overlayCanvas)
            overlayCanvas.restore()
        }
    }

    private fun applyAlpha(argb: Int, factor: Float): Int {
        val a = (Color.alpha(argb) * factor.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(argb), Color.green(argb), Color.blue(argb))
    }

    private fun uploadBitmapTexture(bitmap: Bitmap): Int {
        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        val id = texIds[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        return id
    }

    private fun compileShader(type: Int, code: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, code)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        require(compiled[0] == GLES20.GL_TRUE) {
            "Shader compile failed: ${GLES20.glGetShaderInfoLog(shader)}"
        }
        return shader
    }

    private fun GLES20_UniformLocation(program: Int, name: String): Int =
        GLES20.glGetUniformLocation(program, name)

    fun release() {
        runCatching {
            gpuTextureCache.evictAll()
            if (blackDummyTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(blackDummyTexId), 0)
            if (overlayTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(overlayTexId), 0)
            if (programId != 0) GLES20.glDeleteProgram(programId)
        }
        runCatching { overlayBitmap.recycle() }
        if (eglDisplay !== EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface !== EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
            if (eglContext !== EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
            EGL14.eglReleaseThread()
            EGL14.eglTerminate(eglDisplay)
        }
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglContext = EGL14.EGL_NO_CONTEXT
        eglSurface = EGL14.EGL_NO_SURFACE
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec2 aPosition;
            attribute vec2 aTexCoord;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = vec4(aPosition, 0.0, 1.0);
                vTexCoord = aTexCoord;
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            varying vec2 vTexCoord;

            uniform sampler2D uTexA;
            uniform sampler2D uTexB;
            uniform sampler2D uOverlayTex;

            uniform vec4 uZoomA; // scale, focusX, focusY, isFill
            uniform vec4 uZoomB;
            uniform vec3 uAspects; // canvasAspect, aspectA, aspectB

            uniform vec4 uColorAdjA; // brightness, contrast, saturation, temperature
            uniform vec4 uColorAdjB;
            uniform vec3 uFilterA; // blurNorm, sharpness, opacity
            uniform vec2 uTexelSize;

            uniform int uTransType; // 0=cut,1=dissolve,2=slideL,3=slideR,4=slideU,5=slideD,6=zoom,7=blur
            uniform float uTransProgress;
            uniform float uTransIntensity;
            uniform float uBlackFadeAlpha;

            vec2 mapUV(vec2 uv, float canvasAsp, float imgAsp, vec4 zoom) {
                vec2 centered = uv - 0.5;
                float isFill = zoom.w;
                if (isFill > 0.5) {
                    if (imgAsp > canvasAsp) {
                        centered.x *= (canvasAsp / imgAsp);
                    } else {
                        centered.y *= (imgAsp / canvasAsp);
                    }
                } else {
                    if (imgAsp > canvasAsp) {
                        centered.y *= (imgAsp / canvasAsp);
                    } else {
                        centered.x *= (canvasAsp / imgAsp);
                    }
                }
                float sc = max(zoom.x, 1.0);
                vec2 focusOffset = vec2(zoom.y - 0.5, zoom.z - 0.5);
                return (centered / sc) + 0.5 + focusOffset * (1.0 - 1.0 / sc);
            }

            vec4 sampleSafe(sampler2D tex, vec2 uv) {
                if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) {
                    return vec4(0.0, 0.0, 0.0, 1.0);
                }
                return texture2D(tex, uv);
            }

            vec4 sampleBlurred(sampler2D tex, vec2 uv, float radiusNorm) {
                if (radiusNorm <= 0.005) return sampleSafe(tex, uv);
                float off = radiusNorm * 0.014;
                vec4 sum = sampleSafe(tex, uv) * 0.25;
                sum += sampleSafe(tex, uv + vec2(-off, -off)) * 0.09375;
                sum += sampleSafe(tex, uv + vec2( off, -off)) * 0.09375;
                sum += sampleSafe(tex, uv + vec2(-off,  off)) * 0.09375;
                sum += sampleSafe(tex, uv + vec2( off,  off)) * 0.09375;
                sum += sampleSafe(tex, uv + vec2(-off, 0.0)) * 0.09375;
                sum += sampleSafe(tex, uv + vec2( off, 0.0)) * 0.09375;
                sum += sampleSafe(tex, uv + vec2(0.0, -off)) * 0.09375;
                sum += sampleSafe(tex, uv + vec2(0.0,  off)) * 0.09375;
                return sum;
            }

            vec3 applyColorAdj(vec3 rgb, vec4 adj) {
                rgb += adj.x; // brightness
                rgb = (rgb - 0.5) * adj.y + 0.5; // contrast
                float luma = dot(rgb, vec3(0.299, 0.587, 0.114));
                rgb = mix(vec3(luma), rgb, adj.z); // saturation
                rgb.r += adj.w * 0.15;
                rgb.b -= adj.w * 0.15;
                return clamp(rgb, 0.0, 1.0);
            }

            void main() {
                vec2 uvA = mapUV(vTexCoord, uAspects.x, uAspects.y, uZoomA);
                float extraBlurA = uFilterA.x;
                if (uTransType == 7) {
                    extraBlurA = max(extraBlurA, (1.0 - uTransProgress) * uTransIntensity);
                }

                vec4 colA = sampleBlurred(uTexA, uvA, extraBlurA);
                if (uFilterA.y > 0.01) {
                    vec3 sharpSample = 5.0 * colA.rgb
                        - sampleSafe(uTexA, uvA + vec2(uTexelSize.x, 0.0)).rgb
                        - sampleSafe(uTexA, uvA - vec2(uTexelSize.x, 0.0)).rgb
                        - sampleSafe(uTexA, uvA + vec2(0.0, uTexelSize.y)).rgb
                        - sampleSafe(uTexA, uvA - vec2(0.0, uTexelSize.y)).rgb;
                    colA.rgb = mix(colA.rgb, clamp(sharpSample, 0.0, 1.0), uFilterA.y * 0.45);
                }
                colA.rgb = applyColorAdj(colA.rgb, uColorAdjA) * uFilterA.z;

                vec4 finalColor = vec4(colA.rgb, 1.0);

                if (uTransType > 0) {
                    float p = clamp(uTransProgress, 0.0, 1.0);
                    vec2 uvB = mapUV(vTexCoord, uAspects.x, uAspects.z, uZoomB);
                    vec4 colB = sampleSafe(uTexB, uvB);
                    colB.rgb = applyColorAdj(colB.rgb, uColorAdjB);

                    if (uTransType == 1) {
                        finalColor = mix(colB, colA, p);
                    } else if (uTransType == 2) {
                        if (vTexCoord.x >= 1.0 - p) {
                            vec2 shiftedA = mapUV(vec2(vTexCoord.x - (1.0 - p), vTexCoord.y), uAspects.x, uAspects.y, uZoomA);
                            finalColor = vec4(applyColorAdj(sampleSafe(uTexA, shiftedA).rgb, uColorAdjA), 1.0);
                        } else {
                            vec2 shiftedB = mapUV(vec2(vTexCoord.x + p, vTexCoord.y), uAspects.x, uAspects.z, uZoomB);
                            finalColor = vec4(applyColorAdj(sampleSafe(uTexB, shiftedB).rgb, uColorAdjB), 1.0);
                        }
                    } else if (uTransType == 3) {
                        if (vTexCoord.x <= p) {
                            vec2 shiftedA = mapUV(vec2(vTexCoord.x + (1.0 - p), vTexCoord.y), uAspects.x, uAspects.y, uZoomA);
                            finalColor = vec4(applyColorAdj(sampleSafe(uTexA, shiftedA).rgb, uColorAdjA), 1.0);
                        } else {
                            vec2 shiftedB = mapUV(vec2(vTexCoord.x - p, vTexCoord.y), uAspects.x, uAspects.z, uZoomB);
                            finalColor = vec4(applyColorAdj(sampleSafe(uTexB, shiftedB).rgb, uColorAdjB), 1.0);
                        }
                    } else if (uTransType == 4) {
                        if (vTexCoord.y >= 1.0 - p) {
                            vec2 shiftedA = mapUV(vec2(vTexCoord.x, vTexCoord.y - (1.0 - p)), uAspects.x, uAspects.y, uZoomA);
                            finalColor = vec4(applyColorAdj(sampleSafe(uTexA, shiftedA).rgb, uColorAdjA), 1.0);
                        } else {
                            vec2 shiftedB = mapUV(vec2(vTexCoord.x, vTexCoord.y + p), uAspects.x, uAspects.z, uZoomB);
                            finalColor = vec4(applyColorAdj(sampleSafe(uTexB, shiftedB).rgb, uColorAdjB), 1.0);
                        }
                    } else if (uTransType == 5) {
                        if (vTexCoord.y <= p) {
                            vec2 shiftedA = mapUV(vec2(vTexCoord.x, vTexCoord.y + (1.0 - p)), uAspects.x, uAspects.y, uZoomA);
                            finalColor = vec4(applyColorAdj(sampleSafe(uTexA, shiftedA).rgb, uColorAdjA), 1.0);
                        } else {
                            vec2 shiftedB = mapUV(vec2(vTexCoord.x, vTexCoord.y - p), uAspects.x, uAspects.z, uZoomB);
                            finalColor = vec4(applyColorAdj(sampleSafe(uTexB, shiftedB).rgb, uColorAdjB), 1.0);
                        }
                    } else if (uTransType == 6) {
                        vec4 zoomedZoomB = vec4(uZoomB.x + p * 0.45 * uTransIntensity, uZoomB.y, uZoomB.z, uZoomB.w);
                        vec2 zUvB = mapUV(vTexCoord, uAspects.x, uAspects.z, zoomedZoomB);
                        vec4 zColB = vec4(applyColorAdj(sampleSafe(uTexB, zUvB).rgb, uColorAdjB), 1.0);
                        finalColor = mix(zColB, colA, p);
                    } else if (uTransType == 7) {
                        vec4 bColB = sampleBlurred(uTexB, uvB, p * uTransIntensity);
                        bColB.rgb = applyColorAdj(bColB.rgb, uColorAdjB);
                        finalColor = mix(bColB, colA, p);
                    }
                }

                // Fade to/from black
                finalColor.rgb = mix(finalColor.rgb, vec3(0.0), clamp(uBlackFadeAlpha, 0.0, 1.0));

                // Composite Hindi/English text & title overlay
                vec4 ov = texture2D(uOverlayTex, vTexCoord);
                finalColor.rgb = mix(finalColor.rgb, ov.rgb, ov.a);

                gl_FragColor = vec4(finalColor.rgb, 1.0);
            }
        """
    }
}
