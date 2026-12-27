package com.example.archive

import android.Manifest
import android.app.KeyguardManager
import android.content.pm.PackageManager
import com.example.JarvisApplication
import com.example.data.remote.DeepSeekFunction
import com.example.data.remote.DeepSeekTool
import com.example.data.remote.GeminiFunctionDeclaration
import com.example.data.remote.GeminiTool
import com.example.ui.screens.Hit
import com.example.ui.screens.normalized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

internal data class ToolSpec(
    val name: String,
    val description: String,
    val properties: Map<String, Map<String, Any>> = emptyMap(),
    val required: List<String> = emptyList()
)

private fun prop(type: String, desc: String) = mapOf<String, Any>("type" to type, "description" to desc)

internal object ArchiveTools {
    val specs: List<ToolSpec> = listOf(
        ToolSpec("get_archive_status", "Get real SMS archive access, permissions, readiness and exact stored message count. Call this first when the user asks whether you can access messages."),
        ToolSpec("resolve_person", "Resolve a person's name or nickname to phone keys using contacts and message-derived identity evidence. Returns candidates with confidence and evidence.", mapOf(
            "query" to prop("string", "Name, nickname or phone fragment from the user's question")
        ), listOf("query")),
        ToolSpec("search_messages", "Search all archived SMS by person, keyword, direction and Persian or Gregorian date range. Returns dated verbatim messages with total match count and next_offset.", mapOf(
            "person" to prop("string", "Exact name, alias or phone substring; empty if searching all people"),
            "word" to prop("string", "Literal keyword or phrase, or empty"),
            "from" to prop("string", "Start date: Persian phrase like دو سال پیش, 1403/06/20 or Gregorian yyyy-MM-dd; empty if none"),
            "to" to prop("string", "End inclusive date in the same format; empty if none"),
            "direction" to prop("string", "sent or received or empty for both"),
            "latest" to prop("boolean", "True for the latest conversation only"),
            "limit" to prop("integer", "Maximum messages to return, 1..200 (default 80)"),
            "offset" to prop("integer", "Continuation offset from a previous tool response")
        )),
        ToolSpec("find_person_by_content", "Identify who someone is from message CONTENT when the saved contact name differs or is missing (e.g. user says Sara but contact is saved as 'Work 2'). Searches the name/nickname inside all message bodies and returns phones ranked by mentions, with saved labels and sample messages. Use it whenever resolve_person fails, is ambiguous, or the user says 'figure out who'.", mapOf(
            "name" to prop("string", "Name or nickname as the user said it, e.g. سارا")
        ), listOf("name")),
        ToolSpec("list_conversations", "List conversations (phones) with saved label, total message count and last message date, most recent first. Optional filter by label or phone fragment.", mapOf(
            "query" to prop("string", "Optional label or phone fragment; empty for all"),
            "limit" to prop("integer", "1..100")
        )),
        ToolSpec("get_conversation", "Read chronological context around a conversation with one person, optionally near a date.", mapOf(
            "person" to prop("string", "Resolved name or phone substring"),
            "near" to prop("string", "Optional Persian or Gregorian date"),
            "limit" to prop("integer", "1..64")
        ), listOf("person")),
        ToolSpec("search_by_date", "List all messages in a date range, optionally for one person.", mapOf(
            "from" to prop("string", "Start date in Persian or Gregorian format"),
            "to" to prop("string", "End inclusive date"),
            "person" to prop("string", "Optional name or phone substring"),
            "limit" to prop("integer", "1..64")
        )),
        ToolSpec("get_person_timeline", "Get monthly message counts and statistical digest for a person or date range.", mapOf(
            "person" to prop("string", "Optional name or phone substring"),
            "from" to prop("string", "Optional start date"),
            "to" to prop("string", "Optional end date")
        )),
        ToolSpec("get_events", "Get dated event indicators (money, appointments, travel, car, conflict, work) extracted from archived SMS.", mapOf(
            "person" to prop("string", "Optional name or phone substring"),
            "from" to prop("string", "Optional start date"),
            "to" to prop("string", "Optional end date"),
            "category" to prop("string", "Optional category: مالی, قرار, سفر, خودرو, اختلاف, کار")
        )),
        ToolSpec("get_identity_evidence", "Inspect why a name is linked to a phone number, including unconfirmed message evidence and sample messages.", mapOf(
            "alias" to prop("string", "Name or nickname to inspect")
        ), listOf("alias")),
        ToolSpec("continue_search", "Fetch the next page of the most recent search using persisted search session.", mapOf(
            "offset" to prop("integer", "Optional offset; defaults to the saved next offset"),
            "limit" to prop("integer", "1..64")
        )),
        ToolSpec("get_statistics", "Get exact counts and period summaries for the archive or a person and date range.", mapOf(
            "person" to prop("string", "Optional name or phone substring"),
            "from" to prop("string", "Optional start date"),
            "to" to prop("string", "Optional end date")
        ))
    )

    fun openAiTools(): List<DeepSeekTool> = specs.map { s ->
        DeepSeekTool(function = DeepSeekFunction(
            name = s.name,
            description = s.description,
            parameters = mapOf("type" to "object", "properties" to s.properties, "required" to s.required)
        ))
    }

    fun geminiTools(): GeminiTool = GeminiTool(functionDeclarations = specs.map { s ->
        GeminiFunctionDeclaration(
            name = s.name,
            description = s.description,
            parameters = mapOf("type" to "OBJECT", "properties" to s.properties.uppercaseTypes(), "required" to s.required)
        )
    })

    private fun Map<String, Map<String, Any>>.uppercaseTypes(): Map<String, Map<String, Any>> =
        mapValues { (_, v) -> v.mapValues { (k, value) -> if (k == "type" && value is String) value.uppercase(Locale.US) else value } }
}

private fun JSONObject.str(key: String): String = optString(key).trim()
private fun JSONObject.date(key: String): Long? = str(key).takeIf { it.isNotEmpty() }?.let(::parseToolDate)
private fun JSONObject.limit(default: Int = 80): Int = (optInt("limit", default)).coerceIn(1, 200)

/** Accepts Persian relative phrases, Persian yyyy/mm/dd, and Gregorian yyyy-mm-dd. */
internal fun parseToolDate(value: String): Long? {
    val s = value.trim().replace('ي', 'ی').replace('ك', 'ک')
        .map { it.digitToIntOrNull()?.digitToChar() ?: it }.joinToString("")
    if (s.isEmpty()) return null
    val iso = Regex("""(\d{4})[-/](\d{1,2})[-/](\d{1,2})""").find(s) ?: return dateRange(s)?.first
    val (y, m, d) = iso.destructured
    return try {
        when {
            y.toInt() in 1300..1499 -> persianStamp(y.toInt(), m.toInt() - 1, d.toInt())
            y.toInt() in 1900..2199 -> SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
                .parse("%04d-%02d-%02d".format(Locale.US, y.toInt(), m.toInt(), d.toInt()))!!.time
            else -> dateRange(s)?.first
        }
    } catch (_: Exception) { null }
}

private fun hitsJson(rows: List<Hit>): JSONArray {
    val out = JSONArray()
    for (h in rows) out.put(JSONObject().put("time", h.time).put("who", h.who).put("body", h.body.take(1200)))
    return out
}

private fun pageJson(app: JarvisApplication, f: Filter, offset: Int, limit: Int): JSONObject {
    val page = app.index.readPage(f, offset, limit)
    if (page.rows.isNotEmpty()) app.index.rememberPage(f, page.next, page.rows.last().time)
    val total = runCatching { app.index.timeline(f).sumOf { it.second } }.getOrDefault(0)
    return JSONObject()
        .put("status", "ok")
        .put("calendar", "Persian")
        .put("total_matches", total)
        .put("shown", page.rows.size)
        .put("has_more", page.more)
        .put("next_offset", if (page.more) page.next else -1)
        .put("messages", hitsJson(page.rows))
        .put("note", if (page.more) "نتایج بیشتر با continue_search یا offset درخواست شود؛ پاسخ به کل سابقه تعمیم داده نشود." else "تمام نتایج این جستوجو نمایش داده شد.")
}

private fun accessIssue(app: JarvisApplication): JSONObject? {
    val lock = app.getSystemService(KeyguardManager::class.java)
    if (lock.isDeviceLocked) return JSONObject().put("status", "locked").put("message", "قفل گوشی بسته است؛ پیامکها تا باز کردن قفل خوانده نمیشوند.")
    if (app.checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED)
        return JSONObject().put("status", "permission_denied").put("message", "مجوز خواندن پیامک خاموش است؛ دسترسی به آرشیو وجود ندارد.")
    if (!Imports.prefs(app).getBoolean("ready", false))
        return JSONObject().put("status", "not_ready").put("count", app.index.count())
            .put("message", "آرشیو هنوز آماده نشده است؛ ${app.index.count()} پیام ذخیره شده و دریافت ادامه دارد.")
    return null
}

private data class PeerResolution(val peer: String?, val error: JSONObject? = null, val note: String = "")

private fun resolvePeer(app: JarvisApplication, raw: String): PeerResolution {
    val name = normalized(raw.trim())
    if (name.isEmpty()) return PeerResolution(null)
    val exact = app.index.matchingPeople(name)
    if (exact.size == 1) return PeerResolution(exact.single())
    if (exact.size > 1) {
        val cands = JSONArray()
        for (p in exact.take(8)) {
            val recent = app.index.find(Filter(person = p), 3).filterNot { blocked.containsMatchIn(it.body) }
            cands.put(JSONObject().put("phone", p)
                .put("names", JSONArray(app.index.identities(p).map { it.first }))
                .put("total_messages", runCatching { app.index.timeline(Filter(person = p)).sumOf { it.second } }.getOrDefault(0))
                .put("recent", hitsJson(recent)))
        }
        return PeerResolution(null, JSONObject().put("status", "ambiguous").put("candidates", cands)
            .put("message", "چند مخاطب با این نام هست. با شمارهٔ هرکدام (فیلد phone) دوباره جست‌وجو کن و از محتوا/زمینهٔ گفتگو خودت تشخیص بده کدام منظور است؛ فقط اگر واقعاً نشد از کاربر بپرس."))
    }
    val tokens = name.split(Regex("""[^\p{L}\p{N}]+""")).filter { it.length >= 3 }.toSet()
    val hint = app.index.suggestions(true).filter { it.state!=0 }.filter { s -> s.alias.split(Regex("""[^\p{L}\p{N}]+""")).any { it in tokens } }
        .maxByOrNull { it.weight * 3 + it.count * 2 }
    if (hint != null) return PeerResolution(hint.peer, note = "هویت احتمالی «${hint.alias}» برای شمارهٔ پایان‌یافته به ${hint.peer.takeLast(4)} با ${hint.count} نشانهٔ متنی")
    return PeerResolution(null, JSONObject().put("status", "person_not_found")
        .put("message", "این نام در مخاطبین یا شواهد پیامها پیدا نشد؛ شماره یا نام ذخیرهشده را بپرس."))
}

private fun optIntSafe(o: JSONObject, k: String, d: Int) = o.optInt(k, d)

internal suspend fun JarvisApplication.runArchiveTool(name: String, args: JSONObject): String = withContext(Dispatchers.IO) {
    val issue = accessIssue(this@runArchiveTool)
    val result = if (issue != null && name != "get_archive_status") issue else try {
        when (name) {
            "get_archive_status" -> {
                val base = issue ?: JSONObject().put("status", "ok")
                base.put("count", index.count())
                    .put("ready", Imports.prefs(this@runArchiveTool).getBoolean("ready", false))
                    .put("online", getSharedPreferences("voice", 0).getBoolean("searchSms", true))
                    .put("contacts_permission", checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED)
                    .put("message", archiveStatus())
            }
            "resolve_person" -> {
                val q = args.str("query")
                val peers = index.matchingPeople(q)
                val out = JSONArray()
                for (p in peers) {
                    val ids = index.identities(p)
                    out.put(JSONObject().put("phone", p).put("names", JSONArray(ids.map { it.first }))
                        .put("confirmed", ids.any { it.third == 1 }))
                }
                val hints = index.suggestions(true).filter { s ->
                    val tokens = q.split(Regex("""[^\p{L}]+""")).filter { it.length >= 3 }
                    tokens.any { t -> s.alias.contains(t, true) }
                }.take(6)
                val hArr = JSONArray()
                for (h in hints) hArr.put(JSONObject().put("alias", h.alias).put("phone", h.peer)
                    .put("evidence_count", h.count).put("weight", h.weight)
                    .put("state", when (h.state) { 1 -> "تأییدشده"; 0 -> "ردشده"; else -> "تأییدنشده" })
                    .put("sample", h.sample.take(120)))
                JSONObject().put("status", "ok").put("contacts", out).put("identity_hints", hArr)
            }
            "search_messages", "get_conversation", "search_by_date", "get_person_timeline", "get_events", "get_statistics" -> {
                val resolved = resolvePeer(this@runArchiveTool, args.str("person"))
                val peer = resolved.peer
                if (resolved.error != null) resolved.error
                else {
                    fun withNote(json: JSONObject): JSONObject = if (resolved.note.isEmpty()) json else json.put("identity_hint", resolved.note)
                    val nearStamp = if (name == "get_conversation") parseToolDate(args.str("near")) else null
                    val from = nearStamp ?: args.date("from")
                    val to = args.date("to") ?: nearStamp?.let {
                        Calendar.getInstance().apply { timeInMillis = it; add(Calendar.DATE, 3) }.timeInMillis
                    }
                    val direction = when (args.str("direction")) { "sent" -> true; "received" -> false; else -> null }
                    val word = if (name == "search_messages" || name == "get_conversation") normalized(args.str("word")) else ""
                    val f = Filter(person = peer.orEmpty(), word = word, from = from, until = to,
                        last = args.optBoolean("latest", false), sent = direction)
                    when (name) {
                        "search_messages" -> withNote(pageJson(this@runArchiveTool, f, args.optInt("offset", 0).coerceAtLeast(0), args.limit()))
                        "get_conversation" -> withNote(pageJson(this@runArchiveTool, f, args.optInt("offset",0).coerceAtLeast(0), args.limit()))
                        "search_by_date" -> withNote(pageJson(this@runArchiveTool, f.copy(last = false), 0, args.limit()))
                        "get_person_timeline" -> {
                            val rows = JSONArray()
                            for ((month, count) in index.timeline(f)) rows.put(JSONObject().put("month", month).put("count", count))
                            withNote(JSONObject().put("status", "ok").put("calendar", "Persian").put("timeline", rows)
                                .put("total", rows.length()).put("digest", index.digest(f)))
                        }
                        "get_events" -> {
                            val cat = args.str("category")
                            val sql = StringBuilder("SELECT e.category,m.ts,m.body FROM events e JOIN msg m ON m.id=e.mid WHERE 1=1")
                            val sqlArgs = mutableListOf<String>()
                            if (peer != null) { sql.append(" AND e.peer=?"); sqlArgs += peer }
                            if (cat.isNotEmpty()) { sql.append(" AND e.category=?"); sqlArgs += cat }
                            from?.let { sql.append(" AND m.ts>=?"); sqlArgs += it.toString() }
                            to?.let { sql.append(" AND m.ts<?"); sqlArgs += it.toString() }
                            sql.append(" ORDER BY m.ts DESC LIMIT 64")
                            val events = JSONArray()
                            val fmt = solarFormat()
                            index.readableDatabase.rawQuery(sql.toString(), sqlArgs.toTypedArray()).use { c ->
                                while (c.moveToNext()) {
                                    val body = c.getString(2)
                                    if (blocked.containsMatchIn(body)) continue
                                    events.put(JSONObject().put("category", c.getString(0))
                                        .put("time", fmt.format(Date(c.getLong(1)))).put("body", body.take(400)))
                                }
                            }
                            withNote(JSONObject().put("status", "ok").put("calendar", "Persian").put("events", events)
                                .put("note", "نشانهٔ کلمه‌ای است و وقوع رویداد را به‌تنهایی اثبات نمیکند."))
                        }
                        else -> {
                            val counts = index.timeline(f)
                            withNote(JSONObject().put("status", "ok").put("calendar", "Persian")
                                .put("total", counts.sumOf { it.second })
                                .put("digest", index.digest(f))
                                .put("monthly", JSONArray(counts.map { JSONObject().put("month", it.first).put("count", it.second) })))
                        }
                    }
                }
            }
            "find_person_by_content" -> {
                val nameQ = normalized(args.str("name"))
                require(nameQ.length >= 2) { "نام خیلی کوتاه است" }
                val rows = JSONArray()
                index.readableDatabase.rawQuery("""SELECT m.peer,p.label,count(*) c,max(m.ts) FROM msg m JOIN people p ON p.peer=m.peer
                    WHERE instr(m.body,?)>0 GROUP BY m.peer ORDER BY c DESC LIMIT 10""", arrayOf(nameQ)).use { c ->
                    while (c.moveToNext()) {
                        val peer = c.getString(0)
                        val samples = index.find(Filter(person = peer, word = nameQ), 4).filterNot { blocked.containsMatchIn(it.body) }
                        rows.put(JSONObject().put("phone", peer).put("saved_label", c.getString(1))
                            .put("mentions", c.getInt(2)).put("last", solarFormat().format(Date(c.getLong(3))))
                            .put("samples", hitsJson(samples)))
                    }
                }
                val saved = JSONArray()
                for (p in index.matchingPeople(nameQ)) saved.put(JSONObject().put("phone", p).put("names", JSONArray(index.identities(p).map { it.first })))
                JSONObject().put("status", "ok").put("saved_contacts_matching", saved).put("mentioned_in_messages", rows)
                    .put("note", "نامی که در پیام‌های دریافتی از یک شماره به خودِ فرستنده اشاره دارد (امضا، «منم سارا») یا پیام‌های ارسالی که با این نام شروع می‌شوند (سلام سارا) قوی‌ترین نشانه‌اند.")
            }
            "list_conversations" -> {
                val out = JSONArray()
                val fmt = solarFormat()
                for (p in index.peers(args.str("query"), (optIntSafe(args, "limit", 40)).coerceIn(1, 100)))
                    out.put(JSONObject().put("phone", p.key).put("label", p.name).put("total", p.count).put("sent", p.sent)
                        .put("last", fmt.format(Date(p.last))))
                JSONObject().put("status", "ok").put("conversations", out)
            }
            "get_identity_evidence" -> {
                val alias = normalized(args.str("alias"))
                val hints = index.suggestions(true).filter { it.alias.contains(alias, true) || alias.contains(it.alias, true) }.take(8)
                val rows = JSONArray()
                for (h in hints) {
                    val samples = JSONArray()
                    for ((ts, body) in index.evidenceFor(h.alias, 4)) samples.put(JSONObject()
                        .put("time", solarFormat().format(Date(ts))).put("body", body.take(200)))
                    rows.put(JSONObject().put("alias", h.alias).put("phone", h.peer)
                        .put("evidence_count", h.count).put("weight", h.weight)
                        .put("state", when (h.state) { 1 -> "تأییدشده"; 0 -> "ردشده"; else -> "تأییدنشده" })
                        .put("samples", samples))
                }
                JSONObject().put("status", "ok").put("evidence", rows)
            }
            "continue_search" -> {
                val page = index.currentPage()
                if (page == null) JSONObject().put("status", "no_session").put("message", "جستوجوی فعالی برای ادامه وجود ندارد.")
                else pageJson(this@runArchiveTool, page.filter, args.optInt("offset", page.next).coerceAtLeast(0), args.limit())
            }
            else -> JSONObject().put("status", "unknown_tool").put("message", "ابزار ناشناخته: $name")
        }
    } catch (e: IllegalArgumentException) {
        JSONObject().put("status", "invalid_arguments").put("message", e.message ?: "پارامترهای جستوجو نامعتبر است.")
    } catch (e: Exception) {
        JSONObject().put("status", "search_error").put("message", "خطای جستوجوی محلی: ${e.javaClass.simpleName}. دربارهٔ مجوز حدس نزن.")
    }
    result.toString()
}
