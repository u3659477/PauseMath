package io.github.pausemath.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlin.random.Random

data class FlashcardItem(
    val front: String,
    val back: String
)

data class FlashcardDeck(
    val id: String,
    val name: String,
    val isBuiltIn: Boolean,
    val cardCount: Int,
    val sourceFormat: String
)

data class FlashcardQuestion(
    val prompt: String,
    val options: List<String>,
    val correctIndex: Int,
    val deckHint: String
)

data class ImportResult(
    val success: Boolean,
    val message: String,
    val deck: FlashcardDeck? = null
)

object FlashcardRepository {
    const val BUILTIN_DECK_ID = "builtin_core_vocab"
    private const val MAX_CARDS_PER_DECK = 10000

    private val builtInCards: List<FlashcardItem> = listOf(
        FlashcardItem("procrastinate", "拖延，耽搁"),
        FlashcardItem("discipline", "自律，纪律；学科"),
        FlashcardItem("resilience", "韧性，恢复力"),
        FlashcardItem("ubiquitous", "无处不在的"),
        FlashcardItem("ephemeral", "短暂的，转瞬即逝的"),
        FlashcardItem("pragmatic", "务实的，实用主义的"),
        FlashcardItem("ambiguous", "模棱两可的，含糊的"),
        FlashcardItem("meticulous", "一丝不苟的，细致的"),
        FlashcardItem("alleviate", "缓解，减轻"),
        FlashcardItem("deteriorate", "恶化，变坏"),
        FlashcardItem("fluctuate", "波动，起伏"),
        FlashcardItem("incentive", "激励，诱因"),
        FlashcardItem("inevitable", "不可避免的"),
        FlashcardItem("lucrative", "利润丰厚的，赚钱的"),
        FlashcardItem("mediocre", "平庸的，普通的"),
        FlashcardItem("nuance", "细微差别"),
        FlashcardItem("obsolete", "过时的，淘汰的"),
        FlashcardItem("paradox", "悖论，自相矛盾的话"),
        FlashcardItem("plausible", "看似合理的，可信的"),
        FlashcardItem("redundant", "多余的，冗余的"),
        FlashcardItem("scrutinize", "仔细检查，审视"),
        FlashcardItem("spontaneous", "自发的，即兴的"),
        FlashcardItem("sustainable", "可持续的"),
        FlashcardItem("tangible", "有形的，切实的"),
        FlashcardItem("vulnerable", "脆弱的，易受伤害的"),
        FlashcardItem("aesthetic", "美学的，审美的"),
        FlashcardItem("coherent", "连贯的，条理清晰的"),
        FlashcardItem("consensus", "共识，一致意见"),
        FlashcardItem("contemplate", "沉思，仔细考虑"),
        FlashcardItem("controversial", "有争议的"),
        FlashcardItem("cynical", "愤世嫉俗的，怀疑的"),
        FlashcardItem("deliberate", "故意的；深思熟虑的"),
        FlashcardItem("diminish", "减少，削弱"),
        FlashcardItem("eloquent", "雄辩的，有说服力的"),
        FlashcardItem("empathy", "同理心，共情"),
        FlashcardItem("enhance", "提高，增强"),
        FlashcardItem("exacerbate", "使恶化，加剧"),
        FlashcardItem("explicit", "明确的，直白的"),
        FlashcardItem("feasible", "可行的，行得通的"),
        FlashcardItem("foster", "培养，促进"),
        FlashcardItem("genuine", "真诚的，真正的"),
        FlashcardItem("hypothesis", "假设，假说"),
        FlashcardItem("implement", "实施，执行"),
        FlashcardItem("implicit", "含蓄的，隐含的"),
        FlashcardItem("indispensable", "不可或缺的"),
        FlashcardItem("innovative", "创新的，革新的"),
        FlashcardItem("integrity", "正直，诚实；完整性"),
        FlashcardItem("intricate", "错综复杂的"),
        FlashcardItem("legitimate", "合法的，正当合理的"),
        FlashcardItem("leverage", "利用；杠杆作用"),
        FlashcardItem("magnitude", "巨大，重要性；量级"),
        FlashcardItem("manipulate", "操纵，控制"),
        FlashcardItem("mitigate", "缓和，减轻"),
        FlashcardItem("momentum", "势头，动力"),
        FlashcardItem("negligible", "微不足道的，可忽略的"),
        FlashcardItem("notorious", "臭名昭著的"),
        FlashcardItem("paradigm", "范式，典范"),
        FlashcardItem("perceive", "感知，察觉，认为"),
        FlashcardItem("persistent", "坚持不懈的，持续的"),
        FlashcardItem("perspective", "视角，观点"),
        FlashcardItem("phenomenon", "现象"),
        FlashcardItem("pivotal", "关键的，核心的"),
        FlashcardItem("precedent", "先例，前例"),
        FlashcardItem("predominant", "占主导地位的，显著的"),
        FlashcardItem("prevalent", "普遍的，流行的"),
        FlashcardItem("profound", "深刻的，深远的"),
        FlashcardItem("proliferate", "激增，迅速繁殖"),
        FlashcardItem("provoke", "激起，挑衅"),
        FlashcardItem("rational", "理性的，合理的"),
        FlashcardItem("reconcile", "调和，和解"),
        FlashcardItem("rigorous", "严格的，严谨的"),
        FlashcardItem("scarce", "稀缺的，缺乏的"),
        FlashcardItem("skeptical", "持怀疑态度的"),
        FlashcardItem("sophisticated", "精密的；老练的"),
        FlashcardItem("speculate", "推测；投机"),
        FlashcardItem("stagnant", "停滞的，不景气的"),
        FlashcardItem("subtle", "微妙的，不易察觉的"),
        FlashcardItem("superficial", "肤浅的，表面的"),
        FlashcardItem("suppress", "抑制，压制"),
        FlashcardItem("tedious", "冗长乏味的"),
        FlashcardItem("tentative", "试探性的，暂定的"),
        FlashcardItem("threshold", "门槛，阈值"),
        FlashcardItem("trivial", "琐碎的，微不足道的"),
        FlashcardItem("undermine", "暗中破坏，削弱"),
        FlashcardItem("unprecedented", "史无前例的"),
        FlashcardItem("versatile", "多才多艺的，多用途的"),
        FlashcardItem("viable", "可行的，能存活的"),
        FlashcardItem("volatile", "易变的，动荡的"),
        FlashcardItem("cognitive", "认知的"),
        FlashcardItem("dopamine", "多巴胺"),
        FlashcardItem("compulsive", "强迫性的，难以自控的"),
        FlashcardItem("mindfulness", "正念，专注当下"),
        FlashcardItem("impulse", "冲动，脉冲"),
        FlashcardItem("gratification", "满足感，快感"),
        FlashcardItem("abstinence", "节制，戒断"),
        FlashcardItem("fatigue", "疲劳，疲惫")
    )

    private fun decksDir(context: Context): File {
        val dir = File(context.applicationContext.filesDir, "decks")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun listDecks(context: Context): List<FlashcardDeck> {
        val list = mutableListOf(
            FlashcardDeck(
                id = BUILTIN_DECK_ID,
                name = "内置高频词汇（默认）",
                isBuiltIn = true,
                cardCount = builtInCards.size,
                sourceFormat = "内置"
            )
        )
        val files = decksDir(context).listFiles { f -> f.extension == "json" } ?: emptyArray()
        for (file in files.sortedByDescending { it.lastModified() }) {
            try {
                val obj = JSONObject(file.readText(Charsets.UTF_8))
                val id = obj.optString("id", file.nameWithoutExtension)
                val name = obj.optString("name", file.nameWithoutExtension)
                val format = obj.optString("format", "导入")
                val arr = obj.optJSONArray("cards")
                val count = arr?.length() ?: 0
                if (count > 0) {
                    list.add(
                        FlashcardDeck(
                            id = id,
                            name = name,
                            isBuiltIn = false,
                            cardCount = count,
                            sourceFormat = format
                        )
                    )
                }
            } catch (_: Exception) {
            }
        }
        return list
    }

    fun loadDeckCards(context: Context, deckId: String): List<FlashcardItem> {
        if (deckId == BUILTIN_DECK_ID) return builtInCards
        val file = File(decksDir(context), "$deckId.json")
        if (!file.exists()) return emptyList()
        return try {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val arr = obj.optJSONArray("cards") ?: return emptyList()
            val out = ArrayList<FlashcardItem>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val f = item.optString("f", "").trim()
                val b = item.optString("b", "").trim()
                if (f.isNotEmpty() && b.isNotEmpty()) {
                    out.add(FlashcardItem(f, b))
                }
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun deleteDeck(context: Context, deckId: String) {
        if (deckId == BUILTIN_DECK_ID) return
        val file = File(decksDir(context), "$deckId.json")
        if (file.exists()) file.delete()
        val active = PrefsManager.getActiveDeckIds(context).toMutableSet()
        if (active.remove(deckId)) {
            if (active.isEmpty()) active.add(BUILTIN_DECK_ID)
            PrefsManager.setActiveDeckIds(context, active)
        }
    }

    fun generateQuestion(context: Context): FlashcardQuestion {
        val activeIds = PrefsManager.getActiveDeckIds(context)
        val pool = mutableListOf<Pair<FlashcardItem, String>>()
        val allDecks = listDecks(context).associateBy { it.id }

        for (id in activeIds) {
            val deckName = allDecks[id]?.name ?: "词库"
            for (card in loadDeckCards(context, id)) {
                pool.add(card to deckName)
            }
        }

        if (pool.isEmpty()) {
            for (card in builtInCards) {
                pool.add(card to "内置高频词汇")
            }
        }

        val chosen = pool[Random.nextInt(pool.size)]
        val targetCard = chosen.first
        val deckHint = chosen.second

        // Build 3 unique distractor meanings
        val distractors = linkedSetOf<String>()
        val targetBackNorm = targetCard.back.trim()

        val shuffledPool = pool.shuffled()
        for ((c, _) in shuffledPool) {
            if (distractors.size >= 3) break
            val b = c.back.trim()
            if (b.isNotEmpty() && !b.equals(targetBackNorm, ignoreCase = true)) {
                distractors.add(b)
            }
        }

        // Fallback to built-in deck if user's custom deck has fewer than 4 unique backs
        if (distractors.size < 3) {
            for (c in builtInCards.shuffled()) {
                if (distractors.size >= 3) break
                val b = c.back.trim()
                if (!b.equals(targetBackNorm, ignoreCase = true)) {
                    distractors.add(b)
                }
            }
        }

        val options = (distractors.toList().take(3) + targetBackNorm).shuffled()
        val correctIdx = options.indexOf(targetBackNorm).coerceAtLeast(0)

        return FlashcardQuestion(
            prompt = targetCard.front,
            options = options,
            correctIndex = correctIdx,
            deckHint = deckHint
        )
    }

    fun importFromUri(context: Context, uri: Uri): ImportResult {
        val displayName = resolveDisplayName(context, uri) ?: "导入词库"
        val lowerName = displayName.lowercase()
        val cleanDeckName = displayName.substringBeforeLast(".").ifBlank { displayName }

        return try {
            val parsedCards: List<FlashcardItem>
            val formatTag: String
            if (lowerName.endsWith(".apkg")) {
                formatTag = "Anki"
                val apkgResult = parseApkg(context, uri)
                if (apkgResult.second != null) {
                    return ImportResult(false, apkgResult.second!!)
                }
                parsedCards = apkgResult.first
            } else {
                formatTag = when {
                    lowerName.endsWith(".csv") -> "CSV"
                    lowerName.endsWith(".tsv") -> "TSV"
                    else -> "TXT"
                }
                parsedCards = parseDelimitedText(context, uri)
            }

            if (parsedCards.isEmpty()) {
                return ImportResult(
                    false,
                    "未解析到有效词条。请确保每行包含「词条」和「释义」（用 Tab、逗号、竖线或冒号分隔），或使用标准 Anki .apkg 文件。"
                )
            }

            val id = "deck_" + UUID.randomUUID().toString().replace("-", "").take(10)
            val json = JSONObject().apply {
                put("id", id)
                put("name", cleanDeckName)
                put("format", formatTag)
                val arr = JSONArray()
                for (card in parsedCards.take(MAX_CARDS_PER_DECK)) {
                    arr.put(JSONObject().apply {
                        put("f", card.front)
                        put("b", card.back)
                    })
                }
                put("cards", arr)
            }

            val outFile = File(decksDir(context), "$id.json")
            outFile.writeText(json.toString(), Charsets.UTF_8)

            // Auto-activate the newly imported deck
            val active = PrefsManager.getActiveDeckIds(context).toMutableSet()
            active.add(id)
            PrefsManager.setActiveDeckIds(context, active)

            val deck = FlashcardDeck(
                id = id,
                name = cleanDeckName,
                isBuiltIn = false,
                cardCount = parsedCards.size.coerceAtMost(MAX_CARDS_PER_DECK),
                sourceFormat = formatTag
            )
            ImportResult(true, "成功导入「$cleanDeckName」，共 ${deck.cardCount} 张闪卡，已自动启用！", deck)
        } catch (e: Exception) {
            ImportResult(false, "导入失败：${e.message ?: "文件读取异常"}")
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        } catch (_: Exception) {
            uri.lastPathSegment
        }
    }

    private fun parseDelimitedText(context: Context, uri: Uri): List<FlashcardItem> {
        val result = ArrayList<FlashcardItem>()
        val seenFronts = HashSet<String>()
        val input = context.contentResolver.openInputStream(uri) ?: return emptyList()
        BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
            var lineIndex = 0
            while (true) {
                val rawLine = reader.readLine() ?: break
                var line = rawLine.trim()
                if (lineIndex == 0 && line.startsWith("\uFEFF")) {
                    line = line.substring(1).trim()
                }
                lineIndex++
                if (line.isEmpty() || line.startsWith("#")) continue

                val pair = splitCardLine(line) ?: continue
                val front = cleanField(pair.first)
                val back = cleanField(pair.second)
                if (front.isEmpty() || back.isEmpty()) continue

                // Skip common CSV header rows
                if (lineIndex == 1 && isHeaderRow(front, back)) continue

                if (seenFronts.add(front.lowercase())) {
                    result.add(FlashcardItem(front.take(120), back.take(160)))
                }
                if (result.size >= MAX_CARDS_PER_DECK) break
            }
        }
        return result
    }

    private fun isHeaderRow(front: String, back: String): Boolean {
        val f = front.lowercase()
        val b = back.lowercase()
        return (f in setOf("word", "front", "term", "question", "单词", "正面", "词条")) &&
            (b in setOf("meaning", "back", "definition", "answer", "translation", "释义", "背面", "翻译", "答案"))
    }

    private fun splitCardLine(line: String): Pair<String, String>? {
        // Priority 1: Tab-separated (Anki / Quizlet / TSV)
        if (line.contains('\t')) {
            val parts = line.split('\t')
            if (parts.size >= 2) return parts[0] to parts[1]
        }
        // Priority 2: Pipe-separated
        if (line.contains('|')) {
            val idx = line.indexOf('|')
            return line.substring(0, idx) to line.substring(idx + 1)
        }
        // Priority 3: CSV (supports quoted fields)
        if (line.contains(',')) {
            val fields = parseCsvRow(line)
            if (fields.size >= 2) return fields[0] to fields[1]
        }
        // Priority 4: Semicolon or Colon or Chinese Colon
        for (sep in listOf(";", "：", ":")) {
            val idx = line.indexOf(sep)
            if (idx > 0 && idx < line.length - 1) {
                return line.substring(0, idx) to line.substring(idx + sep.length)
            }
        }
        return null
    }

    private fun parseCsvRow(line: String): List<String> {
        val fields = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == ',' && !inQuotes -> {
                    fields.add(sb.toString())
                    sb.clear()
                }
                else -> sb.append(ch)
            }
            i++
        }
        fields.add(sb.toString())
        return fields
    }

    private fun parseApkg(context: Context, uri: Uri): Pair<List<FlashcardItem>, String?> {
        val tempDir = File(context.cacheDir, "apkg_tmp_" + System.currentTimeMillis())
        tempDir.mkdirs()
        var dbFile: File? = null
        var hasModernZstdOnly = false

        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: return emptyList<FlashcardItem>() to "无法读取该 .apkg 文件"

            ZipInputStream(input).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val name = entry.name.substringAfterLast("/").lowercase()
                    if (name == "collection.anki21" || (name == "collection.anki2" && dbFile == null)) {
                        val out = File(tempDir, name)
                        FileOutputStream(out).use { fos ->
                            val buf = ByteArray(8192)
                            while (true) {
                                val read = zis.read(buf)
                                if (read <= 0) break
                                fos.write(buf, 0, read)
                            }
                        }
                        dbFile = out
                    } else if (name == "collection.anki21b") {
                        hasModernZstdOnly = true
                    }
                    zis.closeEntry()
                }
            }

            val sqliteFile = dbFile
                ?: return emptyList<FlashcardItem>() to "未在 .apkg 中找到 Anki 数据库文件"

            val cards = ArrayList<FlashcardItem>()
            val seen = HashSet<String>()
            var sawUpdateStubOnly = false

            val db = SQLiteDatabase.openDatabase(
                sqliteFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            db.use { database ->
                database.rawQuery("SELECT flds FROM notes", null).use { cursor ->
                    while (cursor.moveToNext()) {
                        val rawFlds = cursor.getString(0) ?: continue
                        val parts = rawFlds.split('\u001F')
                        if (parts.size < 2) continue
                        val front = cleanField(parts[0])
                        val back = cleanField(parts[1])
                        if (front.contains("Please update to the latest Anki", ignoreCase = true)) {
                            sawUpdateStubOnly = true
                            continue
                        }
                        if (front.isNotEmpty() && back.isNotEmpty() && seen.add(front.lowercase())) {
                            cards.add(FlashcardItem(front.take(120), back.take(160)))
                        }
                        if (cards.size >= MAX_CARDS_PER_DECK) break
                    }
                }
            }

            if (cards.isEmpty() && (hasModernZstdOnly || sawUpdateStubOnly)) {
                return emptyList<FlashcardItem>() to
                    "该 .apkg 使用了新版 Anki 压缩格式（anki21b）。请在 Anki 导出时勾选「支持旧版 Anki」，或直接导出为「纯文本 .txt」再导入。"
            }

            return cards to null
        } catch (e: Exception) {
            return emptyList<FlashcardItem>() to "解析 Anki 文件失败：${e.message ?: "格式不支持"}"
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun cleanField(raw: String): String {
        return raw
            .replace(Regex("\\[sound:[^\\]]*\\]"), "")
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<[^>]*>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
