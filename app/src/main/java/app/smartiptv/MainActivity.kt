package app.smartiptv
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.*
import android.widget.*
import coil.load
import java.text.DateFormat
import java.util.Date
import kotlin.concurrent.thread

class MainActivity : Activity() {
  private var all = listOf<Ch>(); private var shown = listOf<Ch>()
  private var cat = "Все"; private var query = ""; private var hide = true
  private lateinit var grid: GridView; private lateinit var title: TextView
  private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
  private fun set(k: String) = Repo.prefs(this).getStringSet(k, emptySet())!!.toSet()

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    hide = Repo.prefs(this).getBoolean("hide", true)
    val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK); setPadding(dp(16), dp(16), dp(16), 0) }
    val bar = LinearLayout(this)
    fun button(t: String, f: () -> Unit) = bar.addView(Button(this).apply { text = t; setOnClickListener { f() } })
    button("Категории") { categories() }
    button("Продолжить") { all.firstOrNull { it.url == Repo.prefs(this).getString("last", "") }?.let { play(listOf(it) + shown.filter { c -> c.url != it.url }) } }
    button("Обновить") { refresh() }
    button("Проверить") { Daily.now(this); toast("Проверка запущена в фоне") }
    button("Неисправные: скрыть/показать") { hide = !hide; Repo.prefs(this).edit().putBoolean("hide", hide).apply(); render() }
    root.addView(HorizontalScrollView(this).apply { addView(bar) })
    root.addView(EditText(this).apply {
      hint = "Поиск канала"; isSingleLine = true
      addTextChangedListener(object : TextWatcher {
        override fun afterTextChanged(s: Editable) { query = s.toString(); render() }
        override fun beforeTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}
      })
    })
    title = TextView(this).apply { textSize = 20f; setTextColor(Color.WHITE) }
    root.addView(title)
    grid = GridView(this).apply {
      numColumns = GridView.AUTO_FIT; columnWidth = dp(160); horizontalSpacing = dp(10); verticalSpacing = dp(10)
      selector = GradientDrawable().apply { setStroke(dp(4), 0xFFE50914.toInt()); cornerRadius = dp(8).toFloat() }
      setDrawSelectorOnTop(true)
      setOnItemClickListener { _, _, i, _ -> play(shown.drop(i) + shown.take(i)) }
      setOnItemLongClickListener { _, _, i, _ -> menu(shown[i]); true }
    }
    root.addView(grid)
    setContentView(root)
    Daily.schedule(this)
    all = Repo.load(this); render()
    if (System.currentTimeMillis() - Repo.prefs(this).getLong("updated", 0) > 6 * 3600_000) refresh()
  }

  override fun onResume() { super.onResume(); render() }
  private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
  private fun refresh() { thread {
    val ok = Repo.update(this); val list = Repo.load(this)
    runOnUiThread { all = list; render(); if (!ok) toast("Не удалось обновить. Показан сохранённый список") }
  } }

  private fun render() {
    if (!::grid.isInitialized) return
    val st = Repo.status(this).all; val fav = set("fav"); val hidden = set("hidden")
    val recent = Repo.prefs(this).getString("recent", "")!!.split("\n")
    fun bad(c: Ch) = (st[c.url] as? Int ?: 0).let { it >= 2 || it == -1 }
    shown = all.filter { c ->
      c.url !in hidden && c.name.contains(query, true) && when (cat) {
        "Все" -> !hide || !bad(c)
        "Избранное" -> c.url in fav
        "Недавние" -> c.url in recent
        "Неисправные" -> bad(c)
        else -> c.group == cat && (!hide || !bad(c))
      }
    }.sortedBy { it.name.lowercase() }
    val upd = Repo.prefs(this).getLong("updated", 0)
    title.text = "$cat: ${shown.size} из ${all.size}. Неисправных: ${all.count { bad(it) }}. Обновлено: " +
      if (upd == 0L) "ещё нет" else DateFormat.getDateTimeInstance(3, 3).format(Date(upd))
    val pos = grid.firstVisiblePosition
    grid.adapter = object : BaseAdapter() {
      override fun getCount() = shown.size
      override fun getItem(i: Int) = shown[i]
      override fun getItemId(i: Int) = i.toLong()
      override fun getView(i: Int, v: View?, p: ViewGroup): View {
        val card = v as? LinearLayout ?: LinearLayout(this@MainActivity).apply {
          orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF1C1C1F.toInt()); setPadding(dp(10), dp(10), dp(10), dp(10))
          addView(ImageView(context), -1, dp(70))
          addView(TextView(context).apply { textSize = 16f; setTextColor(Color.WHITE); setLines(2); gravity = Gravity.CENTER })
        }
        val c = shown[i]
        (card.getChildAt(0) as ImageView).load(c.logo)
        (card.getChildAt(1) as TextView).text = (if (c.url in fav) "★ " else "") + c.name
        return card
      }
    }
    grid.setSelection(pos)
  }

  private fun categories() {
    val items = (listOf("Все", "Избранное", "Недавние", "Неисправные") + all.map { it.group }.distinct().sorted()).toTypedArray()
    AlertDialog.Builder(this).setItems(items) { _, i -> cat = items[i]; render() }.show()
  }

  private fun menu(c: Ch) {
    AlertDialog.Builder(this).setTitle(c.name).setItems(arrayOf("Избранное: добавить/убрать", "Скрыть канал", "Вернуть все скрытые")) { _, i ->
      val e = Repo.prefs(this).edit()
      when (i) {
        0 -> e.putStringSet("fav", if (c.url in set("fav")) set("fav") - c.url else set("fav") + c.url)
        1 -> e.putStringSet("hidden", set("hidden") + c.url)
        else -> e.remove("hidden")
      }
      e.apply(); render()
    }.show()
  }

  private fun play(list: List<Ch>) {
    PlayerActivity.queue = list
    startActivity(Intent(this, PlayerActivity::class.java))
  }
}