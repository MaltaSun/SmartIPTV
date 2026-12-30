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

data class Ch(val name:String,val group:String,val logo:String,val url:String,val country:String="Не указана",val genre:String="Другое",val type:String="ТВ")
object Repo {
 private const val SRC="https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8"
 fun prefs(c:Context)=c.getSharedPreferences("p",0)
 fun status(c:Context)=c.getSharedPreferences("status",0)
 private fun file(c:Context)=File(c.filesDir,"list.m3u8")
 private fun genre(n:String):String { val s=n.lowercase(); return when {
  listOf("news","новост","cnn","bbc","euronews","rt ").any{s.contains(it)}->"Новости"
  listOf("sport","футбол","football","espn","eurosport","nba").any{s.contains(it)}->"Спорт"
  listOf("movie","cinema","кино","film","cine").any{s.contains(it)}->"Кино"
  listOf("music","музык","mtv","vevo").any{s.contains(it)}->"Музыка"
  listOf("kids","детск","cartoon","disney").any{s.contains(it)}->"Детские"
  listOf("discovery","history","document","документ").any{s.contains(it)}->"Познавательные"
  else->"Развлекательные"
 } }
 fun parse(text:String):List<Ch>{
  val out=mutableListOf<Ch>();var info=""
  fun attr(k:String)=Regex("""(?:^|\\s)$k="([^"]*)"""").find(info)?.groupValues?.get(1).orEmpty()
  text.lineSequence().map{it.trim()}.forEach{l->
   if(l.startsWith("#EXTINF"))info=l
   else if(info.isNotEmpty()&&l.isNotEmpty()&&!l.startsWith("#")){
    val group=attr("group-title").ifEmpty{"Другие"};val code=attr("tvg-country")
    val country=if(code.length==2) Locale("",code).getDisplayCountry(Locale("ru")).ifBlank{group} else group
    val type=when{l.contains("youtube.com")||l.contains("youtu.be")->"YouTube";l.contains("twitch.tv")->"Twitch";l.contains("radio",true)||l.endsWith(".mp3",true)->"Радио";else->"ТВ"}
    out+=Ch(info.substringAfterLast(',').trim().ifEmpty{attr("tvg-name")},group,attr("tvg-logo"),l,country,genre(info.substringAfterLast(',')+" "+group),type);info=""
   }
  };return out.distinctBy{it.url}
 }
 fun load(c:Context)=if(file(c).exists())parse(file(c).readText()) else emptyList()
 @Synchronized fun update(c:Context):Boolean=runCatching{
  val con=URL(SRC).openConnection();con.connectTimeout=10000;con.readTimeout=15000
  val t=con.getInputStream().bufferedReader().use{it.readText()};require(parse(t).size>50)
  val tmp=File(c.filesDir,"list.tmp");tmp.writeText(t);check(tmp.renameTo(file(c)))
  prefs(c).edit().putLong("updated",System.currentTimeMillis()).apply()
 }.isSuccess
}
fun probe(url:String,depth:Int=0):Int=runCatching{
 val con=URL(url).openConnection() as HttpURLConnection;con.connectTimeout=6000;con.readTimeout=6000
 try{val code=con.responseCode;if(code==403||code==451)return@runCatching 2;if(code !in 200..299)return@runCatching 1
 val buf=ByteArray(65536);var n=0;con.inputStream.use{s->while(n<buf.size){val r=s.read(buf,n,buf.size-n);if(r<0)break;n+=r;if(n>=7&&String(buf,0,7)!="#EXTM3U")break}}
 val t=String(buf,0,n);if(t.startsWith("#EXTM3U")){val next=t.lineSequence().map{it.trim()}.firstOrNull{it.isNotEmpty()&&!it.startsWith("#")}?:return@runCatching 1;if(depth<2)probe(URL(con.url,next).toString(),depth+1) else 0}else if(n>0&&con.contentType?.contains("text/html")!=true)0 else 1
 }finally{con.disconnect()}
}.getOrDefault(1)
class Daily(c:Context,p:WorkerParameters):Worker(c,p){
 override fun doWork():Result{val c=applicationContext;Repo.update(c);val all=Repo.load(c);if(all.isEmpty())return Result.retry()
 val start=Repo.prefs(c).getInt("offset",0)%all.size;val list=all.drop(start)+all.take(start);val next=AtomicInteger();val done=AtomicInteger();val end=System.currentTimeMillis()+8*60_000
 val pool=Executors.newFixedThreadPool(6);repeat(6){pool.execute{while(!isStopped&&System.currentTimeMillis()<end){val ch=list.getOrNull(next.getAndIncrement())?:break;val r=probe(ch.url);val s=Repo.status(c);val fails=maxOf(s.getInt(ch.url,0),0);s.edit().putInt(ch.url,when(r){0->0;2->-1;else->fails+1}).apply();done.incrementAndGet()}}}
 pool.shutdown();pool.awaitTermination(9,TimeUnit.MINUTES);Repo.prefs(c).edit().putInt("offset",(start+done.get())%all.size).apply();return Result.success()}
 companion object{private val net=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
 fun schedule(c:Context)=WorkManager.getInstance(c).enqueueUniquePeriodicWork("daily",ExistingPeriodicWorkPolicy.KEEP,PeriodicWorkRequestBuilder<Daily>(24,TimeUnit.HOURS).setConstraints(net).build())
 fun now(c:Context)=WorkManager.getInstance(c).enqueueUniqueWork("now",ExistingWorkPolicy.KEEP,OneTimeWorkRequestBuilder<Daily>().setConstraints(net).build())}
}
