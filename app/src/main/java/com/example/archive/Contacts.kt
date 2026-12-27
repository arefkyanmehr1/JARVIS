package com.example.archive

import com.example.ui.screens.normalized
import java.text.Normalizer
import java.util.Locale

internal data class ArchiveContact(
    val peer: String,
    val label: String,
    val lastMessage: Long,
    val aliases: MutableSet<String> = linkedSetOf()
)

private val phonePattern = Regex("""(?<![\p{L}\d])(?:\+|00)?\d[\d ()-]{2,}\d(?![\p{L}\d])""")
private val separators = Regex("""[^\p{L}\p{N}]+""")
private val marks = Regex("""[\p{M}ـ]""")
internal fun nameWords(text: String): List<String> {
    val clean = Normalizer.normalize(normalized(text), Normalizer.Form.NFKD)
        .replace(marks, "").replace('ى', 'ی').lowercase(Locale.ROOT)
    return separators.split(clean).filter(String::isNotBlank)
}

// Use spellings as search candidates only. Each SMS thread keeps its own address.
private val persianLetters = mapOf(
    'ا' to "a", 'ب' to "b", 'پ' to "p", 'ت' to "t", 'ث' to "s",
    'ج' to "j", 'چ' to "ch", 'ح' to "h", 'خ' to "kh", 'د' to "d",
    'ذ' to "z", 'ر' to "r", 'ز' to "z", 'ژ' to "zh", 'س' to "s",
    'ش' to "sh", 'ص' to "s", 'ض' to "z", 'ط' to "t", 'ظ' to "z",
    'ع' to "a", 'غ' to "gh", 'ف' to "f", 'ق' to "gh", 'ک' to "k",
    'گ' to "g", 'ل' to "l", 'م' to "m", 'ن' to "n", 'و' to "v",
    'ه' to "h", 'ی' to "i"
)
private val latinWord = Regex("[a-z]+")
private val doubled = Regex("""(.)\1+""")
private fun latinSpelling(s: String) = s.replace("aa", "a").replace("ee", "i")
    .replace("oo", "u").replace("ou", "u").replace("kh", "x")
    .replace("gh", "q").replace(doubled, "$1")

private fun transliterates(left: String, right: String): Boolean {
    val leftLatin = latinWord.matches(left)
    if (leftLatin == latinWord.matches(right)) return false
    val persian = if (leftLatin) right else left
    val latin = if (leftLatin) left else right
    if (persian.length < 2 || latin.length < 3) return false
    val spelling = StringBuilder()
    for (c in persian) spelling.append(persianLetters[c] ?: return false)
    val source = latinSpelling(spelling.toString())
    val target = latinSpelling(latin).let { if (source.endsWith("a")) it.removeSuffix("h") else it }
    // Short vowels often have no written Persian letter.
    var pos = 0
    for (c in target) {
        if (pos < source.length && (c == source[pos] ||
                source[pos] == 'v' && c in "uwo" ||
                source[pos] == 'i' && c == 'y')) pos++
        else if (c !in "aeiou") return false
    }
    return pos == source.length
}

internal fun Index.directory(): List<ArchiveContact> {
    val contacts = linkedMapOf<String, ArchiveContact>()
    // by_person supplies both the existence check and the most recent timestamp.
    val query = """
        SELECT p.peer, p.label, a.alias,
               (SELECT ts FROM msg WHERE peer=p.peer ORDER BY ts DESC, id DESC LIMIT 1)
        FROM people p LEFT JOIN aliases a ON a.peer=p.peer
        WHERE EXISTS (SELECT 1 FROM msg WHERE peer=p.peer)
    """.trimIndent()
    readableDatabase.rawQuery(query, null).use { rows ->
        while (rows.moveToNext()) {
            val peer = rows.getString(0)
            val contact = contacts.getOrPut(peer) {
                ArchiveContact(peer, rows.getString(1), rows.getLong(3))
            }
            rows.getString(2)?.let(contact.aliases::add)
        }
    }
    return contacts.values.sortedWith(compareByDescending<ArchiveContact> { it.lastMessage }.thenBy { it.peer })
}

private val nonNames = setOf("من","منو","منم","به","از","با","که","در","رو","را","چی","چیه",
    "برام","منظورم","اون","همون","مخاطب","شماره","گزینه","پیام","پیامک","مکالمه","گفتگو","چت",
    "آخرین","اخرین","جدیدترین","درمورد","درباره","پیدا","بهم","گفت","بود","بوده","پیش","سال")
private fun familyWord(s: String) = when (s) {
    "مادرم","مامانم","مادر" -> "مامان"
    "پدرم","بابام","پدر" -> "بابا"
    else -> s
}

private data class ContactScore(val contact: ArchiveContact, val alias: String, val score: Int)
internal data class ContactMatch(val contact: ArchiveContact, val matchedAlias: String)

internal fun List<ArchiveContact>.matchContacts(
    text: String,
    selecting: Boolean = false,
    allowPrefix: Boolean = false
): List<ContactMatch> {
    val raw = normalized(text)
    val phone = phonePattern.findAll(raw).map { dial(it.value) }.firstOrNull {
            it.length >= 7 || selecting && it.length == 4 && raw.none { ch -> ch == '/' }
        }
    if (phone != null) {
        val byNumber = filter { it.peer == phone }.ifEmpty {
            if (selecting && phone.length == 4) filter { it.peer.endsWith(phone) } else emptyList()
        }
        if (byNumber.isNotEmpty() || selecting) return byNumber.map { ContactMatch(it,it.label) }
    }
    val words = nameWords(text).filter { selecting || it !in nonNames }.map(::familyWord)
    if (words.isEmpty()) return emptyList()
    val scores = mapNotNull { contact ->
        (contact.aliases + contact.label + contact.peer).mapNotNull aliasScore@{ alias ->
            val names = nameWords(alias).map(::familyWord)
            if (names.isEmpty() || names.all { it in nonNames }) return@aliasScore null
            var best = 0
            // Match consecutive parts of a name. Surname and first name can both refine a choice.
            for (i in words.indices) for (j in names.indices) {
                var count = 0
                var literal = true
                var prefix = false
                while (i+count < words.size && j+count < names.size) {
                    val term = words[i+count]
                    val name = names[j+count]
                    if (term != name) {
                        literal = false
                        if (!transliterates(term, name)) {
                            if (!allowPrefix || term.length < 3 || !name.startsWith(term)) break
                            prefix = true
                        }
                    }
                    count++
                    val full = count == names.size
                    val preference = if (!selecting) 0 else
                        (if (literal) 4 else 0) + (if (full && !prefix) 2 else 0)
                    best = maxOf(best, count*10+preference)
                }
            }
            if (best == 0) null else ContactScore(contact,alias,best)
        }.maxByOrNull { it.score }
    }
    val top = scores.maxOfOrNull { it.score } ?: return emptyList()
    return scores.filter { it.score == top }.map { ContactMatch(it.contact,it.alias) }
}

// Put the named conversation before a topic or a quoted message, which can mention somebody else.
internal fun List<ArchiveContact>.mentionedIn(request: String): List<ContactMatch> {
    val head = request.split(Regex("""در\s*مورد|درباره|راجع به|[،,«"]"""), limit=2).first()
    if (head != request) {
        val matches = matchContacts(head)
        if (matches.isNotEmpty()) return matches
    }
    return matchContacts(request)
}
