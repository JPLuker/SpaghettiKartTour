package com.izzy.kart

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.Build
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout

/** Plays one bundled, muted clip for the selected controls. No stream or background decoder. */
internal class ControlPreviewView(context: Context, initialStyle: Int) : FrameLayout(context),
    TextureView.SurfaceTextureListener {
    private val diagram = ControlDemoView(context, initialStyle)
    private val video = TextureView(context)
    private var playback: MediaPlayer? = null
    private var surface: Surface? = null
    private var visibleNow = false

    var style = initialStyle
        set(value) {
            if (field == value) return
            field = value
            diagram.style = value
            contentDescription = diagram.contentDescription
            stopVideo()
            startVideo()
        }

    init {
        tag = "control-demo"
        contentDescription = diagram.contentDescription
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        diagram.tag = null
        diagram.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setBackgroundColor(0xFF111C38.toInt())
        video.isOpaque = false
        video.surfaceTextureListener = this
        video.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(video, LayoutParams(-1, -1))
        // Keep the texture drawable beneath the fallback so Android creates its surface.
        addView(diagram, LayoutParams(-1, -1))
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        visibleNow = isVisible
        if (isVisible) startVideo() else stopVideo()
    }

    override fun onDetachedFromWindow() {
        visibleNow = false
        stopVideo()
        super.onDetachedFromWindow()
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) = startVideo()

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        playback?.let { fit(it.videoWidth, it.videoHeight) }
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        stopVideo()
        return true
    }

    private fun startVideo() {
        val texture = video.surfaceTexture ?: return
        if (!visibleNow || playback != null || (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())) return
        // Missing clips in development builds retain the already shipped gesture diagram.
        val clip = runCatching { context.assets.openFd(clipPath(style)) }.getOrNull() ?: return
        runCatching {
            clip.use { fd ->
                val player = MediaPlayer()
                playback = player
                surface = Surface(texture)
                player.setSurface(surface)
                player.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                player.isLooping = true
                player.setVolume(0f, 0f)
                player.setOnVideoSizeChangedListener { active, w, h -> if (playback === active) fit(w, h) }
                player.setOnPreparedListener { active -> if (playback === active && visibleNow) active.start() }
                player.setOnInfoListener { active, info, _ ->
                    if (playback === active && info == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                        diagram.visibility = View.INVISIBLE
                    }
                    false
                }
                player.setOnErrorListener { active, _, _ ->
                    if (playback === active) stopVideo()
                    true
                }
                player.prepareAsync()
            }
        }.onFailure { stopVideo() }
    }

    private fun stopVideo() {
        val player = playback
        playback = null
        player?.release()
        surface?.release()
        surface = null
        diagram.visibility = View.VISIBLE
    }

    private fun fit(clipWidth: Int, clipHeight: Int) {
        if (clipWidth <= 0 || clipHeight <= 0 || video.width <= 0 || video.height <= 0) return
        val scale = minOf(video.width.toFloat() / clipWidth, video.height.toFloat() / clipHeight)
        video.setTransform(Matrix().apply {
            setScale(clipWidth * scale / video.width, clipHeight * scale / video.height,
                video.width / 2f, video.height / 2f)
        })
    }

    companion object {
        internal fun clipPath(style: Int) = "control-previews/" + when (style) {
            TourSettings.DRIFT_TOUR_STEERING -> "tour-steering.mp4"
            TourSettings.DRIFT_TOUR -> "tour-drifting.mp4"
            TourSettings.DRIFT_TILT -> "tilt.mp4"
            else -> "signature.mp4"
        }
    }
}
