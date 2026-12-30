package app.smartiptv

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
private val Night = Color(0xFF080B13)
private val Panel = Color(0xFF121A2A)
private val Accent = Color(0xFF37D7FF)
private val Violet = Color(0xFF9B72FF)
private val Muted = Color(0xFF9AA9C1)

class MainActivity : ComponentActivity() {
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  Daily.schedule(this)
  Daily.now(this)
  setContent {
   MaterialTheme(colorScheme = darkColorScheme(
    primary=Accent,secondary=Violet,background=Night,surface=Panel,
    onPrimary=Color(0xFF061018),onBackground=Color.White,onSurface=Color.White
   )) {
    SmartIptvHome(
     loadCached={Repo.load(this)},
     refresh={progress,phase->
      withContext(Dispatchers.IO){
       Repo.update(this@MainActivity){p,s->Handler(Looper.getMainLooper()).post{progress(p);phase(s)}}
      }
      Repo.load(this@MainActivity)
     },
     onPlay={channels,start->
      PlayerActivity.queue=channels
      PlayerActivity.startIndex=start
      startActivity(Intent(this,PlayerActivity::class.java))
     }
    )
   }
  }
 }
}

@Composable
private fun SmartIptvHome(
 loadCached:()->List<Ch>,
 refresh:suspend ( (Int)->Unit,(String)->Unit )->List<Ch>,
 onPlay:(List<Ch>,Int)->Unit
){
 val context= LocalContext.current
 val scope= rememberCoroutineScope()
 var channels by remember{mutableStateOf(emptyList<Ch>())}
 var isLoading by remember{mutableStateOf(true)}
 var progress by remember{mutableIntStateOf(0)}
 var phase by remember{mutableStateOf("Подготовка каталогов")}
 var error by remember{mutableStateOf("")}
 var query by remember{mutableStateOf("")}
 var country by remember{mutableStateOf("Все страны")}
 var genre by remember{mutableStateOf("Все жанры")}
 var kind by remember{mutableStateOf("Все типы")}
 var language by remember{mutableStateOf("Все языки")}
 var favoritesOnly by remember{mutableStateOf(false)}
 var filterDialog by remember{mutableStateOf("")}
 var showSources by remember{mutableStateOf(false)}
 var showXtream by remember{mutableStateOf(false)}
 var showEpg by remember{mutableStateOf(false)}
 var epg by remember{mutableStateOf<Map<String,List<EpgProgram>>>(emptyMap())}
 var activeEpg by remember{mutableStateOf<EpgProgram?>(null)}
 var busyAction by remember{mutableStateOf(false)}
 var sourceEnabled by remember{mutableStateOf(Repo.enabledSources(context))}
 var favorites by remember { mutableStateOf((Repo.prefs(context).getStringSet("fav",emptySet())?:emptySet()).toSet()) }
 fun toggleFavorite(url:String){favorites=if(url in favorites)favorites-url else favorites+url;Repo.prefs(context).edit().putStringSet("fav",favorites).apply()}

 fun startRefresh(){
  scope.launch{
   isLoading=true;error="";progress=0;phase="Подключаемся к источникам"
   try{
    channels=refresh({progress=it},{phase=it})
    if(channels.isEmpty())error="Каталоги пока пусты. Проверь интернет или настройки источников."
   }catch(e:Exception){error=e.message?: "Не удалось загрузить IPTV-каталоги"}
   isLoading=false
  }
 }
 LaunchedEffect(Unit){
  channels=withContext(Dispatchers.IO){loadCached()}
  val stale=System.currentTimeMillis()-Repo.prefs(context).getLong("updated",0)>6*3600_000
  if(channels.isEmpty()||stale)startRefresh() else isLoading=false
 }
 LaunchedEffect(Unit){while(true){delay(15000);if(channels.isNotEmpty())channels=channels.toList()}}
 val filtered=remember(channels,query,country,genre,kind,language,favoritesOnly,favorites){
  channels.filter{c->
   (!favoritesOnly||c.url in favorites)&&
   (query.isBlank()||listOf(c.name,c.group,c.country,c.language,c.genre).any{it.contains(query,true)})&&
   (country=="Все страны"||c.country==country)&&
   (genre=="Все жанры"||c.genre==genre)&&
   (kind=="Все типы"||c.type==kind)&&
   (language=="Все языки"||c.language==language)
  }
 }
 val verified=remember(filtered){filtered.filter{it.isFree&&Repo.isWorking(context,it)}.distinctBy{it.url}}
 val rest=remember(filtered,verified){filtered.filterNot{it.url in verified.map(Ch::url).toSet()}.distinctBy{it.url}}
 val countries=remember(channels){listOf("Все страны")+channels.map{it.country}.filter{it!="Не указана"}.distinct().sorted()}
 val languages=remember(channels){listOf("Все языки")+channels.map{it.language}.filter{it!="Не указан"}.distinct().sorted()}
 val genres=listOf("Все жанры","Музыка","Новости","Спорт","Кино","Детские","Познавательные","Развлекательные","Другое")
 val kinds=listOf("Все типы","ТВ","Радио","YouTube","Twitch")

 Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF11182B),Night,Color(0xFF070910))))){
  if(channels.isEmpty()&&isLoading){
   LoadingScreen(progress,phase)
  }else{
   Column(Modifier.fillMaxSize().padding(horizontal=28.dp, vertical=18.dp)){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
     Column {
      Text("SMART IPTV",fontSize=27.sp,fontWeight=FontWeight.Black,color=Color.White,letterSpacing=2.sp)
      Text("LIVE TELEVISION  ·  RADIO  ·  WORLDWIDE",fontSize=10.sp,color=Accent,letterSpacing=1.6.sp)
     }
     Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
      TopAction("★ Избранное",favoritesOnly){favoritesOnly=!favoritesOnly}
      TopAction("Источники"){showSources=true}
      TopAction("Xtream"){showXtream=true}
      TopAction("EPG"){showEpg=true}
      TopAction("Обновить"){startRefresh()}
     }
    }
    Spacer(Modifier.height(16.dp))
    BoxWithConstraints(Modifier.fillMaxWidth()){
     if(maxWidth<760.dp){
      Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
       SearchBox(query,{query=it},Modifier.fillMaxWidth())
       Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        FilterPill("Страна",country){filterDialog="country"};FilterPill("Жанр",genre){filterDialog="genre"}
        FilterPill("Тип",kind){filterDialog="kind"};FilterPill("Язык",language){filterDialog="language"}
       }
      }
     }else{
      Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
       SearchBox(query,{query=it},Modifier.weight(1f))
       FilterPill("Страна",country){filterDialog="country"};FilterPill("Жанр",genre){filterDialog="genre"}
       FilterPill("Тип",kind){filterDialog="kind"};FilterPill("Язык",language){filterDialog="language"}
      }
     }
    }
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
     Text("Найдено: ${filtered.size} каналов",fontSize=13.sp,color=Muted)
     Text(if(isLoading)"$phase · $progress%" else "Каталог обновлён: "+SimpleDateFormat("dd.MM HH:mm",Locale.getDefault()).format(Date(Repo.prefs(context).getLong("updated",0))),fontSize=12.sp,color=Muted)
    }
    if(isLoading){
     Spacer(Modifier.height(6.dp));ProgressTrack(progress)
    }
    if(error.isNotBlank()){
     Text(error,color=Color(0xFFFF9A9A),modifier=Modifier.padding(vertical=8.dp))
     Button(onClick={startRefresh()}){Text("Повторить загрузку")}
    }
    LazyColumn(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(bottom=24.dp)){
     if(verified.isNotEmpty()){
      item { SectionTitle("БЕСПЛАТНЫЕ · ПРОВЕРЕННЫЕ", "Доступность подтверждена последней проверкой · ${verified.size}") }
      item { ChannelCarousel(verified,favorites,epg,onPlay,{url->toggleFavorite(url)}) }
     }
     item { SectionTitle(if(verified.isEmpty())"КАТАЛОГ КАНАЛОВ" else "ОСТАЛЬНЫЕ КАНАЛЫ","Все прочие доступные источники · ${rest.size}") }
     item { ChannelCarousel(rest,favorites,epg,onPlay,{url->toggleFavorite(url)}) }
     if(filtered.isEmpty()&&!isLoading)item{Text("По выбранным фильтрам ничего не найдено",color=Muted,modifier=Modifier.padding(30.dp))}
    }
   }
  }
  if(isLoading&&channels.isNotEmpty()){
   Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xEE10182A)).padding(horizontal=28.dp,vertical=10.dp)){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(phase,color=Color.White,fontSize=12.sp);Text("$progress%",color=Accent,fontSize=12.sp)}
    androidx.tv.material3.LinearProgressIndicator(progress={progress/100f},modifier=Modifier.fillMaxWidth().height(3.dp))
   }
  }
 }
 if(filterDialog.isNotBlank()){
  val opts=when(filterDialog){"country"->countries;"genre"->genres;"kind"->kinds;else->languages}
  val selected=when(filterDialog){"country"->country;"genre"->genre;"kind"->kind;else->language}
  ChoiceDialog("Выбрать "+when(filterDialog){"country"->"страну";"genre"->"жанр";"kind"->"тип";else->"язык"},opts,selected,{v->
   when(filterDialog){"country"->country=v;"genre"->genre=v;"kind"->kind=v;else->language=v};filterDialog=""
  },{filterDialog=""})
 }
 if(showSources)SourcesDialog(sourceEnabled,{sourceEnabled=it;Repo.prefs(context).edit().putStringSet("enabled_sources",it).apply();showSources=false;startRefresh()},{showSources=false})
 if(showXtream)XtreamDialog({base,user,pass->
  scope.launch{busyAction=true;try{val loaded=withContext(Dispatchers.IO){XtreamClient.load(base,user,pass)};channels=(channels+loaded).distinctBy{it.url};showXtream=false}catch(e:Exception){error=e.message?:"Ошибка подключения к Xtream"};busyAction=false}
 },{showXtream=false},busyAction)
 if(showEpg)EpgDialog({url->
  scope.launch{busyAction=true;try{epg=withContext(Dispatchers.IO){XmltvRepository.fetch(url)};showEpg=false}catch(e:Exception){error=e.message?:"Ошибка загрузки XMLTV"};busyAction=false}
 },{showEpg=false},busyAction)
}

@Composable private fun LoadingScreen(progress:Int,phase:String){
 Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF151D35),Night))),contentAlignment=Alignment.Center){
  Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.widthIn(max=480.dp).padding(28.dp)){
   Text("SMART IPTV",fontSize=36.sp,fontWeight=FontWeight.Black,color=Color.White,letterSpacing=3.sp)
   Spacer(Modifier.height(12.dp));Text("WORLDWIDE STREAMING",fontSize=11.sp,color=Accent,letterSpacing=3.sp)
   Spacer(Modifier.height(38.dp))
   androidx.tv.material3.LinearProgressIndicator(progress={progress/100f},modifier=Modifier.fillMaxWidth().height(5.dp))
   Spacer(Modifier.height(12.dp))
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(phase,color=Muted,fontSize=13.sp);Text("$progress%",color=Accent,fontWeight=FontWeight.Bold)}
   Spacer(Modifier.height(8.dp));Text("Подготавливаем телеканалы и программы передач",color=Muted,fontSize=11.sp)
  }
 }
}

@Composable private fun TopAction(label:String,selected:Boolean=false,onClick:()->Unit){
 Surface(modifier=Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick=onClick).focusable(),color=if(selected)Color(0xFF1E4860)else Panel,shape=RoundedCornerShape(14.dp)){
  Text(label,color=if(selected)Accent else Color.White,fontSize=12.sp,modifier=Modifier.padding(horizontal=13.dp,vertical=10.dp))
 }
}
@Composable private fun SearchBox(value:String,onChange:(String)->Unit,modifier:Modifier=Modifier){
 Row(modifier.clip(RoundedCornerShape(14.dp)).background(Panel).padding(horizontal=14.dp,vertical=11.dp),verticalAlignment=Alignment.CenterVertically){
  Text("⌕",fontSize=21.sp,color=Accent);Spacer(Modifier.width(8.dp))
  Box(Modifier.weight(1f)){
   if(value.isEmpty())Text("Поиск по названию, стране, жанру…",fontSize=13.sp,color=Muted)
   BasicTextField(value,onChange,singleLine=true,textStyle=androidx.compose.ui.text.TextStyle(color=Color.White,fontSize=14.sp),modifier=Modifier.fillMaxWidth())
  }
 }
}
@Composable private fun FilterPill(label:String,value:String,onClick:()->Unit){
 Surface(modifier=Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick=onClick).focusable(),color=Panel,shape=RoundedCornerShape(14.dp)){
  Column(Modifier.padding(horizontal=12.dp,vertical=6.dp)){
   Text(label.uppercase(),fontSize=9.sp,color=Muted,letterSpacing=1.sp)
   Text(value,fontSize=12.sp,color=Accent,maxLines=1,overflow=TextOverflow.Ellipsis)
  }
 }
}
@Composable private fun SectionTitle(title:String,subtitle:String){
 Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.SpaceBetween){
  Text(title,fontSize=15.sp,color=Color.White,fontWeight=FontWeight.Bold,letterSpacing=1.1.sp)
  Text(subtitle,fontSize=10.sp,color=Muted)
 }
}
@Composable private fun ChannelCarousel(items:List<Ch>,favorites:Set<String>,epg:Map<String,List<EpgProgram>>,onPlay:(List<Ch>,Int)->Unit,onFavorite:(String)->Unit){
 LazyRow(horizontalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(vertical=5.dp)){
  items(items,key={it.url}){ch->
   val position=items.indexOf(ch)
   ChannelTile(ch,ch.url in favorites,epg[ch.tvgId]?.firstOrNull{System.currentTimeMillis()>=it.start&&System.currentTimeMillis()<it.stop},{
    onPlay(items,position)
   },{onFavorite(ch.url)})
  }
 }
}
@Composable private fun ChannelTile(ch:Ch,favorite:Boolean,program:EpgProgram?,onClick:()->Unit,onFavorite:()->Unit){
 Surface(modifier=Modifier.width(190.dp).height(136.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick=onClick).focusable(),color=Color(0xFF151E30),shape=RoundedCornerShape(16.dp)){
  Column(Modifier.fillMaxSize().padding(12.dp),verticalArrangement=Arrangement.SpaceBetween){
   Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween,modifier=Modifier.fillMaxWidth()){
    AsyncImage(model=ch.logo,contentDescription=null,modifier=Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)))
    Text(if(ch.url.isNotBlank())"LIVE" else "",fontSize=9.sp,color=Accent,fontWeight=FontWeight.Bold)
    Text(if(favorite)"★" else "☆",fontSize=20.sp,color=Color(0xFFFFD166),modifier=Modifier.clickable{onFavorite()})
   }
   Column{
    Text(ch.name,fontSize=14.sp,color=Color.White,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
    Text(program?.title?: "${ch.country} · ${ch.genre}",fontSize=10.sp,color=Muted,maxLines=1,overflow=TextOverflow.Ellipsis)
   }
  }
 }
}

@Composable private fun ChoiceDialog(title:String,options:List<String>,selected:String,onSelect:(String)->Unit,onDismiss:()->Unit){
 Dialog(onDismissRequest=onDismiss,properties=DialogProperties(usePlatformDefaultWidth=false)){
  Surface(color=Panel,shape=RoundedCornerShape(22.dp),modifier=Modifier.fillMaxWidth(0.55f).heightIn(max=620.dp)){
   Column(Modifier.padding(22.dp)){
    Text(title,fontSize=20.sp,fontWeight=FontWeight.Bold,color=Color.White)
    Spacer(Modifier.height(12.dp))
    LazyColumn(verticalArrangement=Arrangement.spacedBy(4.dp)){
     items(options){option->Surface(modifier=Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable{onSelect(option)}.focusable(),color=if(option==selected)Color(0xFF1B465C)else Color.Transparent,shape=RoundedCornerShape(10.dp)){
      Text((if(option==selected)"✓  " else "")+option,color=if(option==selected)Accent else Color.White,modifier=Modifier.padding(12.dp),fontSize=14.sp)
     }}
    }
   }
  }
 }
}
@Composable private fun SourcesDialog(enabled:Set<String>,onSave:(Set<String>)->Unit,onDismiss:()->Unit){
 var selected by remember(enabled){mutableStateOf(enabled)}
 Dialog(onDismissRequest=onDismiss,properties=DialogProperties(usePlatformDefaultWidth=false)){
  Surface(color=Panel,shape=RoundedCornerShape(22.dp),modifier=Modifier.fillMaxWidth(0.62f).heightIn(max=650.dp)){
   Column(Modifier.padding(22.dp)){
    Text("ИСТОЧНИКИ КАНАЛОВ",fontSize=20.sp,color=Color.White,fontWeight=FontWeight.Bold)
    LazyColumn(Modifier.weight(1f,false)){items(Repo.sources){src->
     val on=src.id in selected
     Row(Modifier.fillMaxWidth().clickable{selected=if(on)selected-src.id else selected+src.id}.padding(vertical=9.dp),verticalAlignment=Alignment.CenterVertically){
      Text(if(on)"●" else "○",color=if(on)Accent else Muted,fontSize=20.sp)
      Spacer(Modifier.width(12.dp));Column(Modifier.weight(1f)){Text(src.name,color=Color.White,fontSize=14.sp);Text(src.description,color=Muted,fontSize=11.sp)}
      Text(Repo.status(LocalContext.current).getString(src.id+"_state","не загружен")?:"",color=Muted,fontSize=10.sp)
     }
    }}
    Row(horizontalArrangement=Arrangement.End,modifier=Modifier.fillMaxWidth()){
     Button(onClick=onDismiss){Text("Отмена")}
     Spacer(Modifier.width(8.dp));Button(onClick={if(selected.isNotEmpty())onSave(selected)}){Text("Сохранить")}
    }
   }
  }
 }
}
@Composable private fun XtreamDialog(onConnect:(String,String,String)->Unit,onDismiss:()->Unit,busy:Boolean){
 var base by remember{mutableStateOf("")};var user by remember{mutableStateOf("")};var pass by remember{mutableStateOf("")}
 FormDialog("XTREAM CODES API",onDismiss){
  FormInput("Адрес сервера",base,{base=it},"http://example.com:8080")
  FormInput("Логин",user,{user=it},"Username")
  FormInput("Пароль",pass,{pass=it},"Password",true)
  Text("Учётные данные используются только для запроса и не сохраняются в приложении.",fontSize=11.sp,color=Muted)
  Button(onClick={if(base.isNotBlank()&&user.isNotBlank()&&pass.isNotBlank())onConnect(base,user,pass)},enabled=!busy){Text(if(busy)"Подключение…" else "Загрузить каналы")}
 }
}
@Composable private fun EpgDialog(onLoad:(String)->Unit,onDismiss:()->Unit,busy:Boolean){
 var url by remember{mutableStateOf("")}
 FormDialog("ЗАГРУЗКА EPG · XMLTV",onDismiss){
  FormInput("Ссылка на XMLTV",url,{url=it},"https://example.com/epg.xml")
  Text("Поддерживаются XMLTV-файлы с расписанием передач.",fontSize=11.sp,color=Muted)
  Button(onClick={if(url.startsWith("http"))onLoad(url)},enabled=!busy){Text(if(busy)"Загрузка…" else "Загрузить программу")}
 }
}
@Composable private fun FormDialog(title:String,onDismiss:()->Unit,content:@Composable ColumnScope.()->Unit){
 Dialog(onDismissRequest=onDismiss,properties=DialogProperties(usePlatformDefaultWidth=false)){
  Surface(color=Panel,shape=RoundedCornerShape(22.dp),modifier=Modifier.fillMaxWidth(0.55f)){
   Column(Modifier.padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
    Text(title,color=Color.White,fontSize=19.sp,fontWeight=FontWeight.Bold);content()
    Button(onClick=onDismiss){Text("Закрыть")}
   }
  }
 }
}
@Composable private fun FormInput(label:String,value:String,onChange:(String)->Unit,placeholder:String,secret:Boolean=false){
 Column(verticalArrangement=Arrangement.spacedBy(5.dp)){
  Text(label,color=Muted,fontSize=11.sp)
  BasicTextField(value,onChange,singleLine=true,visualTransformation=if(secret)PasswordVisualTransformation()else VisualTransformation.None,textStyle=androidx.compose.ui.text.TextStyle(color=Color.White,fontSize=14.sp),modifier=Modifier.fillMaxWidth().background(Color(0xFF202B40),RoundedCornerShape(10.dp)).padding(12.dp),decorationBox={inner->
   Box{if(value.isEmpty())Text(placeholder,color=Color(0xFF697B98),fontSize=13.sp);inner()}
  })
 }
}

@Composable private fun ProgressTrack(progress:Int){
 Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF263349))){
  Box(Modifier.fillMaxWidth(progress.coerceIn(0,100)/100f).fillMaxHeight().background(Accent))
 }
}
@Composable private fun LoadingRing(modifier:Modifier=Modifier){
 androidx.compose.foundation.Canvas(modifier.size(48.dp)){
  drawArc(color=Accent,startAngle=-90f,sweepAngle=270f,useCenter=false,style=androidx.compose.ui.graphics.drawscope.Stroke(width=4.dp.toPx(),cap=androidx.compose.ui.graphics.StrokeCap.Round))
 }
}
