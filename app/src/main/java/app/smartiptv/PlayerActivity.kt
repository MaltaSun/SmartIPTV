package app.smartiptv
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.media3.common.*
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

class PlayerActivity:Activity(){
 companion object{var queue=listOf<Ch>()}
 private var i=0;private var retries=0;private lateinit var video:PlayerView;private lateinit var info:TextView;private lateinit var favButton:Button;private var player:ExoPlayer?=null
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
 override fun onCreate(b:Bundle?){super.onCreate(b);if(queue.isEmpty()){finish();return};window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
 video=PlayerView(this).apply{useController=false;setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)}
 info=TextView(this).apply{setTextColor(Color.WHITE);textSize=16f;setPadding(dp(12),dp(8),dp(12),dp(8));setBackgroundColor(0xCC11131A.toInt())}
 val bar=LinearLayout(this).apply{gravity=Gravity.CENTER;setBackgroundColor(0xDD11131A.toInt())}
 fun btn(t:String,f:()->Unit){bar.addView(Button(this).apply{text=t;isAllCaps=false;textSize=12f;setOnClickListener{f()}})}
 btn("Назад"){finish()};btn("◀ Пред."){tune(-1)};btn("Список"){channelList()};btn("След. ▶"){tune(1)}
 favButton=Button(this).apply{isAllCaps=false;textSize=12f;setOnClickListener{toggleFav()}};bar.addView(favButton)
 btn("Пауза / ▶"){player?.let{it.playWhenReady=!it.playWhenReady}}
 val root=FrameLayout(this);root.addView(video,FrameLayout.LayoutParams(-1,-1));root.addView(info,FrameLayout.LayoutParams(-1,-2,Gravity.TOP));root.addView(bar,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));setContentView(root)
 }
 override fun onStart(){super.onStart();if(queue.isEmpty())return;player=ExoPlayer.Builder(this).setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15000,30000,1000,2000).build()).build().also{p->video.player=p;p.addListener(object:Player.Listener{override fun onPlayerError(e:PlaybackException){if(retries++<2){p.seekToDefaultPosition();p.prepare()}else info.text="Канал недоступен. Переключите на следующий"}})};tune(0)}
 override fun onStop(){player?.release();player=null;super.onStop()}
 private fun updateInfo(){val c=queue[i];info.text=(i+1).toString()+" / "+queue.size+"   "+c.name+"\n"+c.country+" · "+c.genre+" · "+c.type;val f=Repo.prefs(this).getStringSet("fav",emptySet())?:emptySet();favButton.text=if(c.url in f)"★ В избранном" else "☆ В избранное"}
 private fun toggleFav(){val c=queue[i];val f=(Repo.prefs(this).getStringSet("fav",emptySet())?:emptySet()).toSet();Repo.prefs(this).edit().putStringSet("fav",if(c.url in f)f-c.url else f+c.url).apply();updateInfo()}
 private fun tune(step:Int){if(queue.isEmpty())return;i=Math.floorMod(i+step,queue.size);retries=0;val c=queue[i];player?.apply{setMediaItem(MediaItem.fromUri(c.url));prepare();play()};val p=Repo.prefs(this);val recent=(listOf(c.url)+p.getString("recent","")!!.split("\n")).distinct().take(20);p.edit().putString("last",c.url).putString("recent",recent.joinToString("\n")).apply();updateInfo()}
 private fun channelList(){AlertDialog.Builder(this).setTitle("Выберите канал").setSingleChoiceItems(queue.map{it.name}.toTypedArray(),i){d,n->d.dismiss();tune(n-i)}.setNegativeButton("Закрыть",null).show()}
 override fun dispatchKeyEvent(e:KeyEvent):Boolean{val step=when(e.keyCode){KeyEvent.KEYCODE_CHANNEL_UP,KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_UP->1;KeyEvent.KEYCODE_CHANNEL_DOWN,KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_DOWN->-1;else->0};val select=e.keyCode==KeyEvent.KEYCODE_DPAD_CENTER||e.keyCode==KeyEvent.KEYCODE_ENTER
 if(step==0&&!select&&e.keyCode!=KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)return super.dispatchKeyEvent(e)
 if(e.action==KeyEvent.ACTION_UP){if(step!=0)tune(step) else if(select)channelList() else player?.let{it.playWhenReady=!it.playWhenReady}}
 return true}
}
