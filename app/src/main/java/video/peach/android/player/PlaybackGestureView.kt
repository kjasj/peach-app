package video.peach.android.player

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import video.peach.android.data.formatClock
import kotlin.math.abs

/** 触摸事件只由一个状态机消费；控制栏是独立的 Compose 命中区域。 */
class PlaybackGestureView(context: Context) : View(context) {
    var controller: PlaybackViewModel? = null
    var onHint: (String) -> Unit = {}
    private val handler = Handler(Looper.getMainLooper())
    private var startX = 0f
    private var startY = 0f
    private var startPosition = 0L
    private var previewPosition = 0L
    private var brightness = .5f
    private var volume = 0
    private var moved = false
    private var held = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val hold = Runnable {
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        controller?.hold()
        held = true
        onHint("")
    }
    private val detector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            if (!moved && !held) performClick()
            return true
        }
        override fun onDoubleTap(e: MotionEvent): Boolean {
            handler.removeCallbacks(hold)
            controller?.releaseGesture()
            val target = controller ?: return true
            val currentPos = target.player?.currentPosition ?: 0L
            if (e.x < width * 0.35f) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                target.seek(currentPos - 10000)
                onHint("快退 10 秒 ⏪")
            } else if (e.x > width * 0.65f) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                target.seek(currentPos + 10000)
                onHint("快进 10 秒 ⏩")
            } else {
                target.toggle()
            }
            return true
        }
    }).apply { setIsLongpressEnabled(false) }

    init {
        isClickable = true
        contentDescription = "视频画面，激活显示或隐藏控制栏"
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val vm = controller ?: return false
        if (vm.state.value.locked) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = event.x
                startY = event.y
                startPosition = vm.player?.currentPosition ?: 0
                previewPosition = startPosition
                moved = false
                held = false
                brightness = (context as? Activity)?.window?.attributes?.screenBrightness?.takeIf { it >= 0 } ?: .5f
                volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                vm.press()
                handler.postDelayed(hold, 350)
                parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - startX
                val dy = event.y - startY
                if (abs(dx) > slop || abs(dy) > slop) {
                    handler.removeCallbacks(hold)
                    if (vm.gestures.drag(abs(dx) >= abs(dy), startX < width / 2f)) {
                        moved = true
                        when (vm.gestures.mode) {
                            GestureMachine.Mode.SEEK -> {
                                val span = (vm.state.value.duration / 4).coerceIn(30000, 300000)
                                previewPosition = (startPosition + (dx / width.coerceAtLeast(1) * span).toLong()).coerceIn(0, vm.state.value.duration.coerceAtLeast(startPosition))
                                onHint("${formatClock(previewPosition)} / ${formatClock(vm.state.value.duration)}")
                            }
                            GestureMachine.Mode.BRIGHTNESS -> {
                                val value = (brightness - dy / height.coerceAtLeast(1)).coerceIn(.02f, 1f)
                                (context as? Activity)?.window?.let { window -> window.attributes = window.attributes.apply { screenBrightness = value } }
                                onHint("亮度 ${(value * 100).toInt()}%")
                            }
                            GestureMachine.Mode.VOLUME -> {
                                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                val value = (volume - dy / height.coerceAtLeast(1) * max).toInt().coerceIn(0, max)
                                audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
                                onHint("音量 ${value * 100 / max.coerceAtLeast(1)}%")
                            }
                            else -> Unit
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(hold)
                if (event.actionMasked == MotionEvent.ACTION_UP && vm.gestures.mode == GestureMachine.Mode.SEEK) vm.seek(previewPosition)
                vm.releaseGesture()
                onHint("")
                parent.requestDisallowInterceptTouchEvent(false)
                if (moved || held) {
                    val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                    detector.onTouchEvent(cancel)
                    cancel.recycle()
                }
            }
        }
        if (!moved && !held) detector.onTouchEvent(event)
        return true
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacksAndMessages(null)
        controller?.releaseGesture()
        super.onDetachedFromWindow()
    }

    override fun performClick(): Boolean {
        super.performClick()
        controller?.controls()
        return true
    }
}
