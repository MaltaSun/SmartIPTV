package app.smartiptv

import android.util.Xml
import org.json.JSONArray
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.util.zip.GZIPInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class EpgProgram(val channelId:String,val title:String,val description:String,val start:Long,val stop:Long)
object XmltvRepository {
 private val formats=listOf("yyyyMMddHHmmss Z","yyyyMMddHHmmss")
 private fun time(value:String):Long {
  for(pattern in formats) runCatching {
   val f=SimpleDateFormat(pattern,Locale.US).apply{timeZone=TimeZone.getTimeZone("UTC")}
   return f.parse(value.trim())?.time ?: 0L
  }
  return 0L
 }
 fun fetch(url:String):Map<String,List<EpgProgram>> {
  val con=URL(url).openConnection() as HttpURLConnection
  con.connectTimeout=15000;con.readTimeout=45000;con.setRequestProperty("User-Agent","SmartIPTV/1.0")
  try {
   val parser=Xml.newPullParser();val raw=BufferedInputStream(con.inputStream);val stream=if(url.substringBefore("?").endsWith(".gz",true))GZIPInputStream(raw)else raw;stream.use{parser.setInput(it,"UTF-8")
    val result=linkedMapOf<String,MutableList<EpgProgram>>()
    var event=parser.eventType;var channel="";var start="";var stop="";var title="";var desc=""
    while(event!=XmlPullParser.END_DOCUMENT){
     if(event==XmlPullParser.START_TAG&&parser.name=="programme"){
      channel=parser.getAttributeValue(null,"channel").orEmpty()
      start=parser.getAttributeValue(null,"start").orEmpty()
      stop=parser.getAttributeValue(null,"stop").orEmpty();title="";desc=""
     } else if(event==XmlPullParser.START_TAG&&parser.name=="title") title=parser.nextText()
     else if(event==XmlPullParser.START_TAG&&parser.name=="desc") desc=parser.nextText()
     else if(event==XmlPullParser.END_TAG&&parser.name=="programme"){
      val s=time(start);val e=time(stop)
      if(channel.isNotBlank()&&s>0&&e>s&&title.isNotBlank())
       result.getOrPut(channel){mutableListOf()}.add(EpgProgram(channel,title,desc,s,e))
     }
     event=parser.next()
    }
    return result.mapValues{it.value.sortedBy(EpgProgram::start)}
   }
  } finally {con.disconnect()}
 }
 fun current(programmes:Map<String,List<EpgProgram>>,channelId:String,now:Long=System.currentTimeMillis()):EpgProgram?=
  programmes[channelId]?.firstOrNull{now>=it.start&&now<it.stop}
 fun next(programmes:Map<String,List<EpgProgram>>,channelId:String,now:Long=System.currentTimeMillis()):EpgProgram?=
  programmes[channelId]?.firstOrNull{it.start>now}
}

object XtreamClient {
 private fun enc(s:String)=URLEncoder.encode(s,"UTF-8")
 fun epgUrl(baseUrl:String,username:String,password:String):String{val base=baseUrl.trim().trimEnd('/');return "$base/xmltv.php?username=${enc(username)}&password=${enc(password)}"}\n fun load(baseUrl:String,username:String,password:String):List<Ch>{
  val base=baseUrl.trim().trimEnd('/')
  require(base.startsWith("http://")||base.startsWith("https://")){"Адрес сервера должен начинаться с http:// или https://"}
  val url="$base/player_api.php?username=${enc(username)}&password=${enc(password)}&action=get_live_streams"
  val con=URL(url).openConnection() as HttpURLConnection
  con.connectTimeout=15000;con.readTimeout=45000;con.setRequestProperty("User-Agent","SmartIPTV/1.0")
  try{
   val json=con.inputStream.bufferedReader(Charsets.UTF_8).use{it.readText()}
   val array=JSONArray(json);val out=ArrayList<Ch>(array.length())
   for(i in 0 until array.length()){
    val o=array.optJSONObject(i)?:continue
    val id=o.optString("stream_id");val name=o.optString("name").ifBlank{"Канал $id"}
    val extension=o.optString("container_extension").ifBlank{"ts"}
    val stream="$base/live/${enc(username)}/${enc(password)}/$id.$extension"
    val group=o.optString("category_name").ifBlank{"Xtream"}
    out+=Ch(name,group,o.optString("stream_icon"),stream,Repo.countryOf("",group),Repo.genreOf(name+" "+group),"ТВ","Не указан","xtream","Xtream Codes",o.optString("epg_channel_id"),false)
   }
   return out
  }finally{con.disconnect()}
 }
}
