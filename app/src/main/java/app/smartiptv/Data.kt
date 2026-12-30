package app.smartiptv
import android.content.Context
import androidx.work.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class Ch(val name:String,val group:String,val logo:String,val url:String,val country:String="Не указана",val genre:String="Другое",val type:String="ТВ",val language:String="Не указан",val sourceId:String="unknown",val sourceName:String="Неизвестный источник",val tvgId:String="",val isFree:Boolean=false)
data class PlaylistSource(val id:String,val name:String,val url:String,val description:String)
object Repo {
 val sources=listOf(
  PlaylistSource("iptvorg","IPTV-org · мировой каталог","https://iptv-org.github.io/iptv/index.m3u","Международный каталог каналов"),
  PlaylistSource("freetv","Free-TV · бесплатные каналы","https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8","Подборка бесплатных каналов"),
  PlaylistSource("nexonic","Nexonic · проверенные каналы","https://nexonic-technologies.github.io/nexonic-iptv/playlists/verified.m3u","Потоки с автоматической проверкой несколько раз в день"),
  PlaylistSource("nexonicradio","Nexonic · радио","https://nexonic-technologies.github.io/nexonic-iptv/playlists/radio/all.m3u","Бесплатные радиостанции"),
  PlaylistSource("legalfree","Legal Free IPTV · официально бесплатные","https://biskyt.github.io/legalFreeIPTVplaylist/live.m3u","Каналы с опубликованным основанием свободного распространения")
 )
 fun prefs(c:Context)=c.getSharedPreferences("p",0)
 fun status(c:Context)=c.getSharedPreferences("sources_status",0)
 private fun file(c:Context,id:String)=File(c.filesDir,"source_"+id+".m3u")
 fun enabledSources(c:Context):Set<String> = (prefs(c).getStringSet("enabled_sources",null)?:sources.map{it.id}.toSet()).toSet()
 fun genreOf(n:String):String {val s=n.lowercase(Locale.ROOT);return when{
  listOf("news","новост","cnn","bbc","euronews","rt ").any{s.contains(it)}->"Новости"
  listOf("sport","футбол","football","espn","eurosport","nba").any{s.contains(it)}->"Спорт"
  listOf("movie","cinema","кино","film","cine").any{s.contains(it)}->"Кино"
  listOf("music","музык","mtv","vevo","musique","musik","musica","dance","dj set","club","electronic","rock","pop","classical","jazz","pop music","concert","festival","hits").any{s.contains(it)}->"Музыка"
  listOf("kids","детск","cartoon","disney").any{s.contains(it)}->"Детские"
  listOf("discovery","history","document","документ").any{s.contains(it)}->"Познавательные"
  else->"Развлекательные"
 }}
 fun countryOf(raw:String,group:String):String {
  val rawValue=raw.trim()
  val groupCode=Regex("^([A-Z]{2})\\s*[|:/-]").find(group)?.groupValues?.get(1).orEmpty()
  val candidate=rawValue.split(';',',','|').firstOrNull()?.trim()?.uppercase(Locale.ROOT).orEmpty().ifBlank{groupCode}.let{if(it=="UK")"GB" else it}
  val iso=Locale.getISOCountries()
  if(candidate.length==2&&candidate in iso)
   return runCatching{Locale("",candidate).getDisplayCountry(Locale("ru")).ifBlank{"Не указана"}}.getOrDefault("Не указана")
  if(rawValue.isNotBlank()){
   val matched=iso.firstOrNull{code->
    val locale=Locale("",code)
    rawValue.equals(locale.getDisplayCountry(Locale("ru")),true)||
     rawValue.equals(locale.getDisplayCountry(Locale.ENGLISH),true)
   }
   if(matched!=null)return Locale("",matched).getDisplayCountry(Locale("ru"))
  }
  return "Не указана"
 }
 fun parse(text:String,src:PlaylistSource):List<Ch>{
  val out=mutableListOf<Ch>();var info=""
  fun attr(k:String)=Regex(k+"=\"([^\"]*)\"").find(info)?.groupValues?.get(1).orEmpty()
  text.lineSequence().map{it.trim()}.forEach{line->
   if(line.startsWith("#EXTINF",true))info=line
   else if(info.isNotEmpty()&&line.isNotEmpty()&&!line.startsWith("#")){
    val group=attr("group-title").ifEmpty{"Другие"}
    val name=info.substringAfterLast(',').trim().ifEmpty{attr("tvg-name").ifEmpty{"Без названия"}}
    val type=when{src.id=="nexonicradio"->"Радио";line.contains("youtube.com",true)||line.contains("youtu.be",true)->"YouTube";line.contains("twitch.tv",true)->"Twitch";line.contains("radio",true)||line.endsWith(".mp3",true)||group.contains("radio",true)->"Радио";else->"ТВ"}
    val lang=attr("tvg-language").split(';').firstOrNull()?.trim()?.ifBlank{null}?: "Не указан"
    out+=Ch(name,group,attr("tvg-logo"),line,countryOf(attr("tvg-country"),group),genreOf(name+" "+group),type,lang,src.id,src.name,attr("tvg-id"),src.id=="freetv"||src.id=="legalfree"||src.id=="nexonic"||src.id=="nexonicradio");info=""
   }
  }
  return out
 }
 fun isWorking(c:Context,ch:Ch):Boolean=status(c).contains(ch.url)&&status(c).getInt(ch.url,1)==0
 fun load(c:Context):List<Ch>{
  val selected=enabledSources(c)
  val result=sources.filter{it.id in selected}.flatMap{src->val f=file(c,src.id);if(f.exists())runCatching{parse(f.readText(),src)}.getOrDefault(emptyList())else emptyList()}
  return result.distinctBy{it.url}
 }
 @Synchronized fun update(c:Context,onProgress:(Int,String)->Unit = {_,_->}):Boolean{
  val selected=enabledSources(c);if(selected.isEmpty())return false
  var ok=0;val completed=AtomicInteger(0);val pool=Executors.newFixedThreadPool(4)
  val jobs=sources.filter{it.id in selected}.map{src->pool.submit<Boolean>{
   runCatching{
    val con=URL(src.url).openConnection() as HttpURLConnection
    con.connectTimeout=15000;con.readTimeout=30000;con.instanceFollowRedirects=true;con.setRequestProperty("User-Agent","SmartIPTV/1.0")
    try{
     val body=con.inputStream.bufferedReader(Charsets.UTF_8).use{it.readText()};val parsed=parse(body,src)
     require(body.contains("#EXTM3U",true)&&parsed.isNotEmpty())
     val target=file(c,src.id);val tmp=File(c.filesDir,"source_"+src.id+".tmp");tmp.writeText(body)
     if(target.exists())target.delete();check(tmp.renameTo(target))
     status(c).edit().putString(src.id+"_state","ok").putInt(src.id+"_count",parsed.size).putLong(src.id+"_updated",System.currentTimeMillis()).apply();true
    }finally{con.disconnect()}
   }.getOrElse{status(c).edit().putString(src.id+"_state","error").putString(src.id+"_error",it.message?:"Ошибка").apply();false}
  }}
  pool.shutdown();jobs.forEachIndexed{index,job->if(runCatching{job.get(45,TimeUnit.SECONDS)}.getOrDefault(false))ok++;val n=completed.incrementAndGet();onProgress(n*100/jobs.size,"Загрузка источников: $n/${jobs.size}")};pool.shutdownNow()
  if(ok>0)prefs(c).edit().putLong("updated",System.currentTimeMillis()).apply()
  return ok>0
 }
}
fun probe(url:String,depth:Int=0):Int=runCatching{
 val con=URL(url).openConnection() as HttpURLConnection;con.connectTimeout=6000;con.readTimeout=6000
 try{val code=con.responseCode;if(code==403||code==451)return@runCatching 2;if(code !in 200..299)return@runCatching 1
  val buf=ByteArray(65536);var n=0;con.inputStream.use{s->while(n<buf.size){val r=s.read(buf,n,buf.size-n);if(r<0)break;n+=r;if(n>=7&&String(buf,0,7)!="#EXTM3U")break}}
  val t=String(buf,0,n);if(t.startsWith("#EXTM3U")){val next=t.lineSequence().map{it.trim()}.firstOrNull{it.isNotEmpty()&&!it.startsWith("#")}?:return@runCatching 1;if(depth<2)probe(URL(con.url,next).toString(),depth+1)else 0}else if(n>0&&con.contentType?.contains("text/html")!=true)0 else 1
 }finally{con.disconnect()}
}.getOrDefault(1)
class Daily(c:Context,p:WorkerParameters):Worker(c,p){
 override fun doWork():Result{
  val c=applicationContext;Repo.update(c);val all=Repo.load(c);if(all.isEmpty())return Result.retry()
  val start=Repo.prefs(c).getInt("offset",0)%all.size;val list=all.drop(start)+all.take(start);val next=AtomicInteger();val done=AtomicInteger();val end=System.currentTimeMillis()+8*60_000;val pool=Executors.newFixedThreadPool(6)
  repeat(6){pool.execute{while(!isStopped&&System.currentTimeMillis()<end){val ch=list.getOrNull(next.getAndIncrement())?:break;val r=probe(ch.url);val s=Repo.status(c);val fails=maxOf(s.getInt(ch.url,0),0);s.edit().putInt(ch.url,when(r){0->0;2->-1;else->fails+1}).apply();done.incrementAndGet()}}}
  pool.shutdown();pool.awaitTermination(9,TimeUnit.MINUTES);Repo.prefs(c).edit().putInt("offset",(start+done.get())%all.size).apply();return Result.success()
 }
 companion object{
  private val net=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
  fun schedule(c:Context)=WorkManager.getInstance(c).enqueueUniquePeriodicWork("daily",ExistingPeriodicWorkPolicy.UPDATE,PeriodicWorkRequestBuilder<Daily>(12,TimeUnit.HOURS).setConstraints(net).build())
  fun now(c:Context)=WorkManager.getInstance(c).enqueueUniqueWork("now",ExistingWorkPolicy.REPLACE,OneTimeWorkRequestBuilder<Daily>().setConstraints(net).build())
 }
}