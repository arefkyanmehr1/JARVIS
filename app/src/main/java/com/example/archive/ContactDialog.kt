package com.example.archive

import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

internal data class ContactOption(val peer: String, val label: String) {
    val caption: String get() {
        val suffix = if (peer.length >= 4 && peer.all(Char::isDigit)) "پایان " + peer.takeLast(4) else peer
        return if (label == peer) suffix else "$label · $suffix"
    }
}

internal data class ContactQuestion(
    val request: String,
    val options: List<ContactOption>,
    val first: Int = 0,
    val issued: Long = System.currentTimeMillis(),
    val from: Long? = null,
    val until: Long? = null,
    val suggested: Boolean = false
) {
    val visible get() = options.drop(first).take(5)
    fun prompt(): String = buildString {
        appendLine(if (suggested) "از متن پیام‌ها این شماره محتمل است. کدام گفتگو را باز کنم؟"
                   else "چند مخاطب در آرشیو پیدا کردم. کدام گفتگو را می‌خواهی؟")
        visible.forEachIndexed { index, option -> appendLine((first+index+1).toString()+") "+option.caption) }
        append("نام، چهار رقم آخر شماره یا شمارهٔ گزینه را بنویس.")
        if (first+visible.size < options.size) append(" برای بقیه بگو «گزینه‌های بیشتر».")
    }
    fun json() = JSONObject().apply {
        put("request",request); put("first",first); put("issued",issued); put("suggested",suggested)
        from?.let { put("from",it) }; until?.let { put("until",it) }
        put("options",JSONArray().apply { options.forEach { put(JSONArray().put(it.peer).put(it.label)) } })
    }

    companion object {
        fun read(raw: String): ContactQuestion {
            val obj=JSONObject(raw)
            val array=obj.getJSONArray("options")
            return ContactQuestion(obj.getString("request"),(0 until array.length()).map {
                val entry=array.getJSONArray(it)
                ContactOption(entry.getString(0),entry.getString(1))
            },obj.getInt("first"),obj.getLong("issued"),
                if(obj.has("from")) obj.getLong("from") else null,
                if(obj.has("until")) obj.getLong("until") else null,obj.optBoolean("suggested"))
        }
    }
}

internal class ContactDialog(private val prefs: SharedPreferences) {
    private val pending = MutableStateFlow(prefs.getString("question",null)?.let {
        runCatching { ContactQuestion.read(it) }.getOrNull()
    })
    val state = pending.asStateFlow()
    fun active(): ContactQuestion? {
        val question = pending.value ?: return null
        if (System.currentTimeMillis()-question.issued in 0L..900_000L) return question
        set(null)
        return null
    }
    fun set(question: ContactQuestion?) {
        if (pending.value == question) return
        prefs.edit().apply {
            if (question == null) remove("question") else putString("question",question.json().toString())
        }.apply()
        pending.value=question
    }
}

internal sealed interface ContactReply {
    data class Pick(val peer: String): ContactReply
    data class Prompt(val text: String): ContactReply
    object NewRequest: ContactReply
}

private val ordinal = mapOf("اول" to 1,"اولی" to 1,"یک" to 1,"دوم" to 2,"دومی" to 2,"دو" to 2,
    "سوم" to 3,"سومی" to 3,"سه" to 3,"چهارم" to 4,"چهارمی" to 4,"پنجم" to 5,"پنجمی" to 5)
internal fun ContactDialog.reply(question: ContactQuestion, input: String, contacts: List<ArchiveContact>): ContactReply {
    val words = nameWords(input)
    val raw = words.joinToString(" ")
    if (raw in setOf("لغو","بیخیال","بی خیال","انصراف")) {
        set(null)
        return ContactReply.Prompt("جست‌وجو بسته شد.")
    }
    if (raw in setOf("گزینه های بیشتر","گزینه بیشتر","بیشتر","بقیه گزینه ها","گزینه های قبلی")) {
        val next = if(raw == "گزینه های قبلی") (question.first-5).coerceAtLeast(0)
            else if(question.first+5 < question.options.size) question.first+5 else 0
        val updated = question.copy(first=next)
        set(updated)
        return ContactReply.Prompt(updated.prompt())
    }
    val number = raw.removePrefix("گزینه ").removePrefix("شماره ").trim()
    val position = ordinal[number] ?: number.takeIf { it.length in 1..3 }?.toIntOrNull()
    if (position != null) {
        return question.options.getOrNull(position-1)?.let { ContactReply.Pick(it.peer) }
            ?: ContactReply.Prompt(question.prompt())
    }
    val newQuestion = words.size>7 || recallIntent.containsMatchIn(raw) ||
        words.any { it in setOf("چرا","چقدر","چیه","بگو","بساز","بنویس","چطور","کیه","دیروز","امروز","سلام","هوا") }
    if (newQuestion) {
        set(null)
        return ContactReply.NewRequest
    }
    val allowed = question.options.mapTo(hashSetOf()) { it.peer }
    val matches = contacts.filter { it.peer in allowed }.matchContacts(input, selecting=true)
    val unique = matches.singleOrNull()
    if (unique != null) return ContactReply.Pick(unique.contact.peer)
    if (matches.size>1 && matches.size<question.options.size) {
        val keys = matches.mapTo(hashSetOf()) { it.contact.peer }
        val narrowed = question.copy(options=question.options.filter {it.peer in keys}, first=0)
        set(narrowed)
        return ContactReply.Prompt(narrowed.prompt())
    }
    return ContactReply.Prompt(question.prompt())
}
