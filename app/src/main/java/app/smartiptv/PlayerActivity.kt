package app.smartiptv
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.view.*
import android.widget.FrameLayout
import android.widget.TextView
import androidx.media3.common.*
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlin.math.abs

class PlayerActivity : Activity() {
  companion object { var queue = listOf<Ch>() }
  private var i = 0; private var retries = 0; private var downX = 0f
  private var player: ExoPlayer? = null
  private lateinit var view: PlayerView; private lateinit var info: TextView
  private val hideInfo = Runnable { info.visibility = View.GONE }

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    if (queue.isEmpty()) { finish(); return }
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    view = PlayerView(this).apply { useController = false; setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS) }
    info = TextView(this).apply { textSize = 22f; setTextColor(Color.WHITE); setBackgroundColor(0xCC000000.toInt()); setPadding(40, 24, 40, 24) }
    setContentView(FrameLayout(this).apply { addView(view); addView(info, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)) })
  }

  override fun onStart() {
    super.onStart()
    if (queue.isEmpty()) return
    player = ExoPlayer.Builder(this)
      .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15000, 30000, 1000, 2000).build())
      .build().also { p ->
        view.player = p
        p.addListener(object : Player.Listener {
          override fun onPlayerError(error: PlaybackException) {
            if (retries++ < 2) { p.seekToDefaultPosition(); p.prepare() }
            else show("Канал не открывается (${error.errorCodeName}). Переключите на другой", false)
          }
        })
      }
    tune(0)
  }

  override fun onStop() { player?.release(); player = null; super.onStop() }

  private fun show(s: String, temporary: Boolean = true) {
    info.removeCallbacks(hideInfo); info.text = s; info.visibility = View.VISIBLE
    if (temporary) info.postDelayed(hideInfo, 4000)
  }

  private fun tune(step: Int) {
    i = Math.floorMod(i + step, queue.size); retries = 0
    val c = queue[i]
    player?.apply { setMediaItem(MediaItem.fromUri(c.url)); prepare(); play() }
    val p = Repo.prefs(this)
    val recent = (listOf(c.url) + p.getString("recent", "")!!.split("\n")).distinct().take(20)
    p.edit().putString("last", c.url).putString("recent", recent.joinToString("\n")).apply()
    show("${i + 1}. ${c.name}   ● LIVE\n▲ ${queue[Math.floorMod(i + 1, queue.size)].name}   ▼ ${queue[Math.floorMod(i - 1, queue.size)].name}")
  }

  private fun channelList() {
    AlertDialog.Builder(this).setItems(queue.map { it.name }.toTypedArray()) { _, n -> tune(n - i) }
      .show().apply { listView.setSelection(i); window?.setGravity(Gravity.START) }
  }

  override fun dispatchKeyEvent(e: KeyEvent): Boolean {
    val step = when (e.keyCode) {
      KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_DPAD_UP -> 1
      KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_DPAD_DOWN -> -1
      else -> 0
    }
    val ok = e.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || e.keyCode == KeyEvent.KEYCODE_ENTER
    val pause = e.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
    if (step == 0 && !ok && !pause) return super.dispatchKeyEvent(e)
    if (e.action == KeyEvent.ACTION_UP) {
      if (step != 0) tune(step) else if (ok) channelList() else player?.let { it.playWhenReady = !it.playWhenReady }
    }
    return true
  }

  override fun onTouchEvent(e: MotionEvent): Boolean {
    if (e.action == MotionEvent.ACTION_DOWN) downX = e.x
    if (e.action == MotionEvent.ACTION_UP) {
      val dx = e.x - downX
      if (abs(dx) > 150) tune(if (dx < 0) 1 else -1) else channelList()
    }
    return true
  }
}