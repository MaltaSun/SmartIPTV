package app.smartiptv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme
import kotlinx.coroutines.delay

class PlayerActivity:ComponentActivity(){
 companion object{
  var queue:List<Ch> = emptyList()
  var startIndex:Int = 0
 }
 private var player:ExoPlayer?=null
 private val playerState=mutableStateOf<ExoPlayer?>(null)
 private val buffering=mutableStateOf(true)
 private val playing=mutableStateOf(true)
 private val current=mutableIntStateOf(0)
 private val controls=mutableStateOf(true)
 private var retries=0
 private var videoView:PlayerView?=null
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  if(queue.isEmpty()){finish();return}
  current.intValue=startIndex.coerceIn(queue.indices)
  window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
  window.decorView.systemUiVisibility=(android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
  setContent{
   MaterialTheme(colorScheme=darkColorScheme()){
    PlayerScreen()
   }
  }
 }
 override fun onStart(){super.onStart();createPlayer()}
 override fun onStop(){videoView?.player=null;playerState.value=null;player?.release();player=null;super.onStop()}
 private fun createPlayer(){
  if(player!=null)return
  val p=ExoPlayer.Builder(this).setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(12000,30000,1000,2000).build()).build()
  player=p;playerState.value=p
  p.addListener(object:Player.Listener{
   override fun onPlaybackStateChanged(state:Int){buffering.value=state==Player.STATE_BUFFERING;playing.value=p.playWhenReady}
   override fun onIsPlayingChanged(isPlaying:Boolean){playing.value=isPlaying}
   override fun onPlayerError(error:PlaybackException){
    buffering.value=false
    if(retries++<1){p.prepare();p.play()}else{retries=0;next(1)}
   }
  })
  playCurrent()
 }
 private fun playCurrent(){
  val c=queue.getOrNull(current.intValue)?:return
  retries=0;buffering.value=true
  player?.apply{setMediaItem(MediaItem.fromUri(c.url));prepare();playWhenReady=true}
  playing.value=true
  val prefs=Repo.prefs(this);val recent=(listOf(c.url)+prefs.getString("recent","").orEmpty().split("\n")).filter{it.isNotBlank()}.distinct().take(30)
  prefs.edit().putString("last",c.url).putString("recent",recent.joinToString("\n")).apply()
 }
 private fun next(delta:Int){if(queue.isEmpty())return;current.intValue=Math.floorMod(current.intValue+delta,queue.size);playCurrent();controls.value=true}
 private fun togglePlay(){player?.let{it.playWhenReady=!it.playWhenReady;playing.value=it.playWhenReady};controls.value=true}
 private fun favorite(){
  val c=queue[current.intValue];val f=(Repo.prefs(this).getStringSet("fav",emptySet())?:emptySet()).toSet()
  Repo.prefs(this).edit().putStringSet("fav",if(c.url in f)f-c.url else f+c.url).apply()
 }
 @Composable private fun PlayerScreen(){
  val p by playerState
  val index by current
  val visible by controls
  val isBuffering by buffering
  val isPlaying by playing
  val ch=queue.getOrNull(index)
  var listOpen by remember{mutableStateOf(false)}
  LaunchedEffect(visible,index){
   if(visible){delay(5000);controls.value=false}
  }
  BackHandler{finish()}
  Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent{event->
   if(event.type==KeyEventType.KeyDown){
    when(event.nativeKeyEvent.keyCode){
     android.view.KeyEvent.KEYCODE_DPAD_LEFT->{next(-1);true}
     android.view.KeyEvent.KEYCODE_DPAD_RIGHT->{next(1);true}
     android.view.KeyEvent.KEYCODE_CHANNEL_UP->{next(1);true}
     android.view.KeyEvent.KEYCODE_CHANNEL_DOWN->{next(-1);true}
     android.view.KeyEvent.KEYCODE_DPAD_CENTER,android.view.KeyEvent.KEYCODE_ENTER->{if(!visible)controls.value=true else togglePlay();true}
     android.view.KeyEvent.KEYCODE_BACK->{finish();true}
     else->{controls.value=true;false}
    }
   }else false
  }.clickable{controls.value=!controls.value}){
   AndroidView(factory={ctx->PlayerView(ctx).apply{useController=false;setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER);player=p;setOnClickListener{controls.value=!controls.value};videoView=this}},update={it.player=p},modifier=Modifier.fillMaxSize())
   if(isBuffering)PlayerLoadingRing(Modifier.align(Alignment.Center))
   AnimatedVisibility(visible,enter=fadeIn(),exit=fadeOut(),modifier=Modifier.fillMaxSize()){
    Box(Modifier.fillMaxSize()){
     Box(Modifier.fillMaxWidth().align(Alignment.TopCenter).background(Color(0xCC080C16)).padding(horizontal=28.dp,vertical=18.dp)){
      Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
       Column(Modifier.weight(1f)){
        Text(ch?.name?:"Канал",color=Color.White,fontSize=20.sp,fontWeight=FontWeight.Bold)
        Text("${index+1} / ${queue.size}   ·   ${ch?.country.orEmpty()}   ·   ${ch?.genre.orEmpty()}",color=Color(0xFF9EB0C9),fontSize=12.sp)
       }
       Text("SMART IPTV  ·  LIVE",color=Color(0xFF35D8FF),fontSize=11.sp,fontWeight=FontWeight.Bold)
      }
     }
     Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().horizontalScroll(rememberScrollState()).background(Color(0xDD080C16)).padding(18.dp),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
      PlayerButton("Назад"){finish()}
      Spacer(Modifier.width(10.dp));PlayerButton("◀ Пред."){next(-1)}
      Spacer(Modifier.width(10.dp));PlayerButton(if(isPlaying)"Ⅱ Пауза" else "▶ Продолжить"){togglePlay()}
      Spacer(Modifier.width(10.dp));PlayerButton("Каналы"){listOpen=true}
      Spacer(Modifier.width(10.dp));PlayerButton("След. ▶"){next(1)}
      Spacer(Modifier.width(10.dp));PlayerButton(if(ch!=null&&ch.url in (Repo.prefs(this@PlayerActivity).getStringSet("fav",emptySet())?:emptySet()))"★ Избранное" else "☆ В избранное"){favorite()}
     }
    }
   }
   if(listOpen){
    Dialog(onDismissRequest={listOpen=false},properties=DialogProperties(usePlatformDefaultWidth=false)){
     Box(Modifier.fillMaxWidth(0.9f).widthIn(max=760.dp).heightIn(max=650.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF111A2B))){
      Column(Modifier.padding(20.dp)){
       Text("СПИСОК КАНАЛОВ",color=Color.White,fontSize=18.sp,fontWeight=FontWeight.Bold)
       androidx.compose.foundation.lazy.LazyColumn{
        items(queue.size){i->
         val item=queue[i]
         Row(Modifier.fillMaxWidth().clickable{current.intValue=i;playCurrent();listOpen=false;controls.value=true}.padding(12.dp),verticalAlignment=Alignment.CenterVertically){
          Text(if(i==index)"▶" else " ",color=Color(0xFF35D8FF))
          Spacer(Modifier.width(8.dp));Text(item.name,color=if(i==index)Color(0xFF35D8FF)else Color.White)
         }
        }
       }
       Button(onClick={listOpen=false}){Text("Закрыть")}
      }
     }
    }
   }
  }
 }
 @Composable private fun PlayerButton(label:String,onClick:()->Unit){
 Box(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF1D2A40)).clickable(onClick=onClick).focusable().padding(horizontal=15.dp,vertical=12.dp)){
  Text(label,color=Color.White,fontSize=13.sp)
 }
}
}

@androidx.compose.runtime.Composable
private fun PlayerLoadingRing(modifier:Modifier=Modifier){
 androidx.compose.foundation.Canvas(modifier.size(48.dp)){
  drawArc(color=Color(0xFF35D8FF),startAngle=-90f,sweepAngle=270f,useCenter=false,style=androidx.compose.ui.graphics.drawscope.Stroke(width=4.dp.toPx(),cap=androidx.compose.ui.graphics.StrokeCap.Round))
 }
}
