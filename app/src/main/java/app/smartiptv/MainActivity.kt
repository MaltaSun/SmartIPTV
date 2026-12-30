package app.smartiptv
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.*
import android.view.*
import android.widget.*
import coil.load
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity:Activity(){
 private var all=listOf<Ch>();private var shown=listOf<Ch>();private var query="";private var onlyFav=false;private var country="Все страны";private var genre="Все жанры";private var type="Все типы"
 private lateinit var grid:GridView;private lateinit var title:TextView;private lateinit var countries:Spinner;private lateinit var genres:Spinner;private lateinit var types:Spinner
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
 private fun fav()=(Repo.prefs(this).getStringSet("fav",emptySet())?:emptySet()).toSet()
 private fun spinner(values:List<String>,pick:(String)->Unit)=Spinner(this).apply{
 adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,values)
 onItemSelectedListener=object:AdapterView.OnItemSelectedListener{
 override fun onNothingSelected(p:AdapterView<*>?){}
 override fun onItemSelected(p:AdapterView<*>?,v:View?,i:Int,id:Long){if(i in values.indices){pick(values[i]);render()}}
 }}
 override fun onCreate(b:Bundle?){super.onCreate(b)
 val root=LinearLayout(this).apply{orientation=1;setPadding(dp(10),dp(8),dp(10),0);setBackgroundColor(0xFF101116.toInt())}
 val actions=LinearLayout(this)
 fun button(t:String,f:()->Unit){actions.addView(Button(this).apply{text=t;isAllCaps=false;setOnClickListener{f()}})}
 button("Все каналы"){onlyFav=false;country="Все страны";genre="Все жанры";type="Все типы";countries.setSelection(0);genres.setSelection(0);types.setSelection(0);render()}
 button("★ Избранное"){onlyFav=true;render()}
 button("Обновить"){refresh()}
 root.addView(HorizontalScrollView(this).apply{addView(actions)})
 root.addView(EditText(this).apply{hint="Поиск канала";isSingleLine=true;setTextColor(Color.WHITE);addTextChangedListener(object:TextWatcher{override fun afterTextChanged(s:Editable){query=s.toString();render()};override fun beforeTextChanged(s:CharSequence,a:Int,c:Int,d:Int){};override fun onTextChanged(s:CharSequence,a:Int,c:Int,d:Int){}})})
 countries=spinner(listOf("Все страны")){country=it};genres=spinner(listOf("Все жанры","Новости","Спорт","Кино","Музыка","Детские","Познавательные","Развлекательные","Другое")){genre=it};types=spinner(listOf("Все типы","ТВ","Радио","YouTube","Twitch")){type=it}
 root.addView(countries);root.addView(genres);root.addView(types)
 title=TextView(this).apply{setTextColor(Color.WHITE);textSize=14f};root.addView(title)
 grid=GridView(this).apply{numColumns=GridView.AUTO_FIT;columnWidth=dp(170);horizontalSpacing=dp(8);verticalSpacing=dp(8);selector=GradientDrawable().apply{setStroke(dp(2),0xFFFF334F.toInt())};setOnItemClickListener{_,_,i,_->play(shown.drop(i)+shown.take(i))};setOnItemLongClickListener{_,_,i,_->menu(shown[i]);true}}
 root.addView(grid,LinearLayout.LayoutParams(-1,0,1f));setContentView(root)
 Daily.schedule(this);all=Repo.load(this);fillCountries();render()
 if(System.currentTimeMillis()-Repo.prefs(this).getLong("updated",0)>6*3600_000)refresh()
 }
 private fun fillCountries(){val opts=listOf("Все страны")+all.map{it.country}.filter{it.isNotBlank()&&it!="Не указана"}.distinct().sorted();countries.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,opts);countries.setSelection(opts.indexOf(country).coerceAtLeast(0))}
 override fun onResume(){super.onResume();if(::grid.isInitialized)render()}
 private fun refresh(){thread{val ok=Repo.update(this);val data=Repo.load(this);runOnUiThread{all=data;fillCountries();render();if(!ok)Toast.makeText(this,"Не удалось обновить список",Toast.LENGTH_LONG).show()}}}
 private fun render(){if(!::grid.isInitialized)return;val favorites=fav();val hidden=Repo.prefs(this).getStringSet("hidden",emptySet())?:emptySet()
 shown=all.filter{c->c.url !in hidden&&(!onlyFav||c.url in favorites)&&c.name.contains(query,true)&&(country=="Все страны"||c.country==country)&&(genre=="Все жанры"||c.genre==genre)&&(type=="Все типы"||c.type==type)}
 title.text="Каналов: "+shown.size+" / "+all.size
 grid.adapter=object:BaseAdapter(){override fun getCount()=shown.size;override fun getItem(i:Int)=shown[i];override fun getItemId(i:Int)=i.toLong()
 override fun getView(i:Int,v:View?,p:ViewGroup):View{
 val card=v as? LinearLayout?:LinearLayout(this@MainActivity).apply{orientation=0;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(6),dp(6),dp(4),dp(6));setBackgroundColor(0xFF222630.toInt());addView(ImageView(context),LinearLayout.LayoutParams(dp(48),dp(48)));addView(LinearLayout(context).apply{orientation=1;addView(TextView(context).apply{tag="nm";setTextColor(Color.WHITE);maxLines=2});addView(TextView(context).apply{tag="mt";setTextColor(0xFFB8C0CC.toInt());textSize=10f})},LinearLayout.LayoutParams(0,-2,1f));addView(TextView(context).apply{tag="star";textSize=24f;setPadding(dp(6),dp(6),dp(6),dp(6))})}
 val c=shown[i];(card.getChildAt(0) as ImageView).load(c.logo);val info=card.getChildAt(1) as LinearLayout
 info.findViewWithTag<TextView>("nm").text=c.name;info.findViewWithTag<TextView>("mt").text=c.country+" · "+c.genre+" · "+c.type
 val star=card.findViewWithTag<TextView>("star");star.text=if(c.url in favorites)"★" else "☆";star.setTextColor(0xFFFFD54F.toInt());star.setOnClickListener{val f=fav();Repo.prefs(this@MainActivity).edit().putStringSet("fav",if(c.url in f)f-c.url else f+c.url).apply();render()}
 return card
 }} }
 private fun menu(c:Ch){val f=fav();AlertDialog.Builder(this).setTitle(c.name).setItems(arrayOf(if(c.url in f)"Убрать из избранного" else "Добавить в избранное","Скрыть канал")){_,n->if(n==0)Repo.prefs(this).edit().putStringSet("fav",if(c.url in f)f-c.url else f+c.url).apply() else Repo.prefs(this).edit().putStringSet("hidden",(Repo.prefs(this).getStringSet("hidden",emptySet())?:emptySet())+c.url).apply();render()}.show()}
 private fun play(list:List<Ch>){if(list.isEmpty())return;PlayerActivity.queue=list;startActivity(Intent(this,PlayerActivity::class.java))}
}
