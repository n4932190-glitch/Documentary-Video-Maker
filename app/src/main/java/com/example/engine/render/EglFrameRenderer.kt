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
        GLES20.glUniform4f(
            GLES20.glGetUniformLocation(programId, "uFilterAB"),
            adjA.blurRadius / 20f, adjA.sharpness, adjA.opacity, adjB.opacity
        )
        GLES20.glUniform2f(
            GLES20.glGetUniformLocation(programId, "uTexelSize"),
            1f / outputWidth.toFloat(), 1f / outputHeight.toFloat()
        )

        val hasOutgoing = frameState.outgoingClip != null && frameState.transitionEffect != null
        val transCode = if (hasOutgoing) frameState.transitionEffect!!.shaderId else 0
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programId, "uTransType"), transCode)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uTransProgress"), frameState.transitionProgress)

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

            uniform sampler2D uTexA; // Incoming clip
            uniform sampler2D uTexB; // Outgoing clip
            uniform sampler2D uOverlayTex;

            uniform vec4 uZoomA; // scale, focusX, focusY, isFill
            uniform vec4 uZoomB;
            uniform vec3 uAspects; // canvasAspect, aspectA, aspectB

            uniform vec4 uColorAdjA; // brightness, contrast, saturation, temperature
            uniform vec4 uColorAdjB;
            uniform vec4 uFilterAB; // blurNormA, sharpnessA, opacityA, opacityB
            uniform vec2 uTexelSize;

            uniform int uTransType; // 0 = direct cut, 1..32 = TransitionEffect.shaderId
            uniform float uTransProgress; // 0.0 (outgoing B) -> 1.0 (incoming A)

            const float PI = 3.14159265;

            float hash21(vec2 p) {
                p = fract(p * vec2(123.34, 456.21));
                p += dot(p, p + 45.32);
                return fract(p.x * p.y);
            }

            vec2 hash22(vec2 p) {
                float h1 = hash21(p);
                float h2 = hash21(p + 19.37);
                return vec2(h1, h2);
            }

            vec2 mirrorUV(vec2 uv) {
                vec2 m = mod(uv, 2.0);
                return vec2(
                    m.x > 1.0 ? 2.0 - m.x : m.x,
                    m.y > 1.0 ? 2.0 - m.y : m.y
                );
            }

            vec2 mapUV(vec2 screenUv, float canvasAsp, float imgAsp, vec4 zoom) {
                float sc = max(zoom.x, 1.0);
                vec2 focus = vec2(zoom.y, zoom.z);
                vec2 zUv = clamp((screenUv - focus) / sc + focus, 0.0, 1.0);
                vec2 centered = zUv - 0.5;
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
                return centered + 0.5;
            }

            vec3 applyColorAdj(vec3 rgb, vec4 adj) {
                rgb += adj.x;
                rgb = (rgb - 0.5) * adj.y + 0.5;
                float luma = dot(rgb, vec3(0.299, 0.587, 0.114));
                rgb = mix(vec3(luma), rgb, adj.z);
                rgb.r += adj.w * 0.15;
                rgb.b -= adj.w * 0.15;
                return clamp(rgb, 0.0, 1.0);
            }

            vec3 sampleClipScreen(sampler2D tex, vec2 screenUv, float imgAsp, vec4 zoom, vec4 adj, float opacity, bool mirrorEdges) {
                vec2 sUv = mirrorEdges ? mirrorUV(screenUv) : clamp(screenUv, 0.0, 1.0);
                vec2 texUv = mapUV(sUv, uAspects.x, imgAsp, zoom);
                if (texUv.x < 0.0 || texUv.x > 1.0 || texUv.y < 0.0 || texUv.y > 1.0) {
                    return vec3(0.0);
                }
                vec3 rgb = texture2D(tex, texUv).rgb;
                return applyColorAdj(rgb, adj) * opacity;
            }

            vec3 sampleBaseA(vec2 screenUv, bool mirrorEdges) {
                return sampleClipScreen(uTexA, screenUv, uAspects.y, uZoomA, uColorAdjA, uFilterAB.z, mirrorEdges);
            }

            vec3 sampleBaseB(vec2 screenUv, bool mirrorEdges) {
                return sampleClipScreen(uTexB, screenUv, uAspects.z, uZoomB, uColorAdjB, uFilterAB.w, mirrorEdges);
            }

            vec3 sampleClipBlurred(sampler2D tex, vec2 screenUv, float imgAsp, vec4 zoom, vec4 adj, float opacity, float radiusNorm) {
                if (radiusNorm <= 0.005) {
                    return sampleClipScreen(tex, screenUv, imgAsp, zoom, adj, opacity, true);
                }
                float off = radiusNorm * 0.018;
                vec3 sum = sampleClipScreen(tex, screenUv, imgAsp, zoom, adj, opacity, true) * 0.25;
                sum += sampleClipScreen(tex, screenUv + vec2(-off, -off), imgAsp, zoom, adj, opacity, true) * 0.09375;
                sum += sampleClipScreen(tex, screenUv + vec2( off, -off), imgAsp, zoom, adj, opacity, true) * 0.09375;
                sum += sampleClipScreen(tex, screenUv + vec2(-off,  off), imgAsp, zoom, adj, opacity, true) * 0.09375;
                sum += sampleClipScreen(tex, screenUv + vec2( off,  off), imgAsp, zoom, adj, opacity, true) * 0.09375;
                sum += sampleClipScreen(tex, screenUv + vec2(-off, 0.0), imgAsp, zoom, adj, opacity, true) * 0.09375;
                sum += sampleClipScreen(tex, screenUv + vec2( off, 0.0), imgAsp, zoom, adj, opacity, true) * 0.09375;
                sum += sampleClipScreen(tex, screenUv + vec2(0.0, -off), imgAsp, zoom, adj, opacity, true) * 0.09375;
                sum += sampleClipScreen(tex, screenUv + vec2(0.0,  off), imgAsp, zoom, adj, opacity, true) * 0.09375;
                return sum;
            }

            vec3 sampleDirBlur(sampler2D tex, vec2 screenUv, vec2 dir, float imgAsp, vec4 zoom, vec4 adj, float opacity) {
                vec3 acc = vec3(0.0);
                for (int i = -3; i <= 3; i++) {
                    float fi = float(i) / 3.0;
                    acc += sampleClipScreen(tex, screenUv + dir * fi, imgAsp, zoom, adj, opacity, true);
                }
                return acc / 7.0;
            }

            vec3 sampleRadialBlur(sampler2D tex, vec2 screenUv, float strength, float imgAsp, vec4 zoom, vec4 adj, float opacity) {
                vec2 toCenter = screenUv - 0.5;
                vec3 acc = vec3(0.0);
                for (int i = 0; i < 6; i++) {
                    float f = float(i) / 5.0;
                    vec2 sampleUv = 0.5 + toCenter * (1.0 - f * strength);
                    acc += sampleClipScreen(tex, sampleUv, imgAsp, zoom, adj, opacity, true);
                }
                return acc / 6.0;
            }

            vec2 rotateScreenUv(vec2 uv, float angle, float zoomBoost) {
                vec2 d = (uv - 0.5);
                d.x *= uAspects.x;
                float c = cos(angle);
                float s = sin(angle);
                vec2 r = vec2(d.x * c - d.y * s, d.x * s + d.y * c) / max(zoomBoost, 1.0);
                r.x /= uAspects.x;
                return r + 0.5;
            }

            void main() {
                vec3 colA = sampleClipBlurred(uTexA, vTexCoord, uAspects.y, uZoomA, uColorAdjA, uFilterAB.z, uFilterAB.x);
                if (uFilterAB.y > 0.01) {
                    vec3 sharpSample = 5.0 * colA
                        - sampleBaseA(vTexCoord + vec2(uTexelSize.x, 0.0), false)
                        - sampleBaseA(vTexCoord - vec2(uTexelSize.x, 0.0), false)
                        - sampleBaseA(vTexCoord + vec2(0.0, uTexelSize.y), false)
                        - sampleBaseA(vTexCoord - vec2(0.0, uTexelSize.y), false);
                    colA = mix(colA, clamp(sharpSample, 0.0, 1.0), uFilterAB.y * 0.45);
                }

                vec3 finalRgb = colA;

                if (uTransType > 0) {
                    float p = clamp(uTransProgress, 0.0, 1.0);
                    float midPeak = sin(p * PI);
                    vec3 colB = sampleBaseB(vTexCoord, false);

                    if (uTransType == 1) {
                        // 1. Cross Dissolve
                        finalRgb = mix(colB, colA, p);
                    } else if (uTransType == 2) {
                        // 2. Fade to Black
                        if (p < 0.5) {
                            finalRgb = mix(colB, vec3(0.0), p * 2.0);
                        } else {
                            finalRgb = mix(vec3(0.0), colA, (p - 0.5) * 2.0);
                        }
                    } else if (uTransType == 3) {
                        // 3. Fade to White
                        if (p < 0.5) {
                            finalRgb = mix(colB, vec3(1.0), p * 2.0);
                        } else {
                            finalRgb = mix(vec3(1.0), colA, (p - 0.5) * 2.0);
                        }
                    } else if (uTransType == 4) {
                        // 4. Flash
                        float flash = midPeak * exp(-pow((p - 0.48) * 5.2, 2.0));
                        vec3 base = mix(colB, colA, smoothstep(0.25, 0.75, p));
                        finalRgb = clamp(base + vec3(flash * 1.15), 0.0, 1.0);
                    } else if (uTransType == 5) {
                        // 5. Slide Left (A enters from right over B)
                        if (vTexCoord.x >= 1.0 - p) {
                            finalRgb = sampleBaseA(vec2(vTexCoord.x - (1.0 - p), vTexCoord.y), false);
                        } else {
                            finalRgb = colB * (1.0 - 0.15 * p);
                        }
                    } else if (uTransType == 6) {
                        // 6. Slide Right (A enters from left over B)
                        if (vTexCoord.x <= p) {
                            finalRgb = sampleBaseA(vec2(vTexCoord.x + (1.0 - p), vTexCoord.y), false);
                        } else {
                            finalRgb = colB * (1.0 - 0.15 * p);
                        }
                    } else if (uTransType == 7) {
                        // 7. Slide Up (A enters from bottom over B)
                        if (vTexCoord.y >= 1.0 - p) {
                            finalRgb = sampleBaseA(vec2(vTexCoord.x, vTexCoord.y - (1.0 - p)), false);
                        } else {
                            finalRgb = colB * (1.0 - 0.15 * p);
                        }
                    } else if (uTransType == 8) {
                        // 8. Slide Down (A enters from top over B)
                        if (vTexCoord.y <= p) {
                            finalRgb = sampleBaseA(vec2(vTexCoord.x, vTexCoord.y + (1.0 - p)), false);
                        } else {
                            finalRgb = colB * (1.0 - 0.15 * p);
                        }
                    } else if (uTransType == 9) {
                        // 9. Linear Wipe
                        float edge = mix(-0.05, 1.05, p);
                        float reveal = 1.0 - smoothstep(edge - 0.05, edge, vTexCoord.x);
                        finalRgb = mix(colB, colA, reveal);
                    } else if (uTransType == 10) {
                        // 10. Circle Wipe
                        float dist = length((vTexCoord - 0.5) * vec2(uAspects.x, 1.0));
                        float maxR = length(vec2(0.5 * uAspects.x, 0.5)) + 0.06;
                        float r = mix(-0.06, maxR, p);
                        float reveal = 1.0 - smoothstep(r - 0.06, r, dist);
                        finalRgb = mix(colB, colA, reveal);
                    } else if (uTransType == 11) {
                        // 11. Diagonal Wipe
                        float d = (vTexCoord.x + vTexCoord.y) * 0.5;
                        float edge = mix(-0.06, 1.06, p);
                        float reveal = 1.0 - smoothstep(edge - 0.06, edge, d);
                        finalRgb = mix(colB, colA, reveal);
                    } else if (uTransType == 12) {
                        // 12. Clock Wipe
                        vec2 d = vTexCoord - 0.5;
                        float normAng = 0.0;
                        if (abs(d.x) + abs(d.y) > 0.0001) {
                            float ang = atan(d.x, -d.y);
                            normAng = mod(ang + 2.0 * PI, 2.0 * PI) / (2.0 * PI);
                        }
                        float edge = mix(-0.04, 1.04, p);
                        float reveal = 1.0 - smoothstep(edge - 0.04, edge, normAng);
                        if (p <= 0.001) reveal = 0.0;
                        if (p >= 0.999) reveal = 1.0;
                        finalRgb = mix(colB, colA, reveal);
                    } else if (uTransType == 13) {
                        // 13. Zoom In Transition
                        vec2 uvBz = (vTexCoord - 0.5) / (1.0 + p * 0.45) + 0.5;
                        vec2 uvAz = (vTexCoord - 0.5) / (1.0 + (1.0 - p) * 0.15) + 0.5;
                        finalRgb = mix(sampleBaseB(uvBz, false), sampleBaseA(uvAz, false), p);
                    } else if (uTransType == 14) {
                        // 14. Zoom Out Transition
                        vec2 uvBz = (vTexCoord - 0.5) / (1.0 + p * 0.15) + 0.5;
                        vec2 uvAz = (vTexCoord - 0.5) / (1.0 + (1.0 - p) * 0.45) + 0.5;
                        finalRgb = mix(sampleBaseB(uvBz, false), sampleBaseA(uvAz, false), p);
                    } else if (uTransType == 15) {
                        // 15. Zoom Blur
                        float str = midPeak * 0.24;
                        vec3 bBlur = sampleRadialBlur(uTexB, vTexCoord, str, uAspects.z, uZoomB, uColorAdjB, uFilterAB.w);
                        vec3 aBlur = sampleRadialBlur(uTexA, vTexCoord, str, uAspects.y, uZoomA, uColorAdjA, uFilterAB.z);
                        finalRgb = mix(bBlur, aBlur, p);
                    } else if (uTransType == 16) {
                        // 16. Zoom Through
                        vec2 uvBz = (vTexCoord - 0.5) / (1.0 + p * 0.90) + 0.5;
                        vec2 uvAz = (vTexCoord - 0.5) / (1.0 + (1.0 - p) * 0.40) + 0.5;
                        vec3 bSample = sampleBaseB(uvBz, true);
                        vec3 aSample = sampleBaseA(uvAz, true);
                        float glow = midPeak * 0.16 * (1.0 - smoothstep(0.0, 0.7, length(vTexCoord - 0.5)));
                        finalRgb = clamp(mix(bSample, aSample, smoothstep(0.15, 0.85, p)) + vec3(glow), 0.0, 1.0);
                    } else if (uTransType == 17) {
                        // 17. Whip Pan
                        vec2 dir = vec2(midPeak * 0.055, 0.0);
                        if (vTexCoord.x >= 1.0 - p) {
                            vec2 shA = vec2(vTexCoord.x - (1.0 - p), vTexCoord.y);
                            finalRgb = sampleDirBlur(uTexA, shA, dir, uAspects.y, uZoomA, uColorAdjA, uFilterAB.z);
                        } else {
                            vec2 shB = vec2(vTexCoord.x + p, vTexCoord.y);
                            finalRgb = sampleDirBlur(uTexB, shB, dir, uAspects.z, uZoomB, uColorAdjB, uFilterAB.w);
                        }
                    } else if (uTransType == 18) {
                        // 18. Spin
                        float boost = 1.0 + 0.55 * midPeak;
                        vec2 spinUvB = rotateScreenUv(vTexCoord, p * (PI * 0.5), boost);
                        vec2 spinUvA = rotateScreenUv(vTexCoord, -(1.0 - p) * (PI * 0.5), boost);
                        finalRgb = mix(sampleBaseB(spinUvB, true), sampleBaseA(spinUvA, true), p);
                    } else if (uTransType == 19) {
                        // 19. Cube
                        float splitX = 1.0 - p;
                        if (vTexCoord.x < splitX && splitX > 0.001) {
                            float fx = vTexCoord.x / splitX;
                            float shade = mix(0.50, 1.0, splitX);
                            finalRgb = sampleBaseB(vec2(fx, vTexCoord.y), false) * shade;
                        } else if (p > 0.001) {
                            float fx = (vTexCoord.x - splitX) / p;
                            float shade = mix(0.50, 1.0, p);
                            finalRgb = sampleBaseA(vec2(fx, vTexCoord.y), false) * shade;
                        }
                    } else if (uTransType == 20) {
                        // 20. Push
                        if (vTexCoord.x >= 1.0 - p) {
                            finalRgb = sampleBaseA(vec2(vTexCoord.x - (1.0 - p), vTexCoord.y), false);
                        } else {
                            finalRgb = sampleBaseB(vec2(vTexCoord.x + p, vTexCoord.y), false);
                        }
                    } else if (uTransType == 21) {
                        // 21. Motion Blur
                        vec2 dir = vec2(midPeak * 0.042, midPeak * 0.010);
                        vec3 bBlur = sampleDirBlur(uTexB, vTexCoord, dir, uAspects.z, uZoomB, uColorAdjB, uFilterAB.w);
                        vec3 aBlur = sampleDirBlur(uTexA, vTexCoord, dir, uAspects.y, uZoomA, uColorAdjA, uFilterAB.z);
                        finalRgb = mix(bBlur, aBlur, p);
                    } else if (uTransType == 22) {
                        // 22. Gaussian Blur
                        float rad = midPeak * 1.45;
                        vec3 bBlur = sampleClipBlurred(uTexB, vTexCoord, uAspects.z, uZoomB, uColorAdjB, uFilterAB.w, rad);
                        vec3 aBlur = sampleClipBlurred(uTexA, vTexCoord, uAspects.y, uZoomA, uColorAdjA, uFilterAB.z, max(uFilterAB.x, rad));
                        finalRgb = mix(bBlur, aBlur, p);
                    } else if (uTransType == 23) {
                        // 23. Focus Blur
                        float rad = pow(midPeak, 0.7) * 1.65;
                        vec3 bBlur = sampleClipBlurred(uTexB, vTexCoord, uAspects.z, uZoomB, uColorAdjB, uFilterAB.w, rad);
                        vec3 aBlur = sampleClipBlurred(uTexA, vTexCoord, uAspects.y, uZoomA, uColorAdjA, uFilterAB.z, max(uFilterAB.x, rad));
                        vec3 mixed = mix(bBlur, aBlur, p);
                        finalRgb = clamp(mixed * (1.0 + 0.12 * midPeak), 0.0, 1.0);
                    } else if (uTransType == 24) {
                        // 24. Glitch
                        float band = floor(vTexCoord.y * 22.0);
                        float stepSeed = floor(p * 18.0);
                        float h = hash21(vec2(band, stepSeed));
                        float jx = (h - 0.5) * 0.14 * midPeak;
                        float split = 0.022 * midPeak;
                        vec2 gUv = vec2(vTexCoord.x + jx, vTexCoord.y);
                        vec3 glitchB = vec3(
                            sampleBaseB(gUv + vec2(split, 0.0), true).r,
                            sampleBaseB(gUv, true).g,
                            sampleBaseB(gUv - vec2(split, 0.0), true).b
                        );
                        vec3 glitchA = vec3(
                            sampleBaseA(gUv + vec2(split, 0.0), true).r,
                            sampleBaseA(gUv, true).g,
                            sampleBaseA(gUv - vec2(split, 0.0), true).b
                        );
                        float swapThreshold = clamp(p + (h - 0.5) * 0.45 * midPeak, 0.0, 1.0);
                        finalRgb = mix(glitchB, glitchA, smoothstep(0.35, 0.65, swapThreshold));
                    } else if (uTransType == 25) {
                        // 25. Pixelate
                        if (midPeak < 0.02) {
                            finalRgb = mix(colB, colA, p);
                        } else {
                            float grid = mix(180.0, 14.0, midPeak);
                            vec2 pUv = (floor(vTexCoord * vec2(grid * uAspects.x, grid)) + 0.5) / vec2(grid * uAspects.x, grid);
                            finalRgb = mix(sampleBaseB(pUv, true), sampleBaseA(pUv, true), p);
                        }
                    } else if (uTransType == 26) {
                        // 26. Split
                        float halfGap = p * 0.5;
                        float distX = abs(vTexCoord.x - 0.5);
                        if (distX < halfGap) {
                            finalRgb = colA;
                        } else {
                            float shX = vTexCoord.x < 0.5 ? vTexCoord.x + halfGap : vTexCoord.x - halfGap;
                            finalRgb = sampleBaseB(vec2(shX, vTexCoord.y), false);
                        }
                    } else if (uTransType == 27) {
                        // 27. Mask Reveal (Diamond Mask)
                        float d = abs(vTexCoord.x - 0.5) + abs(vTexCoord.y - 0.5);
                        float edge = mix(-0.06, 1.06, p);
                        float reveal = 1.0 - smoothstep(edge - 0.06, edge, d);
                        finalRgb = mix(colB, colA, reveal);
                    } else if (uTransType == 28) {
                        // 28. Shatter
                        vec2 scaled = vTexCoord * vec2(6.0, 4.0);
                        vec2 cell = floor(scaled);
                        vec2 local = fract(scaled);
                        float bestDist = 9.0;
                        vec2 bestCell = cell;
                        for (int dy = -1; dy <= 1; dy++) {
                            for (int dx = -1; dx <= 1; dx++) {
                                vec2 nCell = cell + vec2(float(dx), float(dy));
                                vec2 pt = vec2(float(dx), float(dy)) + 0.15 + 0.70 * hash22(nCell);
                                float d = length(local - pt);
                                if (d < bestDist) {
                                    bestDist = d;
                                    bestCell = nCell;
                                }
                            }
                        }
                        float cellRnd = hash21(bestCell + 3.17);
                        float centerDist = clamp(length(bestCell / vec2(6.0, 4.0) - 0.5) * 1.4, 0.0, 1.0);
                        float thresh = cellRnd * 0.55 + (1.0 - centerDist) * 0.35;
                        float shardProgress = clamp((p * 1.15 - thresh * 0.75) / 0.35, 0.0, 1.0);
                        vec2 dir = normalize(bestCell / vec2(6.0, 4.0) - 0.49 + vec2(0.01));
                        vec3 movingB = sampleBaseB(vTexCoord - dir * shardProgress * 0.12, true);
                        finalRgb = mix(movingB, colA, shardProgress);
                    } else if (uTransType == 29) {
                        // 29. Mosaic
                        vec2 grid = vec2(8.0, 6.0);
                        vec2 cell = floor(vTexCoord * grid);
                        float h = hash21(cell);
                        float wave = (cell.x / 8.0 + cell.y / 6.0) * 0.5;
                        float thresh = h * 0.55 + wave * 0.45;
                        float reveal = smoothstep(thresh - 0.08, thresh + 0.04, p * 1.14 - 0.04);
                        finalRgb = mix(colB, colA, clamp(reveal, 0.0, 1.0));
                    } else if (uTransType == 30) {
                        // 30. Film Dissolve
                        vec3 linB = pow(max(colB, vec3(0.0001)), vec3(2.2));
                        vec3 linA = pow(max(colA, vec3(0.0001)), vec3(2.2));
                        float filmP = smoothstep(0.0, 1.0, p);
                        vec3 mixed = mix(linB, linA, filmP);
                        finalRgb = pow(max(mixed, vec3(0.0001)), vec3(1.0 / 2.2));
                    } else if (uTransType == 31) {
                        // 31. Film Burn
                        vec3 base = mix(colB, colA, smoothstep(0.2, 0.8, p));
                        float blob1 = exp(-pow(length(vTexCoord - vec2(p, 0.35)) * 2.2, 2.0));
                        float blob2 = exp(-pow(length(vTexCoord - vec2(1.0 - p * 0.7, 0.7)) * 2.6, 2.0));
                        float burn = midPeak * clamp(blob1 + blob2 * 0.85, 0.0, 1.3);
                        vec3 burnCol = vec3(1.25, 0.48, 0.08) * burn;
                        finalRgb = clamp(base + burnCol, 0.0, 1.0);
                    } else if (uTransType == 32) {
                        // 32. Light Leak
                        vec3 base = mix(colB, colA, p);
                        float g1 = exp(-pow(length(vTexCoord - vec2(0.18 + p * 0.6, 0.22)) * 1.9, 2.0));
                        float g2 = exp(-pow(length(vTexCoord - vec2(0.85 - p * 0.5, 0.78)) * 2.1, 2.0));
                        vec3 leak = midPeak * (g1 * vec3(1.0, 0.76, 0.30) + g2 * vec3(0.95, 0.32, 0.65));
                        finalRgb = 1.0 - (1.0 - base) * (1.0 - clamp(leak, 0.0, 0.92));
                    }
                }

                // Composite Hindi/English text & title overlay
                vec4 ov = texture2D(uOverlayTex, vTexCoord);
                finalRgb = mix(finalRgb, ov.rgb, ov.a);

                gl_FragColor = vec4(finalRgb, 1.0);
            }
        """
    }
}
